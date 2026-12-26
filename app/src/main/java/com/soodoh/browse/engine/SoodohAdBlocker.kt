package com.soodoh.browse.engine

import com.cefrium.CefriumBrowser

/**
 * Pluggable network-thread ad & tracker blocker seam.
 *
 * Currently backed by [AdBlockFilterManager] (native Rust `adblock-rust` engine).
 * [TempHostAdBlocker] remains available as a lightweight fallback.
 */
interface SoodohAdBlocker {
    /** Called synchronously on Chromium's network thread. Must be lock-free and fast. */
    fun shouldBlock(request: CefriumBrowser.ResourceRequest): Boolean

    /** Optional hook when a request is filtered (either by Cefrium lists or this blocker). */
    fun onRequestFiltered(url: String, method: String, blocked: Boolean) = Unit
}

/**
 * Lightweight fallback host-based ad/tracker blocker used if the native Rust library is unavailable.
 */
object TempHostAdBlocker : SoodohAdBlocker {
    override fun shouldBlock(request: CefriumBrowser.ResourceRequest): Boolean {
        if (request.getType() == com.cefrium.CefriumResourceType.MAIN_FRAME) return false
        return AdTrackerBlocklist.isBlockedUrl(request.url)
    }
}
