package com.cohra.browser.engine

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.ln

/**
 * Pure JVM-testable per-host page zoom store.
 *
 * - Discrete zoom steps: 75%, 85%, 90%, 100%, 110%, 125%, 140%, 150%, 175%.
 * - Only non-100% overrides are persisted.
 * - Private tab overrides stay strictly in memory for the current session and never leak
 *   to disk, backup files, or normal tabs.
 */
class SiteZoomStore {
    private val persistedOverrides = LinkedHashMap<String, Int>()
    private val privateOverrides = LinkedHashMap<String, Int>()

    @Volatile
    var hasAnyOverrides: Boolean = false
        private set

    private fun refreshFlag() {
        hasAnyOverrides = persistedOverrides.isNotEmpty() || privateOverrides.isNotEmpty()
    }

    @Synchronized
    fun getZoomPercent(hostOrUrl: String, isPrivate: Boolean): Int {
        val host = normalizeHost(hostOrUrl)
        if (host.isEmpty()) return DEFAULT_PERCENT
        if (isPrivate) {
            return privateOverrides[host] ?: persistedOverrides[host] ?: DEFAULT_PERCENT
        }
        return persistedOverrides[host] ?: DEFAULT_PERCENT
    }

    @Synchronized
    fun setZoomPercent(hostOrUrl: String, percent: Int, isPrivate: Boolean): Int {
        val host = normalizeHost(hostOrUrl)
        val clamped = snapToStep(percent)
        if (host.isEmpty()) return DEFAULT_PERCENT
        val map = if (isPrivate) privateOverrides else persistedOverrides
        if (clamped == DEFAULT_PERCENT) {
            if (isPrivate && host in persistedOverrides) {
                // Explicitly override a persisted non-100% zoom back to 100% for this private session.
                map[host] = DEFAULT_PERCENT
            } else {
                map.remove(host)
            }
        } else {
            map[host] = clamped
        }
        refreshFlag()
        return clamped
    }

    @Synchronized
    fun stepUp(hostOrUrl: String, isPrivate: Boolean): Int {
        val current = getZoomPercent(hostOrUrl, isPrivate)
        val idx = STEPS.indexOfFirst { it >= current }.let { if (it < 0) STEPS.lastIndex else it }
        val next = STEPS[(idx + 1).coerceAtMost(STEPS.lastIndex)]
        return setZoomPercent(hostOrUrl, next, isPrivate)
    }

    @Synchronized
    fun stepDown(hostOrUrl: String, isPrivate: Boolean): Int {
        val current = getZoomPercent(hostOrUrl, isPrivate)
        val idx = STEPS.indexOfLast { it <= current }.let { if (it < 0) 0 else it }
        val next = STEPS[(idx - 1).coerceAtLeast(0)]
        return setZoomPercent(hostOrUrl, next, isPrivate)
    }

    @Synchronized
    fun resetZoom(hostOrUrl: String, isPrivate: Boolean): Int =
        setZoomPercent(hostOrUrl, DEFAULT_PERCENT, isPrivate)

    @Synchronized
    fun clearPrivateSession() {
        privateOverrides.clear()
        refreshFlag()
    }

    @Synchronized
    fun persistedSnapshot(): Map<String, Int> = persistedOverrides.toMap()

    @Synchronized
    fun replacePersisted(overrides: Map<String, Int>) {
        persistedOverrides.clear()
        overrides.forEach { (rawHost, rawPct) ->
            val host = normalizeHost(rawHost)
            val snapped = snapToStep(rawPct)
            if (host.isNotEmpty() && snapped != DEFAULT_PERCENT) {
                persistedOverrides[host] = snapped
            }
        }
        refreshFlag()
    }

    @Synchronized
    fun serializePersistedJson(): String {
        val root = JSONObject()
        persistedOverrides.forEach { (host, pct) ->
            if (pct != DEFAULT_PERCENT) root.put(host, pct)
        }
        return root.toString()
    }

    @Synchronized
    fun loadPersistedJson(raw: String?) {
        persistedOverrides.clear()
        if (raw.isNullOrBlank()) return
        runCatching {
            val obj = JSONObject(raw)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val host = normalizeHost(k)
                val pct = snapToStep(obj.optInt(k, DEFAULT_PERCENT))
                if (host.isNotEmpty() && pct != DEFAULT_PERCENT) {
                    persistedOverrides[host] = pct
                }
            }
        }
        refreshFlag()
    }

    companion object {
        const val DEFAULT_PERCENT = 100
        const val MIN_PERCENT = 75
        const val MAX_PERCENT = 175
        val STEPS: List<Int> = listOf(75, 85, 90, 100, 110, 125, 140, 150, 175)
        private val LN_1_2 = ln(1.2)

        /**
         * Chromium zoomLevel is logarithmic: `scale = 1.2 ^ zoomLevel`.
         */
        fun percentToChromiumZoomLevel(percent: Int): Double {
            val clamped = percent.coerceIn(MIN_PERCENT, MAX_PERCENT)
            if (clamped == DEFAULT_PERCENT) return 0.0
            return ln(clamped / 100.0) / LN_1_2
        }

        fun snapToStep(percent: Int): Int {
            val clamped = percent.coerceIn(MIN_PERCENT, MAX_PERCENT)
            return STEPS.minByOrNull { abs(it - clamped) } ?: DEFAULT_PERCENT
        }

        fun isZoomableUrl(url: String): Boolean {
            val trimmed = url.trim().lowercase()
            return trimmed.startsWith("http://") || trimmed.startsWith("https://")
        }

        /**
         * Matches `CohraDarkWebEngine.normalizeHost`: lowercase, strip scheme/path/port and
         * leading `www.`, preserving other subdomains (`m.`, `docs.`, etc.).
         */
        fun normalizeHost(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return ""
            val afterScheme = trimmed.substringAfter("://", trimmed)
            val authority = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
            val withoutUser = authority.substringAfterLast('@')
            val hostOnly = if (withoutUser.startsWith("[")) {
                withoutUser.substringBefore(']') + "]"
            } else {
                withoutUser.substringBefore(':')
            }
            val lower = hostOnly.lowercase().trimEnd('.')
            if (lower.isEmpty()) return ""
            return if (lower.startsWith("www.") && lower.length > 4) {
                lower.removePrefix("www.")
            } else {
                lower
            }
        }
    }
}

/**
 * Coordinates per-host page zoom and optional Force Enable Zoom across live Cefrium tabs.
 */
object CohraZoomManager {
    private val store = SiteZoomStore()

    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    val hasAnyOverrides: Boolean
        get() = store.hasAnyOverrides

    /**
     * Tiny isolated-world viewport fix that runs strictly when the user enables "Force enable zoom".
     * Strips `user-scalable=no`/`0` and raises restrictive `maximum-scale` so pinch-zoom always works.
     */
    const val FORCE_ZOOM_VIEWPORT_JS: String = """
        (function() {
          try {
            var metas = document.querySelectorAll('meta[name="viewport" i]');
            for (var i = 0; i < metas.length; i++) {
              var m = metas[i];
              var c = m.getAttribute('content') || '';
              if (!c) continue;
              var parts = c.split(',').map(function(p) { return p.trim(); }).filter(Boolean);
              var changed = false;
              var out = [];
              for (var j = 0; j < parts.length; j++) {
                var kv = parts[j].split('=');
                var k = (kv[0] || '').trim().toLowerCase();
                var v = (kv[1] || '').trim().toLowerCase();
                if (k === 'user-scalable' && (v === 'no' || v === '0' || v === 'false')) {
                  changed = true;
                  continue;
                }
                if (k === 'maximum-scale') {
                  var num = parseFloat(v);
                  if (!isNaN(num) && num < 5) {
                    out.push('maximum-scale=5.0');
                    changed = true;
                    continue;
                  }
                }
                out.push(parts[j]);
              }
              if (changed) {
                out.push('user-scalable=yes');
                m.setAttribute('content', out.join(', '));
              }
            }
          } catch (_) {}
        })();
    """

    fun loadPersisted(rawJson: String?) {
        store.loadPersistedJson(rawJson)
        _revision.value += 1
    }

    fun persistedSnapshot(): Map<String, Int> = store.persistedSnapshot()

    fun replacePersisted(context: Context, overrides: Map<String, Int>) {
        store.replacePersisted(overrides)
        CohraPreferences.saveSiteZoomJson(context, store.serializePersistedJson())
        _revision.value += 1
    }

    fun getZoomPercent(urlOrHost: String, isPrivate: Boolean): Int =
        store.getZoomPercent(urlOrHost, isPrivate)

    fun setZoomPercent(context: Context, urlOrHost: String, percent: Int, isPrivate: Boolean): Int {
        val next = store.setZoomPercent(urlOrHost, percent, isPrivate)
        if (!isPrivate) {
            CohraPreferences.saveSiteZoomJson(context, store.serializePersistedJson())
        }
        _revision.value += 1
        return next
    }

    fun stepUp(context: Context, urlOrHost: String, isPrivate: Boolean): Int {
        val next = store.stepUp(urlOrHost, isPrivate)
        if (!isPrivate) {
            CohraPreferences.saveSiteZoomJson(context, store.serializePersistedJson())
        }
        _revision.value += 1
        return next
    }

    fun stepDown(context: Context, urlOrHost: String, isPrivate: Boolean): Int {
        val next = store.stepDown(urlOrHost, isPrivate)
        if (!isPrivate) {
            CohraPreferences.saveSiteZoomJson(context, store.serializePersistedJson())
        }
        _revision.value += 1
        return next
    }

    fun resetZoom(context: Context, urlOrHost: String, isPrivate: Boolean): Int {
        val next = store.resetZoom(urlOrHost, isPrivate)
        if (!isPrivate) {
            CohraPreferences.saveSiteZoomJson(context, store.serializePersistedJson())
        }
        _revision.value += 1
        return next
    }

    fun clearPrivateSession() {
        store.clearPrivateSession()
        _revision.value += 1
    }
}
