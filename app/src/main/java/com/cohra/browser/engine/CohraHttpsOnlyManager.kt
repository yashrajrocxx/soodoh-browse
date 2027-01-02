package com.cohra.browser.engine

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.net.URI

@Immutable
data class PendingHttpsUpgrade(
    val originalHttpUrl: String,
    val upgradedHttpsUrl: String,
    val host: String,
    val isPrivate: Boolean,
)

/**
 * Pure JVM-testable HTTPS-Only policy & session-bypass coordinator.
 *
 * - Upgrades eligible `http://` main-frame navigations to `https://`.
 * - Never upgrades loopback (`localhost`, `127.0.0.0/8`, `[::1]`), RFC1918 LAN IPs
 *   (`10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`), link-local (`169.254.0.0/16`),
 *   or `.local` / `.lan` / `.internal` hostnames.
 * - Keeps normal and Private session bypass sets strictly separated in memory (never persisted).
 */
class HttpsOnlyPolicy {
    private val normalBypassHosts = LinkedHashSet<String>()
    private val privateBypassHosts = LinkedHashSet<String>()
    private val pendingByTab = LinkedHashMap<String, PendingHttpsUpgrade>()

    @Synchronized
    fun maybeUpgradeUrl(url: String, enabled: Boolean, isPrivate: Boolean): String? {
        if (!enabled) return null
        val trimmed = url.trim()
        if (!trimmed.startsWith("http://", ignoreCase = true)) return null
        val host = extractHost(trimmed)
        if (host.isEmpty() || isExcludedHost(host)) return null
        if (isHostBypassed(host, isPrivate)) return null
        return "https://" + trimmed.substring(7)
    }

    @Synchronized
    fun recordPendingUpgrade(tabId: String, originalHttpUrl: String, upgradedHttpsUrl: String, isPrivate: Boolean) {
        val host = extractHost(originalHttpUrl)
        if (host.isEmpty()) return
        pendingByTab[tabId] = PendingHttpsUpgrade(
            originalHttpUrl = originalHttpUrl,
            upgradedHttpsUrl = upgradedHttpsUrl,
            host = host,
            isPrivate = isPrivate,
        )
    }

    @Synchronized
    fun getPendingUpgrade(tabId: String): PendingHttpsUpgrade? = pendingByTab[tabId]

    @Synchronized
    fun consumePendingIfMatches(tabId: String, failedUrl: String): PendingHttpsUpgrade? {
        val pending = pendingByTab[tabId] ?: return null
        val failedHost = extractHost(failedUrl)
        val matches = failedUrl.equals(pending.upgradedHttpsUrl, ignoreCase = true) ||
            (failedUrl.startsWith("https://", ignoreCase = true) && failedHost == pending.host)
        if (!matches) return null
        pendingByTab.remove(tabId)
        return pending
    }

    @Synchronized
    fun clearPendingUpgrade(tabId: String) {
        pendingByTab.remove(tabId)
    }

    @Synchronized
    fun bypassHost(hostOrUrl: String, isPrivate: Boolean) {
        val host = extractHost(hostOrUrl)
        if (host.isEmpty()) return
        if (isPrivate) {
            privateBypassHosts.add(host)
        } else {
            normalBypassHosts.add(host)
        }
    }

    @Synchronized
    fun isHostBypassed(hostOrUrl: String, isPrivate: Boolean): Boolean {
        val host = extractHost(hostOrUrl)
        if (host.isEmpty()) return false
        return if (isPrivate) host in privateBypassHosts else host in normalBypassHosts
    }

    @Synchronized
    fun clearPrivateSession() {
        privateBypassHosts.clear()
        val it = pendingByTab.entries.iterator()
        while (it.hasNext()) {
            if (it.next().value.isPrivate) it.remove()
        }
    }

    companion object {
        private val EXCLUDED_SUFFIXES = listOf(".local", ".lan", ".internal", ".home.arpa")

        fun extractHost(urlOrHost: String): String {
            val trimmed = urlOrHost.trim()
            if (trimmed.isEmpty()) return ""
            val host = runCatching {
                val uri = if (trimmed.contains("://")) URI(trimmed) else URI("http://$trimmed")
                uri.host
            }.getOrNull()
            if (!host.isNullOrBlank()) {
                return host.lowercase().trim('[', ']').trimEnd('.')
            }
            val afterScheme = trimmed.substringAfter("://", trimmed)
            val authority = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
                .substringAfterLast('@')
            val rawHost = if (authority.startsWith("[")) {
                authority.substringAfter('[').substringBefore(']')
            } else {
                authority.substringBefore(':')
            }
            return rawHost.lowercase().trimEnd('.')
        }

        fun isExcludedHost(rawHost: String): Boolean {
            val host = rawHost.lowercase().trim('[', ']').trimEnd('.')
            if (host.isEmpty()) return true
            if (host == "localhost" || host == "::1" || host == "0:0:0:0:0:0:0:1") return true
            if (EXCLUDED_SUFFIXES.any { host.endsWith(it) }) return true
            // Single-label intranet hostnames without dots (e.g. "router", "nas")
            if (!host.contains('.') && !host.contains(':')) return true
            // IPv4 private / loopback / link-local ranges
            val octets = host.split('.')
            if (octets.size == 4 && octets.all { it.toIntOrNull() in 0..255 }) {
                val a = octets[0].toInt()
                val b = octets[1].toInt()
                if (a == 127) return true // 127.0.0.0/8 loopback
                if (a == 10) return true // 10.0.0.0/8 RFC1918
                if (a == 172 && b in 16..31) return true // 172.16.0.0/12 RFC1918
                if (a == 192 && b == 168) return true // 192.168.0.0/16 RFC1918
                if (a == 169 && b == 254) return true // 169.254.0.0/16 link-local
                if (a == 0) return true
            }
            // IPv6 link-local (fe80::/10) or unique local (fc00::/7)
            if (host.contains(':')) {
                if (host.startsWith("fe80:") || host.startsWith("fc") || host.startsWith("fd")) {
                    return true
                }
            }
            return false
        }
    }
}

object CohraHttpsOnlyManager {
    private val policy = HttpsOnlyPolicy()

    private val _fallbacksByTab = MutableStateFlow<Map<String, PendingHttpsUpgrade>>(emptyMap())
    val fallbacksByTab: StateFlow<Map<String, PendingHttpsUpgrade>> = _fallbacksByTab.asStateFlow()

    fun maybeUpgradeUrl(url: String, isPrivate: Boolean): String? =
        policy.maybeUpgradeUrl(url, enabled = CohraPreferences.httpsOnlyEnabled.value, isPrivate = isPrivate)

    fun recordPendingUpgrade(tabId: String, originalHttpUrl: String, upgradedHttpsUrl: String, isPrivate: Boolean) {
        policy.recordPendingUpgrade(tabId, originalHttpUrl, upgradedHttpsUrl, isPrivate)
    }

    fun onNavigationCommitted(tabId: String, committedUrl: String) {
        val pending = policy.getPendingUpgrade(tabId)
        if (pending != null && committedUrl.startsWith("https://", ignoreCase = true)) {
            policy.clearPendingUpgrade(tabId)
        }
        dismissFallback(tabId)
    }

    fun onUpgradeFailed(tabId: String, failedUrl: String): PendingHttpsUpgrade? {
        val pending = policy.consumePendingIfMatches(tabId, failedUrl) ?: return null
        _fallbacksByTab.update { it + (tabId to pending) }
        return pending
    }

    fun allowHttpOnceForSession(tabId: String): String? {
        val pending = _fallbacksByTab.value[tabId] ?: return null
        policy.bypassHost(pending.host, pending.isPrivate)
        dismissFallback(tabId)
        return pending.originalHttpUrl
    }

    fun dismissFallback(tabId: String) {
        _fallbacksByTab.update { current ->
            if (tabId in current) current - tabId else current
        }
    }

    fun clearTab(tabId: String) {
        policy.clearPendingUpgrade(tabId)
        dismissFallback(tabId)
    }

    fun clearPrivateSession() {
        policy.clearPrivateSession()
        _fallbacksByTab.update { current ->
            current.filterValues { !it.isPrivate }
        }
    }
}
