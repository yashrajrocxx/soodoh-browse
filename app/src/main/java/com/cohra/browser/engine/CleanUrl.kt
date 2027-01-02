package com.cohra.browser.engine

import android.net.Uri
import java.net.URLEncoder

private val TRACKING_PARAMS = setOf(
    "fbclid", "gclid", "dclid", "msclkid", "yclid", "twclid", "igshid",
    "si", "mc_eid", "mc_cid", "mkt_tok", "ref_src", "ref_url", "_hsenc", "_hsmi",
)

/**
 * Strips common analytics and tracking query parameters (utm_*, fbclid, gclid, si, etc.).
 */
fun stripTrackingParams(rawUrl: String): String {
    return runCatching {
        val uri = Uri.parse(rawUrl)
        val scheme = uri.scheme?.lowercase() ?: return rawUrl
        if (scheme != "http" && scheme != "https") return rawUrl
        val names = uri.queryParameterNames
        if (names.isEmpty()) return rawUrl
        val hasTracking = names.any { it.startsWith("utm_", ignoreCase = true) || it.lowercase() in TRACKING_PARAMS }
        if (!hasTracking) return rawUrl

        val builder = uri.buildUpon().clearQuery()
        for (name in names) {
            if (!name.startsWith("utm_", ignoreCase = true) && name.lowercase() !in TRACKING_PARAMS) {
                for (value in uri.getQueryParameters(name)) {
                    builder.appendQueryParameter(name, value)
                }
            }
        }
        builder.build().toString()
    }.getOrDefault(rawUrl)
}

fun extractCleanHost(rawUrl: String): String {
    if (rawUrl.isBlank() || rawUrl.startsWith("cohra://") || rawUrl.startsWith("cohra://")) return ""
    return runCatching {
        val host = Uri.parse(
            if (rawUrl.contains("://")) rawUrl else "https://$rawUrl",
        ).host ?: rawUrl
        host.removePrefix("www.").removePrefix("m.").ifBlank { rawUrl }
    }.getOrDefault(
        rawUrl.removePrefix("https://").removePrefix("http://").removePrefix("www.").substringBefore("/"),
    )
}

/**
 * Normalizes an HTTP(S) URL or hostname into a stable per-site preference key
 * (lowercase host with mobile/www prefixes removed, e.g. `m.example.com` and
 * `www.example.com` both map to `example.com`; `en.m.wikipedia.org` maps to `en.wikipedia.org`).
 * Returns an empty string for internal/non-web URLs.
 */
fun desktopSiteKey(rawUrl: String): String {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty()) return ""
    if (trimmed.startsWith("cohra://", ignoreCase = true) ||
        trimmed.startsWith("cohra://", ignoreCase = true) ||
        trimmed.startsWith("about:", ignoreCase = true) ||
        trimmed.startsWith("chrome-extension://", ignoreCase = true) ||
        trimmed.startsWith("chrome://", ignoreCase = true) ||
        trimmed.startsWith("data:", ignoreCase = true) ||
        trimmed.startsWith("blob:", ignoreCase = true) ||
        trimmed.startsWith("file://", ignoreCase = true)
    ) {
        return ""
    }
    return runCatching {
        val parsed = Uri.parse(if (trimmed.contains("://")) trimmed else "https://$trimmed")
        val scheme = parsed.scheme?.lowercase()
        if (scheme != null && scheme != "http" && scheme != "https") return ""
        var host = parsed.host?.lowercase()?.trim()?.trimEnd('.').orEmpty()
        if (host.isEmpty()) return ""
        host = when {
            host.startsWith("www.") && host.count { it == '.' } >= 2 -> host.substring(4)
            host.startsWith("m.") && host.count { it == '.' } >= 2 -> host.substring(2)
            host.startsWith("mobile.") && host.count { it == '.' } >= 2 -> host.substring(7)
            else -> host
        }
        val mIdx = host.indexOf(".m.")
        if (mIdx > 0 && host.substring(mIdx + 3).contains('.')) {
            host = host.substring(0, mIdx) + "." + host.substring(mIdx + 3)
        }
        host
    }.getOrDefault("")
}

/**
 * Rewrites a mobile-subdomain HTTP(S) host to its desktop counterpart when the user
 * explicitly switches a page to Desktop mode. Never rewrites query parameters or
 * non-mobile hosts.
 */
fun desktopRewriteUrl(rawUrl: String): String {
    val uri = runCatching { Uri.parse(rawUrl) }.getOrNull() ?: return rawUrl
    val scheme = uri.scheme?.lowercase() ?: return rawUrl
    if (scheme != "http" && scheme != "https") return rawUrl
    if (!uri.userInfo.isNullOrEmpty()) return rawUrl
    val host = uri.host ?: return rawUrl
    val lower = host.lowercase()
    val newHost = when {
        lower.startsWith("m.") && lower.count { it == '.' } >= 2 ->
            "www." + host.substring(2)
        lower.startsWith("mobile.") && lower.count { it == '.' } >= 2 ->
            host.substring(7)
        else -> {
            val mIdx = lower.indexOf(".m.")
            if (mIdx > 0 && lower.substring(mIdx + 3).contains('.')) {
                host.substring(0, mIdx) + "." + host.substring(mIdx + 3)
            } else {
                host
            }
        }
    }
    if (newHost == host) return rawUrl
    return uri.buildUpon()
        .encodedAuthority(if (uri.port >= 0) "$newHost:${uri.port}" else newHost)
        .build()
        .toString()
}

fun normalizeNavigableUrl(raw: String): String {
    val trimmed = raw.trim()
    val internal = com.cohra.browser.engine.CohraContentServer.resolveInternalUrl(trimmed)
    return when {
        internal != null -> internal
        trimmed.startsWith("http://") ||
            trimmed.startsWith("https://") ||
            trimmed.startsWith("chrome-extension://", ignoreCase = true) -> trimmed
        else -> "https://$trimmed"
    }
}

fun isLikelyUrl(input: String): Boolean {
    val t = input.trim()
    if (t.isEmpty() || t.contains(" ")) return false
    if (t.startsWith("http://") ||
        t.startsWith("https://") ||
        t.startsWith("cohra://", ignoreCase = true) ||
        t.startsWith("cohra://", ignoreCase = true) ||
        t.startsWith("chrome-extension://", ignoreCase = true)
    ) return true
    return t.contains(".") && t.length >= 4 && !t.startsWith(".") && !t.endsWith(".")
}

fun encodeQueryParam(q: String): String =
    runCatching { URLEncoder.encode(q, "UTF-8") }.getOrDefault(q.replace(' ', '+'))
