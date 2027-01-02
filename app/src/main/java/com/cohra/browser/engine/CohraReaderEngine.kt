package com.cohra.browser.engine

import android.content.Context
import androidx.compose.runtime.Immutable
import org.json.JSONObject
import java.net.URI
import kotlin.math.max
import kotlin.math.roundToInt

enum class ReaderTheme(val key: String, val label: String) {
    DARK("dark", "Dark"),
    LIGHT("light", "Light"),
    SEPIA("sepia", "Sepia"),
    ;

    companion object {
        fun fromKey(raw: String?): ReaderTheme =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: DARK
    }
}

enum class ReaderTypeface(val key: String, val label: String) {
    SANS("sans", "Sans"),
    SERIF("serif", "Serif"),
    MONO("mono", "Mono"),
    ;

    companion object {
        fun fromKey(raw: String?): ReaderTypeface =
            entries.firstOrNull { it.key.equals(raw, ignoreCase = true) } ?: SANS
    }
}

@Immutable
sealed interface ReaderSpan {
    data class Text(val text: String) : ReaderSpan
    data class Bold(val text: String) : ReaderSpan
    data class Italic(val text: String) : ReaderSpan
    data class Code(val text: String) : ReaderSpan
    data class Link(val text: String, val url: String) : ReaderSpan
}

@Immutable
sealed interface ReaderBlock {
    data class Heading(val level: Int, val spans: List<ReaderSpan>) : ReaderBlock
    data class Paragraph(val spans: List<ReaderSpan>) : ReaderBlock
    data class Blockquote(val spans: List<ReaderSpan>) : ReaderBlock
    data class CodeBlock(val code: String) : ReaderBlock
    data class BulletItem(val spans: List<ReaderSpan>) : ReaderBlock
    data class OrderedItem(val index: Int, val spans: List<ReaderSpan>) : ReaderBlock
    data class ImageBlock(val src: String, val alt: String) : ReaderBlock
}

@Immutable
data class ReaderArticle(
    val title: String,
    val byline: String,
    val siteName: String,
    val sourceUrl: String,
    val readMinutes: Int,
    val blocks: List<ReaderBlock>,
    val textLength: Int,
)

/**
 * Pure JVM-testable HTML sanitizer & structured block parser for Mozilla Readability output.
 *
 * Security guarantees:
 * - Removes `<script>`, `<iframe>`, `<object>`, `<embed>`, `<form>`, `<style>`, `<noscript>`, `<svg>`.
 * - Strips all inline `on*` event attributes (`onload`, `onclick`, `onerror`, etc.).
 * - Rejects `javascript:`, `vbscript:`, and `data:` URLs on links and images.
 * - Resolves relative `href` / `src` against the page's base URL cleanly.
 * - Outputs pure native Kotlin data blocks (never rendered in an unsafe WebView) for 100% XSS immunity.
 */
object CohraReaderSanitizer {
    const val MIN_ARTICLE_CHARS = 150

    private val DANGEROUS_BLOCK_TAGS = listOf(
        "script", "iframe", "object", "embed", "form", "style", "noscript", "svg", "template", "canvas",
    )

    private val DANGEROUS_PAIR_REGEXES = DANGEROUS_BLOCK_TAGS.map { tag ->
        Regex("""<$tag\b[^>]*>.*?</$tag\s*>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    }

    private val DANGEROUS_SELF_CLOSING_REGEX = Regex(
        """</?(?:script|iframe|object|embed|form|style|noscript|svg|input|button|select|textarea)\b[^>]*>""",
        RegexOption.IGNORE_CASE,
    )

    private val EVENT_ATTR_REGEX = Regex(
        """\s+on[a-z0-9_-]+\s*=\s*(?:"[^"]*"|'[^']*'|[^\s>]+)""",
        RegexOption.IGNORE_CASE,
    )

    private val COMMENT_REGEX = Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL)

    private val BLOCK_REGEX = Regex(
        """<(h[1-4]|p|blockquote|pre|li|img)\b([^>]*)>(.*?)</\1\s*>|<img\b([^>]*)/?>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )

    private val OL_REGEX = Regex("""<ol\b[^>]*>(.*?)</ol\s*>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val LI_REGEX = Regex("""<li\b[^>]*>(.*?)</li\s*>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    private val INLINE_TOKEN_REGEX = Regex(
        """<(a|strong|b|em|i|code)\b([^>]*)>(.*?)</\1\s*>|<br\s*/?>|([^<]+)""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )

    private val ATTR_REGEX = Regex(
        """([a-zA-Z0-9_-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""",
    )

    private val ANY_TAG_REGEX = Regex("""<[^>]+>""")
    private val MULTI_WS_REGEX = Regex("""[ \t\r\n]+""")

    /**
     * Strips dangerous tags, comments, and `on*` event attributes from raw HTML.
     */
    fun stripUnsafeHtml(rawHtml: String): String {
        var clean = COMMENT_REGEX.replace(rawHtml, "")
        for (rx in DANGEROUS_PAIR_REGEXES) {
            clean = rx.replace(clean, "")
        }
        clean = DANGEROUS_SELF_CLOSING_REGEX.replace(clean, "")
        clean = EVENT_ATTR_REGEX.replace(clean, "")
        return clean
    }

    /**
     * Resolves [rawUrl] against [baseUrl] and allows ONLY `http://` and `https://` URLs.
     * Returns `null` for `javascript:`, `data:`, `vbscript:`, or malformed URLs.
     */
    fun sanitizeUrl(rawUrl: String?, baseUrl: String): String? {
        val raw = decodeHtmlEntities(rawUrl.orEmpty()).trim()
        if (raw.isEmpty() || raw.startsWith("#")) return null
        val lower = raw.lowercase().replace(Regex("""[\u0000-\u0020]+"""), "")
        if (lower.startsWith("javascript:") || lower.startsWith("vbscript:") || lower.startsWith("data:")) {
            return null
        }
        val resolved = runCatching {
            val base = if (baseUrl.isNotBlank()) URI(baseUrl) else null
            val target = if (base != null) base.resolve(raw) else URI(raw)
            target.toString()
        }.getOrNull() ?: return null
        val scheme = resolved.substringBefore("://", "").lowercase()
        return if (scheme == "http" || scheme == "https") resolved else null
    }

    /**
     * Parses a sanitized Readability HTML fragment into native [ReaderBlock] elements.
     */
    fun parseSanitizedBlocks(rawHtml: String, baseUrl: String): List<ReaderBlock> {
        val safeHtml = stripUnsafeHtml(rawHtml)
        // Track ordered-list items so we can number them cleanly.
        val orderedListSnippets = HashSet<String>()
        OL_REGEX.findAll(safeHtml).forEach { olMatch ->
            LI_REGEX.findAll(olMatch.groupValues[1]).forEach { liMatch ->
                orderedListSnippets.add(liMatch.value)
            }
        }

        val blocks = mutableListOf<ReaderBlock>()
        var orderedCounter = 0
        var lastWasOrdered = false

        for (match in BLOCK_REGEX.findAll(safeHtml)) {
            val imgSelfAttrs = match.groupValues[4]
            if (imgSelfAttrs.isNotEmpty() || match.groupValues[1].equals("img", ignoreCase = true)) {
                val attrs = parseAttributes(imgSelfAttrs.ifEmpty { match.groupValues[2] })
                val src = sanitizeUrl(attrs["src"], baseUrl)
                if (src != null) {
                    val alt = decodeHtmlEntities(attrs["alt"].orEmpty()).trim()
                    blocks.add(ReaderBlock.ImageBlock(src = src, alt = alt))
                }
                lastWasOrdered = false
                continue
            }

            val tag = match.groupValues[1].lowercase()
            val inner = match.groupValues[3]
            when (tag) {
                "h1", "h2", "h3", "h4" -> {
                    val spans = parseInlineSpans(inner, baseUrl)
                    if (spans.isNotEmpty()) {
                        blocks.add(ReaderBlock.Heading(level = tag[1].digitToInt(), spans = spans))
                    }
                    lastWasOrdered = false
                }
                "p" -> {
                    // Extract standalone image inside <p><img .../></p> if present.
                    val imgMatch = Regex("""<img\b([^>]*)/?>""", RegexOption.IGNORE_CASE).find(inner)
                    val spans = parseInlineSpans(inner, baseUrl)
                    if (spans.isNotEmpty()) {
                        blocks.add(ReaderBlock.Paragraph(spans))
                    }
                    if (imgMatch != null) {
                        val attrs = parseAttributes(imgMatch.groupValues[1])
                        val src = sanitizeUrl(attrs["src"], baseUrl)
                        if (src != null) {
                            blocks.add(ReaderBlock.ImageBlock(src = src, alt = decodeHtmlEntities(attrs["alt"].orEmpty()).trim()))
                        }
                    }
                    lastWasOrdered = false
                }
                "blockquote" -> {
                    val spans = parseInlineSpans(inner, baseUrl)
                    if (spans.isNotEmpty()) {
                        blocks.add(ReaderBlock.Blockquote(spans))
                    }
                    lastWasOrdered = false
                }
                "pre" -> {
                    val codeText = decodeHtmlEntities(ANY_TAG_REGEX.replace(inner, "")).trim()
                    if (codeText.isNotEmpty()) {
                        blocks.add(ReaderBlock.CodeBlock(codeText))
                    }
                    lastWasOrdered = false
                }
                "li" -> {
                    val spans = parseInlineSpans(inner, baseUrl)
                    if (spans.isNotEmpty()) {
                        if (match.value in orderedListSnippets) {
                            orderedCounter = if (lastWasOrdered) orderedCounter + 1 else 1
                            blocks.add(ReaderBlock.OrderedItem(orderedCounter, spans))
                            lastWasOrdered = true
                        } else {
                            blocks.add(ReaderBlock.BulletItem(spans))
                            lastWasOrdered = false
                        }
                    }
                }
            }
        }

        // Fallback if Readability wrapped text purely in <div>s without <p> tags.
        if (blocks.isEmpty()) {
            val plain = decodeHtmlEntities(ANY_TAG_REGEX.replace(safeHtml, "\n"))
                .split(Regex("""\n{2,}"""))
                .map { MULTI_WS_REGEX.replace(it, " ").trim() }
                .filter { it.isNotEmpty() }
            plain.forEach { para ->
                blocks.add(ReaderBlock.Paragraph(listOf(ReaderSpan.Text(para))))
            }
        }

        return blocks
    }

    /**
     * Parses a JSON payload emitted by the isolated-world Readability extraction script.
     * Returns `null` if no readable article (>= 150 chars) was detected.
     */
    fun parseReadabilityJson(rawJson: String?, sourceUrl: String): ReaderArticle? {
        if (rawJson.isNullOrBlank() || rawJson == "null" || rawJson == "\"null\"") return null
        val unwrapped = if (rawJson.startsWith("\"") && rawJson.endsWith("\"")) {
            runCatching { org.json.JSONTokener(rawJson).nextValue() as? String }.getOrNull() ?: rawJson
        } else {
            rawJson
        }
        if (unwrapped.isBlank() || unwrapped == "null") return null
        val obj = runCatching { JSONObject(unwrapped) }.getOrNull() ?: return null
        val contentHtml = obj.optString("content", "")
        val rawText = obj.optString("textContent", "").trim()
        if (contentHtml.isBlank() || rawText.length < MIN_ARTICLE_CHARS) return null

        val blocks = parseSanitizedBlocks(contentHtml, sourceUrl)
        if (blocks.isEmpty()) return null

        val title = decodeHtmlEntities(obj.optString("title", "")).trim()
            .ifBlank { SiteZoomStore.normalizeHost(sourceUrl).ifBlank { "Article" } }
        val byline = decodeHtmlEntities(obj.optString("byline", "")).trim()
        val siteName = decodeHtmlEntities(obj.optString("siteName", "")).trim()
            .ifBlank { SiteZoomStore.normalizeHost(sourceUrl) }
        val wordCount = rawText.split(Regex("""\s+""")).count { it.isNotBlank() }
        val readMinutes = max(1, (wordCount / 220.0).roundToInt())

        return ReaderArticle(
            title = title,
            byline = byline,
            siteName = siteName,
            sourceUrl = sourceUrl,
            readMinutes = readMinutes,
            blocks = blocks,
            textLength = rawText.length,
        )
    }

    private fun parseInlineSpans(fragment: String, baseUrl: String): List<ReaderSpan> {
        val result = mutableListOf<ReaderSpan>()
        for (match in INLINE_TOKEN_REGEX.findAll(fragment)) {
            val tag = match.groupValues[1].lowercase()
            val attrsRaw = match.groupValues[2]
            val inner = match.groupValues[3]
            val plainText = match.groupValues[4]

            when {
                match.value.startsWith("<br", ignoreCase = true) -> {
                    result.add(ReaderSpan.Text("\n"))
                }
                plainText.isNotEmpty() -> {
                    val cleaned = normalizeInlineText(decodeHtmlEntities(plainText))
                    if (cleaned.isNotEmpty()) result.add(ReaderSpan.Text(cleaned))
                }
                tag == "a" -> {
                    val text = normalizeInlineText(decodeHtmlEntities(ANY_TAG_REGEX.replace(inner, ""))).trim()
                    if (text.isNotEmpty()) {
                        val attrs = parseAttributes(attrsRaw)
                        val href = sanitizeUrl(attrs["href"], baseUrl)
                        if (href != null) {
                            result.add(ReaderSpan.Link(text = text, url = href))
                        } else {
                            result.add(ReaderSpan.Text(text))
                        }
                    }
                }
                tag == "strong" || tag == "b" -> {
                    val text = normalizeInlineText(decodeHtmlEntities(ANY_TAG_REGEX.replace(inner, "")))
                    if (text.isNotBlank()) result.add(ReaderSpan.Bold(text))
                }
                tag == "em" || tag == "i" -> {
                    val text = normalizeInlineText(decodeHtmlEntities(ANY_TAG_REGEX.replace(inner, "")))
                    if (text.isNotBlank()) result.add(ReaderSpan.Italic(text))
                }
                tag == "code" -> {
                    val text = decodeHtmlEntities(ANY_TAG_REGEX.replace(inner, ""))
                    if (text.isNotBlank()) result.add(ReaderSpan.Code(text))
                }
            }
        }
        // Trim leading/trailing whitespace on the assembled block.
        if (result.isEmpty()) return emptyList()
        val first = result.first()
        if (first is ReaderSpan.Text) {
            val trimmed = first.text.trimStart()
            if (trimmed.isEmpty()) result.removeAt(0) else result[0] = ReaderSpan.Text(trimmed)
        }
        if (result.isEmpty()) return emptyList()
        val last = result.last()
        if (last is ReaderSpan.Text) {
            val trimmed = last.text.trimEnd()
            if (trimmed.isEmpty()) result.removeAt(result.lastIndex) else result[result.lastIndex] = ReaderSpan.Text(trimmed)
        }
        return result
    }

    private fun parseAttributes(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        for (m in ATTR_REGEX.findAll(raw)) {
            val name = m.groupValues[1].lowercase()
            val value = m.groupValues[2].ifEmpty { m.groupValues[3].ifEmpty { m.groupValues[4] } }
            map[name] = value
        }
        return map
    }

    private fun normalizeInlineText(raw: String): String =
        MULTI_WS_REGEX.replace(raw, " ")

    fun decodeHtmlEntities(raw: String): String {
        if (!raw.contains('&')) return raw
        var out = raw
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&mdash;", "\u2014")
            .replace("&ndash;", "\u2013")
            .replace("&hellip;", "\u2026")
            .replace("&rsquo;", "\u2019")
            .replace("&lsquo;", "\u2018")
            .replace("&rdquo;", "\u201D")
            .replace("&ldquo;", "\u201C")
        // Decode numeric decimal and hex entities
        out = Regex("""&#(\d+);""").replace(out) { m ->
            val code = m.groupValues[1].toIntOrNull()
            if (code != null && code in 1..0x10FFFF) String(Character.toChars(code)) else m.value
        }
        out = Regex("""&#x([0-9a-fA-F]+);""").replace(out) { m ->
            val code = m.groupValues[1].toIntOrNull(16)
            if (code != null && code in 1..0x10FFFF) String(Character.toChars(code)) else m.value
        }
        return out
    }
}

/**
 * On-demand Reader Mode loader — loads Mozilla's Apache-2.0 `Readability.js` strictly when the
 * user taps "Reader view" (zero background cost, zero live DOM mutation).
 */
object CohraReaderEngine {
    const val ISOLATED_WORLD = "cohra_reader"
    private const val ASSET_PATH = "reader/Readability.js"

    @Volatile
    private var cachedReadabilitySource: String? = null

    private fun loadReadabilityJs(context: Context): String? {
        cachedReadabilitySource?.let { return it }
        return synchronized(this) {
            cachedReadabilitySource ?: runCatching {
                context.applicationContext.assets.open(ASSET_PATH).bufferedReader().use { it.readText() }
            }.getOrNull()?.also { cachedReadabilitySource = it }
        }
    }

    /**
     * Builds the self-contained isolated-world script that clones the live DOM, runs Mozilla
     * `Readability(clone).parse()`, and returns a JSON string (or `"null"`).
     */
    fun buildExtractionScript(context: Context): String? {
        val lib = loadReadabilityJs(context) ?: return null
        return buildString(lib.length + 512) {
            append("(function() {\n")
            append("try {\n")
            append("if (typeof Readability === 'undefined') {\n")
            append(lib)
            append("\n}\n")
            append("var clone = document.cloneNode(true);\n")
            append("var article = new Readability(clone).parse();\n")
            append("if (!article || !article.content) return 'null';\n")
            append("return JSON.stringify({\n")
            append("  title: article.title || document.title || '',\n")
            append("  byline: article.byline || '',\n")
            append("  siteName: article.siteName || '',\n")
            append("  content: article.content || '',\n")
            append("  textContent: article.textContent || ''\n")
            append("});\n")
            append("} catch (e) { return 'null'; }\n")
            append("})();")
        }
    }
}
