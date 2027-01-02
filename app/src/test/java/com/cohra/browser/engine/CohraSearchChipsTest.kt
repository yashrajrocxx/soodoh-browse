package com.cohra.browser.engine

import com.cohra.browser.state.SearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CohraSearchChipsTest {

    @Test
    fun shouldShowSearchChips_distinguishesQueriesFromUrls() {
        assertFalse(CohraSearchChips.shouldShowSearchChips(""))
        assertFalse(CohraSearchChips.shouldShowSearchChips("   "))
        assertFalse(CohraSearchChips.shouldShowSearchChips("https://github.com/android"))
        assertFalse(CohraSearchChips.shouldShowSearchChips("http://example.com"))
        assertFalse(CohraSearchChips.shouldShowSearchChips("cohra://settings"))
        assertFalse(CohraSearchChips.shouldShowSearchChips("github.com"))
        assertFalse(CohraSearchChips.shouldShowSearchChips("docs.rs/tokio"))
        assertFalse(CohraSearchChips.shouldShowSearchChips("localhost:8080"))
        assertFalse(CohraSearchChips.shouldShowSearchChips("192.168.1.1"))

        assertTrue(CohraSearchChips.shouldShowSearchChips("kotlin coroutines"))
        assertTrue(CohraSearchChips.shouldShowSearchChips("weather"))
        assertTrue(CohraSearchChips.shouldShowSearchChips("how to bake bread"))
        assertTrue(CohraSearchChips.shouldShowSearchChips("android 16 release date"))
    }

    @Test
    fun chipsForDefaultEngine_omitsCurrentDefaultEngine() {
        val forGoogle = CohraSearchChips.chipsForDefaultEngine(SearchEngine.GOOGLE)
        assertFalse(CohraSearchChip.GOOGLE in forGoogle)
        assertTrue(CohraSearchChip.DDG in forGoogle)
        assertTrue(CohraSearchChip.GITHUB in forGoogle)
        assertTrue(CohraSearchChip.YOUTUBE in forGoogle)
        assertTrue(CohraSearchChip.REDDIT in forGoogle)

        val forDdg = CohraSearchChips.chipsForDefaultEngine(SearchEngine.DUCKDUCKGO)
        assertFalse(CohraSearchChip.DDG in forDdg)
        assertTrue(CohraSearchChip.GOOGLE in forDdg)
    }

    @Test
    fun buildSearchUrl_encodesQuerySafely() {
        assertEquals(
            "https://github.com/search?q=jetpack+compose+%26+cefrium",
            CohraSearchChip.GITHUB.buildSearchUrl("  jetpack compose & cefrium  "),
        )
        assertEquals(
            "https://m.youtube.com/results?search_query=lo-fi+beats",
            CohraSearchChip.YOUTUBE.buildSearchUrl("lo-fi beats"),
        )
        assertEquals(
            "https://www.reddit.com/search/?q=android+browsers",
            CohraSearchChip.REDDIT.buildSearchUrl("android browsers"),
        )
    }
}
