package com.soodoh.browse.engine

import com.cefrium.CefriumBrowser
import com.cefrium.CefriumJsDialogType
import com.cefrium.CefriumPermissionRequest

sealed interface DownloadEvent {
    data class Started(val fileName: String, val url: String?) : DownloadEvent
    data class Completed(val fileName: String, val destinationPath: String) : DownloadEvent
    data class Failed(val fileName: String, val reason: String) : DownloadEvent
}

/**
 * UI-facing delegate hooks for [SoodohTabSession].
 * Attach per-tab via `session.delegate` or globally via `SoodohEngine.defaultTabDelegate`.
 * All methods have safe defaults when no UI is attached yet.
 */
interface SoodohTabDelegate {
    /** Site permission request (camera, mic, geolocation, notifications, etc.). Default: deny. */
    fun onPermissionRequest(session: SoodohTabSession, request: CefriumPermissionRequest) {
        request.deny()
    }

    /** JavaScript alert / confirm / prompt dialog. Default: dismiss safely. */
    fun onJsDialog(
        session: SoodohTabSession,
        type: CefriumJsDialogType,
        message: String,
        defaultPrompt: String,
        callback: CefriumBrowser.JsDialogCallback,
    ) {
        callback.continueDialog(false, "")
    }

    /** TLS/SSL certificate error. Default: block unsafe connection. */
    fun onSslError(
        session: SoodohTabSession,
        url: String,
        errorCode: Int,
        callback: CefriumBrowser.SslErrorCallback,
    ) {
        callback.cancel()
    }

    /** Long-press context menu on a link or media element. */
    fun onContextMenu(session: SoodohTabSession, linkUrl: String, srcUrl: String) = Unit

    /**
     * Request to open a new window/tab (`target="_blank"` or `window.open`).
     * Return `true` if the UI opened a new tab; `false` falls back to loading in [session].
     */
    fun onCreateWindow(session: SoodohTabSession, targetUrl: String, userGesture: Boolean): Boolean = false

    /** Download lifecycle callback for UI snackbars/notifications. */
    fun onDownloadEvent(session: SoodohTabSession, event: DownloadEvent) = Unit
}
