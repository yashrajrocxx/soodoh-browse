package com.cohra.browser.engine

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CohraReaderSanitizerTest {

    @Test
    fun stripUnsafeHtml_removesScriptsIframesFormsAndEventHandlers() {
        val dirty = """
            <h1 onclick="alert(1)">Hello</h1>
            <script>window.pwned = true;</script>
            <iframe src="https://evil.test"></iframe>
            <form action="/steal"><input type="password"/></form>
            <p onload="evil()">Safe paragraph with <a href="javascript:alert(1)">bad</a> and <a href="/docs/intro">good</a>.</p>
            <img src="data:image/svg+xml,<svg onload=alert(1)>" alt="bad" />
            <img src="/images/hero.png" alt="Hero" />
        """.trimIndent()

        val cleaned = CohraReaderSanitizer.stripUnsafeHtml(dirty)
        assertFalse(cleaned.contains("<script", ignoreCase = true))
        assertFalse(cleaned.contains("<iframe", ignoreCase = true))
        assertFalse(cleaned.contains("<form", ignoreCase = true))
        assertFalse(cleaned.contains("onclick=", ignoreCase = true))
        assertFalse(cleaned.contains("onload=", ignoreCase = true))

        val blocks = CohraReaderSanitizer.parseSanitizedBlocks(dirty, "https://example.com/blog/post")
        val links = blocks.filterIsInstance<ReaderBlock.Paragraph>()
            .flatMap { it.spans }
            .filterIsInstance<ReaderSpan.Link>()
        assertEquals(1, links.size)
        assertEquals("https://example.com/docs/intro", links.first().url)

        val images = blocks.filterIsInstance<ReaderBlock.ImageBlock>()
        assertEquals(1, images.size)
        assertEquals("https://example.com/images/hero.png", images.first().src)
    }

    @Test
    fun sanitizeUrl_rejectsDangerousSchemesAndResolvesRelativeUrls() {
        assertNull(CohraReaderSanitizer.sanitizeUrl("javascript:alert(1)", "https://example.com"))
        assertNull(CohraReaderSanitizer.sanitizeUrl("  JaVaScRiPt:void(0)", "https://example.com"))
        assertNull(CohraReaderSanitizer.sanitizeUrl("data:text/html,<b>hi</b>", "https://example.com"))
        assertNull(CohraReaderSanitizer.sanitizeUrl("vbscript:msgbox(1)", "https://example.com"))
        assertEquals(
            "https://example.com/wiki/Kotlin",
            CohraReaderSanitizer.sanitizeUrl("/wiki/Kotlin", "https://example.com/wiki/Java"),
        )
    }

    @Test
    fun parseReadabilityJson_rejectsShortNonArticlesAndAcceptsRealArticles() {
        val shortPayload = JSONObject()
            .put("title", "Home")
            .put("content", "<p>Too short.</p>")
            .put("textContent", "Too short.")
            .toString()
        assertNull(CohraReaderSanitizer.parseReadabilityJson(shortPayload, "https://example.com"))

        val longText = "Kotlin is a modern statically typed programming language used widely on Android. ".repeat(5)
        val goodPayload = JSONObject()
            .put("title", "Kotlin &amp; Compose")
            .put("byline", "Jane Doe")
            .put("siteName", "Example Blog")
            .put("content", "<h2>Overview</h2><p>$longText</p><blockquote>A calm quote.</blockquote>")
            .put("textContent", longText)
            .toString()

        val article = CohraReaderSanitizer.parseReadabilityJson(goodPayload, "https://example.com/post")
        assertNotNull(article)
        assertEquals("Kotlin & Compose", article!!.title)
        assertEquals("Jane Doe", article.byline)
        assertTrue(article.blocks.any { it is ReaderBlock.Heading })
        assertTrue(article.blocks.any { it is ReaderBlock.Paragraph })
        assertTrue(article.blocks.any { it is ReaderBlock.Blockquote })
    }
}
