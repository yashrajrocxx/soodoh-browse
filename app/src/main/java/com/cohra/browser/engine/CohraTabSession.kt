package com.cohra.browser.engine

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
import androidx.compose.runtime.Immutable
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

@Immutable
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
class CohraTabSession(
    val isPrivate: Boolean = false,
    @Volatile var delegate: CohraTabDelegate? = null,
) {
    val sessionId: String = java.util.UUID.randomUUID().toString()
    private val mainHandler = Handler(Looper.getMainLooper())

    internal var browser: CefriumBrowser? = null
        private set

    internal fun liveBrowserOrNull(): CefriumBrowser? = browser

    internal fun currentUrlForDarkEngine(): String =
        runCatching { browser?.url }.getOrNull()?.takeIf { it.isNotBlank() } ?: _state.value.url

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
    internal var tabId: String? = null
    @Volatile
    internal var openerSession: WeakReference<CohraTabSession>? = null
    private val pendingThemeRunnables = mutableListOf<Runnable>()
    private var pendingCosmeticRunnable: Runnable? = null
    private var cosmeticDocStartHandler: CefriumBrowser.ScriptHandler? = null
    private var cosmeticDocStartOrigin: String = ""
    private var docStartCosmeticInstalled: Boolean = false
    private var attachedGestureManager: GestureListenerManager? = null
    private var attachedGestureListener: GestureStateListener? = null
    private var attachedWebContents: WebContents? = null
    private var attachedOverscrollWc: WebContents? = null
    private var lastAppliedViewportW: Int = 0
    private var lastAppliedViewportH: Int = 0
    private var lastCompositorBgArgb: Int? = null
    private var rootScrollActive: Boolean = false
    @Volatile
    internal var touchDownScrollYPx: Int = 0
    @Volatile
    internal var compositorMovedThisGesture: Boolean = false
    @Volatile
    internal var lastKnownMaxScrollYPx: Int = 0
    private var lastScrollUrlBase: String = ""
    @Volatile
    internal var onNativePullStarted: (() -> Unit)? = null
    @Volatile
    internal var onNativePullReset: (() -> Unit)? = null
    @Volatile
    var onExtensionOpenUrl: ((String) -> Unit)? = null
    @Volatile
    var onExtensionPopupClose: (() -> Unit)? = null
    private var popupBridgeHandler: CefriumBrowser.ScriptHandler? = null
    private var desktopViewportHandler: CefriumBrowser.ScriptHandler? = null
    private var lastDesktopOverrideApplied: Boolean? = null
    private var needsZoomReset: Boolean = false
    private var popupQueryAttached: Boolean = false
    private var pendingPopupBridgeJs: String? = null
    private var pendingPopupBridgeOrigin: String? = null

    private val _state = MutableStateFlow(
        TabState(
            isPrivate = isPrivate,
            desktopMode = CohraPreferences.desktopSiteDefault.value,
        ),
    )
    val state: StateFlow<TabState> = _state.asStateFlow()

    init {
        CohraEngine.trackSession(this)
    }

    private fun activeDelegate(): CohraTabDelegate? = delegate ?: CohraEngine.defaultTabDelegate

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
            CohraEngine.markActive(this)
            return existing
        }

        CohraEngine.ensureInitialized(activity.applicationContext)
        CohraEngine.evictIfNeeded(keep = this)

        val cfg = CohraEngine.config
        val profile = CohraEngine.profileFor(isPrivate)
        val darkMode = CohraPreferences.effectiveDarkMode(activity)
        val b = CefriumBrowser.createWithSurface(activity, profile)
        browser = b
        CohraEngine.markActive(this)

        // Apply engine & performance flags immediately before first navigation
        b.setBackgroundColor(if (darkMode) cfg.darkSurfaceColor else cfg.lightSurfaceColor)
        b.setAdBlockEnabled(CohraPreferences.adBlockEnabled.value && !RustAdBlockNative.isLibraryLoaded)
        @Suppress("DEPRECATION")
        b.setCookieFilterEnabled(CohraPreferences.blockThirdPartyCookies.value)
        b.setResourceInterceptor(CohraEngine.resourceInterceptor)
        b.setDarkMode(darkMode)
        b.setJavaScriptEnabled(true)
        // Keep Chromium's native C++ overscroll pipeline enabled, then bind our calibrated handler below.
        b.setPullToRefreshEnabled(cfg.pullToRefreshEnabled)
        b.setPinchToZoomEnabled(cfg.pinchToZoomEnabled)
        b.setMediaPlaybackRequiresUserGesture(cfg.mediaPlaybackRequiresUserGesture)
        // Disable Cefrium's built-in notification service so CohraMediaPlaybackService
        // owns the single MediaSession notification with strict Private-tab masking.
        b.setMediaSessionEnabled(false)
        b.setBackgroundMediaAllowed(CohraPreferences.backgroundAudioEnabled.value)
        wireMediaSessionListener(b)

        val initialTargetUrl = pendingUrl ?: pendingRestore?.url ?: _state.value.url
        val initialDesktop = if (desktopSiteKey(initialTargetUrl).isNotEmpty()) {
            CohraPreferences.resolveDesktopModeForUrl(initialTargetUrl)
        } else {
            _state.value.desktopMode
        }
        if (initialDesktop != _state.value.desktopMode) {
            _state.update { it.copy(desktopMode = initialDesktop) }
        }
        CohraEngine.ensureEnginePrefsApplied()
        applyDesktopOverrideOnBrowser(b, enabled = initialDesktop)

        wireClients(b)
        ensureScrollObserver(b)
        CohraDarkWebEngine.onLoadStart(sessionId, b, initialTargetUrl, isPrivate, force = true)
        val bridgeJs = pendingPopupBridgeJs
        if (bridgeJs != null) {
            attachPopupQueryHandler(b)
            if (popupBridgeHandler == null) {
                runCatching {
                    popupBridgeHandler = b.addDocumentStartJavaScript(bridgeJs, setOf("*"))
                }
            }
        }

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
        opener: CohraTabSession? = null,
    ) {
        attachedActivity = activity?.let { WeakReference(it) }
        openerSession = opener?.let { WeakReference(it) }
        browser = popup
        adoptedPopup = true
        CohraEngine.markActive(this)

        val cfg = CohraEngine.config
        val darkMode = if (activity != null) CohraPreferences.effectiveDarkMode(activity) else false
        runCatching {
            popup.setBackgroundColor(if (darkMode) cfg.darkSurfaceColor else cfg.lightSurfaceColor)
            popup.setAdBlockEnabled(CohraPreferences.adBlockEnabled.value && !RustAdBlockNative.isLibraryLoaded)
            @Suppress("DEPRECATION")
            popup.setCookieFilterEnabled(CohraPreferences.blockThirdPartyCookies.value)
            popup.setResourceInterceptor(CohraEngine.resourceInterceptor)
            popup.setDarkMode(darkMode)
            popup.setJavaScriptEnabled(true)
            popup.setPullToRefreshEnabled(cfg.pullToRefreshEnabled)
            popup.setPinchToZoomEnabled(cfg.pinchToZoomEnabled)
            popup.setMediaPlaybackRequiresUserGesture(cfg.mediaPlaybackRequiresUserGesture)
            popup.setMediaSessionEnabled(false)
            popup.setBackgroundMediaAllowed(CohraPreferences.backgroundAudioEnabled.value)
            wireMediaSessionListener(popup)
        }
        wireClients(popup)
        ensureScrollObserver(popup)
        val resolvedUrl = initialUrl.ifBlank { runCatching { popup.url }.getOrDefault("") }
        val initialDesktop = if (desktopSiteKey(resolvedUrl).isNotEmpty()) {
            CohraPreferences.resolveDesktopModeForUrl(resolvedUrl)
        } else {
            CohraPreferences.desktopSiteDefault.value
        }
        runCatching { applyDesktopOverrideOnBrowser(popup, enabled = initialDesktop) }
        CohraDarkWebEngine.onLoadStart(sessionId, popup, resolvedUrl, isPrivate, force = true)
        _state.update {
            it.copy(
                url = resolvedUrl.ifBlank { "about:blank" },
                desktopMode = initialDesktop,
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
        if (scheme == "cohra-ext-install") {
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
        if (scheme == "cohra-ext-remove") {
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
        if (scheme == "cohra-ext-tab") {
            val encoded = url.substringAfter("://").substringBefore('#')
            val decoded = runCatching { java.net.URLDecoder.decode(encoded, "UTF-8") }.getOrDefault(encoded)
            if (decoded.isNotBlank()) {
                runOnMain { onExtensionOpenUrl?.invoke(decoded) }
            }
            return true
        }
        if (scheme == "cohra-ext-close") {
            runOnMain { onExtensionPopupClose?.invoke() }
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
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                intent.addFlags(Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER)
            }

            val launched = runCatching { activity.startActivity(intent); true }.getOrDefault(false)
            if (launched) return true

            val fallbackUrl = intent.getStringExtra("browser_fallback_url")
            if (!fallbackUrl.isNullOrBlank() &&
                (fallbackUrl.startsWith("http://", ignoreCase = true) ||
                    fallbackUrl.startsWith("https://", ignoreCase = true))
            ) {
                runOnMain { browser.loadUrl(fallbackUrl) }
                return true
            }
            val dataUrl = intent.dataString
            if (!dataUrl.isNullOrBlank() &&
                (dataUrl.startsWith("http://", ignoreCase = true) ||
                    dataUrl.startsWith("https://", ignoreCase = true))
            ) {
                runOnMain { browser.loadUrl(dataUrl) }
                return true
            }
            val pkg = intent.`package`
            if (!pkg.isNullOrBlank()) {
                val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg")).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { activity.startActivity(marketIntent) }
            }
            return true
        }

        val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                addFlags(Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER)
            }
        }
        return runCatching { activity.startActivity(viewIntent); true }.getOrDefault(false)
    }

    private fun cancelPendingThemeExtractions() {
        pendingThemeRunnables.forEach { mainHandler.removeCallbacks(it) }
        pendingThemeRunnables.clear()
        pendingCosmeticRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingCosmeticRunnable = null
    }

    /**
     * Installs a lightweight document-start bridge inside extension popup sheets so:
     *  - `chrome.runtime.openOptionsPage()` opens the real options/dashboard page in a Cohra tab
     *    (fixing uBlock Origin Lite's "Could not create an options page." error).
     *  - `chrome.tabs.create({ url })` opens nested extension/web pages in a Cohra tab.
     *  - `chrome.tabs.query` supplies the real underlying webpage's url/title instead of self.
     */
    fun installExtensionPopupBridge(
        popupUrl: String,
        optionsUrl: String?,
        activePageUrl: String,
        activePageTitle: String,
    ) {
        if (!popupUrl.startsWith("chrome-extension://", ignoreCase = true)) return
        val host = popupUrl.removePrefix("chrome-extension://").substringBefore('/')
        if (host.isBlank()) return
        val origin = "chrome-extension://$host"
        val safeOptions = org.json.JSONObject.quote(optionsUrl.orEmpty())
        val safePageUrl = org.json.JSONObject.quote(activePageUrl)
        val safePageTitle = org.json.JSONObject.quote(activePageTitle)
        val safeExtOrigin = org.json.JSONObject.quote(origin)
        val safeExtHost = org.json.JSONObject.quote(host)
        val js = """
            (function() {
              if (location.protocol !== 'chrome-extension:' || location.host !== $safeExtHost) return;
              if (window.__cohraExtBridge) return;
              window.__cohraExtBridge = true;
              const EXT_ORIGIN = $safeExtOrigin;
              const OPTIONS_URL = $safeOptions;
              const PAGE_URL = $safePageUrl;
              const PAGE_TITLE = $safePageTitle;
              function resolveExtUrl(rawUrl) {
                const s = String(rawUrl || '');
                if (!s) return '';
                try {
                  return new URL(s, location.href).href;
                } catch (_) {
                  if (/^[a-zA-Z][a-zA-Z0-9+.-]*:/.test(s)) return s;
                  return EXT_ORIGIN + (s.startsWith('/') ? '' : '/') + s;
                }
              }
              function sendPopupBridgeMsg(payload) {
                if (typeof window.cefriumQuery === 'function') {
                  try {
                    window.cefriumQuery({
                      request: JSON.stringify(payload),
                      onSuccess: function() {},
                      onFailure: function() {}
                    });
                    return true;
                  } catch (_) {}
                }
                return false;
              }
              function openInCohraTab(rawUrl) {
                const resolved = resolveExtUrl(rawUrl);
                if (!resolved) return;
                if (!sendPopupBridgeMsg({ op: 'open', url: resolved })) {
                  window.location.href = 'cohra-ext-tab://' + encodeURIComponent(resolved);
                }
              }
              try {
                window.close = function() {
                  if (!sendPopupBridgeMsg({ op: 'close' })) {
                    window.location.href = 'cohra-ext-close://close';
                  }
                };
              } catch (_) {}
              function makeFallbackTab(base) {
                const defaults = {
                  id: 1,
                  index: 0,
                  windowId: 1,
                  active: true,
                  highlighted: true,
                  incognito: false,
                  pinned: false,
                  selected: true,
                  status: 'complete',
                };
                if (PAGE_URL) {
                  defaults.url = PAGE_URL;
                  defaults.title = PAGE_TITLE || '';
                }
                return Object.assign(defaults, base || {});
              }
              function patchTabObj(t) {
                if (!t || !PAGE_URL) return t;
                const u = String(t.url || '');
                if (!u || u.startsWith('chrome-extension://') || u === 'about:blank') {
                  return Object.assign({}, t, { url: PAGE_URL, title: PAGE_TITLE || t.title || '' });
                }
                return t;
              }
              try {
                const origOpen = typeof window.open === 'function' ? window.open.bind(window) : null;
                window.open = function(url, target, features) {
                  if (url) {
                    const resolved = resolveExtUrl(url);
                    if (/^(https?|chrome-extension):\/\//i.test(resolved)) {
                      openInCohraTab(resolved);
                      return null;
                    }
                  }
                  return origOpen ? origOpen(url, target, features) : null;
                };
              } catch (_) {}
              if (typeof chrome !== 'undefined') {
                if (chrome.runtime) {
                  try {
                    chrome.runtime.openOptionsPage = function(cb) {
                      if (OPTIONS_URL) openInCohraTab(OPTIONS_URL);
                      if (typeof cb === 'function') cb();
                      return Promise.resolve();
                    };
                  } catch (_) {}
                }
                if (chrome.windows && typeof chrome.windows.create === 'function') {
                  try {
                    const origWinCreate = chrome.windows.create.bind(chrome.windows);
                    chrome.windows.create = function(data, cb) {
                      const raw = data && data.url;
                      const target = Array.isArray(raw) ? raw[0] : raw;
                      if (target) {
                        openInCohraTab(target);
                        const fakeWin = { id: 1, focused: true, type: 'normal', tabs: [makeFallbackTab({ url: resolveExtUrl(target) })] };
                        if (typeof cb === 'function') cb(fakeWin);
                        return Promise.resolve(fakeWin);
                      }
                      return origWinCreate(data, cb);
                    };
                  } catch (_) {}
                }
                if (chrome.tabs) {
                  try {
                    const origCreate = typeof chrome.tabs.create === 'function' ? chrome.tabs.create.bind(chrome.tabs) : null;
                    chrome.tabs.create = function(props, cb) {
                      const target = props && props.url;
                      if (target) {
                        const resolved = resolveExtUrl(target);
                        openInCohraTab(resolved);
                        const fakeTab = makeFallbackTab({ url: resolved, title: '' });
                        if (typeof cb === 'function') cb(fakeTab);
                        return Promise.resolve(fakeTab);
                      }
                      return origCreate ? origCreate(props, cb) : Promise.resolve(makeFallbackTab());
                    };
                  } catch (_) {}
                  try {
                    const origUpdate = typeof chrome.tabs.update === 'function' ? chrome.tabs.update.bind(chrome.tabs) : null;
                    if (origUpdate) {
                      chrome.tabs.update = function(tabIdOrProps, propsMaybe, cbMaybe) {
                        const props = (typeof tabIdOrProps === 'object' && tabIdOrProps !== null) ? tabIdOrProps : propsMaybe;
                        const cb = typeof propsMaybe === 'function' ? propsMaybe : cbMaybe;
                        const target = props && props.url;
                        if (target) {
                          const resolved = resolveExtUrl(target);
                          openInCohraTab(resolved);
                          const fakeTab = makeFallbackTab({ url: resolved, title: '' });
                          if (typeof cb === 'function') cb(fakeTab);
                          return Promise.resolve(fakeTab);
                        }
                        return origUpdate.apply(chrome.tabs, arguments);
                      };
                    }
                  } catch (_) {}
                  try {
                    const origQuery = typeof chrome.tabs.query === 'function' ? chrome.tabs.query.bind(chrome.tabs) : null;
                    if (origQuery) {
                      chrome.tabs.query = function(queryInfo, cb) {
                        const patch = (tabs) => {
                          if (!PAGE_URL) return Array.isArray(tabs) ? tabs : [];
                          if (!Array.isArray(tabs) || tabs.length === 0) return [makeFallbackTab()];
                          return tabs.map((t, idx) => (t && (idx === 0 || t.active)) ? patchTabObj(t) : t);
                        };
                        if (typeof cb === 'function') {
                          try {
                            return origQuery(queryInfo, (res) => cb(patch(res)));
                          } catch (_) {
                            cb(PAGE_URL ? [makeFallbackTab()] : []);
                            return undefined;
                          }
                        }
                        try {
                          return Promise.resolve(origQuery(queryInfo)).then(patch, () => PAGE_URL ? [makeFallbackTab()] : []);
                        } catch (_) {
                          return Promise.resolve(PAGE_URL ? [makeFallbackTab()] : []);
                        }
                      };
                    }
                  } catch (_) {}
                  try {
                    const origGet = typeof chrome.tabs.get === 'function' ? chrome.tabs.get.bind(chrome.tabs) : null;
                    if (origGet) {
                      chrome.tabs.get = function(tabId, cb) {
                        if (typeof cb === 'function') {
                          try {
                            return origGet(tabId, (res) => cb(res ? patchTabObj(res) : (PAGE_URL ? makeFallbackTab({ id: tabId }) : res)));
                          } catch (_) {
                            cb(PAGE_URL ? makeFallbackTab({ id: tabId }) : undefined);
                            return undefined;
                          }
                        }
                        try {
                          return Promise.resolve(origGet(tabId)).then(
                            (res) => res ? patchTabObj(res) : (PAGE_URL ? makeFallbackTab({ id: tabId }) : res),
                            () => PAGE_URL ? makeFallbackTab({ id: tabId }) : undefined
                          );
                        } catch (_) {
                          return Promise.resolve(PAGE_URL ? makeFallbackTab({ id: tabId }) : undefined);
                        }
                      };
                    }
                  } catch (_) {}
                  try {
                    const origGetCurrent = typeof chrome.tabs.getCurrent === 'function' ? chrome.tabs.getCurrent.bind(chrome.tabs) : null;
                    if (origGetCurrent) {
                      chrome.tabs.getCurrent = function(cb) {
                        if (typeof cb === 'function') {
                          try {
                            return origGetCurrent((res) => cb(res ? patchTabObj(res) : (PAGE_URL ? makeFallbackTab() : res)));
                          } catch (_) {
                            cb(PAGE_URL ? makeFallbackTab() : undefined);
                            return undefined;
                          }
                        }
                        try {
                          return Promise.resolve(origGetCurrent()).then(
                            (res) => res ? patchTabObj(res) : (PAGE_URL ? makeFallbackTab() : res),
                            () => PAGE_URL ? makeFallbackTab() : undefined
                          );
                        } catch (_) {
                          return Promise.resolve(PAGE_URL ? makeFallbackTab() : undefined);
                        }
                      };
                    }
                  } catch (_) {}
                }
              }
              document.addEventListener('click', function(ev) {
                const a = ev.target && ev.target.closest ? ev.target.closest('a[href]') : null;
                if (!a) return;
                const href = a.getAttribute('href') || '';
                if (/^https?:\/\//i.test(href) || a.getAttribute('target') === '_blank') {
                  ev.preventDefault();
                  ev.stopPropagation();
                  openInCohraTab(a.href || href);
                }
              }, true);
            })();
        """.trimIndent()
        pendingPopupBridgeOrigin = origin
        pendingPopupBridgeJs = js
        browser?.let { b ->
            runOnMain {
                attachPopupQueryHandler(b)
                runCatching { popupBridgeHandler?.remove() }
                runCatching { popupBridgeHandler = b.addDocumentStartJavaScript(js, setOf("*")) }
                runCatching { b.evaluateJavaScript(js) }
            }
        }
    }

    private fun attachPopupQueryHandler(b: CefriumBrowser) {
        val expectedOrigin = pendingPopupBridgeOrigin ?: return
        runCatching {
            val policy = CefriumBrowser.QueryOriginPolicy { frameUrl ->
                frameUrl.startsWith(expectedOrigin, ignoreCase = true)
            }
            b.setQueryHandler(
                policy,
                object : CefriumBrowser.QueryHandler {
                    override fun onQuery(
                        queryId: Long,
                        request: String,
                        origin: String,
                        callback: CefriumBrowser.QueryCallback,
                    ): Boolean {
                        if (!origin.startsWith(expectedOrigin, ignoreCase = true)) {
                            callback.failure(403, "Forbidden origin")
                            return true
                        }
                        val payload = runCatching { org.json.JSONObject(request) }.getOrNull()
                        if (payload == null) {
                            callback.failure(400, "Invalid bridge payload")
                            return true
                        }
                        when (payload.optString("op")) {
                            "open" -> {
                                val target = payload.optString("url")
                                if (target.isNotBlank()) {
                                    runOnMain { onExtensionOpenUrl?.invoke(target) }
                                }
                                callback.success("ok")
                            }
                            "close" -> {
                                runOnMain { onExtensionPopupClose?.invoke() }
                                callback.success("ok")
                            }
                            else -> callback.failure(400, "Unknown op")
                        }
                        return true
                    }
                },
            )
            popupQueryAttached = true
        }
    }

    private fun clearPopupBridge() {
        if (popupQueryAttached) {
            browser?.let { b ->
                runCatching {
                    b.setQueryHandler(CefriumBrowser.QueryOriginPolicy { false }, null)
                }
            }
            popupQueryAttached = false
        }
        popupBridgeHandler?.let { runCatching { it.remove() } }
        popupBridgeHandler = null
        pendingPopupBridgeJs = null
        pendingPopupBridgeOrigin = null
        onExtensionPopupClose = null
    }

    private fun clearDocStartCosmeticScript() {
        cosmeticDocStartHandler?.let { runCatching { it.remove() } }
        cosmeticDocStartHandler = null
        cosmeticDocStartOrigin = ""
        docStartCosmeticInstalled = false
    }

    /**
     * Installs/updates a persistent, SPA-aware "Add to Cohra" / "Remove from Cohra" controller
     * on Chrome Web Store (both `chromewebstore.google.com` and `chrome.google.com/webstore`),
     * signed-in or signed-out. Hooks `history.pushState`/`replaceState`/`popstate` + throttled
     * `MutationObserver` so navigating from CWS home/search into any extension detail page always
     * renders smoothly without flicker, layout shift, or disappearing after Wiz hydration.
     */
    internal fun maybeInjectChromeWebStoreButton(b: CefriumBrowser, url: String) {
        val lower = url.lowercase()
        val isCwsHost = lower.startsWith("https://chromewebstore.google.com") ||
            lower.startsWith("https://chrome.google.com/webstore")
        if (!isCwsHost) return

        val installedIds = ExtensionsManager.extensions.value
            .flatMap { listOfNotNull(it.id, it.sourceCwsId) }
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .distinct()
        val installedJson = org.json.JSONArray(installedIds).toString()
        val busy = ExtensionsManager.isBusy.value

        val js = """
            (function() {
              const INSTALLED_LIST = $installedJson;
              const BUSY_NOW = $busy;
              const installedSet = new Set(INSTALLED_LIST);

              if (!window.__cohraCwsCtrl) {
                const ctrl = {
                  installedSet: installedSet,
                  busy: BUSY_NOW,
                  lastRoute: '',
                  routeChangedAt: 0,
                  rafPending: false,
                  fallbackTimer: null,
                  observer: null,
                  getExtId: function() {
                    const m = location.pathname.match(/\/detail\/(?:[^\/]+\/)?([a-p]{32})(?:\/|$)/i);
                    return m ? m[1].toLowerCase() : null;
                  },
                  ensureStyle: function() {
                    if (document.getElementById('cohra-cws-style')) return;
                    const st = document.createElement('style');
                    st.id = 'cohra-cws-style';
                    st.textContent = [
                      '@keyframes cohraSpin{to{transform:rotate(360deg)}}',
                      '@keyframes cohraCwsIn{from{opacity:0;transform:translateY(3px)}to{opacity:1;transform:none}}',
                      '[data-cohra-cws-hidden="1"]{display:none!important}',
                      '#cohra-cws-btn{',
                      '  display:inline-flex;align-items:center;justify-content:center;gap:8px;',
                      '  min-height:44px;width:100%;max-width:340px;padding:12px 22px;',
                      '  border-radius:999px;box-sizing:border-box;cursor:pointer;',
                      '  font:600 15px/1.1 -apple-system,BlinkMacSystemFont,Segoe UI,Roboto,sans-serif;',
                      '  -webkit-tap-highlight-color:transparent;',
                      '  transition:transform .14s cubic-bezier(.22,1,.36,1),opacity .16s ease,background-color .18s ease,color .18s ease;',
                      '  animation:cohraCwsIn .18s cubic-bezier(.22,1,.36,1) both;',
                      '}',
                      '#cohra-cws-btn:active{transform:scale(.97)}',
                      '#cohra-cws-wrap{display:flex;align-items:center;justify-content:flex-start;margin:14px 0 6px 0;width:100%;}',
                      '#cohra-cws-wrap.cohra-cws-inline{margin:0;width:auto;max-width:100%;}'
                    ].join('\n');
                    (document.head || document.documentElement).appendChild(st);
                  },
                  findNativeCta: function() {
                    const scope = document.querySelector('main') || document.body || document;
                    const nodes = scope.querySelectorAll('button, [role="button"], a[href]');
                    for (let i = 0; i < nodes.length; i++) {
                      const el = nodes[i];
                      if (el.id === 'cohra-cws-btn' || el.closest('#cohra-cws-wrap')) continue;
                      const t = (el.innerText || el.textContent || '').trim().toLowerCase();
                      if (!t || t.length > 68) continue;
                      if (
                        t.includes('added to desktop') ||
                        t.includes('add to desktop') ||
                        t.includes('sign in to add') ||
                        t.includes('add to chrome') ||
                        t.includes('available on chrome') ||
                        t.includes('remove from chrome') ||
                        t.includes('get extension') ||
                        t.includes('switch to chrome') ||
                        t.includes('get chrome') ||
                        t.includes('install on desktop') ||
                        t.includes('send to your devices')
                      ) {
                        return el;
                      }
                    }
                    return null;
                  },
                  findDetailTitle: function() {
                    const main = document.querySelector('main');
                    const h1 = (main && main.querySelector('h1')) || document.querySelector('section h1, h1');
                    if (!h1) return null;
                    const text = (h1.innerText || h1.textContent || '').trim();
                    if (!text) return null;
                    const lower = text.toLowerCase();
                    if (lower === 'discover' || lower === 'extensions' || lower === 'themes' || lower === 'chrome web store') {
                      return null;
                    }
                    return h1;
                  },
                  renderButtonState: function(btn, extId, isInstalled, isBusy) {
                    const key = extId + '|' + (isInstalled ? '1' : '0') + '|' + (isBusy ? '1' : '0');
                    if (btn.dataset.renderKey === key) return;
                    btn.dataset.renderKey = key;
                    btn.dataset.extId = extId;
                    btn.dataset.installed = isInstalled ? '1' : '0';
                    btn.dataset.busy = isBusy ? '1' : '0';
                    btn.disabled = isBusy;
                    while (btn.firstChild) btn.removeChild(btn.firstChild);
                    if (isBusy) {
                      const spinner = document.createElement('span');
                      spinner.style.cssText = 'width:15px;height:15px;border:2px solid rgba(255,255,255,0.35);border-top-color:#fff;border-radius:50%;display:inline-block;animation:cohraSpin .7s linear infinite;';
                      const label = document.createElement('span');
                      label.textContent = isInstalled ? 'Removing...' : 'Installing...';
                      btn.appendChild(spinner);
                      btn.appendChild(label);
                      btn.style.backgroundColor = '#fa500f';
                      btn.style.border = 'none';
                      btn.style.color = '#ffffff';
                      btn.style.opacity = '0.92';
                    } else if (isInstalled) {
                      const label = document.createElement('span');
                      label.textContent = 'Remove from Cohra';
                      btn.appendChild(label);
                      btn.style.backgroundColor = 'rgba(229,72,77,0.16)';
                      btn.style.border = '1px solid rgba(229,72,77,0.58)';
                      btn.style.color = '#e5484d';
                      btn.style.opacity = '1';
                    } else {
                      const label = document.createElement('span');
                      label.textContent = 'Add to Cohra';
                      btn.appendChild(label);
                      btn.style.backgroundColor = '#fa500f';
                      btn.style.border = 'none';
                      btn.style.color = '#ffffff';
                      btn.style.opacity = '1';
                    }
                  },
                  createButton: function(extId, isInstalled, isBusy) {
                    const btn = document.createElement('button');
                    btn.id = 'cohra-cws-btn';
                    btn.type = 'button';
                    this.renderButtonState(btn, extId, isInstalled, isBusy);
                    btn.addEventListener('click', function(e) {
                      e.preventDefault();
                      e.stopPropagation();
                      if (btn.dataset.busy === '1') return;
                      const id = btn.dataset.extId;
                      if (!id) return;
                      const wasInstalled = btn.dataset.installed === '1';
                      ctrl.busy = true;
                      ctrl.renderButtonState(btn, id, wasInstalled, true);
                      window.location.href = (wasInstalled ? 'cohra-ext-remove://' : 'cohra-ext-install://') + id;
                    });
                    return btn;
                  },
                  cleanup: function() {
                    const wrap = document.getElementById('cohra-cws-wrap');
                    if (wrap) wrap.remove();
                    const btn = document.getElementById('cohra-cws-btn');
                    if (btn) btn.remove();
                  },
                  sync: function() {
                    const route = location.pathname;
                    if (route !== this.lastRoute) {
                      this.lastRoute = route;
                      this.routeChangedAt = performance.now();
                      if (this.fallbackTimer) {
                        clearTimeout(this.fallbackTimer);
                        this.fallbackTimer = null;
                      }
                    }
                    const extId = this.getExtId();
                    if (!extId) {
                      this.cleanup();
                      return;
                    }
                    this.ensureStyle();
                    const isInstalled = this.installedSet.has(extId);
                    const isBusy = this.busy;
                    const nativeCta = this.findNativeCta();
                    const existingBtn = document.getElementById('cohra-cws-btn');
                    const existingWrap = document.getElementById('cohra-cws-wrap');

                    if (nativeCta) {
                      nativeCta.setAttribute('data-cohra-cws-hidden', '1');
                      if (existingBtn && existingBtn.isConnected && existingBtn.dataset.anchorType === 'native') {
                        this.renderButtonState(existingBtn, extId, isInstalled, isBusy);
                        return;
                      }
                      // Replace any earlier fallback mount cleanly with the native CTA slot
                      this.cleanup();
                      const wrap = document.createElement('div');
                      wrap.id = 'cohra-cws-wrap';
                      wrap.className = 'cohra-cws-inline';
                      const btn = this.createButton(extId, isInstalled, isBusy);
                      btn.dataset.anchorType = 'native';
                      wrap.appendChild(btn);
                      nativeCta.insertAdjacentElement('beforebegin', wrap);
                      return;
                    }

                    if (existingBtn && existingBtn.isConnected) {
                      this.renderButtonState(existingBtn, extId, isInstalled, isBusy);
                      return;
                    }

                    // Brief 180ms grace period on new route so native CTA can hydrate before fallback mounts (avoids jump)
                    const elapsed = performance.now() - this.routeChangedAt;
                    if (elapsed < 180) {
                      if (!this.fallbackTimer) {
                        this.fallbackTimer = setTimeout(function() {
                          ctrl.fallbackTimer = null;
                          ctrl.sync();
                        }, 190 - elapsed);
                      }
                      return;
                    }

                    const h1 = this.findDetailTitle();
                    if (h1) {
                      if (existingWrap) existingWrap.remove();
                      const wrap = document.createElement('div');
                      wrap.id = 'cohra-cws-wrap';
                      const btn = this.createButton(extId, isInstalled, isBusy);
                      btn.dataset.anchorType = 'fallback';
                      wrap.appendChild(btn);
                      const anchor = h1.parentElement || h1;
                      anchor.insertAdjacentElement('afterend', wrap);
                    }
                  },
                  scheduleSync: function() {
                    if (this.rafPending) return;
                    this.rafPending = true;
                    requestAnimationFrame(function() {
                      ctrl.rafPending = false;
                      ctrl.sync();
                    });
                  },
                  attachHooks: function() {
                    const origPush = history.pushState;
                    const origReplace = history.replaceState;
                    if (typeof origPush === 'function' && !origPush.__cohraWrapped) {
                      history.pushState = function() {
                        const r = origPush.apply(this, arguments);
                        ctrl.scheduleSync();
                        return r;
                      };
                      history.pushState.__cohraWrapped = true;
                    }
                    if (typeof origReplace === 'function' && !origReplace.__cohraWrapped) {
                      history.replaceState = function() {
                        const r = origReplace.apply(this, arguments);
                        ctrl.scheduleSync();
                        return r;
                      };
                      history.replaceState.__cohraWrapped = true;
                    }
                    window.addEventListener('popstate', function() { ctrl.scheduleSync(); });
                    window.addEventListener('hashchange', function() { ctrl.scheduleSync(); });
                    const root = document.body || document.documentElement;
                    if (root && !this.observer) {
                      this.observer = new MutationObserver(function() {
                        ctrl.scheduleSync();
                      });
                      this.observer.observe(root, { childList: true, subtree: true });
                    }
                  }
                };
                window.__cohraCwsCtrl = ctrl;
                ctrl.attachHooks();
                ctrl.sync();
              } else {
                const ctrl = window.__cohraCwsCtrl;
                ctrl.installedSet = installedSet;
                ctrl.busy = BUSY_NOW;
                ctrl.attachHooks();
                ctrl.scheduleSync();
              }
            })();
        """.trimIndent()
        runOnMain { runCatching { b.evaluateJavaScript(js) } }
    }

    private fun installDocumentStartCosmetics(b: CefriumBrowser, url: String) {
        if (!CohraPreferences.adBlockEnabled.value || !AdBlockFilterManager.cosmeticEnabled.value) {
            clearDocStartCosmeticScript()
            return
        }
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return
        val scheme = uri.scheme ?: return
        val host = uri.host ?: return
        if (scheme != "http" && scheme != "https") return
        if (CohraPreferences.isShieldDisabledForHost(host)) {
            clearDocStartCosmeticScript()
            return
        }
        val origin = "$scheme://$host"
        if (origin == cosmeticDocStartOrigin && cosmeticDocStartHandler != null) return
        val baseScript = AdBlockFilterManager.buildCosmeticScript(url).orEmpty()
        val ytExtra = if (com.cohra.browser.BuildConfig.ENABLE_YOUTUBE_AD_SKIP &&
            (host.equals("youtube.com", ignoreCase = true) ||
                host.endsWith(".youtube.com", ignoreCase = true))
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
            docStartCosmeticInstalled = true
        }
    }

    private fun isCosmeticInjectedAtDocStart(url: String): Boolean {
        if (!docStartCosmeticInstalled || cosmeticDocStartOrigin.isEmpty()) return false
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        val scheme = uri.scheme ?: return false
        val host = uri.host ?: return false
        return "$scheme://$host" == cosmeticDocStartOrigin
    }

    private fun applyCosmeticFiltering(b: CefriumBrowser, includeGenericScan: Boolean) {
        if (!CohraPreferences.adBlockEnabled.value || !AdBlockFilterManager.cosmeticEnabled.value) return
        val currentUrl = runCatching { b.url }.getOrNull().orEmpty()
        if (!currentUrl.startsWith("http://") && !currentUrl.startsWith("https://")) return

        // Skip redundant evaluateJavaScript re-injection when document-start already applied this origin's sheet.
        if (!isCosmeticInjectedAtDocStart(currentUrl)) {
            val script = AdBlockFilterManager.buildCosmeticScript(currentUrl)
            if (!script.isNullOrEmpty()) {
                runCatching { b.evaluateJavaScript(script) }
            }
        }

        if (!includeGenericScan) return
        pendingCosmeticRunnable?.let { mainHandler.removeCallbacks(it) }
        val task = Runnable {
            pendingCosmeticRunnable = null
            if (browser !== b) return@Runnable
            if (!CohraPreferences.adBlockEnabled.value || !AdBlockFilterManager.cosmeticEnabled.value) return@Runnable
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
                    CohraEngine.ioScope.launch {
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
        metaOnly: Boolean = false,
        onResult: ((Int?) -> Unit)? = null,
    ) {
        val currentUrl = runCatching { b.url }.getOrNull().orEmpty()
        if (!currentUrl.startsWith("http://") && !currentUrl.startsWith("https://")) return
        val act = attachedActivity?.get()
        val appIsDark = if (act != null) CohraPreferences.effectiveDarkMode(act) else false
        runCatching {
            b.evaluateJavaScript(buildThemeColorJs(appIsDark, metaOnly = metaOnly)) { raw ->
                val parsed = parseCssColorToArgb(raw)
                if (parsed != null || allowNull) {
                    activeDelegate()?.onThemeColorChanged(this@CohraTabSession, parsed)
                }
                onResult?.invoke(parsed)
            }
        }
    }

    private fun scheduleThemeColorPasses(b: CefriumBrowser, url: String) {
        cancelPendingThemeExtractions()
        val prevOrigin = extractCleanHost(lastThemeExtractionUrl)
        val nextOrigin = extractCleanHost(url)
        val originChanged = prevOrigin.isNotEmpty() && prevOrigin != nextOrigin
        lastThemeExtractionUrl = url
        // Never flash back to null/default theme on same-origin reloads or SPA updates.
        scheduleThemeColorExtraction(b, allowNull = originChanged) { resolved ->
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
                    if (handleExternalIntent(browser, request.url)) return true
                    val tid = tabId
                    val upgraded = CohraHttpsOnlyManager.maybeUpgradeUrl(request.url, isPrivate)
                    if (upgraded != null && tid != null) {
                        CohraHttpsOnlyManager.recordPendingUpgrade(tid, request.url, upgraded, isPrivate)
                        runOnMain { browser.loadUrl(upgraded) }
                        return true
                    }
                    syncDesktopModeForUrl(request.url, browser)
                    return false
                }

                override fun onUrlChanged(browser: CefriumBrowser, url: String) {
                    _state.update {
                        it.copy(
                            url = url,
                            blockedCount = runCatching { browser.blockedCount }.getOrDefault(it.blockedCount),
                        )
                    }
                    CohraDarkWebEngine.onHostRedirectOrCommit(sessionId, browser, url, isPrivate)
                    if (url.startsWith("http")) {
                        maybeInjectChromeWebStoreButton(browser, url)
                        if (!_state.value.isLoading && url != lastThemeExtractionUrl) {
                            scheduleThemeColorExtraction(browser, allowNull = false)
                        }
                    }
                }

                override fun onLoadStart(browser: CefriumBrowser, url: String) {
                    val base = url.substringBefore('#')
                    if (base.isNotEmpty() && base != lastScrollUrlBase) {
                        lastScrollUrlBase = base
                        lastKnownMaxScrollYPx = 0
                    }
                    ensureScrollObserver(browser)
                    syncDesktopModeForUrl(url, browser)
                    applySiteZoomForUrl(browser, url)
                    CohraDarkWebEngine.onLoadStart(sessionId, browser, url, isPrivate, force = false)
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
                    if (!hasScrollObserver()) {
                        ensureScrollObserver(browser)
                    }
                    pendingPopupBridgeJs?.let { js ->
                        runOnMain { runCatching { browser.evaluateJavaScript(js) } }
                    }
                    val docUrl = runCatching { browser.url }.getOrNull().orEmpty()
                    if (docUrl.startsWith("http://", ignoreCase = true) || docUrl.startsWith("https://", ignoreCase = true)) {
                        tabId?.let { CohraHttpsOnlyManager.onNavigationCommitted(it, docUrl) }
                    }
                    applySiteZoomForUrl(browser, docUrl)
                    applyForceZoomIfEnabled(browser, docUrl)
                    CohraDarkWebEngine.onDocumentAvailable(sessionId, browser, docUrl, isPrivate)
                    if (docUrl.startsWith("http") && docUrl != lastThemeExtractionUrl) {
                        // Only read explicit <meta name="theme-color"> before stylesheets finish loading
                        // so unstyled white DOM never flashes the top bar before real page styles paint.
                        scheduleThemeColorExtraction(browser, allowNull = false, metaOnly = true)
                    }
                    if (docUrl.isNotEmpty()) {
                        maybeInjectChromeWebStoreButton(browser, docUrl)
                    }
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
                        CohraDarkWebEngine.onLoadEnd(sessionId, browser, url, isPrivate)
                        pendingPopupBridgeJs?.let { js ->
                            runOnMain { runCatching { browser.evaluateJavaScript(js) } }
                        }
                        scheduleThemeColorPasses(browser, url)
                        applyCosmeticFiltering(browser, includeGenericScan = true)
                        maybeInjectChromeWebStoreButton(browser, url)
                        applySiteZoomForUrl(browser, url)
                        applyForceZoomIfEnabled(browser, url)
                    }
                }

                override fun onProgressChanged(browser: CefriumBrowser, percent: Int) {
                    _state.update { it.copy(progress = percent.coerceIn(0, 100)) }
                }

                override fun onLoadError(browser: CefriumBrowser, error: CefriumLoadError) {
                    val code = error.errorCode
                    // Ignore benign abort (-3 ERR_ABORTED) triggered by redirects or user stop.
                    if (code == ERR_ABORTED) return
                    val tid = tabId
                    if (tid != null && CohraHttpsOnlyManager.onUpgradeFailed(tid, error.failedUrl.orEmpty()) != null) {
                        _state.update {
                            it.copy(
                                isLoading = false,
                                progress = 100,
                                lastError = null,
                                lastErrorCode = 0,
                                lastErrorUrl = null,
                            )
                        }
                        return
                    }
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
                    val tid = tabId
                    if (tid != null && CohraHttpsOnlyManager.onUpgradeFailed(tid, error.url.orEmpty()) != null) {
                        callback.cancel()
                        _state.update {
                            it.copy(
                                isLoading = false,
                                progress = 100,
                                lastError = null,
                                lastErrorCode = 0,
                                lastErrorUrl = null,
                            )
                        }
                        return
                    }
                    val d = activeDelegate()
                    if (d != null) {
                        runOnMain { d.onSslError(this@CohraTabSession, error, callback) }
                    } else {
                        callback.cancel()
                    }
                }

                override fun onRenderProcessTerminated(
                    browser: CefriumBrowser,
                    status: CefriumRendererTerminationStatus,
                    errorCode: Int,
                ) {
                    CohraDarkWebEngine.onRendererTerminated(sessionId)
                    if (!isForeground) {
                        hibernate()
                        CohraEngine.reapIdleRenderers()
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
                        runOnMain { d.onFaviconUrlsChanged(this@CohraTabSession, urls) }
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
                        activeDelegate()?.onFullscreenChanged(this@CohraTabSession, fullscreen)
                    }
                }

                override fun onFindResult(browser: CefriumBrowser, activeMatch: Int, matches: Int) {
                    activeDelegate()?.let { d ->
                        runOnMain {
                            d.onFindResult(
                                this@CohraTabSession,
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
                        runOnMain { d.onPermissionRequest(this@CohraTabSession, request) }
                    } else {
                        request.deny()
                    }
                }

                override fun onPermissionRequestCanceled(
                    browser: CefriumBrowser,
                    request: CefriumPermissionRequest,
                ) {
                    activeDelegate()?.let { d ->
                        runOnMain { d.onPermissionRequestCanceled(this@CohraTabSession, request) }
                    }
                }

                override fun onShowFileChooser(
                    browser: CefriumBrowser,
                    params: CefriumFileChooserParams,
                    callback: CefriumFileChooserCallback,
                ): Boolean = false

                override fun onContextMenu(browser: CefriumBrowser, menu: CefriumContextMenu): Boolean {
                    val d = activeDelegate() ?: return false
                    return d.onContextMenuRequest(this@CohraTabSession, menu)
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
                            d.onJsDialog(this@CohraTabSession, type, message, defaultPrompt, callback)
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
                    return d.onBeforeUnloadDialog(this@CohraTabSession, message, isReload, callback)
                }

                override fun onCreateWindow(
                    browser: CefriumBrowser,
                    popupBrowser: CefriumBrowser,
                    targetUrl: String,
                    userGesture: Boolean,
                ): Boolean {
                    val normalizedTarget = normalizePopupUrl(targetUrl)
                    val isRealWebUrl = normalizedTarget.startsWith("http://") || normalizedTarget.startsWith("https://")
                    val isExtensionUrl = normalizedTarget.startsWith("chrome-extension://", ignoreCase = true)
                    val isOpenableUrl = isRealWebUrl || isExtensionUrl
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
                    if (delegateRef != null && delegateRef.onCreateWindowPopup(this@CohraTabSession, popupBrowser, targetUrl, userGesture)) {
                        return true
                    }

                    runCatching { popupBrowser.close() }
                    if (!isOpenableUrl) return true
                    val handled = delegateRef?.onCreateWindow(this@CohraTabSession, targetUrl, userGesture) == true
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
                        activeDelegate()?.onCloseWindow(this@CohraTabSession, popupBrowser)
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
                    val appCtx = act?.applicationContext ?: CohraDownloadManager.appContextOrNull()
                    val safeName = sanitizeFileName(
                        item.suggestedName?.takeIf { it.isNotBlank() }
                            ?: "download_${System.currentTimeMillis()}",
                    )
                    if (appCtx != null) {
                        CohraDownloadManager.init(appCtx)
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
                        val stageRoot = appCtx?.filesDir ?: act?.cacheDir ?: return callback.cancel()
                        val stageDir = File(stageRoot, "dl_stage").apply { mkdirs() }
                        val staged = uniqueFile(stageDir, safeName)
                        stagedPath = staged.absolutePath
                        staged
                    }

                    CohraDownloadManager.registerBrowserDownload(
                        browser = browser,
                        item = item,
                        fileName = safeName,
                        stagedDestPath = stagedPath,
                    )
                    callback.allow(dest.absolutePath)
                }

                override fun onDownloadUpdated(browser: CefriumBrowser, item: CefriumBrowser.DownloadItem) {
                    CohraDownloadManager.onBrowserDownloadUpdated(browser, item)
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
        val rawTarget = url.trim()
        if (rawTarget.isEmpty()) return
        val tid = tabId
        tid?.let { CohraHttpsOnlyManager.dismissFallback(it) }
        val upgraded = if (tid != null) CohraHttpsOnlyManager.maybeUpgradeUrl(rawTarget, isPrivate) else null
        val target = if (upgraded != null && tid != null) {
            CohraHttpsOnlyManager.recordPendingUpgrade(tid, rawTarget, upgraded, isPrivate)
            upgraded
        } else {
            rawTarget
        }
        val desiredDesktop = if (desktopSiteKey(target).isNotEmpty()) {
            CohraPreferences.resolveDesktopModeForUrl(target)
        } else {
            _state.value.desktopMode
        }
        val desktopChanged = desiredDesktop != _state.value.desktopMode
        _state.update {
            it.copy(
                url = target,
                desktopMode = desiredDesktop,
                lastError = null,
                lastErrorCode = 0,
                lastErrorUrl = null,
            )
        }
        if (desktopChanged) {
            activeDelegate()?.onDesktopModeChanged(this, desiredDesktop)
        }
        val b = browser
        if (b != null) {
            runOnMain {
                if (lastDesktopOverrideApplied != desiredDesktop) {
                    applyDesktopOverrideOnBrowser(b, desiredDesktop)
                }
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
        if (!runCatching { b.canGoBack() }.getOrDefault(false)) return false

        // Skip transient `about:blank` entries (e.g. from window.open("") redirects) and
        // pure link-shim bounce URLs so Back never traps the user in a redirect loop or blank tab.
        val entries = runCatching { b.navigationEntries }.getOrNull().orEmpty()
        val currentIdx = entries.indexOfFirst { it.current }
        if (currentIdx > 0) {
            var targetIdx = currentIdx - 1
            while (targetIdx >= 0 && isSkippableBackEntry(entries[targetIdx].url)) {
                targetIdx--
            }
            if (targetIdx < 0) {
                // Only blank / bounce shims behind current page: let caller close child tab or Custom Tab.
                return false
            }
            val delta = targetIdx - currentIdx
            if (delta == -1) {
                runOnMain { b.goBack() }
            } else if (runCatching { b.canGoBackOrForward(delta) }.getOrDefault(false)) {
                runOnMain { b.goBackOrForward(delta) }
            } else {
                runOnMain { b.goBack() }
            }
            return true
        }

        runOnMain { b.goBack() }
        return true
    }

    private fun isSkippableBackEntry(rawUrl: String?): Boolean {
        val u = rawUrl?.trim()?.lowercase().orEmpty()
        if (u.isEmpty() || u == "about:blank" || u == "about:srcdoc") return true
        val uri = runCatching { Uri.parse(u) }.getOrNull() ?: return false
        val host = uri.host?.lowercase().orEmpty()
        val path = uri.path?.lowercase().orEmpty()
        return host == "t.co" ||
            host == "out.reddit.com" ||
            host == "l.instagram.com" ||
            ((host == "l.facebook.com" || host == "lm.facebook.com") && path.startsWith("/l.php")) ||
            ((host == "www.google.com" || host == "google.com") && path == "/url")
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

    fun applyPageZoom(percent: Int) {
        val b = browser ?: return
        val base = if (_state.value.desktopMode) computeDesktopZoomLevel() else 0.0
        val level = base + SiteZoomStore.percentToChromiumZoomLevel(percent)
        needsZoomReset = (level != 0.0)
        runOnMain { runCatching { b.setZoomLevel(level) } }
    }

    private fun applySiteZoomForUrl(browser: CefriumBrowser, url: String) {
        if (!CohraZoomManager.hasAnyOverrides && !_state.value.desktopMode && !needsZoomReset) {
            return
        }
        val userPct = if (SiteZoomStore.isZoomableUrl(url)) {
            CohraZoomManager.getZoomPercent(url, isPrivate)
        } else {
            SiteZoomStore.DEFAULT_PERCENT
        }
        val desktopOffset = if (_state.value.desktopMode) computeDesktopZoomLevel() else 0.0
        val userOffset = SiteZoomStore.percentToChromiumZoomLevel(userPct)
        val total = desktopOffset + userOffset
        if (total != 0.0) {
            needsZoomReset = true
            runOnMain { runCatching { browser.setZoomLevel(total) } }
        } else if (needsZoomReset) {
            needsZoomReset = false
            runOnMain { runCatching { browser.setZoomLevel(0.0) } }
        }
    }

    fun applyForceZoomIfEnabled(
        targetBrowser: CefriumBrowser? = browser,
        url: String = _state.value.url,
    ) {
        if (!CohraPreferences.forceEnableZoom.value) return
        val b = targetBrowser ?: return
        if (!SiteZoomStore.isZoomableUrl(url)) return
        runOnMain {
            runCatching {
                b.setPinchToZoomEnabled(true)
                b.evaluateJavaScript(CohraZoomManager.FORCE_ZOOM_VIEWPORT_JS, "cohra_zoom", null)
            }
        }
    }

    fun extractReaderArticle(context: Context, onResult: (ReaderArticle?) -> Unit) {
        val b = browser
        val currentUrl = _state.value.url
        if (b == null || !SiteZoomStore.isZoomableUrl(currentUrl)) {
            onResult(null)
            return
        }
        val script = CohraReaderEngine.buildExtractionScript(context)
        if (script == null) {
            onResult(null)
            return
        }
        runOnMain {
            runCatching {
                b.evaluateJavaScript(script, CohraReaderEngine.ISOLATED_WORLD) { raw ->
                    val article = CohraReaderSanitizer.parseReadabilityJson(raw, currentUrl)
                    onResult(article)
                }
            }.onFailure {
                onResult(null)
            }
        }
    }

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
        val b = browser ?: return@runOnMain
        CohraDarkWebEngine.temporarilyDisableForPrint(sessionId, b)
        runCatching { b.print() }
        mainHandler.postDelayed({
            val live = browser ?: return@postDelayed
            CohraDarkWebEngine.restoreAfterPrint(sessionId, live, currentUrlForDarkEngine(), isPrivate)
        }, 1200L)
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
            CohraDarkWebEngine.temporarilyDisableForPrint(sessionId, b)
            runCatching {
                b.printToPdf(targetFile.absolutePath) { printedPath, ok ->
                    runOnMain {
                        val live = browser
                        if (live != null) {
                            CohraDarkWebEngine.restoreAfterPrint(
                                sessionId,
                                live,
                                currentUrlForDarkEngine(),
                                isPrivate,
                            )
                        }
                    }
                    if (!ok) {
                        runOnMain { onDone(null) }
                        return@printToPdf
                    }
                    val actualFile = printedPath?.takeIf { it.isNotBlank() }?.let { File(it) } ?: targetFile
                    CohraEngine.ioScope.launch {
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
                val live = browser
                if (live != null) {
                    CohraDarkWebEngine.restoreAfterPrint(sessionId, live, currentUrlForDarkEngine(), isPrivate)
                }
                onDone(null)
            }
        }
    }

    /**
     * Wipes cookies, localStorage, IndexedDB, cache, and service workers for ONLY the current
     * site's origin via Chromium's in-process CDP `Storage.clearDataForOrigin`, then reloads.
     */
    fun clearSiteData(onDone: (Boolean) -> Unit = {}) {
        val b = browser
        val appCtx = attachedActivity?.get()?.applicationContext
        val rawUrl = currentUrlForDarkEngine()
        val parsed = runCatching { Uri.parse(rawUrl) }.getOrNull()
        val scheme = parsed?.scheme?.lowercase()
        val host = parsed?.host
        if (b == null || (scheme != "http" && scheme != "https") || host.isNullOrBlank()) {
            onDone(false)
            return
        }
        val portPart = if (parsed.port > 0) ":${parsed.port}" else ""
        val origin = "$scheme://$host$portPart"
        val params = org.json.JSONObject()
            .put("origin", origin)
            .put("storageTypes", "all")
            .toString()
        runOnMain {
            runCatching {
                b.executeDevToolsMethod("Storage.clearDataForOrigin", params) { ok, _ ->
                    runOnMain {
                        if (appCtx != null) {
                            Toast.makeText(
                                appCtx,
                                if (ok) "Cleared site data for $host" else "Could not clear site data",
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                        if (ok) runCatching { b.reload() }
                        onDone(ok)
                    }
                }
            }.onFailure {
                runOnMain { onDone(false) }
            }
        }
    }

    /**
     * Captures a full-page scrolling PNG via Chromium's in-process CDP `Page.captureScreenshot`
     * with `captureBeyondViewport: true` and saves it directly into Pictures/Cohra.
     */
    fun captureFullPageScreenshot(suggestedName: String, onDone: (String?) -> Unit = {}) {
        val b = browser
        val appCtx = attachedActivity?.get()?.applicationContext
        if (b == null || appCtx == null) {
            onDone(null)
            return
        }
        val cleanName = sanitizeFileName(
            suggestedName.ifBlank { "cohra_${System.currentTimeMillis()}" }.let {
                if (it.endsWith(".png", ignoreCase = true)) it else "${it}_full.png"
            },
        )
        runOnMain {
            runCatching {
                b.executeDevToolsMethod(
                    "Page.captureScreenshot",
                    """{"format":"png","captureBeyondViewport":true}""",
                ) { ok, resultJson ->
                    if (!ok || resultJson.isNullOrBlank()) {
                        runOnMain {
                            Toast.makeText(appCtx, "Could not capture screenshot", Toast.LENGTH_SHORT).show()
                            onDone(null)
                        }
                        return@executeDevToolsMethod
                    }
                    CohraEngine.ioScope.launch {
                        val savedUri = runCatching {
                            val b64 = org.json.JSONObject(resultJson).optString("data", "")
                            if (b64.isBlank()) return@runCatching null
                            val bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
                            val values = android.content.ContentValues().apply {
                                put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, cleanName)
                                put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png")
                                put(
                                    android.provider.MediaStore.Images.Media.RELATIVE_PATH,
                                    "${Environment.DIRECTORY_PICTURES}/Cohra",
                                )
                                put(android.provider.MediaStore.Images.Media.IS_PENDING, 1)
                            }
                            val resolver = appCtx.contentResolver
                            val uri = resolver.insert(
                                android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                                values,
                            ) ?: return@runCatching null
                            try {
                                val out = resolver.openOutputStream(uri)
                                    ?: error("Could not open output stream for screenshot")
                                out.use {
                                    it.write(bytes)
                                    it.flush()
                                }
                                values.clear()
                                values.put(android.provider.MediaStore.Images.Media.IS_PENDING, 0)
                                resolver.update(uri, values, null, null)
                                uri.toString()
                            } catch (t: Throwable) {
                                runCatching { resolver.delete(uri, null, null) }
                                throw t
                            }
                        }.getOrNull()
                        runOnMain {
                            Toast.makeText(
                                appCtx,
                                if (savedUri != null) "Saved full-page screenshot to Pictures/Cohra" else "Could not save screenshot",
                                Toast.LENGTH_SHORT,
                            ).show()
                            onDone(savedUri)
                        }
                    }
                }
            }.onFailure {
                runOnMain { onDone(null) }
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

    /**
     * Applies a per-origin permission decision to both Cefrium's content settings store AND
     * Chromium's CDP `Browser.setPermission` so `navigator.permissions.query(...)` stays live.
     */
    fun applySitePermission(
        originOrUrl: String,
        type: SitePermissionType,
        decision: PermissionDecision,
    ) = runOnMain {
        val origin = CohraSitePermissions.normalizeOrigin(originOrUrl)
        val b = browser ?: return@runOnMain
        if (origin.isEmpty()) return@runOnMain
        runCatching { b.setContentSetting(origin, type.cefriumPermission, decision.cefriumSetting) }
        val params = org.json.JSONObject()
            .put("origin", origin)
            .put("permission", org.json.JSONObject().put("name", type.cdpPermissionName))
            .put("setting", decision.cdpSetting)
            .toString()
        runCatching { b.executeDevToolsMethod("Browser.setPermission", params) { _, _ -> } }
    }

    /**
     * Resets all managed permissions for [originOrUrl] back to Chromium defaults.
     */
    fun resetSitePermissions(originOrUrl: String) = runOnMain {
        val origin = CohraSitePermissions.normalizeOrigin(originOrUrl)
        val b = browser ?: return@runOnMain
        if (origin.isEmpty()) return@runOnMain
        SitePermissionType.entries.forEach { type ->
            runCatching {
                b.setContentSetting(origin, type.cefriumPermission, com.cefrium.CefriumContentSetting.DEFAULT)
            }
        }
        runCatching { b.executeDevToolsMethod("Browser.resetPermissions", "{}") { _, _ -> } }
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

    internal fun isPlayingAudio(): Boolean =
        runCatching { browser?.isPlayingAudio == true }.getOrDefault(false)

    internal fun applyBackgroundMediaAllowed(enabled: Boolean) {
        runOnMain {
            val b = browser ?: return@runOnMain
            runCatching { b.setBackgroundMediaAllowed(enabled) }
            if (!enabled && !isForeground) {
                runCatching { b.suspendMedia() }
            }
        }
    }

    internal fun performMediaAction(action: com.cefrium.CefriumMediaAction) {
        runOnMain { runCatching { browser?.performMediaAction(action) } }
    }

    internal fun seekMediaSession(positionMs: Long) {
        runOnMain { runCatching { browser?.seekMediaSession(positionMs) } }
    }

    internal fun stopMediaSession() {
        runOnMain { runCatching { browser?.stopMediaSession() } }
    }

    internal fun stopAllMedia() {
        runOnMain { runCatching { browser?.stopAllMedia() } }
    }

    private fun wireMediaSessionListener(target: CefriumBrowser) {
        runCatching {
            target.setMediaSessionListener(
                object : com.cefrium.CefriumMediaSessionListener {
                    override fun onStateChanged(isControllable: Boolean, isSuspended: Boolean) {
                        CohraMediaCoordinator.onStateChanged(
                            session = this@CohraTabSession,
                            isControllable = isControllable,
                            isSuspended = isSuspended,
                        )
                    }

                    override fun onMetadataChanged(title: String?, artist: String?, album: String?) {
                        CohraMediaCoordinator.onMetadataChanged(
                            session = this@CohraTabSession,
                            title = title,
                            artist = artist,
                        )
                    }

                    override fun onPositionChanged(durationMs: Long, positionMs: Long, playbackRate: Float) {
                        CohraMediaCoordinator.onPositionChanged(
                            session = this@CohraTabSession,
                            durationMs = durationMs,
                            positionMs = positionMs,
                            playbackRate = playbackRate,
                        )
                    }

                    override fun onActionsChanged(actions: Set<com.cefrium.CefriumMediaAction>?) {
                        CohraMediaCoordinator.onActionsChanged(
                            session = this@CohraTabSession,
                            actions = actions.orEmpty(),
                        )
                    }
                },
            )
        }
    }

    internal fun applyAdBlock(enabled: Boolean) {
        runOnMain { browser?.setAdBlockEnabled(enabled && !RustAdBlockNative.isLibraryLoaded) }
    }

    internal fun applyCookieFilter(enabled: Boolean) {
        @Suppress("DEPRECATION")
        runOnMain { browser?.setCookieFilterEnabled(enabled) }
    }

    internal fun applyDarkMode(enabled: Boolean) {
        val cfg = CohraEngine.config
        runOnMain {
            browser?.setDarkMode(enabled)
            browser?.setBackgroundColor(if (enabled) cfg.darkSurfaceColor else cfg.lightSurfaceColor)
            browser?.let { scheduleThemeColorExtraction(it, allowNull = false) }
        }
    }

    /**
     * Resolves and applies the per-site desktop/mobile mode for [url] without triggering a reload.
     * Used before main-frame navigations and on back/forward or restore transitions.
     */
    private fun syncDesktopModeForUrl(url: String, targetBrowser: CefriumBrowser? = browser) {
        if (desktopSiteKey(url).isEmpty()) return
        val desired = CohraPreferences.resolveDesktopModeForUrl(url)
        val stateChanged = desired != _state.value.desktopMode
        val overrideChanged = targetBrowser != null && lastDesktopOverrideApplied != desired
        if (!stateChanged && !overrideChanged) return
        if (stateChanged) {
            _state.update { it.copy(desktopMode = desired) }
            activeDelegate()?.onDesktopModeChanged(this, desired)
        }
        if (targetBrowser != null && overrideChanged) {
            runOnMain {
                if (browser === targetBrowser && lastDesktopOverrideApplied != desired) {
                    applyDesktopOverrideOnBrowser(targetBrowser, desired)
                }
            }
        }
    }

    fun applyDesktopMode(enabled: Boolean, reload: Boolean = true) {
        val prevState = _state.value.desktopMode
        _state.update { it.copy(desktopMode = enabled) }
        if (prevState != enabled) {
            activeDelegate()?.onDesktopModeChanged(this, enabled)
        }
        runOnMain {
            val b = browser ?: return@runOnMain
            if (!reload && lastDesktopOverrideApplied == enabled) return@runOnMain
            val cur = runCatching { b.url }.getOrNull().orEmpty()
            val rewritten = if (enabled && reload) desktopRewriteUrl(cur) else cur
            val needsRewrite = reload && rewritten.isNotBlank() && rewritten != cur
            applyDesktopOverrideOnBrowser(b, enabled)
            if (!reload) return@runOnMain
            if (needsRewrite) {
                b.loadUrl(rewritten)
            } else {
                val wc = runCatching { webContentsMethod?.invoke(b) as? WebContents }.getOrNull()
                val reloaded = runCatching {
                    val nc = wc?.navigationController ?: return@runCatching false
                    nc.reloadBypassingCache(true)
                    true
                }.getOrDefault(false)
                if (!reloaded) {
                    runCatching { b.reload() }
                }
            }
        }
    }

    private fun applyDesktopOverrideOnBrowser(
        b: CefriumBrowser,
        enabled: Boolean,
    ) {
        clearDesktopViewportScript()
        val wc = runCatching { webContentsMethod?.invoke(b) as? WebContents }.getOrNull()
        val crVer = runCatching { com.cefrium.Cefrium.getChromiumVersion() }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: "158.0.8127.108"
        val major = crVer.substringBefore('.').ifBlank { "158" }

        if (enabled) {
            val ua = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$major.0.0.0 Safari/537.36"
            val meta = runCatching {
                com.cefrium.CefriumUserAgentMetadata.Builder()
                    .addBrand("Chromium", major)
                    .addBrand("Google Chrome", major)
                    .addBrand("Not;A=Brand", "99")
                    .setPlatform("Linux")
                    .setPlatformVersion("6.6.0")
                    .setArchitecture("x86")
                    .setBitness("64")
                    .setModel("")
                    .setMobile(false)
                    .setFullVersion(crVer)
                    .addFormFactor("Desktop")
                    .build()
            }.getOrNull()
            runCatching {
                if (meta != null) {
                    b.setUserAgentOverride(ua, meta)
                } else {
                    b.setUserAgentOverride(ua)
                }
            }
            // Install document-start wide viewport meta so responsive sites render desktop immediately.
            desktopViewportHandler = runCatching {
                b.addDocumentStartJavaScript(DESKTOP_VIEWPORT_JS, setOf("*"))
            }.getOrNull()
            // Sync Chromium's native NavigationEntry flag without letting it skip/duplicate our reload.
            runCatching {
                wc?.navigationController?.setUseDesktopUserAgent(true, false, false)
            }
            runCatching { b.setZoomLevel(computeDesktopZoomLevel()) }
            needsZoomReset = false
            lastDesktopOverrideApplied = true
        } else {
            // Use Chromium's native engineDefault() on mobile tabs (matching v0.6-beta) so
            // Sec-CH-UA, navigator.userAgentData, iframes, and Turnstile/challenge Web Workers
            // stay 100% consistent with zero extra JNI override on every new tab.
            if (lastDesktopOverrideApplied == true) {
                runCatching {
                    b.setUserAgentOverride("", com.cefrium.CefriumUserAgentMetadata.engineDefault())
                }
            }
            runCatching {
                wc?.navigationController?.setUseDesktopUserAgent(false, false, false)
            }
            runCatching { b.setZoomLevel(0.0) }
            needsZoomReset = true
            lastDesktopOverrideApplied = false
        }
    }

    /** Computes Chromium logarithmic zoom (`1.2^z`) so ~1120px desktop layouts fit comfortably on the screen. */
    private fun computeDesktopZoomLevel(): Double {
        val act = attachedActivity?.get() ?: return -5.8
        val dm = act.resources.displayMetrics
        val widthDp = dm.widthPixels / dm.density.coerceAtLeast(1f)
        if (widthDp >= 1024f) return 0.0
        val scale = (widthDp / 1120.0).coerceIn(0.28, 1.0)
        return (kotlin.math.ln(scale) / kotlin.math.ln(1.2)).coerceIn(-6.8, 0.0)
    }

    private fun clearDesktopViewportScript() {
        desktopViewportHandler?.let { runCatching { it.remove() } }
        desktopViewportHandler = null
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
                    if (maxY > 0) lastKnownMaxScrollYPx = maxY
                    val y = currentScrollY(scrollOffsetY)
                    activeDelegate()?.onScrollStarted(this@CohraTabSession, y, maxY)
                }

                override fun onScrollOffsetOrExtentChanged(scrollOffsetY: Int, scrollExtentY: Int) {
                    val maxY = maxScrollY()
                    if (maxY > 0) lastKnownMaxScrollYPx = maxY
                    val y = currentScrollY(scrollOffsetY)
                    // Only treat as real root scroll when the root document actually has room and moved past jitter.
                    // Prevents Reels / YouTube Shorts / inner-div feeds from suppressing fallback bar tracking.
                    if (maxY > 48 && kotlin.math.abs(y - touchDownScrollYPx) > 8) {
                        compositorMovedThisGesture = true
                    }
                    val active = rootScrollActive || runCatching {
                        manager.isScrollInProgress || manager.hasActiveFlingScroll()
                    }.getOrDefault(false)
                    activeDelegate()?.onScrollOffsetChanged(this@CohraTabSession, y, maxY, active)
                }

                override fun onFlingStartGesture(scrollOffsetY: Int, scrollExtentY: Int, isDirectionUp: Boolean) {
                    val maxY = maxScrollY()
                    val y = currentScrollY(scrollOffsetY)
                    if (maxY > 48 && kotlin.math.abs(y - touchDownScrollYPx) > 8) {
                        compositorMovedThisGesture = true
                    }
                    activeDelegate()?.onFlingStarted(this@CohraTabSession, y, maxY)
                }

                override fun onFlingEndGesture(scrollOffsetY: Int, scrollExtentY: Int) {
                    rootScrollActive = false
                    val maxY = maxScrollY()
                    val y = currentScrollY(scrollOffsetY)
                    activeDelegate()?.onScrollEnded(this@CohraTabSession, y, maxY)
                }

                override fun onScrollEnded(scrollOffsetY: Int, scrollExtentY: Int) {
                    rootScrollActive = false
                    val maxY = maxScrollY()
                    val y = currentScrollY(scrollOffsetY)
                    activeDelegate()?.onScrollEnded(this@CohraTabSession, y, maxY)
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
     * while CohraEngineView tracks the real finger pull distance, hold, cancel, and release.
     */
    private fun ensureOverscrollRefreshHandler(wc: WebContents) {
        if (wc === attachedOverscrollWc) return
        if (!CohraEngine.config.pullToRefreshEnabled) return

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
                // Intentionally driven by CohraEngineView's real finger MotionEvent stream so
                // pull-and-hold, slide-back cancel, and deliberate 96.dp threshold never get cut
                // short by Chromium's premature ~26 DIP native release.
            }

            override fun release(status: Int) {
                // Handled by real ACTION_UP in CohraEngineView.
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

    internal fun hasScrollObserver(): Boolean =
        attachedGestureListener != null && attachedWebContents != null

    /** True when the current webpage's root document has enough vertical scroll room to own the bottom bar. */
    internal fun isRootScrollable(minScrollPx: Int = 16): Boolean {
        val cur = currentMaxScrollYPx()
        if (cur > 0) lastKnownMaxScrollYPx = cur
        val effective = if (cur > 0) cur else if (_state.value.isLoading) lastKnownMaxScrollYPx else 0
        return effective >= minScrollPx
    }

    /** Current vertical root document max scroll extent in pixels. */
    internal fun currentMaxScrollYPx(): Int {
        val wc = attachedWebContents ?: return 0
        return runCatching {
            val rc = RenderCoordinates.fromWebContents(wc) ?: return 0
            rc.maxVerticalScrollPixInt.coerceAtLeast(0)
        }.getOrDefault(0)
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
            if (CohraMediaServicePolicy.shouldProtectFromHibernation(
                    isPlayingAudio = runCatching { b.isPlayingAudio }.getOrDefault(false),
                    backgroundAudioEnabled = CohraPreferences.backgroundAudioEnabled.value,
                )
            ) {
                return@runOnMain
            }
            CohraMediaCoordinator.onSessionClosed(this)
            val bytes = runCatching { b.serializeNavigationState() }.getOrNull()
            val url = runCatching { b.url }.getOrNull()?.takeIf { it.isNotBlank() }
                ?: _state.value.url.takeIf { it.isNotBlank() }
            pendingRestore = TabSnapshot(url, bytes)
            lastBackgroundedAtMs = 0L
            clearPopupBridge()
            clearDesktopViewportScript()
            lastDesktopOverrideApplied = null
            needsZoomReset = false
            clearDocStartCosmeticScript()
            CohraDarkWebEngine.onRendererTerminated(sessionId)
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

    /**
     * Chrome-grade IME viewport sizing: resizes only Chromium's [WebContents] viewport while
     * keeping the underlying `SurfaceView` (`ContentViewRenderView`) at its full, fixed height.
     * Eliminates SurfaceFlinger buffer reallocation, black strips, and jitter across all sites.
     */
    internal fun applyViewportImeInset(
        viewportWidthPx: Int,
        viewportHeightPx: Int,
        imeBottomInsetPx: Int,
    ) {
        if (viewportWidthPx <= 0 || viewportHeightPx <= 0) return
        val b = browser ?: return
        val wc = runCatching { webContentsMethod?.invoke(b) as? WebContents }.getOrNull() ?: return
        val effectiveH = (viewportHeightPx - imeBottomInsetPx.coerceAtLeast(0)).coerceAtLeast(1)
        if (viewportWidthPx == lastAppliedViewportW && effectiveH == lastAppliedViewportH) return
        lastAppliedViewportW = viewportWidthPx
        lastAppliedViewportH = effectiveH
        runCatching { wc.setSize(viewportWidthPx, effectiveH) }
    }

    /** Scrolls any focused HTML input/textarea/contenteditable composer cleanly above the keyboard. */
    internal fun scrollFocusedEditableNodeIntoView() {
        val b = browser ?: return
        runCatching {
            val wc = webContentsMethod?.invoke(b) as? WebContents ?: return
            if (wc.isFocusedElementEditable) {
                wc.scrollFocusedEditableNodeIntoView()
            }
        }
    }

    /** Matches Chromium's compositor backdrop to the page/app theme so no black band ever peeks. */
    internal fun setCompositorBackdropColor(argb: Int) {
        if (lastCompositorBgArgb == argb) return
        val b = browser ?: return
        lastCompositorBgArgb = argb
        runCatching {
            val container = b.surfaceContainer
            for (i in 0 until container.childCount) {
                val child = container.getChildAt(i)
                if (child is org.chromium.components.embedder_support.view.ContentViewRenderView) {
                    child.setCompositorBackgroundColor(argb)
                    break
                }
            }
        }
    }

    fun close() {
        runOnMain {
            openerSession = null
            attachedActivity = null
            clearPopupBridge()
            clearDesktopViewportScript()
            lastDesktopOverrideApplied = null
            needsZoomReset = false
            clearDocStartCosmeticScript()
            cancelPendingThemeExtractions()
            detachScrollObserver()
            CohraDarkWebEngine.onSessionClosed(sessionId)
            CohraMediaCoordinator.onSessionClosed(this)
            lastAppliedViewportW = 0
            lastAppliedViewportH = 0
            lastCompositorBgArgb = null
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

        private const val DESKTOP_VIEWPORT_JS = """
            (function() {
              if (window.top !== window) return;
              if (location.protocol !== 'http:' && location.protocol !== 'https:') return;
              function applyViewport() {
                var head = document.head || document.documentElement;
                if (!head) return;
                var m = document.querySelector('meta[name="viewport"]');
                if (!m) {
                  m = document.createElement('meta');
                  m.setAttribute('name', 'viewport');
                  head.appendChild(m);
                }
                m.setAttribute('content', 'width=1120, user-scalable=yes');
              }
              applyViewport();
              document.addEventListener('DOMContentLoaded', applyViewport, { once: true });
            })();
        """

        private val YOUTUBE_AD_CLEANER_JS = """
            (function() {
              if (window.__cohraYtClean) return;
              window.__cohraYtClean = true;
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
                if (document.getElementById('cohra-yt-ad-css')) return;
                const root = document.head || document.documentElement;
                if (!root) return;
                const s = document.createElement('style');
                s.id = 'cohra-yt-ad-css';
                s.textContent = css;
                root.appendChild(s);
              }
              function skipAdIfPlaying() {
                const player = document.querySelector('.html5-video-player.ad-showing, .html5-video-player.ad-interrupting');
                if (!player) return;
                const skipBtn = document.querySelector('.ytp-skip-ad-button,.ytp-ad-skip-button,.ytp-ad-skip-button-modern');
                if (skipBtn) { try { skipBtn.click(); } catch(_) {} }
                const video = player.querySelector('video');
                if (video && isFinite(video.duration) && video.duration > 0) {
                  try { video.muted = true; video.currentTime = video.duration; } catch(_) {}
                }
              }
              if (document.readyState === 'loading') {
                document.addEventListener('DOMContentLoaded', injectStyle, { once: true });
              } else {
                injectStyle();
              }
              // Lightweight 1000ms poll only (zero MutationObserver on subtree:true, zero Shorts lag!).
              setInterval(skipAdIfPlaying, 1000);
            })();
        """.trimIndent()

        private fun buildThemeColorJs(appIsDark: Boolean, metaOnly: Boolean = false): String = """
            (function() {
              try {
                var ctx = null;
                function fastParse(s) {
                  var m = s.match(/^#([0-9a-f]{3}|[0-9a-f]{6})$/i);
                  if (m) {
                    var h = m[1];
                    if (h.length === 3) h = h[0]+h[0]+h[1]+h[1]+h[2]+h[2];
                    return [parseInt(h.slice(0,2),16), parseInt(h.slice(2,4),16), parseInt(h.slice(4,6),16), 1];
                  }
                  m = s.match(/^rgba?\(\s*([\d.]+)[,\s]+([\d.]+)[,\s]+([\d.]+)(?:\s*[,/]\s*([\d.]+))?\s*\)$/i);
                  if (m) return [+m[1], +m[2], +m[3], m[4] === undefined ? 1 : +m[4]];
                  return null;
                }
                function toRgba(cssColor) {
                  if (!cssColor || cssColor === 'transparent' || cssColor === 'initial' || cssColor === 'inherit') return null;
                  var fast = fastParse(cssColor.trim());
                  if (fast) return fast;
                  if (!ctx) {
                    var c = document.createElement('canvas');
                    c.width = 1; c.height = 1;
                    ctx = c.getContext('2d');
                  }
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
                if (${if (metaOnly) "true" else "false"}) return '';
                var base = effectiveBase();
                var vw = window.innerWidth || document.documentElement.clientWidth || 360;
                // Sample below the default 8px body margin so classic table-header layouts
                // report their actual top header color instead of the page background margin.
                var samples = [
                  [vw * 0.08, 12],
                  [vw * 0.30, 12],
                  [vw * 0.50, 12],
                  [vw * 0.70, 12],
                  [vw * 0.92, 12],
                  [vw * 0.50, 20]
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
