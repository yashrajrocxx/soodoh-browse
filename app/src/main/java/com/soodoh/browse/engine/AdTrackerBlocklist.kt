package com.soodoh.browse.engine

import android.net.Uri

/**
 * Lightweight built-in ad & tracker domain blocklist evaluated inside
 * WebViewClient.shouldInterceptRequest when Block Ads & Trackers is enabled.
 */
object AdTrackerBlocklist {
    private val BLOCKED_HOSTS = setOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "google-analytics.com",
        "googletagmanager.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "facebook.net",
        "connect.facebook.net",
        "analytics.tiktok.com",
        "ads-twitter.com",
        "static.ads-twitter.com",
        "bat.bing.com",
        "scorecardresearch.com",
        "quantserve.com",
        "taboola.com",
        "outbrain.com",
        "criteo.com",
        "criteo.net",
        "pubmatic.com",
        "rubiconproject.com",
        "adnxs.com",
        "openx.net",
        "casalemedia.com",
        "moatads.com",
        "hotjar.com",
        "mixpanel.com",
        "segment.io",
        "segment.com",
        "amplitude.com",
        "fullstory.com",
        "sentry.io",
        "amazon-adsystem.com",
        "media.net",
        "serving-sys.com",
        "demdex.net",
        "omtrdc.net",
        "2mdn.net",
        "adroll.com",
        "chartbeat.com",
        "newrelic.com",
        "nr-data.net",
    )

    fun isBlocked(uri: Uri?): Boolean {
        val host = uri?.host?.lowercase()?.removePrefix("www.") ?: return false
        return isBlockedHost(host)
    }

    /** Fast string-only host check for Chromium's network thread (avoids full Uri allocation). */
    fun isBlockedUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrEmpty()) return false
        val schemeEnd = rawUrl.indexOf("://")
        val hostStart = if (schemeEnd >= 0) schemeEnd + 3 else 0
        if (hostStart >= rawUrl.length) return false
        var hostEnd = rawUrl.length
        for (i in hostStart until rawUrl.length) {
            val c = rawUrl[i]
            if (c == '/' || c == '?' || c == '#' || c == ':') {
                hostEnd = i
                break
            }
        }
        if (hostEnd <= hostStart) return false
        val rawHost = rawUrl.substring(hostStart, hostEnd).lowercase()
        val host = if (rawHost.startsWith("www.")) rawHost.substring(4) else rawHost
        return isBlockedHost(host)
    }

    private fun isBlockedHost(host: String): Boolean {
        if (host in BLOCKED_HOSTS) return true
        // Match subdomains (e.g., stats.g.doubleclick.net)
        var dot = host.indexOf('.')
        while (dot >= 0 && dot < host.lastIndex) {
            val parent = host.substring(dot + 1)
            if (parent in BLOCKED_HOSTS) return true
            dot = host.indexOf('.', dot + 1)
        }
        return false
    }
}
