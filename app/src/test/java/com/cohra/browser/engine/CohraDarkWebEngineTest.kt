package com.cohra.browser.engine

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CohraDarkWebEngineTest {

    // -------------------------------------------------------------------------
    // Host Normalization & URL Guards
    // -------------------------------------------------------------------------

    @Test
    fun normalizeHost_stripsSchemePortTrailingDotAndOnlyLeadingWww() {
        assertEquals("example.com", CohraDarkWebEngine.normalizeHost("https://WWW.Example.COM:443/path?q=1#top"))
        assertEquals("example.com", CohraDarkWebEngine.normalizeHost("http://www.example.com./"))
        assertEquals("docs.example.com", CohraDarkWebEngine.normalizeHost("https://docs.example.com/guide"))
        assertEquals("m.wikipedia.org", CohraDarkWebEngine.normalizeHost("https://m.wikipedia.org/wiki/Kotlin"))
        assertEquals("example.com", CohraDarkWebEngine.normalizeHost("https://user:pass@www.example.com:8080/a"))
        assertEquals("2001:db8::1", CohraDarkWebEngine.normalizeHost("http://[2001:db8::1]:8443/test"))
        assertEquals("", CohraDarkWebEngine.normalizeHost(""))
        assertEquals("", CohraDarkWebEngine.normalizeHost(null))
    }

    @Test
    fun isWebScheme_and_isPdfUrl() {
        assertTrue(CohraDarkWebEngine.isWebScheme("https://example.com"))
        assertTrue(CohraDarkWebEngine.isWebScheme("HTTP://localhost:3000"))
        assertFalse(CohraDarkWebEngine.isWebScheme("cohra://home"))
        assertFalse(CohraDarkWebEngine.isWebScheme("about:blank"))
        assertFalse(CohraDarkWebEngine.isWebScheme("chrome-extension://abc/popup.html"))
        assertFalse(CohraDarkWebEngine.isWebScheme("file:///sdcard/test.html"))

        assertTrue(CohraDarkWebEngine.isPdfUrl("https://example.com/docs/report.PDF?dl=1#page=2"))
        assertFalse(CohraDarkWebEngine.isPdfUrl("https://example.com/docs/report.html"))
    }

    // -------------------------------------------------------------------------
    // Probe JSON Unwrapping & Parsing
    // -------------------------------------------------------------------------

    @Test
    fun unwrapEvalJsonResult_handlesRawAndJsonQuotedStrings() {
        val raw = """{"bgMed":0.95,"fgMed":0.05,"bgCount":12,"fgCount":10,"contrast":16.5}"""
        val quoted = JSONObject.quote(raw)

        assertEquals(raw, CohraDarkWebEngine.unwrapEvalJsonResult(raw))
        assertEquals(raw, CohraDarkWebEngine.unwrapEvalJsonResult(quoted))
        assertNull(CohraDarkWebEngine.unwrapEvalJsonResult(null))
        assertNull(CohraDarkWebEngine.unwrapEvalJsonResult("null"))
        assertNull(CohraDarkWebEngine.unwrapEvalJsonResult("undefined"))

        val parsed = CohraDarkWebEngine.parseProbeJson(quoted)
        assertNotNull(parsed)
        assertEquals(0.95, parsed!!.bgMed, 0.001)
        assertEquals(0.05, parsed.fgMed, 0.001)
        assertEquals(12, parsed.bgCount)
        assertEquals(10, parsed.fgCount)
    }

    // -------------------------------------------------------------------------
    // Multi-Signal Probe Classification Rules
    // -------------------------------------------------------------------------

    @Test
    fun classifyProbe_optOutOnlyLightWinsOverEverything() {
        val p = DarkProbeResult(
            meta = "only light",
            bgMed = 0.05,
            fgMed = 0.9,
            bgCount = 10,
            fgCount = 10,
            contrast = 12.0,
        )
        assertEquals(AutoClass.OPT_OUT_ONLY_LIGHT, CohraDarkWebEngine.classifyProbe(p))

        val pCss = DarkProbeResult(rootScheme = "light only", bgMed = 0.95, bgCount = 8)
        assertEquals(AutoClass.OPT_OUT_ONLY_LIGHT, CohraDarkWebEngine.classifyProbe(pCss))
    }

    @Test
    fun classifyProbe_interactiveCanvasAppExcluded() {
        val p = DarkProbeResult(
            interactiveCanvas = true,
            bgMed = 0.92,
            fgMed = 0.10,
            bgCount = 5,
            fgCount = 5,
            contrast = 11.0,
        )
        assertEquals(AutoClass.CANVAS_APP, CohraDarkWebEngine.classifyProbe(p))
    }

    @Test
    fun classifyProbe_trueNativeDarkDetectedWithoutColorSchemeMeta() {
        val p = DarkProbeResult(
            bgMed = 0.08,
            fgMed = 0.88,
            bgCount = 14,
            fgCount = 12,
            contrast = 10.5,
        )
        assertEquals(AutoClass.NATIVE_DARK, CohraDarkWebEngine.classifyProbe(p))
    }

    @Test
    fun classifyProbe_brokenLightPageClaimingLightDarkGetsOverrideScheme() {
        val p = DarkProbeResult(
            meta = "light dark",
            bgMed = 0.94,
            fgMed = 0.08,
            bgCount = 15,
            fgCount = 15,
            contrast = 13.0,
        )
        assertEquals(AutoClass.FORCE_DARK_OVERRIDE_SCHEME, CohraDarkWebEngine.classifyProbe(p))
    }

    @Test
    fun classifyProbe_ordinaryLightPageGetsForceDark() {
        val p = DarkProbeResult(
            meta = "",
            rootScheme = "normal",
            bgMed = 0.96,
            fgMed = 0.09,
            bgCount = 12,
            fgCount = 12,
            contrast = 14.0,
        )
        assertEquals(AutoClass.FORCE_DARK, CohraDarkWebEngine.classifyProbe(p))
    }

    @Test
    fun classifyProbe_darkHintWithReadableSlateSurfaceIsNativeDark() {
        val p = DarkProbeResult(
            darkHint = true,
            bgMed = 0.18,
            fgMed = 0.86,
            bgCount = 10,
            fgCount = 9,
            contrast = 5.2,
        )
        assertEquals(AutoClass.NATIVE_DARK, CohraDarkWebEngine.classifyProbe(p))
    }

    @Test
    fun classifyProbe_imageHeavyDarkGalleryIsNativeDark() {
        val p = DarkProbeResult(
            imageHeavy = true,
            darkHint = true,
            bgCount = 0,
            fgCount = 0,
        )
        assertEquals(AutoClass.NATIVE_DARK, CohraDarkWebEngine.classifyProbe(p))
    }

    // -------------------------------------------------------------------------
    // Pre-Commit Priority Order & Private Tab Isolation
    // -------------------------------------------------------------------------

    @Test
    fun decidePreCommit_respectsPriorityOrder() {
        // Non-web scheme always off
        val nonWeb = CohraDarkWebEngine.decidePreCommit(
            url = "cohra://home",
            globalEnabled = true,
            siteOverride = SiteDarkMode.FORCE_DARK,
            cachedClass = AutoClass.FORCE_DARK,
            isPrivate = false,
        )
        assertEquals(ResolvedStatus.OFF_SCHEME, nonWeb.status)
        assertFalse(nonWeb.autoDark)
        assertFalse(nonWeb.needsProbe)

        // Global off overrides everything
        val globalOff = CohraDarkWebEngine.decidePreCommit(
            url = "https://example.com",
            globalEnabled = false,
            siteOverride = SiteDarkMode.FORCE_DARK,
            cachedClass = AutoClass.FORCE_DARK,
            isPrivate = false,
        )
        assertEquals(ResolvedStatus.OFF_GLOBAL, globalOff.status)
        assertFalse(globalOff.autoDark)

        // User FORCE_LIGHT overrides cached FORCE_DARK
        val userOff = CohraDarkWebEngine.decidePreCommit(
            url = "https://example.com",
            globalEnabled = true,
            siteOverride = SiteDarkMode.FORCE_LIGHT,
            cachedClass = AutoClass.FORCE_DARK,
            isPrivate = false,
        )
        assertEquals(ResolvedStatus.OFF_USER, userOff.status)
        assertFalse(userOff.autoDark)
        assertEquals(0, userOff.sheetMode)

        // User FORCE_DARK overrides cached NATIVE_DARK and applies sheetMode = 2
        val userOn = CohraDarkWebEngine.decidePreCommit(
            url = "https://example.com",
            globalEnabled = true,
            siteOverride = SiteDarkMode.FORCE_DARK,
            cachedClass = AutoClass.NATIVE_DARK,
            isPrivate = false,
        )
        assertEquals(ResolvedStatus.ON_USER, userOn.status)
        assertTrue(userOn.autoDark)
        assertEquals(2, userOn.sheetMode)
        assertFalse(userOn.needsProbe)

        // Cached NATIVE_DARK skips autoDark and skips probe on normal tab
        val cachedNative = CohraDarkWebEngine.decidePreCommit(
            url = "https://example.com",
            globalEnabled = true,
            siteOverride = SiteDarkMode.AUTO,
            cachedClass = AutoClass.NATIVE_DARK,
            isPrivate = false,
        )
        assertEquals(ResolvedStatus.OFF_NATIVE_DARK, cachedNative.status)
        assertFalse(cachedNative.autoDark)
        assertFalse(cachedNative.needsProbe)

        // Private tab ignores cachedClass and probes fresh while preventing white flash
        val privateTab = CohraDarkWebEngine.decidePreCommit(
            url = "https://example.com",
            globalEnabled = true,
            siteOverride = SiteDarkMode.AUTO,
            cachedClass = AutoClass.NATIVE_DARK,
            isPrivate = true,
        )
        assertEquals(ResolvedStatus.ON_PENDING, privateTab.status)
        assertTrue(privateTab.autoDark)
        assertTrue(privateTab.needsProbe)

        // PDF URLs default off in Auto mode, but respect explicit FORCE_DARK
        val pdfAuto = CohraDarkWebEngine.decidePreCommit(
            url = "https://example.com/file.pdf",
            globalEnabled = true,
            siteOverride = SiteDarkMode.AUTO,
            cachedClass = null,
            isPrivate = false,
        )
        assertEquals(ResolvedStatus.OFF_SCHEME, pdfAuto.status)
        assertFalse(pdfAuto.autoDark)
    }

    // -------------------------------------------------------------------------
    // SiteDarkMode Code Mapping
    // -------------------------------------------------------------------------

    @Test
    fun siteDarkMode_fromCodeDefaultsToAutoForUnknown() {
        assertEquals(SiteDarkMode.AUTO, SiteDarkMode.fromCode(0))
        assertEquals(SiteDarkMode.FORCE_DARK, SiteDarkMode.fromCode(1))
        assertEquals(SiteDarkMode.FORCE_LIGHT, SiteDarkMode.fromCode(2))
        assertEquals(SiteDarkMode.AUTO, SiteDarkMode.fromCode(99))
    }
}
