package com.cohra.browser.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class CohraZoomManagerTest {

    @Test
    fun percentToChromiumZoomLevel_matchesLogScale() {
        assertEquals(0.0, SiteZoomStore.percentToChromiumZoomLevel(100), 1e-9)
        for (pct in SiteZoomStore.STEPS) {
            val level = SiteZoomStore.percentToChromiumZoomLevel(pct)
            val reconstructed = 1.2.pow(level) * 100.0
            assertEquals(pct.toDouble(), reconstructed, 1e-6)
        }
    }

    @Test
    fun stepUpDownReset_andPersistenceRoundTrip() {
        val store = SiteZoomStore()
        assertEquals(100, store.getZoomPercent("https://www.Example.com/path", isPrivate = false))

        assertEquals(110, store.stepUp("https://www.example.com/a", isPrivate = false))
        assertEquals(125, store.stepUp("https://example.com/b", isPrivate = false))
        assertEquals(125, store.getZoomPercent("https://www.example.com/c", isPrivate = false))

        // Persist & reload
        val json = store.serializePersistedJson()
        val reloaded = SiteZoomStore()
        reloaded.loadPersistedJson(json)
        assertEquals(125, reloaded.getZoomPercent("https://example.com", isPrivate = false))

        // Step down & reset removes non-100% override
        assertEquals(110, reloaded.stepDown("https://example.com", isPrivate = false))
        assertEquals(100, reloaded.resetZoom("https://example.com", isPrivate = false))
        assertTrue(reloaded.persistedSnapshot().isEmpty())
    }

    @Test
    fun privateZoom_staysEphemeralAndNeverLeaksToPersisted() {
        val store = SiteZoomStore()
        store.setZoomPercent("https://news.ycombinator.com", 140, isPrivate = true)

        assertEquals(140, store.getZoomPercent("https://news.ycombinator.com", isPrivate = true))
        assertEquals(100, store.getZoomPercent("https://news.ycombinator.com", isPrivate = false))
        assertTrue(store.persistedSnapshot().isEmpty())

        store.clearPrivateSession()
        assertEquals(100, store.getZoomPercent("https://news.ycombinator.com", isPrivate = true))
    }

    @Test
    fun zoomableUrl_andHostNormalization() {
        assertTrue(SiteZoomStore.isZoomableUrl("https://en.wikipedia.org/wiki/Kotlin"))
        assertTrue(SiteZoomStore.isZoomableUrl("http://example.com"))
        assertFalse(SiteZoomStore.isZoomableUrl("cohra://home"))
        assertFalse(SiteZoomStore.isZoomableUrl("about:blank"))
        assertEquals("en.wikipedia.org", SiteZoomStore.normalizeHost("https://en.wikipedia.org/wiki/Kotlin"))
        assertEquals("example.com", SiteZoomStore.normalizeHost("https://www.example.com:8443/test"))
    }
}
