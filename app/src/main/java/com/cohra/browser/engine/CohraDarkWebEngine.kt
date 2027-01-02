package com.cohra.browser.engine

import android.os.Handler
import android.os.Looper
import android.util.LruCache
import com.cefrium.CefriumBrowser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import org.json.JSONTokener
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Per-site user override for Cohra's Zero-Site-List Native Dark Webpages engine.
 * Only explicit user overrides (FORCE_DARK = 1, FORCE_LIGHT = 2) are persisted.
 */
enum class SiteDarkMode(val code: Int, val label: String) {
    AUTO(0, "Auto"),
    FORCE_DARK(1, "On"),
    FORCE_LIGHT(2, "Off");

    companion object {
        fun fromCode(code: Int): SiteDarkMode = entries.firstOrNull { it.code == code } ?: AUTO
    }
}

/**
 * Ephemeral, in-memory-only auto classification for a normalized host.
 * Never persisted to disk and never written from Private tabs.
 */
enum class AutoClass {
    NATIVE_DARK,
    OPT_OUT_ONLY_LIGHT,
    CANVAS_APP,
    FORCE_DARK,
    FORCE_DARK_OVERRIDE_SCHEME,
}

/**
 * Live resolved dark-page status exposed to the 3-dot website Menu.
 */
enum class ResolvedStatus(val menuLabel: String) {
    OFF_GLOBAL("Off"),
    OFF_SCHEME("Unavailable"),
    OFF_USER("Off for site"),
    OFF_NATIVE_DARK("Auto · Native"),
    OFF_OPT_OUT("Auto · Light"),
    OFF_CANVAS("Auto · Canvas"),
    ON_USER("Forced on"),
    ON_AUTO("Auto · Dark"),
    ON_PENDING("Auto · Dark"),
}

data class PreCommitDecision(
    val status: ResolvedStatus,
    val autoDark: Boolean,
    val sheetMode: Int,
    val needsProbe: Boolean,
)

data class DarkProbeResult(
    val meta: String = "",
    val rootScheme: String = "",
    val bgMed: Double = -1.0,
    val fgMed: Double = -1.0,
    val bgCount: Int = 0,
    val fgCount: Int = 0,
    val contrast: Double = -1.0,
    val interactiveCanvas: Boolean = false,
    val darkHint: Boolean = false,
    val isSparse: Boolean = false,
    val imageHeavy: Boolean = false,
)

/**
 * Zero-Site-List Native Dark Webpages Engine for Cohra (Cefrium 0.24.1 / Chromium 158).
 *
 * Phase 0 Verified Chromium 158 / Cefrium 0.24.1 Architecture:
 * - Command-line tuning: `--dark-mode-settings=ImagePolicy=2,ForegroundBrightnessThreshold=150,BackgroundBrightnessThreshold=205,ContrastPercent=0.0`
 *   (CIELAB is Chromium 158's built-in default; `ImagePolicy=2` is selective raster image classification
 *   leaving photos natural while inverting monochrome dark icons/diagrams; NEVER pass
 *   `--blink-settings=forceDarkModeEnabled=true` so CDP `Emulation.setAutoDarkModeOverride` can toggle freely).
 * - Per-tab live control via in-process CDP `CefriumBrowser.executeDevToolsMethod("Emulation.setAutoDarkModeOverride", ...)`.
 * - Read-only multi-signal viewport probe executed in isolated world `"cohra_dark"` via
 *   `CefriumBrowser.evaluateJavaScript(script, "cohra_dark", callback)`.
 * - Non-mutating `document.adoptedStyleSheets` (`globalThis.__cohraDarkSheet`) for QR/barcode
 *   `color-scheme: only light !important;` opt-out (sheetMode=1) and optional `:root { color-scheme: light !important; }`
 *   override (sheetMode=2) for explicit user Force On or broken white `color-scheme: light dark` pages.
 * - Cefrium renders on a SurfaceView (`createWithSurface`), so we stick to pure Blink C++ CIELAB
 *   (`Balanced`) with zero fragile Android scrim overlays that could interfere with DRM video or touches.
 */
object CohraDarkWebEngine {
    const val DARK_MODE_SETTINGS_SWITCH =
        "ImagePolicy=2,ForegroundBrightnessThreshold=150,BackgroundBrightnessThreshold=205,ContrastPercent=0.0"

    private const val ISOLATED_WORLD = "cohra_dark"
    private const val SPA_REPROBE_DELAY_MS = 650L
    private const val AUTO_CACHE_MAX_SIZE = 512

    private val DARK_WORD_REGEX = Regex("""\bdark\b""", RegexOption.IGNORE_CASE)

    private class TabDarkState {
        @Volatile var currentHost: String? = null
        val navigationGeneration = AtomicLong(0L)
        @Volatile var lastAppliedAutoDark: Boolean? = null
        @Volatile var lastAppliedSheetMode: Int? = null
        @Volatile var reprobeUsed: Boolean = false
        @Volatile var needsProbe: Boolean = false
        @Volatile var resolvedStatus: ResolvedStatus = ResolvedStatus.OFF_SCHEME
        @Volatile var pendingReprobeRunnable: Runnable? = null
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val autoCache = LruCache<String, AutoClass>(AUTO_CACHE_MAX_SIZE)
    private val tabStates = ConcurrentHashMap<String, TabDarkState>()

    private val _tabStatuses = MutableStateFlow<Map<String, ResolvedStatus>>(emptyMap())
    val tabStatuses: StateFlow<Map<String, ResolvedStatus>> = _tabStatuses.asStateFlow()

    // -------------------------------------------------------------------------
    // Pure-Logic Helpers (JVM Unit-Testable)
    // -------------------------------------------------------------------------

    /**
     * Normalizes a URL or host string:
     * - Lowercase
     * - Strips scheme, userinfo, path/query/fragment, IPv4/IPv6 port
     * - Trims trailing dot
     * - Strips leading `www.` ONLY (preserves all other subdomains)
     */
    fun normalizeHost(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        var s = raw.trim()
        val schemeIdx = s.indexOf("://")
        if (schemeIdx >= 0) {
            s = s.substring(schemeIdx + 3)
        }
        // Strip path, query, fragment
        var end = s.length
        for (i in s.indices) {
            val c = s[i]
            if (c == '/' || c == '?' || c == '#') {
                end = i
                break
            }
        }
        s = s.substring(0, end)
        // Strip userinfo if present
        val atIdx = s.lastIndexOf('@')
        if (atIdx >= 0) {
            s = s.substring(atIdx + 1)
        }
        // Handle bracketed IPv6 literal with optional :port
        s = if (s.startsWith("[")) {
            val closeIdx = s.indexOf(']')
            if (closeIdx > 0) s.substring(1, closeIdx) else s.removePrefix("[")
        } else {
            val colonIdx = s.lastIndexOf(':')
            if (colonIdx > 0 && s.indexOf(':') == colonIdx) {
                s.substring(0, colonIdx)
            } else {
                s
            }
        }
        s = s.lowercase(Locale.US).trimEnd('.')
        if (s.startsWith("www.") && s.length > 4) {
            s = s.substring(4)
        }
        return s
    }

    fun isWebScheme(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.trim().lowercase(Locale.US)
        return lower.startsWith("http://") || lower.startsWith("https://")
    }

    fun isPdfUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val pathOnly = url.substringBefore('#').substringBefore('?').trim().lowercase(Locale.US)
        return pathOnly.endsWith(".pdf")
    }

    fun declaresOnlyLight(value: String): Boolean {
        val lower = value.lowercase(Locale.US)
        return lower.contains("only light") || lower.contains("light only")
    }

    fun declaresDarkScheme(value: String): Boolean = DARK_WORD_REGEX.containsMatchIn(value)

    /**
     * Unwraps JSON-encoded string values returned by Cefrium's `evaluateJavaScript` callback.
     */
    fun unwrapEvalJsonResult(raw: String?): String? {
        if (raw.isNullOrBlank() || raw == "null" || raw == "undefined") return null
        val trimmed = raw.trim()
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) return trimmed
        if (trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
            return runCatching {
                val parsed = JSONTokener(trimmed).nextValue()
                (parsed as? String)?.takeIf { it.isNotBlank() }
            }.getOrNull()
        }
        return trimmed
    }

    fun parseProbeJson(raw: String?): DarkProbeResult? {
        val jsonStr = unwrapEvalJsonResult(raw) ?: return null
        return runCatching {
            val o = JSONObject(jsonStr)
            DarkProbeResult(
                meta = o.optString("meta", ""),
                rootScheme = o.optString("rootScheme", ""),
                bgMed = o.optDouble("bgMed", -1.0),
                fgMed = o.optDouble("fgMed", -1.0),
                bgCount = o.optInt("bgCount", 0),
                fgCount = o.optInt("fgCount", 0),
                contrast = o.optDouble("contrast", -1.0),
                interactiveCanvas = o.optBoolean("interactiveCanvas", false),
                darkHint = o.optBoolean("darkHint", false),
                isSparse = o.optBoolean("isSparse", false),
                imageHeavy = o.optBoolean("imageHeavy", false),
            )
        }.getOrNull()
    }

    /**
     * Pure-Kotlin multi-signal classification rules.
     */
    fun classifyProbe(p: DarkProbeResult): AutoClass {
        if (declaresOnlyLight(p.meta) || declaresOnlyLight(p.rootScheme)) {
            return AutoClass.OPT_OUT_ONLY_LIGHT
        }
        if (p.interactiveCanvas) {
            return AutoClass.CANVAS_APP
        }
        val claimsDark = declaresDarkScheme(p.meta) || declaresDarkScheme(p.rootScheme)
        if (p.bgCount > 0) {
            val darkSurfaceWithReadableText = if (p.fgCount < 3) {
                p.bgMed <= 0.09
            } else {
                p.fgMed > p.bgMed && p.contrast >= 2.8
            }
            if (p.bgMed <= 0.14 && darkSurfaceWithReadableText) {
                return AutoClass.NATIVE_DARK
            }
            if (claimsDark && p.bgMed <= 0.25 && (p.fgCount < 3 || p.fgMed > p.bgMed)) {
                return AutoClass.NATIVE_DARK
            }
            if (p.darkHint && p.bgMed <= 0.22 && p.fgCount >= 3 && p.fgMed > p.bgMed && p.contrast >= 3.0) {
                return AutoClass.NATIVE_DARK
            }
            if (claimsDark && p.bgMed > 0.55) {
                return AutoClass.FORCE_DARK_OVERRIDE_SCHEME
            }
            return AutoClass.FORCE_DARK
        }
        if (p.imageHeavy && (claimsDark || p.darkHint)) {
            return AutoClass.NATIVE_DARK
        }
        return AutoClass.FORCE_DARK
    }

    /**
     * Main-frame pre-commit decision priority order (runs before first paint to prevent white flash).
     */
    fun decidePreCommit(
        url: String?,
        globalEnabled: Boolean,
        siteOverride: SiteDarkMode,
        cachedClass: AutoClass?,
        isPrivate: Boolean,
    ): PreCommitDecision {
        val host = normalizeHost(url)
        if (!isWebScheme(url) || host.isEmpty()) {
            return PreCommitDecision(ResolvedStatus.OFF_SCHEME, autoDark = false, sheetMode = 0, needsProbe = false)
        }
        if (isPdfUrl(url) && siteOverride == SiteDarkMode.AUTO) {
            return PreCommitDecision(ResolvedStatus.OFF_SCHEME, autoDark = false, sheetMode = 0, needsProbe = false)
        }
        if (!globalEnabled) {
            return PreCommitDecision(ResolvedStatus.OFF_GLOBAL, autoDark = false, sheetMode = 0, needsProbe = false)
        }
        if (siteOverride == SiteDarkMode.FORCE_LIGHT) {
            return PreCommitDecision(ResolvedStatus.OFF_USER, autoDark = false, sheetMode = 0, needsProbe = false)
        }
        if (siteOverride == SiteDarkMode.FORCE_DARK) {
            return PreCommitDecision(ResolvedStatus.ON_USER, autoDark = true, sheetMode = 2, needsProbe = false)
        }
        if (!isPrivate && cachedClass != null) {
            return when (cachedClass) {
                AutoClass.NATIVE_DARK ->
                    PreCommitDecision(ResolvedStatus.OFF_NATIVE_DARK, autoDark = false, sheetMode = 0, needsProbe = false)
                AutoClass.OPT_OUT_ONLY_LIGHT ->
                    PreCommitDecision(ResolvedStatus.OFF_OPT_OUT, autoDark = false, sheetMode = 0, needsProbe = false)
                AutoClass.CANVAS_APP ->
                    PreCommitDecision(ResolvedStatus.OFF_CANVAS, autoDark = false, sheetMode = 0, needsProbe = false)
                AutoClass.FORCE_DARK ->
                    PreCommitDecision(ResolvedStatus.ON_AUTO, autoDark = true, sheetMode = 1, needsProbe = false)
                AutoClass.FORCE_DARK_OVERRIDE_SCHEME ->
                    PreCommitDecision(ResolvedStatus.ON_AUTO, autoDark = true, sheetMode = 2, needsProbe = false)
            }
        }
        // Unknown host (or Private tab): enable Auto Dark immediately before first paint to avoid white flash.
        return PreCommitDecision(ResolvedStatus.ON_PENDING, autoDark = true, sheetMode = 1, needsProbe = true)
    }

    fun decisionForAutoClass(autoClass: AutoClass): PreCommitDecision = when (autoClass) {
        AutoClass.NATIVE_DARK ->
            PreCommitDecision(ResolvedStatus.OFF_NATIVE_DARK, autoDark = false, sheetMode = 0, needsProbe = false)
        AutoClass.OPT_OUT_ONLY_LIGHT ->
            PreCommitDecision(ResolvedStatus.OFF_OPT_OUT, autoDark = false, sheetMode = 0, needsProbe = false)
        AutoClass.CANVAS_APP ->
            PreCommitDecision(ResolvedStatus.OFF_CANVAS, autoDark = false, sheetMode = 0, needsProbe = false)
        AutoClass.FORCE_DARK ->
            PreCommitDecision(ResolvedStatus.ON_AUTO, autoDark = true, sheetMode = 1, needsProbe = false)
        AutoClass.FORCE_DARK_OVERRIDE_SCHEME ->
            PreCommitDecision(ResolvedStatus.ON_AUTO, autoDark = true, sheetMode = 2, needsProbe = false)
    }

    // -------------------------------------------------------------------------
    // Runtime Lifecycle Hooks
    // -------------------------------------------------------------------------

    fun statusForTab(tabId: String): ResolvedStatus =
        tabStates[tabId]?.resolvedStatus ?: ResolvedStatus.OFF_SCHEME

    fun onLoadStart(
        tabId: String,
        browser: CefriumBrowser?,
        url: String?,
        isPrivate: Boolean,
        force: Boolean = false,
    ) {
        val state = tabStates.getOrPut(tabId) { TabDarkState() }
        cancelPendingReprobe(state)
        state.navigationGeneration.incrementAndGet()
        state.reprobeUsed = false
        val host = normalizeHost(url)
        state.currentHost = host.takeIf { it.isNotEmpty() }

        val globalEnabled = CohraPreferences.darkWebpagesEnabled.value
        val override = if (host.isNotEmpty()) CohraPreferences.getDarkWebpageSiteOverride(host) else SiteDarkMode.AUTO
        val cached = if (!isPrivate && host.isNotEmpty()) autoCache.get(host) else null
        val decision = decidePreCommit(url, globalEnabled, override, cached, isPrivate)

        state.needsProbe = decision.needsProbe
        updateTabStatus(tabId, state, decision.status)
        // Only force CDP/sheet commands when switching state or when a previous override existed.
        if (browser != null) {
            val needCdpForce = force && (decision.autoDark || state.lastAppliedAutoDark == true)
            applyCdpAutoDark(state, browser, decision.autoDark, force = needCdpForce)
            if (decision.sheetMode == 0 && state.lastAppliedSheetMode != null && state.lastAppliedSheetMode != 0) {
                applyAdoptedSheet(state, browser, 0, force = true)
            }
        }
    }

    fun onHostRedirectOrCommit(
        tabId: String,
        browser: CefriumBrowser?,
        url: String?,
        isPrivate: Boolean,
    ) {
        val state = tabStates[tabId] ?: return
        val nextHost = normalizeHost(url).takeIf { it.isNotEmpty() }
        if (nextHost != state.currentHost) {
            onLoadStart(tabId, browser, url, isPrivate, force = false)
        }
    }

    fun onDocumentAvailable(
        tabId: String,
        browser: CefriumBrowser?,
        url: String?,
        isPrivate: Boolean,
    ) {
        if (browser == null) return
        val state = tabStates.getOrPut(tabId) { TabDarkState() }
        val host = normalizeHost(url)
        if (host.isNotEmpty() && state.currentHost != host) {
            onLoadStart(tabId, browser, url, isPrivate, force = false)
        }
        val desiredSheet = desiredSheetModeForState(state, url)
        val needSheetForce = desiredSheet != 0 || (state.lastAppliedSheetMode != null && state.lastAppliedSheetMode != 0)
        applyAdoptedSheet(state, browser, desiredSheet, force = needSheetForce)
    }

    fun onLoadEnd(
        tabId: String,
        browser: CefriumBrowser?,
        url: String?,
        isPrivate: Boolean,
    ) {
        if (browser == null) return
        val state = tabStates.getOrPut(tabId) { TabDarkState() }
        val host = normalizeHost(url)
        if (host.isNotEmpty() && state.currentHost != host) {
            onLoadStart(tabId, browser, url, isPrivate, force = false)
        }
        val desiredSheet = desiredSheetModeForState(state, url)
        applyAdoptedSheet(state, browser, desiredSheet, force = false)

        if (!state.needsProbe || host.isEmpty()) return
        val expectedGen = state.navigationGeneration.get()
        dispatchProbe(tabId, state, browser, host, isPrivate, expectedGen, isReprobe = false)
    }

    fun onRendererTerminated(tabId: String) {
        val state = tabStates[tabId] ?: return
        cancelPendingReprobe(state)
        state.lastAppliedAutoDark = null
        state.lastAppliedSheetMode = null
    }

    fun onSessionClosed(tabId: String) {
        tabStates.remove(tabId)?.let(::cancelPendingReprobe)
        _tabStatuses.update { it - tabId }
    }

    fun trimMemory() {
        autoCache.evictAll()
    }

    /**
     * Temporarily disables Auto Dark for Print / Save as PDF, then restores the tab's state.
     */
    fun temporarilyDisableForPrint(tabId: String, browser: CefriumBrowser) {
        val state = tabStates[tabId]
        applyCdpRaw(browser, enabled = false)
        if (state != null) {
            state.lastAppliedAutoDark = false
        }
    }

    fun restoreAfterPrint(tabId: String, browser: CefriumBrowser, url: String?, isPrivate: Boolean) {
        val state = tabStates[tabId] ?: return
        val shouldBeDark = CohraPreferences.darkWebpagesEnabled.value && when (state.resolvedStatus) {
            ResolvedStatus.ON_USER,
            ResolvedStatus.ON_AUTO,
            ResolvedStatus.ON_PENDING,
            -> true
            else -> false
        }
        applyCdpAutoDark(state, browser, shouldBeDark, force = true)
    }

    /**
     * Immediately re-evaluates and updates ALL live browsers when the global setting changes.
     */
    fun onGlobalEnabledChanged() {
        CohraEngine.forEachLiveSession { session ->
            val b = session.liveBrowserOrNull() ?: return@forEachLiveSession
            val url = session.currentUrlForDarkEngine()
            onLoadStart(session.sessionId, b, url, session.isPrivate, force = true)
            onLoadEnd(session.sessionId, b, url, session.isPrivate)
        }
    }

    /**
     * Evicts the host from in-memory autoCache and updates all live browsers currently on that host.
     */
    fun onSiteOverrideChanged(hostOrUrl: String) {
        val targetHost = normalizeHost(hostOrUrl)
        if (targetHost.isNotEmpty()) {
            autoCache.remove(targetHost)
        }
        CohraEngine.forEachLiveSession { session ->
            val b = session.liveBrowserOrNull() ?: return@forEachLiveSession
            val url = session.currentUrlForDarkEngine()
            if (targetHost.isEmpty() || normalizeHost(url) == targetHost) {
                onLoadStart(session.sessionId, b, url, session.isPrivate, force = true)
                onLoadEnd(session.sessionId, b, url, session.isPrivate)
            }
        }
    }

    // -------------------------------------------------------------------------
    // Internal CDP, Probe & Adopted StyleSheet Dispatch
    // -------------------------------------------------------------------------

    private fun desiredSheetModeForState(state: TabDarkState, url: String?): Int {
        val host = normalizeHost(url)
        if (!isWebScheme(url) || host.isEmpty()) return 0
        if (!CohraPreferences.darkWebpagesEnabled.value) return 0
        return when (state.resolvedStatus) {
            ResolvedStatus.ON_USER -> 2
            ResolvedStatus.ON_AUTO -> {
                val cached = autoCache.get(host)
                if (cached == AutoClass.FORCE_DARK_OVERRIDE_SCHEME) 2 else 1
            }
            ResolvedStatus.ON_PENDING -> 1
            else -> 0
        }
    }

    private fun dispatchProbe(
        tabId: String,
        state: TabDarkState,
        browser: CefriumBrowser,
        expectedHost: String,
        isPrivate: Boolean,
        expectedGen: Long,
        isReprobe: Boolean,
    ) {
        runOnMain {
            if (state.navigationGeneration.get() != expectedGen || state.currentHost != expectedHost) return@runOnMain
            runCatching {
                browser.evaluateJavaScript(PROBE_WRAPPER_JS, ISOLATED_WORLD) { raw ->
                    if (state.navigationGeneration.get() != expectedGen || state.currentHost != expectedHost) return@evaluateJavaScript
                    val parsed = parseProbeJson(raw) ?: return@evaluateJavaScript
                    val autoClass = classifyProbe(parsed)
                    val decision = decisionForAutoClass(autoClass)

                    if (parsed.isSparse && !state.reprobeUsed && !isReprobe) {
                        // Apply provisional state without caching yet, then run 1 delayed SPA hydration re-probe.
                        state.reprobeUsed = true
                        updateTabStatus(tabId, state, decision.status)
                        applyCdpAutoDark(state, browser, decision.autoDark, force = false)
                        applyAdoptedSheet(state, browser, decision.sheetMode, force = false)
                        val r = Runnable {
                            state.pendingReprobeRunnable = null
                            if (state.navigationGeneration.get() == expectedGen && state.currentHost == expectedHost) {
                                dispatchProbe(tabId, state, browser, expectedHost, isPrivate, expectedGen, isReprobe = true)
                            }
                        }
                        state.pendingReprobeRunnable = r
                        mainHandler.postDelayed(r, SPA_REPROBE_DELAY_MS)
                        return@evaluateJavaScript
                    }

                    state.needsProbe = false
                    if (!isPrivate) {
                        autoCache.put(expectedHost, autoClass)
                    }
                    updateTabStatus(tabId, state, decision.status)
                    applyCdpAutoDark(state, browser, decision.autoDark, force = false)
                    applyAdoptedSheet(state, browser, decision.sheetMode, force = false)
                }
            }
        }
    }

    private fun applyCdpAutoDark(
        state: TabDarkState,
        browser: CefriumBrowser,
        enabled: Boolean,
        force: Boolean,
    ) {
        if (!force && state.lastAppliedAutoDark == enabled) return
        state.lastAppliedAutoDark = enabled
        applyCdpRaw(browser, enabled)
    }

    private fun applyCdpRaw(browser: CefriumBrowser, enabled: Boolean) {
        runOnMain {
            runCatching {
                browser.executeDevToolsMethod(
                    "Emulation.setAutoDarkModeOverride",
                    """{"enabled":$enabled}""",
                    null,
                )
            }
        }
    }

    private fun applyAdoptedSheet(
        state: TabDarkState,
        browser: CefriumBrowser,
        sheetMode: Int,
        force: Boolean,
    ) {
        if (!force && state.lastAppliedSheetMode == sheetMode) return
        state.lastAppliedSheetMode = sheetMode
        val js = when (sheetMode) {
            1 -> SHEET_ATTACH_QR_ONLY_JS
            2 -> SHEET_ATTACH_QR_AND_SCHEME_JS
            else -> SHEET_DETACH_JS
        }
        runOnMain {
            runCatching {
                browser.evaluateJavaScript(js, ISOLATED_WORLD, null)
            }
        }
    }

    private fun updateTabStatus(tabId: String, state: TabDarkState, status: ResolvedStatus) {
        state.resolvedStatus = status
        _tabStatuses.update { current ->
            if (current[tabId] == status) current else current + (tabId to status)
        }
    }

    private fun cancelPendingReprobe(state: TabDarkState) {
        state.pendingReprobeRunnable?.let { mainHandler.removeCallbacks(it) }
        state.pendingReprobeRunnable = null
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    // -------------------------------------------------------------------------
    // Isolated-World Scripts (Read-Only Probe & Non-Mutating adoptedStyleSheets)
    // -------------------------------------------------------------------------

    private val QR_GUARD_CSS = """
        canvas[id*='qrcode' i],
        canvas[class*='qrcode' i],
        img[alt*='qr code' i],
        img[alt~='qr' i],
        img[src*='qrcode' i],
        img[class*='qrcode' i],
        svg[class*='qrcode' i],
        svg[aria-label*='qr code' i],
        [data-testid*='qrcode' i],
        img[alt*='barcode' i],
        svg[class*='barcode' i],
        canvas[id*='barcode' i],
        canvas[class*='barcode' i] {
          color-scheme: only light !important;
        }
    """.trimIndent().replace("\n", " ")

    private val QR_AND_SCHEME_CSS = "$QR_GUARD_CSS :root { color-scheme: light !important; }"

    private val SHEET_DETACH_JS = """
        (() => {
          try {
            const s = globalThis.__cohraDarkSheet;
            if (s && document.adoptedStyleSheets) {
              document.adoptedStyleSheets = document.adoptedStyleSheets.filter(x => x !== s);
            }
          } catch (_) {}
        })();
    """.trimIndent()

    private fun buildAttachSheetJs(css: String): String {
        val escaped = JSONObject.quote(css)
        return """
            (() => {
              try {
                if (typeof CSSStyleSheet === 'undefined' || !document.adoptedStyleSheets) return;
                let s = globalThis.__cohraDarkSheet;
                if (!s) {
                  s = new CSSStyleSheet();
                  globalThis.__cohraDarkSheet = s;
                }
                s.replaceSync($escaped);
                if (!document.adoptedStyleSheets.includes(s)) {
                  document.adoptedStyleSheets = [...document.adoptedStyleSheets, s];
                }
              } catch (_) {}
            })();
        """.trimIndent()
    }

    private val SHEET_ATTACH_QR_ONLY_JS = buildAttachSheetJs(QR_GUARD_CSS)
    private val SHEET_ATTACH_QR_AND_SCHEME_JS = buildAttachSheetJs(QR_AND_SCHEME_CSS)

    private val PROBE_WRAPPER_JS = """
        (() => {
          try {
            const vw = window.innerWidth || document.documentElement.clientWidth || 1;
            const vh = window.innerHeight || document.documentElement.clientHeight || 1;

            const meta = (document.querySelector('meta[name="color-scheme"]')?.getAttribute('content') || '').toLowerCase();
            const html = document.documentElement;
            const body = document.body;
            const htmlCs = html ? getComputedStyle(html) : null;
            const bodyCs = body ? getComputedStyle(body) : null;
            const rootScheme = (htmlCs?.colorScheme || '').toLowerCase();

            const colorCache = new Map();
            let cvsCtx = null;
            const parseColor = (raw) => {
              if (!raw || raw === 'transparent') return null;
              if (colorCache.has(raw)) return colorCache.get(raw);
              let out = null;
              const m = raw.match(/^rgba?\(\s*([\d.]+)[,\s]+([\d.]+)[,\s]+([\d.]+)(?:[,/\s]+([\d.]+))?\s*\)$/i);
              if (m) {
                const a = m[4] === undefined ? 1 : parseFloat(m[4]);
                out = a < 0.35 ? null : [+m[1], +m[2], +m[3], a];
              } else {
                if (!cvsCtx) {
                  const c = document.createElement('canvas');
                  c.width = 1; c.height = 1;
                  cvsCtx = c.getContext('2d', { willReadFrequently: true });
                }
                if (cvsCtx) {
                  cvsCtx.clearRect(0, 0, 1, 1);
                  cvsCtx.fillStyle = 'rgba(0,0,0,0)';
                  cvsCtx.fillStyle = raw;
                  cvsCtx.fillRect(0, 0, 1, 1);
                  const d = cvsCtx.getImageData(0, 0, 1, 1).data;
                  const a = d[3] / 255;
                  out = a < 0.35 ? null : [d[0], d[1], d[2], a];
                }
              }
              colorCache.set(raw, out);
              return out;
            };

            const srgbToLinear = (v) => {
              const c = v / 255;
              return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
            };
            const relLum = (rgb) =>
              0.2126 * srgbToLinear(rgb[0]) + 0.7152 * srgbToLinear(rgb[1]) + 0.0722 * srgbToLinear(rgb[2]);
            const contrast = (l1, l2) => (Math.max(l1, l2) + 0.05) / (Math.min(l1, l2) + 0.05);
            const median = (arr) => {
              if (!arr.length) return -1;
              const s = arr.slice().sort((a, b) => a - b);
              const mid = s.length >> 1;
              return s.length % 2 ? s[mid] : (s[mid - 1] + s[mid]) / 2;
            };

            const gradientLum = (bgImg) => {
              if (!bgImg || !bgImg.includes('gradient(')) return -1;
              const stops = bgImg.match(/rgba?\([^)]+\)|#[0-9a-fA-F]{3,8}|oklch\([^)]+\)|hsl\([^)]+\)/gi);
              if (!stops || !stops.length) return -1;
              const vals = [];
              for (let i = 0; i < Math.min(stops.length, 6); i++) {
                const c = parseColor(stops[i]);
                if (c) vals.push(relLum(c));
              }
              return vals.length ? median(vals) : -1;
            };

            const skipTags = new Set(['IMG', 'VIDEO', 'SVG', 'CANVAS', 'IFRAME', 'PICTURE', 'EMBED', 'OBJECT', 'INPUT', 'SELECT', 'TEXTAREA']);
            const isMediaOrSvg = (el) => skipTags.has(el.tagName) || el instanceof SVGElement;

            const xs = [0.15, 0.50, 0.85];
            const ys = [0.22, 0.42, 0.62, 0.82];
            const bgLums = [];
            let imageBackedPoints = 0;
            let totalPoints = 0;

            for (const fx of xs) {
              for (const fy of ys) {
                totalPoints++;
                const stack = document.elementsFromPoint(vw * fx, vh * fy);
                let resolved = false;
                let sawImage = false;
                for (const el of stack) {
                  if (!el || isMediaOrSvg(el)) continue;
                  const cs = getComputedStyle(el);
                  if (cs.position === 'fixed' || cs.position === 'sticky') {
                    const r = el.getBoundingClientRect();
                    const frac = (Math.max(0, Math.min(r.right, vw) - Math.max(r.left, 0)) *
                                  Math.max(0, Math.min(r.bottom, vh) - Math.max(r.top, 0))) / (vw * vh);
                    if (frac < 0.75) continue;
                  }
                  const bg = parseColor(cs.backgroundColor);
                  if (bg) {
                    bgLums.push(relLum(bg));
                    resolved = true;
                    break;
                  }
                  const bgImg = cs.backgroundImage;
                  if (bgImg && bgImg !== 'none') {
                    if (bgImg.includes('url(')) {
                      sawImage = true;
                      break;
                    }
                    const gLum = gradientLum(bgImg);
                    if (gLum >= 0) {
                      bgLums.push(gLum);
                      resolved = true;
                      break;
                    }
                  }
                }
                if (!resolved && sawImage) imageBackedPoints++;
              }
            }

            let usedFallback = false;
            if (!bgLums.length) {
              const fb = parseColor(bodyCs?.backgroundColor) || parseColor(htmlCs?.backgroundColor);
              if (fb) {
                bgLums.push(relLum(fb));
              } else {
                const gFb = gradientLum(bodyCs?.backgroundImage) >= 0
                  ? gradientLum(bodyCs?.backgroundImage)
                  : gradientLum(htmlCs?.backgroundImage);
                if (gFb >= 0) {
                  bgLums.push(gFb);
                } else if (imageBackedPoints < totalPoints * 0.7) {
                  bgLums.push(1.0);
                  usedFallback = true;
                }
              }
            }

            const fgLums = [];
            const candidates = document.querySelectorAll('main p, article p, p, h1, h2, h3, li, a, td, span');
            let checked = 0;
            let totalProseChars = 0;
            for (const el of candidates) {
              if (checked >= 80 || fgLums.length >= 24) break;
              checked++;
              if (el instanceof SVGElement) continue;
              let directText = '';
              for (const node of el.childNodes) {
                if (node.nodeType === 3) directText += node.nodeValue;
              }
              const trimmed = directText.trim();
              if (!trimmed) continue;
              const r = el.getBoundingClientRect();
              if (r.width < 10 || r.height < 8 || r.bottom <= 0 || r.top >= vh) continue;
              const cs = getComputedStyle(el);
              if (cs.visibility === 'hidden' || cs.display === 'none' || parseFloat(cs.opacity) < 0.25) continue;
              if (el.tagName === 'P' || el.tagName === 'ARTICLE' || el.tagName === 'LI' || el.tagName === 'H1' || el.tagName === 'H2') {
                totalProseChars += trimmed.length;
              }
              const fg = parseColor(cs.color);
              if (fg) fgLums.push(relLum(fg));
            }

            let maxCanvasRatio = 0;
            let totalCanvasRatio = 0;
            const canvases = document.querySelectorAll('canvas');
            const cCount = Math.min(canvases.length, 30);
            for (let i = 0; i < cCount; i++) {
              const c = canvases[i];
              const cs = getComputedStyle(c);
              if (cs.display === 'none' || cs.visibility === 'hidden' || parseFloat(cs.opacity) < 0.1 || cs.pointerEvents === 'none') continue;
              const r = c.getBoundingClientRect();
              const iw = Math.max(0, Math.min(r.right, vw) - Math.max(r.left, 0));
              const ih = Math.max(0, Math.min(r.bottom, vh) - Math.max(r.top, 0));
              const ratio = (iw * ih) / (vw * vh);
              if (ratio > maxCanvasRatio) maxCanvasRatio = ratio;
              if (ratio > 0.12) totalCanvasRatio += ratio;
            }
            const isInteractiveCanvas = (maxCanvasRatio > 0.55 || totalCanvasRatio > 0.65) && totalProseChars < 450;

            const dt = (
              (html?.getAttribute('data-theme') || '') + ' ' +
              (body?.getAttribute('data-theme') || '') + ' ' +
              (html?.getAttribute('data-color-mode') || '') + ' ' +
              (html?.getAttribute('data-bs-theme') || '') + ' ' +
              (typeof html?.className === 'string' ? html.className : '') + ' ' +
              (typeof body?.className === 'string' ? body.className : '')
            ).toLowerCase();
            const darkHint = /\b(dark|theme-dark|dark-mode|night|dim)\b/.test(dt);

            const bgMed = median(bgLums);
            const fgMed = median(fgLums);
            const textBgContrast = (bgMed >= 0 && fgMed >= 0) ? contrast(bgMed, fgMed) : -1;
            const isSparse = (fgLums.length < 3 && (usedFallback || totalProseChars < 40));

            return JSON.stringify({
              meta,
              rootScheme,
              bgMed,
              fgMed,
              bgCount: bgLums.length,
              fgCount: fgLums.length,
              contrast: textBgContrast,
              interactiveCanvas: isInteractiveCanvas,
              darkHint,
              isSparse,
              imageHeavy: imageBackedPoints >= totalPoints * 0.7
            });
          } catch (e) {
            return '';
          }
        })();
    """.trimIndent()
}
