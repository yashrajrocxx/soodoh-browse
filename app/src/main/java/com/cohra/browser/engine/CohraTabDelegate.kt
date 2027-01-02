package com.cohra.browser.engine

import com.cefrium.CefriumBrowser
import com.cefrium.CefriumContextMenu
import com.cefrium.CefriumJsDialogType
import com.cefrium.CefriumPermissionRequest
import com.cefrium.CefriumSslError

sealed interface DownloadEvent {
    data class Started(
        val id: Int,
        val fileName: String,
        val url: String?,
        val totalBytes: Long = 0L,
    ) : DownloadEvent

    data class Progress(
        val id: Int,
        val fileName: String,
        val url: String?,
        val receivedBytes: Long,
        val totalBytes: Long,
        val percentComplete: Int,
    ) : DownloadEvent

    data class Completed(
        val id: Int,
        val fileName: String,
        val url: String?,
        val destinationPath: String,
        val totalBytes: Long = 0L,
    ) : DownloadEvent

    data class Canceled(
        val id: Int,
        val fileName: String,
        val url: String?,
    ) : DownloadEvent

    data class Failed(
        val id: Int,
        val fileName: String,
        val url: String?,
        val reason: String,
    ) : DownloadEvent
}

/**
 * UI-facing delegate hooks for [CohraTabSession].
 * Attach per-tab via `session.delegate` or globally via `CohraEngine.defaultTabDelegate`.
 * All methods have safe defaults when no UI is attached yet.
 */
interface CohraTabDelegate {
    /** Site permission request (camera, mic, geolocation, notifications, etc.). Default: deny. */
    fun onPermissionRequest(session: CohraTabSession, request: CefriumPermissionRequest) {
        request.deny()
    }

    /** A pending permission request was canceled because the page navigated away. */
    fun onPermissionRequestCanceled(session: CohraTabSession, request: CefriumPermissionRequest) = Unit

    /** JavaScript alert / confirm / prompt dialog. Default: dismiss safely. */
    fun onJsDialog(
        session: CohraTabSession,
        type: CefriumJsDialogType,
        message: String,
        defaultPrompt: String,
        callback: CefriumBrowser.JsDialogCallback,
    ) {
        callback.continueDialog(false, "")
    }

    /** JavaScript `beforeunload` confirmation. Default: leave without blocking. */
    fun onBeforeUnloadDialog(
        session: CohraTabSession,
        message: String,
        isReload: Boolean,
        callback: CefriumBrowser.JsDialogCallback,
    ): Boolean = false

    /** TLS/SSL certificate error with full X.509 chain. Default: block unsafe connection. */
    fun onSslError(
        session: CohraTabSession,
        error: CefriumSslError,
        callback: CefriumBrowser.SslErrorCallback,
    ) {
        onSslError(session, error.url.orEmpty(), error.errorCode, callback)
    }

    /** Legacy TLS/SSL certificate error hook. Default: cancel. */
    fun onSslError(
        session: CohraTabSession,
        url: String,
        errorCode: Int,
        callback: CefriumBrowser.SslErrorCallback,
    ) {
        callback.cancel()
    }

    /**
     * Rich context menu callback from [com.cefrium.CefriumChromeClient.onContextMenu].
     * Return `true` if handled (UI must call either `item.execute()` or `menu.cancel()`).
     */
    fun onContextMenuRequest(session: CohraTabSession, menu: CefriumContextMenu): Boolean {
        val link = menu.linkUrl.orEmpty()
        val src = menu.sourceUrl.orEmpty()
        if (link.isNotBlank() || src.isNotBlank()) {
            onContextMenu(session, link, src)
            menu.cancel()
            return true
        }
        return false
    }

    /** Simplified long-press context menu on a link or media element. */
    fun onContextMenu(session: CohraTabSession, linkUrl: String, srcUrl: String) = Unit

    /**
     * Request to open a new window/tab (`target="_blank"` or `window.open`).
     * Override this variant to adopt the engine-created [popupBrowser] directly so
     * `window.opener` and redirect/sign-in flows stay intact without double-loading.
     */
    fun onCreateWindowPopup(
        session: CohraTabSession,
        popupBrowser: CefriumBrowser,
        targetUrl: String,
        userGesture: Boolean,
    ): Boolean = false

    /**
     * Request to open a new window/tab (`target="_blank"` or `window.open`).
     * Return `true` if the UI opened a new tab; `false` falls back to loading in [session].
     */
    fun onCreateWindow(session: CohraTabSession, targetUrl: String, userGesture: Boolean): Boolean = false

    /** A popup tab requested `window.close()`. [popupBrowser] is the closing child browser, never [session]'s opener browser. */
    fun onCloseWindow(session: CohraTabSession, popupBrowser: CefriumBrowser) = Unit

    /** Download lifecycle callback for UI progress rows / snackbars. */
    fun onDownloadEvent(session: CohraTabSession, event: DownloadEvent) = Unit

    /** Find-in-Page result: activeMatch is 1-based (0 when no matches). */
    fun onFindResult(session: CohraTabSession, activeMatchOrdinal: Int, totalMatches: Int) = Unit

    /** Page theme-color extracted cleanly for adaptive status/tab bar chrome. */
    fun onThemeColorChanged(session: CohraTabSession, colorArgb: Int?) = Unit

    /** Candidate favicon URLs reported by Chromium (best first). */
    fun onFaviconUrlsChanged(session: CohraTabSession, urls: List<String>) = Unit

    /** HTML5 / video fullscreen state changed. */
    fun onFullscreenChanged(session: CohraTabSession, fullscreen: Boolean) = Unit

    /** Effective per-site desktop/mobile mode changed during navigation or toggle. */
    fun onDesktopModeChanged(session: CohraTabSession, desktopMode: Boolean) = Unit

    /** Chromium compositor root scroll started. */
    fun onScrollStarted(session: CohraTabSession, scrollY: Int, maxScrollY: Int) = Unit

    /** Chromium compositor root scroll offset changed (drag, fling, or programmatic). */
    fun onScrollOffsetChanged(session: CohraTabSession, scrollY: Int, maxScrollY: Int, activeGesture: Boolean) = Unit

    /** Chromium compositor fling gesture began. */
    fun onFlingStarted(session: CohraTabSession, scrollY: Int, maxScrollY: Int) = Unit

    /** Chromium compositor scroll or fling gesture ended (snap trigger). */
    fun onScrollEnded(session: CohraTabSession, scrollY: Int, maxScrollY: Int) = Unit
}
