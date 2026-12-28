package com.soodoh.browse.engine

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import android.webkit.ValueCallback
import android.widget.Toast
import com.cefrium.CefriumBrowser
import com.cefrium.CefriumChromeClient
import com.cefrium.CefriumContextMenu
import com.cefrium.CefriumDownloadClient
import com.cefrium.CefriumFileChooserCallback
import com.cefrium.CefriumFileChooserParams
import com.cefrium.CefriumJsDialogType
import com.cefrium.CefriumLoadError
import com.cefrium.CefriumNavigationClient
import com.cefrium.CefriumNavigationRequest
import com.cefrium.CefriumPermissionRequest
import com.cefrium.CefriumRendererTerminationStatus
import com.cefrium.CefriumSslError
import org.chromium.cc.mojom.RootScrollOffsetUpdateFrequency
import org.chromium.content_public.browser.GestureListenerManager
import org.chromium.content_public.browser.GestureStateListener
import org.chromium.content_public.browser.RenderCoordinates
import org.chromium.content_public.browser.WebContents
import org.chromium.ui.OverscrollAction
import org.chromium.ui.OverscrollRefreshHandler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap

data class TabState(
    val url: String = "",
    val title: String = "",
    val progress: Int = 0,
    val isLoading: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isFullscreen: Boolean = false,
    val isPrivate: Boolean = false,
    val desktopMode: Boolean = false,
    val isHibernated: Boolean = false,
    val blockedCount: Int = 0,
    val lastError: String? = null,
    val lastErrorCode: Int = 0,
    val lastErrorUrl: String? = null,
)

data class TabSnapshot(
    val url: String?,
    val navStateBytes: ByteArray?,
)

/**
 * Pure Chromium tab session backed by [CefriumBrowser].
 * Lazily allocates the native browser on first attach, queues navigation made beforehand,
 * resolves external app intents, fetches native favicons, extracts page theme-color via
 * CSP-proof `Runtime.evaluate`, saves downloads into public Downloads, auto-recovers from
 * renderer OOM/crashes, and supports lossless hibernation/restore.
 */
class SoodohTabSession(
    val isPrivate: Boolean = false,
    @Volatile var delegate: SoodohTabDelegate? = null,
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    internal var browser: CefriumBrowser? = null
        private set

    @Volatile
    internal var lastBackgroundedAtMs: Long = 0L
        private set

    @Volatile
    private var isForeground: Boolean = false

    private var lastAutoRecoveryAtMs: Long = 0L
    private var attachedActivity: WeakReference<Activity>? = null
    private var pendingUrl: String? = null
    private var pendingHeaders: Map<String, String>? = null
    private var pendingHtml: Triple<String, String, String>? = null
    private var pendingRestore: TabSnapshot? = null
    private var lastFindText: String = ""
    private var lastThemeExtractionUrl: String = ""
    private var lastCosmeticUrl: String = ""
    private var lastPopupUrl: String = ""
    private var lastPopupAtMs: Long = 0L
    private var adoptedPopup: Boolean = false
    @Volatile
    internal var openerSession: WeakReference<SoodohTabSession>? = null
    private val pendingThemeRunnables = mutableListOf<Runnable>()
    private var pendingCosmeticRunnable: Runnable? = null
    private var cosmeticDocStartHandler: CefriumBrowser.ScriptHandler? = null
    private var cosmeticDocStartOrigin: String = ""
    private var attachedGestureManager: GestureListenerManager? = null
    private var attachedGestureListener: GestureStateListener? = null
    private var attachedWebContents: WebContents? = null
    private var attachedOverscrollWc: WebContents? = null
    private var rootScrollActive: Boolean = false
    @Volatile
    internal var touchDownScrollYPx: Int = 0
    @Volatile
    internal var compositorMovedThisGesture: Boolean = false
    @Volatile
    internal var onNativePullStarted: (() -> Unit)? = null
    @Volatile
    internal var onNativePullReset: (() -> Unit)? = null

    private val _state = MutableStateFlow(
        TabState(
            isPrivate = isPrivate,
            desktopMode = SoodohPreferences.desktopSiteDefault.value,
        ),
    )
    val state: StateFlow<TabState> = _state.asStateFlow()

    init {
        SoodohEngine.trackSession(this)
    }

    private fun activeDelegate(): SoodohTabDelegate? = delegate ?: SoodohEngine.defaultTabDelegate

    internal fun markForegrounded() {
        isForeground = true
        lastBackgroundedAtMs = 0L
    }

    internal fun markBackgrounded() {
        isForeground = false
        if (lastBackgroundedAtMs == 0L) {
            lastBackgroundedAtMs = SystemClock.elapsedRealtime()
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    internal fun ensureBrowser(activity: Activity): CefriumBrowser {
        val prevActivity = attachedActivity?.get()
        attachedActivity = WeakReference(activity)

        browser?.let { existing ->
            if (prevActivity !== activity) {
                runCatching { existing.moveToActivity(activity) }
            }
            SoodohEngine.markActive(this)
            return existing
        }

        SoodohEngine.ensureInitialized(activity.applicationContext)
        SoodohEngine.evictIfNeeded(keep = this)

        val cfg = SoodohEngine.config
        val profile = SoodohEngine.profileFor(isPrivate)
        val darkMode = SoodohPreferences.effectiveDarkMode(activity)
        val b = CefriumBrowser.createWithSurface(activity, profile)
        browser = b
        SoodohEngine.markActive(this)

        // Apply engine & performance flags immediately before first navigation
        b.setBackgroundColor(if (darkMode) cfg.darkSurfaceColor else cfg.lightSurfaceColor)
        b.setAdBlockEnabled(SoodohPreferences.adBlockEnabled.value && !RustAdBlockNative.isLibraryLoaded)
        b.setResourceInterceptor(SoodohEngine.resourceInterceptor)
        b.setDarkMode(darkMode)
        b.setJavaScriptEnabled(true)
        // Keep Chromium's native C++ overscroll pipeline enabled, then bind our calibrated handler below.
        b.setPullToRefreshEnabled(cfg.pullToRefreshEnabled)
        b.setPinchToZoomEnabled(cfg.pinchToZoomEnabled)
        b.setMediaPlaybackRequiresUserGesture(cfg.mediaPlaybackRequiresUserGesture)
        b.setMediaSessionEnabled(true)
        b.setBackgroundMediaAllowed(true)

        if (_state.value.desktopMode) {
            b.setUserAgentOverride(DESKTOP_USER_AGENT)
        }

        wireClients(b)
        ensureScrollObserver(b)

        _state.update { it.copy(isHibernated = false, lastError = null, lastErrorCode = 0, lastErrorUrl = null) }

        // Flush any queued navigation or hibernation restore
        val restore = pendingRestore
        val html = pendingHtml
        val url = pendingUrl
        val headers = pendingHeaders
        pendingRestore = null
        pendingHtml = null
        pendingUrl = null
        pendingHeaders = null

        when {
            restore != null -> {
                if (restore.navStateBytes != null && restore.navStateBytes.isNotEmpty()) {
                    b.restoreNavigationState(restore.navStateBytes)
                } else if (!restore.url.isNullOrBlank()) {
                    b.loadUrl(restore.url)
                }
            }
            html != null -> {
                val base = _state.value.url.ifBlank { "about:blank" }
                b.loadDataWithBaseUrl(base, html.first, html.second, html.third, base)
            }
            !url.isNullOrBlank() -> {
                if (headers.isNullOrEmpty()) b.loadUrl(url) else b.loadUrl(url, headers)
            }
        }

        return b
    }

    /**
     * Attaches an engine-created popup [CefriumBrowser] directly to this session so
     * `window.opener`, sign-in flows, and server redirects continue uninterrupted
     * without spawning a duplicate navigation on the opener tab.
     */
    internal fun adoptPopupBrowser(
        popup: CefriumBrowser,
        initialUrl: String,
        activity: Activity?,
        opener: SoodohTabSession? = null,
    ) {
        attachedActivity = activity?.let { WeakReference(it) }
        openerSession = opener?.let { WeakReference(it) }
        browser = popup
        adoptedPopup = true
        SoodohEngine.markActive(this)

        val cfg = SoodohEngine.config
        val darkMode = if (activity != null) SoodohPreferences.effectiveDarkMode(activity) else false
        runCatching {
            popup.setBackgroundColor(if (darkMode) cfg.darkSurfaceColor else cfg.lightSurfaceColor)
            popup.setAdBlockEnabled(SoodohPreferences.adBlockEnabled.value && !RustAdBlockNative.isLibraryLoaded)
            popup.setResourceInterceptor(SoodohEngine.resourceInterceptor)
            popup.setDarkMode(darkMode)
            popup.setJavaScriptEnabled(true)
            popup.setPullToRefreshEnabled(cfg.pullToRefreshEnabled)
            popup.setPinchToZoomEnabled(cfg.pinchToZoomEnabled)
            popup.setMediaPlaybackRequiresUserGesture(cfg.mediaPlaybackRequiresUserGesture)
            popup.setMediaSessionEnabled(true)
            popup.setBackgroundMediaAllowed(true)
        }
        wireClients(popup)
        ensureScrollObserver(popup)
        val resolvedUrl = initialUrl.ifBlank { runCatching { popup.url }.getOrDefault("") }
        _state.update {
            it.copy(
                url = resolvedUrl.ifBlank { "about:blank" },
                isLoading = true,
                progress = 12,
                isHibernated = false,
                lastError = null,
                lastErrorCode = 0,
                lastErrorUrl = null,
            )
        }
    }

    internal fun wasAdoptedPopup(): Boolean = adoptedPopup

    internal fun attachedActivityOrNull(): Activity? = attachedActivity?.get()

    private fun handleExternalIntent(browser: CefriumBrowser, url: String): Boolean {
        val scheme = Uri.parse(url).scheme?.lowercase() ?: return false
        if (scheme == "soodoh-ext-install") {
            val extId = url.substringAfter("://").substringBefore('/').substringBefore('?').trim()
            val ctx = attachedActivity?.get()?.applicationContext
            if (ctx != null && ExtensionsManager.parseChromeWebStoreExtensionId(extId) != null) {
                runOnMain {
                    ExtensionsManager.installFromChromeWebStore(ctx, extId) {
                        maybeInjectChromeWebStoreButton(browser, runCatching { browser.url }.getOrNull().orEmpty())
                    }
                    maybeInjectChromeWebStoreButton(browser, runCatching { browser.url }.getOrNull().orEmpty())
                }
            }
            return true
        }
        if (scheme == "soodoh-ext-remove") {
            val extId = url.substringAfter("://").substringBefore('/').substringBefore('?').trim()
            val ctx = attachedActivity?.get()?.applicationContext
            if (ctx != null && ExtensionsManager.parseChromeWebStoreExtensionId(extId) != null) {
                runOnMain {
                    ExtensionsManager.removeByCwsId(ctx, extId)
                    maybeInjectChromeWebStoreButton(browser, runCatching { browser.url }.getOrNull().orEmpty())
                }
            }
            return true
        }
        if (scheme in INTERNAL_WEB_SCHEMES) return false

        val activity = attachedActivity?.get() ?: return false
        if (scheme == "intent") {
            val intent = runCatching { Intent.parseUri(url, Intent.URI_INTENT_SCHEME) }.getOrNull()
                ?: return false
            intent.addCategory(Intent.CATEGORY_BROWSABLE)
            intent.component = null
            intent.selector = null
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

            val launched = runCatching { activity.startActivity(intent); true }.getOrDefault(false)
            if (launched) return true

            val fallbackUrl = intent.getStringExtra("browser_fallback_url")
            if (!fallbackUrl.isNullOrBlank()) {
                runOnMain { browser.loadUrl(fallbackUrl) }
                return true
            }
            return true
        }

        val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { activity.startActivity(viewIntent); true }.getOrDefault(false)
    }

    private fun cancelPendingThemeExtractions() {
        pendingThemeRunnables.forEach { mainHandler.removeCallbacks(it) }
        pendingThemeRunnables.clear()
        pendingCosmeticRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingCosmeticRunnable = null
    }

    private fun clearDocStartCosmeticScript() {
        cosmeticDocStartHandler?.let { runCatching { it.remove() } }
        cosmeticDocStartHandler = null
        cosmeticDocStartOrigin = ""
    }

    /** Installs a zero-flash document-start stylesheet script for the given origin via Cefrium 0.24.1. */
    internal fun maybeInjectChromeWebStoreButton(b: CefriumBrowser, url: String) {
        val extId = ExtensionsManager.parseChromeWebStoreExtensionId(url) ?: return
        val installed = ExtensionsManager.isInstalled(extId)
        val busy = ExtensionsManager.isBusy.value
        val js = """
            (function() {
              const extId = '$extId';
              const installed = $installed;
              const busy = $busy;
              if (!document.getElementById('soodoh-cws-style')) {
                const st = document.createElement('style');
                st.id = 'soodoh-cws-style';
                st.textContent = '@keyframes soodohSpin{to{transform:rotate(360deg)}}';
                (document.head || document.documentElement).appendChild(st);
              }
              function renderButtonState(btn) {
                while (btn.firstChild) btn.removeChild(btn.firstChild);
                btn.disabled = busy;
                if (busy) {
                  const spinner = document.createElement('span');
                  spinner.style.cssText = 'width:15px;height:15px;border:2px solid rgba(255,255,255,0.35);border-top-color:#fff;border-radius:50%;display:inline-block;animation:soodohSpin .7s linear infinite;';
                  const label = document.createElement('span');
                  label.textContent = 'Installing...';
                  btn.appendChild(spinner);
                  btn.appendChild(label);
                  btn.style.background = '#fa5d19';
                  btn.style.border = 'none';
                  btn.style.color = '#ffffff';
                  btn.style.opacity = '0.92';
                } else if (installed) {
                  const label = document.createElement('span');
                  label.textContent = 'Remove from Soodoh';
                  btn.appendChild(label);
                  btn.style.background = 'rgba(229,72,77,0.18)';
                  btn.style.border = '1px solid rgba(229,72,77,0.6)';
                  btn.style.color = '#ff8b8e';
                  btn.style.opacity = '1';
                } else {
                  const label = document.createElement('span');
                  label.textContent = 'Add to Soodoh';
                  btn.appendChild(label);
                  btn.style.background = '#fa5d19';
                  btn.style.border = 'none';
                  btn.style.color = '#ffffff';
                  btn.style.opacity = '1';
                }
              }
              function setLoadingLabel(btn, text, withSpinner) {
                while (btn.firstChild) btn.removeChild(btn.firstChild);
                if (withSpinner) {
                  const spinner = document.createElement('span');
                  spinner.style.cssText = 'width:15px;height:15px;border:2px solid rgba(255,255,255,0.35);border-top-color:#fff;border-radius:50%;display:inline-block;animation:soodohSpin .7s linear infinite;';
                  btn.appendChild(spinner);
                }
                const label = document.createElement('span');
                label.textContent = text;
                btn.appendChild(label);
              }
              function decorate() {
                const existing = document.getElementById('soodoh-cws-btn');
                if (existing) {
                  existing.dataset.installed = installed ? '1' : '0';
                  existing.dataset.busy = busy ? '1' : '0';
                  renderButtonState(existing);
                  return true;
                }
                const buttons = Array.from(document.querySelectorAll('button, [role="button"]'));
                const target = buttons.find(el => {
                  const t = (el.innerText || el.textContent || '').trim().toLowerCase();
                  return t.includes('added to desktop') ||
                    t.includes('add to chrome') ||
                    t.includes('available on chrome') ||
                    t.includes('remove from chrome') ||
                    t.includes('get extension');
                });
                if (!target) return false;
                const btn = document.createElement('button');
                btn.id = 'soodoh-cws-btn';
                btn.type = 'button';
                btn.dataset.installed = installed ? '1' : '0';
                btn.dataset.busy = busy ? '1' : '0';
                btn.style.cssText = [
                  'display:inline-flex',
                  'align-items:center',
                  'justify-content:center',
                  'gap:8px',
                  'width:100%',
                  'max-width:360px',
                  'padding:13px 22px',
                  'border-radius:999px',
                  'font:600 15px/1 -apple-system,BlinkMacSystemFont,Segoe UI,Roboto,sans-serif',
                  'cursor:pointer',
                  'transition:transform .12s ease,opacity .12s ease,background .18s ease'
                ].join(';');
                renderButtonState(btn);
                btn.addEventListener('click', function(e) {
                  e.preventDefault();
                  e.stopPropagation();
                  if (btn.dataset.busy === '1') return;
                  if (btn.dataset.installed === '1') {
                    btn.dataset.busy = '1';
                    setLoadingLabel(btn, 'Removing...', false);
                    window.location.href = 'soodoh-ext-remove://' + extId;
                  } else {
                    btn.dataset.busy = '1';
                    setLoadingLabel(btn, 'Installing...', true);
                    window.location.href = 'soodoh-ext-install://' + extId;
                  }
                });
                const host = target.parentElement;
                if (host) {
                  host.style.display = 'flex';
                  host.style.justifyContent = 'center';
                  host.insertBefore(btn, target);
                } else {
                  target.insertAdjacentElement('afterend', btn);
                }
                // Hide original Chrome Web Store desktop-only button only after ours is mounted cleanly!
                target.style.display = 'none';
                return true;
              }
              if (!decorate()) {
                let tries = 0;
                const timer = setInterval(() => {
                  tries++;
                  if (decorate() || tries > 15) clearInterval(timer);
                }, 350);
              }
            })();
        """.trimIndent()
        runOnMain { runCatching { b.evaluateJavaScript(js) } }
    }

    private fun installDocumentStartCosmetics(b: CefriumBrowser, url: String) {
        if (!SoodohPreferences.adBlockEnabled.value || !AdBlockFilterManager.cosmeticEnabled.value) {
            clearDocStartCosmeticScript()
            return
        }
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return
        val scheme = uri.scheme ?: return
        val host = uri.host ?: return
        if (scheme != "http" && scheme != "https") return
        if (SoodohPreferences.isShieldDisabledForHost(host)) {
            clearDocStartCosmeticScript()
            return
        }
        val origin = "$scheme://$host"
        if (origin == cosmeticDocStartOrigin && cosmeticDocStartHandler != null) return
        val baseScript = AdBlockFilterManager.buildCosmeticScript(url).orEmpty()
        val ytExtra = if (host.equals("youtube.com", ignoreCase = true) ||
            host.endsWith(".youtube.com", ignoreCase = true)
        ) {
            YOUTUBE_AD_CLEANER_JS
        } else {
            ""
        }
        val script = (baseScript + "\n" + ytExtra).trim()
        if (script.isEmpty()) return
        clearDocStartCosmeticScript()
        runCatching {
            cosmeticDocStartHandler = b.addDocumentStartJavaScript(script, setOf(origin))
            cosmeticDocStartOrigin = origin
        }
    }

    private fun applyCosmeticFiltering(b: CefriumBrowser, includeGenericScan: Boolean) {
        if (!SoodohPreferences.adBlockEnabled.value || !AdBlockFilterManager.cosmeticEnabled.value) return
        val currentUrl = runCatching { b.url }.getOrNull().orEmpty()
        if (!currentUrl.startsWith("http://") && !currentUrl.startsWith("https://")) return

        val script = AdBlockFilterManager.buildCosmeticScript(currentUrl)
        if (!script.isNullOrEmpty()) {
            runCatching { b.evaluateJavaScript(script) }
        }

        if (!includeGenericScan) return
        pendingCosmeticRunnable?.let { mainHandler.removeCallbacks(it) }
        val task = Runnable {
            pendingCosmeticRunnable = null
            if (browser !== b) return@Runnable
            if (!SoodohPreferences.adBlockEnabled.value || !AdBlockFilterManager.cosmeticEnabled.value) return@Runnable
            val liveUrl = runCatching { b.url }.getOrNull().orEmpty()
            if (liveUrl != currentUrl) return@Runnable
            runCatching {
                b.evaluateJavaScript(AdBlockFilterManager.buildGenericCollectorJs()) { raw ->
                    if (raw.isNullOrBlank()) return@evaluateJavaScript
                    val unquoted = runCatching {
                        val trimmed = raw.trim()
                        if (trimmed.startsWith('"') && trimmed.endsWith('"')) {
                            org.json.JSONTokener(trimmed).nextValue() as? String ?: ""
                        } else {
                            trimmed
                        }
                    }.getOrDefault("")
                    if (unquoted.isBlank()) return@evaluateJavaScript
                    SoodohEngine.ioScope.launch {
                        val obj = runCatching { org.json.JSONObject(unquoted) }.getOrNull() ?: return@launch
                        val classesJson = obj.optJSONArray("c")?.toString() ?: "[]"
                        val idsJson = obj.optJSONArray("i")?.toString() ?: "[]"
                        val css = AdBlockFilterManager.resolveGenericCosmeticCss(currentUrl, classesJson, idsJson)
                        if (!css.isNullOrBlank()) {
                            val injectJs = AdBlockFilterManager.buildGenericCssInjectJs(css)
                            runOnMain {
                                if (browser === b) {
                                    runCatching { b.evaluateJavaScript(injectJs) }
                                }
                            }
                        }
                    }
                }
            }
        }
        pendingCosmeticRunnable = task
        // Defer full DOM class/id scanning past initial load and benchmark bursts.
        mainHandler.postDelayed(task, 1400L)
    }

    private fun scheduleThemeColorExtraction(
        b: CefriumBrowser,
        allowNull: Boolean,
        onResult: ((Int?) -> Unit)? = null,
    ) {
        val currentUrl = runCatching { b.url }.getOrNull().orEmpty()
        if (!currentUrl.startsWith("http://") && !currentUrl.startsWith("https://")) return
        val act = attachedActivity?.get()
        val appIsDark = if (act != null) SoodohPreferences.effectiveDarkMode(act) else false
        runCatching {
            b.evaluateJavaScript(buildThemeColorJs(appIsDark)) { raw ->
                val parsed = parseCssColorToArgb(raw)
                if (parsed != null || allowNull) {
                    activeDelegate()?.onThemeColorChanged(this@SoodohTabSession, parsed)
                }
                onResult?.invoke(parsed)
            }
        }
    }

    private fun scheduleThemeColorPasses(b: CefriumBrowser, url: String) {
        cancelPendingThemeExtractions()
        lastThemeExtractionUrl = url
        scheduleThemeColorExtraction(b, allowNull = true) { resolved ->
            // Only schedule a delayed follow-up pass if the first pass did not resolve a color.
            if (resolved == null && browser === b && lastThemeExtractionUrl == url) {
                val r = Runnable {
                    if (browser === b && lastThemeExtractionUrl == url) {
                        scheduleThemeColorExtraction(b, allowNull = false)
                    }
                }
                pendingThemeRunnables.add(r)
                mainHandler.postDelayed(r, 650L)
            }
        }
    }

    private fun wireClients(b: CefriumBrowser) {
        b.setNavigationClient(
            object : CefriumNavigationClient {
                override fun onBeforeNavigate(
                    browser: CefriumBrowser,
                    request: CefriumNavigationRequest,
                ): Boolean {
                    if (!request.isForMainFrame) return false
                    return handleExternalIntent(browser, request.url)
                }

                override fun onUrlChanged(browser: CefriumBrowser, url: String) {
                    _state.update {
                        it.copy(
                            url = url,
                            blockedCount = runCatching { browser.blockedCount }.getOrDefault(it.blockedCount),
                        )
                    }
                    if (url != lastThemeExtractionUrl && url.startsWith("http")) {
                        scheduleThemeColorExtraction(browser, allowNull = false)
                        maybeInjectChromeWebStoreButton(browser, url)
                    }
                }

                override fun onLoadStart(browser: CefriumBrowser, url: String) {
                    ensureScrollObserver(browser)
                    cancelPendingThemeExtractions()
                    installDocumentStartCosmetics(browser, url)
                    _state.update {
                        it.copy(
                            url = url,
                            isLoading = true,
                            progress = 10,
                            lastError = null,
                            lastErrorCode = 0,
                            lastErrorUrl = null,
                        )
                    }
                }

                override fun onDocumentAvailable(browser: CefriumBrowser) {
                    ensureScrollObserver(browser)
                    val docUrl = runCatching { browser.url }.getOrNull().orEmpty()
                    if (docUrl.isNotEmpty() && docUrl != lastCosmeticUrl) {
                        lastCosmeticUrl = docUrl
                        applyCosmeticFiltering(browser, includeGenericScan = false)
                    }
                }

                override fun onLoadingStateChanged(
                    browser: CefriumBrowser,
                    loading: Boolean,
                    canGoBack: Boolean,
                    canGoForward: Boolean,
                ) {
                    _state.update {
                        it.copy(
                            isLoading = loading,
                            progress = if (loading) it.progress.coerceAtLeast(10) else 100,
                            canGoBack = canGoBack,
                            canGoForward = canGoForward,
                            blockedCount = runCatching { browser.blockedCount }.getOrDefault(it.blockedCount),
                        )
                    }
                    if (!loading) {
                        ensureScrollObserver(browser)
                        val url = runCatching { browser.url }.getOrNull().orEmpty()
                        scheduleThemeColorPasses(browser, url)
                        applyCosmeticFiltering(browser, includeGenericScan = true)
                        maybeInjectChromeWebStoreButton(browser, url)
                    }
                }

                override fun onProgressChanged(browser: CefriumBrowser, percent: Int) {
                    _state.update { it.copy(progress = percent.coerceIn(0, 100)) }
                }

                override fun onLoadError(browser: CefriumBrowser, error: CefriumLoadError) {
                    val code = error.errorCode
                    // Ignore benign abort (-3 ERR_ABORTED) triggered by redirects or user stop.
                    if (code == ERR_ABORTED) return
                    val message = error.description?.takeIf { it.isNotBlank() }
                        ?: "Check your connection and try again."
                    _state.update {
                        it.copy(
                            isLoading = false,
                            progress = 100,
                            lastError = message,
                            lastErrorCode = code,
                            lastErrorUrl = error.failedUrl,
                        )
                    }
                }

                override fun onSslError(
                    browser: CefriumBrowser,
                    error: CefriumSslError,
                    callback: CefriumBrowser.SslErrorCallback,
                ) {
                    val d = activeDelegate()
                    if (d != null) {
                        runOnMain { d.onSslError(this@SoodohTabSession, error, callback) }
                    } else {
                        callback.cancel()
                    }
                }

                override fun onRenderProcessTerminated(
                    browser: CefriumBrowser,
                    status: CefriumRendererTerminationStatus,
                    errorCode: Int,
                ) {
                    if (!isForeground) {
                        hibernate()
                        SoodohEngine.reapIdleRenderers()
                        return
                    }

                    val now = SystemClock.elapsedRealtime()
                    if (now - lastAutoRecoveryAtMs > CRASH_RECOVERY_COOLDOWN_MS) {
                        lastAutoRecoveryAtMs = now
                        _state.update {
                            it.copy(isLoading = true, lastError = null, lastErrorCode = 0, lastErrorUrl = null)
                        }
                        runOnMain { browser.reload() }
                    } else {
                        _state.update {
                            it.copy(
                                isLoading = false,
                                lastError = "Renderer terminated: $status ($errorCode)",
                                lastErrorCode = errorCode,
                            )
                        }
                    }
                }
            },
        )

        b.setChromeClient(
            object : CefriumChromeClient {
                override fun onTitleChanged(browser: CefriumBrowser, title: String) {
                    _state.update { it.copy(title = title) }
                }

                override fun onFaviconUrlsChanged(browser: CefriumBrowser, urls: List<String>) {
                    activeDelegate()?.let { d ->
                        runOnMain { d.onFaviconUrlsChanged(this@SoodohTabSession, urls) }
                    }
                    val pageHost = extractCleanHost(_state.value.url.ifBlank { runCatching { browser.url }.getOrNull().orEmpty() })
                    if (pageHost.isBlank() || urls.isEmpty()) return
                    val candidate = urls.firstOrNull {
                        it.startsWith("https://") || it.startsWith("http://")
                    } ?: return
                    runCatching {
                        browser.downloadImage(candidate, 64) { _, bmp ->
                            if (bmp != null && !bmp.isRecycled) {
                                FaviconCache.put(pageHost, bmp)
                            }
                        }
                    }
                }

                override fun onFullscreenChanged(browser: CefriumBrowser, fullscreen: Boolean) {
                    _state.update { it.copy(isFullscreen = fullscreen) }
                    runOnMain {
                        activeDelegate()?.onFullscreenChanged(this@SoodohTabSession, fullscreen)
                    }
                }

                override fun onFindResult(browser: CefriumBrowser, activeMatch: Int, matches: Int) {
                    activeDelegate()?.let { d ->
                        runOnMain {
                            d.onFindResult(
                                this@SoodohTabSession,
                                if (matches > 0) activeMatch else 0,
                                matches,
                            )
                        }
                    }
                }

                override fun onPermissionRequest(
                    browser: CefriumBrowser,
                    request: CefriumPermissionRequest,
                ) {
                    val d = activeDelegate()
                    if (d != null) {
                        runOnMain { d.onPermissionRequest(this@SoodohTabSession, request) }
                    } else {
                        request.deny()
                    }
                }

                override fun onPermissionRequestCanceled(
                    browser: CefriumBrowser,
                    request: CefriumPermissionRequest,
                ) {
                    activeDelegate()?.let { d ->
                        runOnMain { d.onPermissionRequestCanceled(this@SoodohTabSession, request) }
                    }
                }

                override fun onShowFileChooser(
                    browser: CefriumBrowser,
                    params: CefriumFileChooserParams,
                    callback: CefriumFileChooserCallback,
                ): Boolean = false

                override fun onContextMenu(browser: CefriumBrowser, menu: CefriumContextMenu): Boolean {
                    val d = activeDelegate() ?: return false
                    return d.onContextMenuRequest(this@SoodohTabSession, menu)
                }

                override fun onJsDialog(
                    browser: CefriumBrowser,
                    type: CefriumJsDialogType,
                    message: String,
                    defaultPrompt: String,
                    callback: CefriumBrowser.JsDialogCallback,
                ): Boolean {
                    val d = activeDelegate()
                    if (d != null) {
                        runOnMain {
                            d.onJsDialog(this@SoodohTabSession, type, message, defaultPrompt, callback)
                        }
                    } else {
                        callback.continueDialog(false, "")
                    }
                    return true
                }

                override fun onBeforeUnloadDialog(
                    browser: CefriumBrowser,
                    message: String,
                    isReload: Boolean,
                    callback: CefriumBrowser.JsDialogCallback,
                ): Boolean {
                    val d = activeDelegate() ?: return false
                    return d.onBeforeUnloadDialog(this@SoodohTabSession, message, isReload, callback)
                }

                override fun onCreateWindow(
                    browser: CefriumBrowser,
                    popupBrowser: CefriumBrowser,
                    targetUrl: String,
                    userGesture: Boolean,
                ): Boolean {
                    val normalizedTarget = normalizePopupUrl(targetUrl)
                    val isRealWebUrl = normalizedTarget.startsWith("http://") || normalizedTarget.startsWith("https://")
                    val now = SystemClock.elapsedRealtime()

                    // Only deduplicate rapid duplicate fires for the exact same real http(s) URL.
                    // Never swallow empty/about:blank popups (used by Google Sign-In, Firebase, Auth0, etc.)
                    // and never block legitimate user-initiated same-URL opens.
                    if (isRealWebUrl &&
                        !userGesture &&
                        normalizedTarget == lastPopupUrl &&
                        now - lastPopupAtMs < 400L
                    ) {
                        runCatching { popupBrowser.close() }
                        return true
                    }

                    if (isRealWebUrl) {
                        lastPopupUrl = normalizedTarget
                        lastPopupAtMs = now
                    }

                    val delegateRef = activeDelegate()
                    // Adopt the real popup browser so window.opener, postMessage, and OAuth chains stay intact.
                    if (delegateRef != null && delegateRef.onCreateWindowPopup(this@SoodohTabSession, popupBrowser, targetUrl, userGesture)) {
                        return true
                    }

                    runCatching { popupBrowser.close() }
                    if (!isRealWebUrl) return true
                    val handled = delegateRef?.onCreateWindow(this@SoodohTabSession, targetUrl, userGesture) == true
                    if (!handled) {
                        runOnMain { browser.loadUrl(targetUrl) }
                    }
                    return true
                }

                override fun onCloseWindow(browser: CefriumBrowser, popupBrowser: CefriumBrowser) {
                    // Cefrium invokes onCloseWindow on the OPENER's chrome client with (opener, closingPopup).
                    // Always forward popupBrowser so only the closing child tab is removed, never the opener.
                    if (popupBrowser === browser) return
                    runOnMain {
                        activeDelegate()?.onCloseWindow(this@SoodohTabSession, popupBrowser)
                    }
                }
            },
        )

        b.setDownloadClient(
            object : CefriumDownloadClient {
                override fun onBeforeDownload(
                    browser: CefriumBrowser,
                    item: CefriumBrowser.DownloadItem,
                    callback: CefriumBrowser.BeforeDownloadCallback,
                ) {
                    val act = attachedActivity?.get()
                    val safeName = sanitizeFileName(
                        item.suggestedName?.takeIf { it.isNotBlank() }
                            ?: "download_${System.currentTimeMillis()}",
                    )
                    if (act != null) {
                        SoodohDownloadManager.init(act.applicationContext)
                    }

                    val publicDownloads =
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                    val directWritable =
                        (publicDownloads.exists() || publicDownloads.mkdirs()) && publicDownloads.canWrite()

                    val stagedPath: String?
                    val dest = if (directWritable) {
                        stagedPath = null
                        uniqueFile(publicDownloads, safeName)
                    } else {
                        val cacheRoot = act?.cacheDir ?: return callback.cancel()
                        val stageDir = File(cacheRoot, "dl_stage").apply { mkdirs() }
                        val staged = uniqueFile(stageDir, safeName)
                        stagedPath = staged.absolutePath
                        staged
                    }

                    SoodohDownloadManager.registerBrowserDownload(
                        browser = browser,
                        item = item,
                        fileName = safeName,
                        stagedDestPath = stagedPath,
                    )
                    callback.allow(dest.absolutePath)
                }

                override fun onDownloadUpdated(browser: CefriumBrowser, item: CefriumBrowser.DownloadItem) {
                    SoodohDownloadManager.onBrowserDownloadUpdated(browser, item)
                }
            },
        )
    }

    private fun moveStagedFileToPublicDownloads(
        context: Context,
        stagedFile: File,
        displayName: String,
    ): String? {
        if (!stagedFile.exists()) return null
        val ext = displayName.substringAfterLast('.', "").lowercase()
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, displayName)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
        return runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                stagedFile.inputStream().use { input -> input.copyTo(out) }
            } ?: error("Failed to open MediaStore output stream")
            val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            stagedFile.delete()
            uri.toString()
        }.onFailure {
            runCatching { resolver.delete(uri, null, null) }
            stagedFile.delete()
        }.getOrNull()
    }

    private fun normalizePopupUrl(raw: String): String =
        raw.trim().substringBefore('#').trimEnd('/').lowercase()

    private fun sanitizeFileName(raw: String): String =
        raw.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifEmpty { "download_${System.currentTimeMillis()}" }

    private fun uniqueFile(dir: File, fileName: String): File {
        var candidate = File(dir, fileName)
        if (!candidate.exists()) return candidate
        val base = fileName.substringBeforeLast('.', fileName)
        val ext = fileName.substringAfterLast('.', "")
        var index = 1
        while (candidate.exists()) {
            val nextName = if (ext.isNotEmpty() && base != fileName) "$base ($index).$ext" else "$base ($index)"
            candidate = File(dir, nextName)
            index++
        }
        return candidate
    }

    fun loadUrl(url: String, headers: Map<String, String>? = null) {
        val target = url.trim()
        if (target.isEmpty()) return
        _state.update {
            it.copy(url = target, lastError = null, lastErrorCode = 0, lastErrorUrl = null)
        }
        val b = browser
        if (b != null) {
            runOnMain {
                if (headers.isNullOrEmpty()) b.loadUrl(target) else b.loadUrl(target, headers)
            }
        } else {
            pendingUrl = target
            pendingHeaders = headers
        }
    }

    fun loadHtml(html: String, mimeType: String = "text/html", encoding: String = "UTF-8") {
        val b = browser
        if (b != null) {
            runOnMain { b.loadDataWithBaseUrl("about:blank", html, mimeType, encoding, "about:blank") }
        } else {
            pendingHtml = Triple(html, mimeType, encoding)
        }
    }

    fun reload() = runOnMain {
        _state.update { it.copy(lastError = null, lastErrorCode = 0, lastErrorUrl = null) }
        browser?.reload()
    }

    fun stopLoading() = runOnMain { browser?.stopLoading() }

    fun canGoBack(): Boolean = browser?.let { runCatching { it.canGoBack() }.getOrDefault(false) } ?: false

    fun canGoForward(): Boolean = browser?.let { runCatching { it.canGoForward() }.getOrDefault(false) } ?: false

    fun goBack(): Boolean {
        val b = browser ?: return false
        return if (runCatching { b.canGoBack() }.getOrDefault(false)) {
            runOnMain { b.goBack() }
            true
        } else {
            false
        }
    }

    fun goForward(): Boolean {
        val b = browser ?: return false
        return if (runCatching { b.canGoForward() }.getOrDefault(false)) {
            runOnMain { b.goForward() }
            true
        } else {
            false
        }
    }

    fun setZoomLevel(level: Double) = runOnMain { browser?.setZoomLevel(level) }

    fun evaluateJavaScript(script: String, callback: ValueCallback<String>? = null) {
        runOnMain {
            if (callback != null) {
                browser?.evaluateJavaScript(script, callback)
            } else {
                browser?.evaluateJavaScript(script)
            }
        }
    }

    fun findInPage(query: String) {
        lastFindText = query
        runOnMain {
            if (query.isEmpty()) browser?.stopFinding(true) else browser?.find(query, true, false, false)
        }
    }

    fun findNext(forward: Boolean) {
        if (lastFindText.isEmpty()) return
        runOnMain { browser?.find(lastFindText, forward, false, true) }
    }

    fun clearFind() {
        lastFindText = ""
        runOnMain { browser?.stopFinding(true) }
    }

    fun clearCache() = runOnMain { browser?.clearCache() }

    @Suppress("DEPRECATION")
    fun clearCookies(url: String = _state.value.url, cookieName: String = "") {
        if (url.isBlank()) return
        runOnMain {
            browser?.deleteCookies(url, cookieName)
            browser?.flushCookies()
        }
    }

    fun exitFullscreen() = runOnMain { browser?.exitFullscreen() }

    fun isAudioMuted(): Boolean = browser?.let { runCatching { it.isAudioMuted }.getOrDefault(false) } ?: false

    fun toggleAudioMute(): Boolean {
        val b = browser ?: return false
        val next = !isAudioMuted()
        runOnMain { runCatching { b.setAudioMuted(next) } }
        return next
    }

    fun printPage() = runOnMain {
        runCatching { browser?.print() }
    }

    fun savePageAsPdf(suggestedName: String, onDone: (String?) -> Unit) {
        val b = browser
        val act = attachedActivity?.get()
        if (b == null || act == null) {
            onDone(null)
            return
        }
        val cleanName = sanitizeFileName(
            suggestedName.ifBlank { "page_${System.currentTimeMillis()}" }.let {
                if (it.endsWith(".pdf", ignoreCase = true)) it else "$it.pdf"
            },
        )
        val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val targetFile = if ((downloadsDir.exists() || downloadsDir.mkdirs()) && downloadsDir.canWrite()) {
            uniqueFile(downloadsDir, cleanName)
        } else {
            val stageDir = File(act.cacheDir, "dl_stage").apply { mkdirs() }
            uniqueFile(stageDir, cleanName)
        }
        runOnMain {
            runCatching {
                b.printToPdf(targetFile.absolutePath) { printedPath, ok ->
                    if (!ok) {
                        runOnMain { onDone(null) }
                        return@printToPdf
                    }
                    val actualFile = printedPath?.takeIf { it.isNotBlank() }?.let { File(it) } ?: targetFile
                    SoodohEngine.ioScope.launch {
                        val finalPath = if (actualFile.parentFile?.name == "dl_stage") {
                            moveStagedFileToPublicDownloads(act.applicationContext, actualFile, cleanName)
                        } else {
                            MediaScannerConnection.scanFile(
                                act.applicationContext,
                                arrayOf(actualFile.absolutePath),
                                arrayOf("application/pdf"),
                                null,
                            )
                            actualFile.absolutePath
                        }
                        runOnMain {
                            Toast.makeText(
                                act,
                                if (finalPath != null) "Saved $cleanName to Downloads" else "Could not save PDF",
                                Toast.LENGTH_SHORT,
                            ).show()
                            onDone(finalPath)
                        }
                    }
                }
            }.onFailure {
                onDone(null)
            }
        }
    }

    fun getNavigationEntries(): List<CefriumBrowser.NavigationEntry> =
        browser?.let { runCatching { it.navigationEntries }.getOrNull() }.orEmpty()

    fun goBackOrForward(delta: Int) = runOnMain {
        val b = browser ?: return@runOnMain
        if (runCatching { b.canGoBackOrForward(delta) }.getOrDefault(false)) {
            runCatching { b.goBackOrForward(delta) }
        }
    }

    fun setSitePermission(
        origin: String,
        permission: com.cefrium.CefriumPermission,
        setting: com.cefrium.CefriumContentSetting,
    ) = runOnMain {
        runCatching { browser?.setContentSetting(origin, permission, setting) }
    }

    fun captureThumbnail(onFinish: (Bitmap?) -> Unit) {
        val b = browser
        if (b == null) {
            onFinish(null)
            return
        }
        b.captureBitmap { bmp -> onFinish(bmp) }
    }

    fun snapshot(): TabSnapshot {
        val b = browser
        val bytes = b?.let { runCatching { it.serializeNavigationState() }.getOrNull() }
            ?: pendingRestore?.navStateBytes
        val url = b?.let { runCatching { it.url }.getOrNull()?.takeIf(String::isNotBlank) }
            ?: _state.value.url.takeIf(String::isNotBlank)
        return TabSnapshot(url, bytes)
    }

    fun restore(snapshot: TabSnapshot) {
        snapshot.url?.let { url -> _state.update { it.copy(url = url) } }
        val b = browser
        if (b != null) {
            runOnMain {
                if (snapshot.navStateBytes != null && snapshot.navStateBytes.isNotEmpty()) {
                    b.restoreNavigationState(snapshot.navStateBytes)
                } else if (!snapshot.url.isNullOrBlank()) {
                    b.loadUrl(snapshot.url)
                }
            }
        } else {
            pendingRestore = snapshot
        }
    }

    fun onPause() = runOnMain { browser?.onPause() }

    fun onResume() = runOnMain { browser?.onResume() }

    internal fun applyAdBlock(enabled: Boolean) {
        runOnMain { browser?.setAdBlockEnabled(enabled && !RustAdBlockNative.isLibraryLoaded) }
    }

    internal fun applyDarkMode(enabled: Boolean) {
        val cfg = SoodohEngine.config
        runOnMain {
            browser?.setDarkMode(enabled)
            browser?.setBackgroundColor(if (enabled) cfg.darkSurfaceColor else cfg.lightSurfaceColor)
            browser?.let { scheduleThemeColorExtraction(it, allowNull = false) }
        }
    }

    fun applyDesktopMode(enabled: Boolean, reload: Boolean = true) {
        _state.update { it.copy(desktopMode = enabled) }
        runOnMain {
            val b = browser ?: return@runOnMain
            b.setUserAgentOverride(if (enabled) DESKTOP_USER_AGENT else "")
            if (!reload) return@runOnMain
            val cur = runCatching { b.url }.getOrNull().orEmpty()
            val rewritten = when {
                enabled && cur.contains("://m.") -> cur.replaceFirst("://m.", "://www.")
                !enabled && cur.contains("://www.youtube.com") -> cur.replaceFirst("://www.youtube.com", "://m.youtube.com")
                else -> cur
            }
            if (rewritten.isNotBlank() && rewritten != cur) {
                b.loadUrl(rewritten)
            } else {
                b.reload()
            }
        }
    }

    internal fun ensureScrollObserver(b: CefriumBrowser? = browser) {
        if (b == null) return
        runCatching {
            val wc = webContentsMethod?.invoke(b) as? WebContents ?: return
            if (wc === attachedWebContents && attachedGestureListener != null) return
            detachScrollObserver()
            val manager = GestureListenerManager.fromWebContents(wc) ?: return
            val listener = object : GestureStateListener() {
                private fun maxScrollY(): Int {
                    val rc = RenderCoordinates.fromWebContents(wc) ?: return 0
                    return rc.maxVerticalScrollPixInt.coerceAtLeast(0)
                }

                private fun currentScrollY(fallback: Int): Int {
                    val rc = RenderCoordinates.fromWebContents(wc) ?: return fallback
                    return rc.scrollYPixInt.coerceAtLeast(0)
                }

                override fun onTouchDown() {
                    touchDownScrollYPx = currentScrollYPx()
                    compositorMovedThisGesture = false
                }

                override fun onScrollStarted(scrollOffsetY: Int, scrollExtentY: Int, isDirectionUp: Boolean) {
                    rootScrollActive = true
                    val maxY = maxScrollY()
                    val y = currentScrollY(scrollOffsetY)
                    activeDelegate()?.onScrollStarted(this@SoodohTabSession, y, maxY)
                }

                override fun onScrollOffsetOrExtentChanged(scrollOffsetY: Int, scrollExtentY: Int) {
                    val maxY = maxScrollY()
                    val y = currentScrollY(scrollOffsetY)
                    // Only treat as real root scroll when the root document actually has room and moved past jitter.
                    // Prevents Reels / YouTube Shorts / inner-div feeds from suppressing fallback bar tracking.
                    if (maxY > 48 && kotlin.math.abs(y - touchDownScrollYPx) > 8) {
                        compositorMovedThisGesture = true
                    }
                    val active = rootScrollActive || runCatching {
                        manager.isScrollInProgress || manager.hasActiveFlingScroll()
                    }.getOrDefault(false)
                    activeDelegate()?.onScrollOffsetChanged(this@SoodohTabSession, y, maxY, active)
                }

                override fun onFlingStartGesture(scrollOffsetY: Int, scrollExtentY: Int, isDirectionUp: Boolean) {
                    val maxY = maxScrollY()
                    val y = currentScrollY(scrollOffsetY)
                    if (maxY > 48 && kotlin.math.abs(y - touchDownScrollYPx) > 8) {
                        compositorMovedThisGesture = true
                    }
                    activeDelegate()?.onFlingStarted(this@SoodohTabSession, y, maxY)
                }

                override fun onFlingEndGesture(scrollOffsetY: Int, scrollExtentY: Int) {
                    rootScrollActive = false
                    val maxY = maxScrollY()
                    val y = currentScrollY(scrollOffsetY)
                    activeDelegate()?.onScrollEnded(this@SoodohTabSession, y, maxY)
                }

                override fun onScrollEnded(scrollOffsetY: Int, scrollExtentY: Int) {
                    rootScrollActive = false
                    val maxY = maxScrollY()
                    val y = currentScrollY(scrollOffsetY)
                    activeDelegate()?.onScrollEnded(this@SoodohTabSession, y, maxY)
                }

                override fun onDestroyed() {
                    detachScrollObserver()
                }
            }
            // ALL_UPDATES (2) is required; the 1-arg addListener defaults to NONE (0) and suppresses offsets.
            manager.addListener(listener, RootScrollOffsetUpdateFrequency.ALL_UPDATES)
            attachedWebContents = wc
            attachedGestureManager = manager
            attachedGestureListener = listener
            ensureOverscrollRefreshHandler(wc)
        }
    }

    /**
     * Hooks Chromium's native C++ overscroll_refresh start signal so pull-to-refresh only
     * activates at the true top boundary (works mid-load and respects CSS overscroll-behavior),
     * while SoodohEngineView tracks the real finger pull distance, hold, cancel, and release.
     */
    private fun ensureOverscrollRefreshHandler(wc: WebContents) {
        if (wc === attachedOverscrollWc) return
        if (!SoodohEngine.config.pullToRefreshEnabled) return

        val handler = object : OverscrollRefreshHandler {
            private var enabled = true

            override fun start(type: Int, initiatingEdge: Int): Boolean {
                if (!enabled || type != OverscrollAction.PULL_TO_REFRESH) return false
                if (_state.value.isFullscreen) return false
                runOnMain {
                    onNativePullStarted?.invoke()
                }
                return true
            }

            override fun pull(xDelta: Float, yDelta: Float) {
                // Intentionally driven by SoodohEngineView's real finger MotionEvent stream so
                // pull-and-hold, slide-back cancel, and deliberate 96.dp threshold never get cut
                // short by Chromium's premature ~26 DIP native release.
            }

            override fun release(status: Int) {
                // Handled by real ACTION_UP in SoodohEngineView.
            }

            override fun reset() {
                runOnMain {
                    onNativePullReset?.invoke()
                }
            }

            override fun setEnabled(isEnabled: Boolean) {
                enabled = isEnabled
                if (!isEnabled) {
                    runOnMain { onNativePullReset?.invoke() }
                }
            }
        }
        runCatching {
            wc.setOverscrollRefreshHandler(handler)
            attachedOverscrollWc = wc
        }
    }

    private fun detachScrollObserver() {
        val manager = attachedGestureManager
        val listener = attachedGestureListener
        if (manager != null && listener != null) {
            runCatching { manager.removeListener(listener) }
        }
        attachedOverscrollWc = null
        attachedGestureManager = null
        attachedGestureListener = null
        attachedWebContents = null
        rootScrollActive = false
    }

    /** True when the current webpage's root document has vertical scroll room. */
    internal fun isRootScrollable(): Boolean {
        val wc = attachedWebContents ?: return false
        return runCatching {
            val rc = RenderCoordinates.fromWebContents(wc) ?: return false
            rc.maxVerticalScrollPixInt > 16
        }.getOrDefault(false)
    }

    /** Current vertical root scroll offset in pixels (0 when at the top edge). */
    internal fun currentScrollYPx(): Int {
        val wc = attachedWebContents ?: return 0
        return runCatching {
            val rc = RenderCoordinates.fromWebContents(wc) ?: return 0
            rc.scrollYPixInt.coerceAtLeast(0)
        }.getOrDefault(0)
    }

    internal fun hibernate() {
        runOnMain {
            cancelPendingThemeExtractions()
            detachScrollObserver()
            val b = browser ?: return@runOnMain
            if (runCatching { b.isPlayingAudio }.getOrDefault(false)) return@runOnMain
            val bytes = runCatching { b.serializeNavigationState() }.getOrNull()
            val url = runCatching { b.url }.getOrNull()?.takeIf { it.isNotBlank() }
                ?: _state.value.url.takeIf { it.isNotBlank() }
            pendingRestore = TabSnapshot(url, bytes)
            lastBackgroundedAtMs = 0L
            clearDocStartCosmeticScript()
            _state.update { it.copy(url = url ?: it.url, isHibernated = true, isLoading = false) }
            runCatching {
                b.setPageVisible(false)
                b.suspendMedia()
                b.close()
            }
            browser = null
        }
    }

    internal fun hasLiveBrowser(): Boolean = browser != null

    internal fun handleActivityResult(requestCode: Int, resultCode: Int, data: Intent?): Boolean =
        browser?.onActivityResult(requestCode, resultCode, data) == true

    internal fun handleRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray,
    ): Boolean = browser?.onRequestPermissionsResult(requestCode, permissions, grantResults) == true

    fun close() {
        runOnMain {
            openerSession = null
            attachedActivity = null
            clearDocStartCosmeticScript()
            cancelPendingThemeExtractions()
            detachScrollObserver()
            runCatching { browser?.close() }
            browser = null
            lastBackgroundedAtMs = 0L
            isForeground = false
        }
    }

    companion object {
        private const val CRASH_RECOVERY_COOLDOWN_MS = 10_000L
        private const val ERR_ABORTED = -3

        private val webContentsMethod by lazy {
            runCatching {
                CefriumBrowser::class.java.getDeclaredMethod("webContents").apply {
                    isAccessible = true
                }
            }.getOrNull()
        }

        private val INTERNAL_WEB_SCHEMES = setOf(
            "http",
            "https",
            "about",
            "data",
            "blob",
            "file",
            "javascript",
            "chrome",
            "chrome-extension",
            "devtools",
            "view-source",
        )

        private const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/158.0.0.0 Safari/537.36"

        private val YOUTUBE_AD_CLEANER_JS = """
            (function() {
              if (window.__soodohYtClean) return;
              window.__soodohYtClean = true;
              const css = [
                'ytd-ad-slot-renderer',
                'ytd-banner-promo-renderer',
                'ytd-in-feed-ad-layout-renderer',
                'ytd-promoted-sparkles-web-renderer',
                'ytd-promoted-video-renderer',
                'ytd-display-ad-renderer',
                'ytd-statement-banner-renderer',
                'ytd-masthead-ad-v3-renderer',
                'ytd-player-legacy-desktop-watch-ads-renderer',
                'ytm-promoted-sparkles-web-renderer',
                'ytm-promoted-video-renderer',
                'ytm-companion-ad-renderer',
                'ytm-companion-slot-renderer',
                'ytm-mealbar-promo-renderer',
                'ad-slot-renderer',
                '#player-ads',
                '#masthead-ad',
                '.video-ads',
                '.ytp-ad-module',
                '.ytp-ad-overlay-container',
                '.ytp-ad-player-overlay'
              ].join(',') + '{display:none!important;visibility:hidden!important;height:0!important;min-height:0!important;}';
              function injectStyle() {
                if (document.getElementById('soodoh-yt-ad-css')) return;
                const s = document.createElement('style');
                s.id = 'soodoh-yt-ad-css';
                s.textContent = css;
                (document.head || document.documentElement).appendChild(s);
              }
              function skipAdIfPlaying() {
                const player = document.querySelector('.html5-video-player');
                if (!player) return;
                if (player.classList.contains('ad-showing') || player.classList.contains('ad-interrupting')) {
                  const skipBtn = document.querySelector('.ytp-skip-ad-button,.ytp-ad-skip-button,.ytp-ad-skip-button-modern');
                  if (skipBtn) { try { skipBtn.click(); } catch(_) {} }
                  const video = player.querySelector('video');
                  if (video && isFinite(video.duration) && video.duration > 0) {
                    try { video.muted = true; video.currentTime = video.duration; } catch(_) {}
                  }
                }
              }
              injectStyle();
              const obs = new MutationObserver(() => { injectStyle(); skipAdIfPlaying(); });
              if (document.documentElement) obs.observe(document.documentElement, { childList: true, subtree: true });
              setInterval(skipAdIfPlaying, 450);
            })();
        """.trimIndent()

        private fun buildThemeColorJs(appIsDark: Boolean): String = """
            (function() {
              try {
                var c = document.createElement('canvas');
                c.width = 1; c.height = 1;
                var ctx = c.getContext('2d');
                function toRgba(cssColor) {
                  if (!cssColor || cssColor === 'transparent' || cssColor === 'initial' || cssColor === 'inherit') return null;
                  ctx.clearRect(0, 0, 1, 1);
                  ctx.fillStyle = 'rgba(0,0,0,0)';
                  ctx.fillStyle = cssColor;
                  ctx.fillRect(0, 0, 1, 1);
                  var d = ctx.getImageData(0, 0, 1, 1).data;
                  return [d[0], d[1], d[2], d[3] / 255];
                }
                function toHex(rgba) {
                  function h(n) { return ('0' + Math.max(0, Math.min(255, Math.round(n))).toString(16)).slice(-2); }
                  return '#' + h(rgba[0]) + h(rgba[1]) + h(rgba[2]);
                }
                function blend(fg, bg) {
                  var a = fg[3];
                  return [
                    fg[0] * a + bg[0] * (1 - a),
                    fg[1] * a + bg[1] * (1 - a),
                    fg[2] * a + bg[2] * (1 - a),
                    1
                  ];
                }
                function compositedBg(el, base) {
                  var chain = [];
                  var cur = el;
                  while (cur && cur.nodeType === 1) {
                    var bg = window.getComputedStyle(cur).backgroundColor;
                    var rgba = toRgba(bg);
                    if (rgba && rgba[3] > 0.02) {
                      chain.push(rgba);
                      if (rgba[3] >= 0.99) break;
                    }
                    cur = cur.parentElement;
                  }
                  var acc = base;
                  for (var i = chain.length - 1; i >= 0; i--) {
                    acc = blend(chain[i], acc);
                  }
                  return chain.length > 0 ? acc : null;
                }
                function effectiveBase() {
                  var dark = ${if (appIsDark) "true" else "false"};
                  var cs = (window.getComputedStyle(document.documentElement).colorScheme || '').toLowerCase();
                  if (dark && cs.indexOf('dark') !== -1) return [18, 18, 18, 1];
                  return [255, 255, 255, 1];
                }
                var dark = ${if (appIsDark) "true" else "false"} || (window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches);
                var metas = document.querySelectorAll('meta[name="theme-color"]');
                var fallbackMeta = null;
                for (var i = 0; i < metas.length; i++) {
                  var m = metas[i];
                  var content = (m.getAttribute('content') || '').trim();
                  if (!content) continue;
                  var media = (m.getAttribute('media') || '').trim().toLowerCase();
                  if (!media) {
                    if (!fallbackMeta) fallbackMeta = content;
                  } else {
                    var wantsDark = media.indexOf('dark') !== -1;
                    var wantsLight = media.indexOf('light') !== -1;
                    if ((dark && wantsDark) || (!dark && wantsLight)) {
                      var parsedM = toRgba(content);
                      if (parsedM && parsedM[3] > 0.2) return toHex(blend(parsedM, effectiveBase()));
                    } else if (!wantsDark && !wantsLight && window.matchMedia && window.matchMedia(media).matches) {
                      var parsedMQ = toRgba(content);
                      if (parsedMQ && parsedMQ[3] > 0.2) return toHex(blend(parsedMQ, effectiveBase()));
                    }
                  }
                }
                if (fallbackMeta) {
                  var parsedFM = toRgba(fallbackMeta);
                  if (parsedFM && parsedFM[3] > 0.2) return toHex(blend(parsedFM, effectiveBase()));
                }
                var base = effectiveBase();
                var vw = window.innerWidth || document.documentElement.clientWidth || 360;
                var samples = [
                  [vw * 0.12, 2],
                  [vw * 0.50, 2],
                  [vw * 0.88, 2],
                  [vw * 0.50, 14]
                ];
                var counts = {};
                var bestHex = null;
                var bestCount = 0;
                for (var s = 0; s < samples.length; s++) {
                  var el = document.elementFromPoint(samples[s][0], samples[s][1]);
                  if (!el) continue;
                  var col = compositedBg(el, base);
                  if (col) {
                    var hx = toHex(col);
                    counts[hx] = (counts[hx] || 0) + 1;
                    if (counts[hx] > bestCount) {
                      bestCount = counts[hx];
                      bestHex = hx;
                    }
                  }
                }
                if (bestHex) return bestHex;
                var targets = [
                  document.querySelector('[role="banner"]'),
                  document.querySelector('header'),
                  document.querySelector('nav'),
                  document.body,
                  document.documentElement
                ];
                for (var j = 0; j < targets.length; j++) {
                  var t = targets[j];
                  if (!t) continue;
                  var tCol = compositedBg(t, base);
                  if (tCol) return toHex(tCol);
                }
                return toHex(base);
              } catch (e) {}
              return '';
            })();
        """.trimIndent()

        private fun parseCssColorToArgb(raw: String?): Int? {
            if (raw.isNullOrBlank()) return null
            val cleaned = raw.trim().trim('"', '\'').lowercase()
            if (cleaned.isEmpty() || cleaned == "null" || cleaned == "transparent") return null
            return runCatching {
                when {
                    cleaned.startsWith("#") -> {
                        val hex = cleaned.removePrefix("#")
                        val full = when (hex.length) {
                            3 -> "FF${hex[0]}${hex[0]}${hex[1]}${hex[1]}${hex[2]}${hex[2]}"
                            6 -> "FF$hex"
                            8 -> hex.substring(6, 8) + hex.substring(0, 6)
                            else -> return null
                        }
                        android.graphics.Color.parseColor("#$full")
                    }
                    cleaned.startsWith("rgb") -> {
                        val inner = cleaned.substringAfter('(').substringBefore(')')
                        val parts = inner.split(',', '/', ' ').map { it.trim() }.filter { it.isNotEmpty() }
                        if (parts.size < 3) return null
                        val r = parts[0].toFloat().toInt().coerceIn(0, 255)
                        val g = parts[1].toFloat().toInt().coerceIn(0, 255)
                        val b = parts[2].toFloat().toInt().coerceIn(0, 255)
                        val a = if (parts.size >= 4) parts[3].toFloat().coerceIn(0f, 1f) else 1f
                        if (a < 0.85f) return null
                        android.graphics.Color.argb(255, r, g, b)
                    }
                    else -> android.graphics.Color.parseColor(cleaned)
                }
            }.getOrNull()
        }
    }
}
