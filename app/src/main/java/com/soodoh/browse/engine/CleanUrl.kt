package com.soodoh.browse.engine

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
    if (rawUrl.isBlank() || rawUrl.startsWith("soodoh://")) return ""
    return runCatching {
        val host = Uri.parse(
            if (rawUrl.contains("://")) rawUrl else "https://$rawUrl",
        ).host ?: rawUrl
        host.removePrefix("www.").removePrefix("m.").ifBlank { rawUrl }
    }.getOrDefault(
        rawUrl.removePrefix("https://").removePrefix("http://").removePrefix("www.").substringBefore("/"),
    )
}

fun normalizeNavigableUrl(raw: String): String {
    val trimmed = raw.trim()
    val internal = com.soodoh.browse.engine.SoodohContentServer.resolveInternalUrl(trimmed)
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
        t.startsWith("soodoh://", ignoreCase = true) ||
        t.startsWith("chrome-extension://", ignoreCase = true)
    ) return true
    return t.contains(".") && t.length >= 4 && !t.startsWith(".") && !t.endsWith(".")
}

fun encodeQueryParam(q: String): String =
    runCatching { URLEncoder.encode(q, "UTF-8") }.getOrDefault(q.replace(' ', '+'))
