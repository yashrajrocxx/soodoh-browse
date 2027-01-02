package com.cohra.browser.engine

import com.cohra.browser.state.SearchEngine
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * 1-tap secondary search engine chips displayed in [UrlBottomSheet] while typing a search query.
 * Dispatching a chip navigates straight to that engine without mutating the user's default engine.
 */
enum class CohraSearchChip(
    val label: String,
    val urlTemplate: String,
    val matchingDefaultEngine: SearchEngine? = null,
) {
    GOOGLE("Google", "https://www.google.com/search?q=%s", SearchEngine.GOOGLE),
    DDG("DDG", "https://duckduckgo.com/?q=%s", SearchEngine.DUCKDUCKGO),
    GITHUB("GitHub", "https://github.com/search?q=%s", null),
    YOUTUBE("YouTube", "https://m.youtube.com/results?search_query=%s", null),
    REDDIT("Reddit", "https://www.reddit.com/search/?q=%s", null),
    ;

    fun buildSearchUrl(query: String): String {
        val encoded = URLEncoder.encode(query.trim(), StandardCharsets.UTF_8.name())
        return urlTemplate.replace("%s", encoded)
    }
}

object CohraSearchChips {
    private val SCHEME_PREFIXES = listOf(
        "http://",
        "https://",
        "cohra://",
        "chrome://",
        "about:",
        "file://",
        "javascript:",
        "data:",
        "mailto:",
        "tel:",
    )

    private val IPV4_REGEX = Regex("""^\d{1,3}(\.\d{1,3}){3}(:\d+)?(/.*)?$""")
    private val HOST_WITH_TLD_REGEX = Regex("""^[a-z0-9-]+(\.[a-z0-9-]+)+(:\d+)?(/.*)?$""", RegexOption.IGNORE_CASE)

    /**
     * Returns `true` only when [input] looks like a search query rather than a direct URL or domain.
     */
    fun shouldShowSearchChips(input: String): Boolean {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return false
        val lower = trimmed.lowercase()
        if (SCHEME_PREFIXES.any { lower.startsWith(it) }) return false
        if (trimmed.any { it.isWhitespace() }) return true
        if (lower == "localhost" || lower.startsWith("localhost:") || lower.startsWith("localhost/")) {
            return false
        }
        if (IPV4_REGEX.matches(trimmed)) return false
        if (HOST_WITH_TLD_REGEX.matches(trimmed)) {
            val hostPart = trimmed.substringBefore('/').substringBefore(':')
            val tld = hostPart.substringAfterLast('.')
            if (tld.length >= 2 && tld.all { it.isLetter() }) {
                return false
            }
        }
        return true
    }

    /**
     * Returns the ordered 1-tap chips omitting the chip that already matches [defaultEngine].
     */
    fun chipsForDefaultEngine(defaultEngine: SearchEngine): List<CohraSearchChip> =
        CohraSearchChip.entries.filter { it.matchingDefaultEngine != defaultEngine }
}
