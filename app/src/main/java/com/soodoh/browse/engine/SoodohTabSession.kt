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
import com.cefrium.CefriumDownloadClient
import com.cefrium.CefriumFileChooserCallback
import com.cefrium.CefriumFileChooserParams
import com.cefrium.CefriumJsDialogType
import com.cefrium.CefriumLoadError
import com.cefrium.CefriumNavigationClient
import com.cefrium.CefriumNavigationRequest
import com.cefrium.CefriumPermissionRequest
import com.cefrium.CefriumRendererTerminationStatus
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
)

data class TabSnapshot(
    val url: String?,
    val navStateBytes: ByteArray?,
)

/**
 * Pure Chromium tab session backed by [CefriumBrowser].
 * Lazily allocates the native browser on first attach, queues navigation made beforehand,
 * resolves external app intents, saves downloads into the public Downloads directory,
 * auto-recovers from renderer OOM/crashes, and supports lossless hibernation/restore.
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

    /** Tracks staged temp download paths that must be moved into MediaStore.Downloads on completion. */
    private val stagedDownloads = ConcurrentHashMap<String, String>()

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
        b.setAdBlockEnabled(SoodohPreferences.adBlockEnabled.value)
        b.setDarkMode(darkMode)
        b.setJavaScriptEnabled(true)
        b.setPullToRefreshEnabled(cfg.pullToRefreshEnabled)
        b.setPinchToZoomEnabled(cfg.pinchToZoomEnabled)
        b.setMediaPlaybackRequiresUserGesture(cfg.mediaPlaybackRequiresUserGesture)
        b.setMediaSessionEnabled(true)
        b.setBackgroundMediaAllowed(true)

        if (_state.value.desktopMode) {
            b.setUserAgentOverride(DESKTOP_USER_AGENT)
        }

        wireClients(b)

        _state.update { it.copy(isHibernated = false, lastError = null) }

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

    private fun handleExternalIntent(browser: CefriumBrowser, url: String): Boolean {
        val scheme = Uri.parse(url).scheme?.lowercase() ?: return false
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
                }

                override fun onLoadStart(browser: CefriumBrowser, url: String) {
                    _state.update { it.copy(url = url, isLoading = true, lastError = null) }
                }

                override fun onLoadingStateChanged(
                    browser: CefriumBrowser,
                    isLoading: Boolean,
                    canGoBack: Boolean,
                    canGoForward: Boolean,
                ) {
                    _state.update {
                        it.copy(
                            isLoading = isLoading,
                            canGoBack = canGoBack,
                            canGoForward = canGoForward,
                            blockedCount = runCatching { browser.blockedCount }.getOrDefault(it.blockedCount),
                        )
                    }
                }

                override fun onProgressChanged(browser: CefriumBrowser, progress: Int) {
                    _state.update { it.copy(progress = progress.coerceIn(0, 100)) }
                }

                override fun onLoadError(browser: CefriumBrowser, error: CefriumLoadError) {
                    _state.update { it.copy(isLoading = false, lastError = error.toString()) }
                }

                override fun onRenderProcessTerminated(
                    browser: CefriumBrowser,
                    status: CefriumRendererTerminationStatus,
                    errorCode: Int,
                ) {
                    if (!isForeground) {
                        // Background tab renderer was reaped (e.g. Android OOM killer):
                        // hibernate cleanly so it restores automatically when focused.
                        hibernate()
                        SoodohEngine.reapIdleRenderers()
                        return
                    }

                    val now = SystemClock.elapsedRealtime()
                    if (now - lastAutoRecoveryAtMs > CRASH_RECOVERY_COOLDOWN_MS) {
                        lastAutoRecoveryAtMs = now
                        _state.update { it.copy(isLoading = true, lastError = null) }
                        runOnMain { browser.reload() }
                    } else {
                        _state.update {
                            it.copy(isLoading = false, lastError = "Renderer terminated: $status ($errorCode)")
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

                override fun onFullscreenChanged(browser: CefriumBrowser, fullscreen: Boolean) {
                    _state.update { it.copy(isFullscreen = fullscreen) }
                }

                override fun onFindResult(
                    browser: CefriumBrowser,
                    activeMatchOrdinal: Int,
                    numberOfMatches: Int,
                ) = Unit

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

                override fun onShowFileChooser(
                    browser: CefriumBrowser,
                    params: CefriumFileChooserParams,
                    callback: CefriumFileChooserCallback,
                ): Boolean = false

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

                override fun onCreateWindow(
                    browser: CefriumBrowser,
                    popupBrowser: CefriumBrowser,
                    targetUrl: String,
                    userGesture: Boolean,
                ): Boolean {
                    if (targetUrl.isBlank()) return true
                    val handled = activeDelegate()?.onCreateWindow(this@SoodohTabSession, targetUrl, userGesture) == true
                    if (!handled) {
                        runOnMain { b.loadUrl(targetUrl) }
                    }
                    return true
                }
            },
        )

        @Suppress("DEPRECATION")
        b.setSslErrorHandler { url, errorCode, callback ->
            val d = activeDelegate()
            if (d != null) {
                runOnMain { d.onSslError(this@SoodohTabSession, url, errorCode, callback) }
            } else {
                callback.cancel()
            }
        }

        @Suppress("DEPRECATION")
        b.setOnContextMenuListener { linkUrl, srcUrl ->
            activeDelegate()?.let { d ->
                runOnMain { d.onContextMenu(this@SoodohTabSession, linkUrl, srcUrl) }
            }
        }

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

                    val publicDownloads =
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                    val directWritable =
                        (publicDownloads.exists() || publicDownloads.mkdirs()) && publicDownloads.canWrite()

                    val dest = if (directWritable) {
                        uniqueFile(publicDownloads, safeName)
                    } else {
                        // Stage only during transfer, then move straight into MediaStore.Downloads
                        // (public /sdcard/Download) and delete temp file on completion.
                        val stageDir = File(act?.cacheDir ?: return callback.cancel(), "dl_stage").apply { mkdirs() }
                        val staged = uniqueFile(stageDir, safeName)
                        stagedDownloads[staged.absolutePath] = safeName
                        staged
                    }

                    callback.allow(dest.absolutePath)
                    runOnMain {
                        val d = activeDelegate()
                        if (d != null) {
                            d.onDownloadEvent(this@SoodohTabSession, DownloadEvent.Started(safeName, item.url))
                        } else {
                            act?.let { Toast.makeText(it, "Downloading $safeName", Toast.LENGTH_SHORT).show() }
                        }
                    }
                }

                override fun onDownloadUpdated(browser: CefriumBrowser, item: CefriumBrowser.DownloadItem) {
                    if (!item.isComplete) return
                    val act = attachedActivity?.get()
                    val fullPath = item.fullPath ?: return
                    val stagedName = stagedDownloads.remove(fullPath)

                    if (stagedName != null && act != null) {
                        val appCtx = act.applicationContext
                        SoodohEngine.ioScope.launch {
                            val published = moveStagedFileToPublicDownloads(appCtx, File(fullPath), stagedName)
                            runOnMain {
                                val d = activeDelegate()
                                if (published != null) {
                                    if (d != null) {
                                        d.onDownloadEvent(
                                            this@SoodohTabSession,
                                            DownloadEvent.Completed(stagedName, published),
                                        )
                                    } else {
                                        attachedActivity?.get()?.let {
                                            Toast.makeText(it, "Downloaded $stagedName", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                } else {
                                    d?.onDownloadEvent(
                                        this@SoodohTabSession,
                                        DownloadEvent.Failed(stagedName, "Could not save to Downloads"),
                                    )
                                }
                            }
                        }
                    } else {
                        val fileName = item.suggestedName ?: File(fullPath).name
                        act?.applicationContext?.let { ctx ->
                            MediaScannerConnection.scanFile(ctx, arrayOf(fullPath), null, null)
                        }
                        runOnMain {
                            val d = activeDelegate()
                            if (d != null) {
                                d.onDownloadEvent(this@SoodohTabSession, DownloadEvent.Completed(fileName, fullPath))
                            } else {
                                act?.let { Toast.makeText(it, "Downloaded $fileName", Toast.LENGTH_SHORT).show() }
                            }
                        }
                    }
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
        _state.update { it.copy(url = target) }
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

    fun reload() = runOnMain { browser?.reload() }

    fun stopLoading() = runOnMain { browser?.stopLoading() }

    fun goBack(): Boolean {
        val b = browser ?: return false
        return if (b.canGoBack()) {
            runOnMain { b.goBack() }
            true
        } else {
            false
        }
    }

    fun goForward(): Boolean {
        val b = browser ?: return false
        return if (b.canGoForward()) {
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
        runOnMain { browser?.setAdBlockEnabled(enabled) }
    }

    internal fun applyDarkMode(enabled: Boolean) {
        val cfg = SoodohEngine.config
        runOnMain {
            browser?.setDarkMode(enabled)
            browser?.setBackgroundColor(if (enabled) cfg.darkSurfaceColor else cfg.lightSurfaceColor)
        }
    }

    internal fun applyDesktopMode(enabled: Boolean, reload: Boolean = true) {
        _state.update { it.copy(desktopMode = enabled) }
        runOnMain {
            browser?.setUserAgentOverride(if (enabled) DESKTOP_USER_AGENT else "")
            if (reload) browser?.reload()
        }
    }

    internal fun hibernate() {
        runOnMain {
            val b = browser ?: return@runOnMain
            if (runCatching { b.isPlayingAudio }.getOrDefault(false)) return@runOnMain
            val bytes = runCatching { b.serializeNavigationState() }.getOrNull()
            val url = runCatching { b.url }.getOrNull()?.takeIf { it.isNotBlank() }
                ?: _state.value.url.takeIf { it.isNotBlank() }
            pendingRestore = TabSnapshot(url, bytes)
            lastBackgroundedAtMs = 0L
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
            runCatching { browser?.close() }
            browser = null
            lastBackgroundedAtMs = 0L
            isForeground = false
        }
    }

    companion object {
        private const val CRASH_RECOVERY_COOLDOWN_MS = 10_000L

        private val INTERNAL_WEB_SCHEMES = setOf(
            "http",
            "https",
            "about",
            "data",
            "blob",
            "file",
            "javascript",
            "chrome",
            "devtools",
            "view-source",
        )

        private const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/158.0.0.0 Safari/537.36"
    }
}
