package com.cohra.browser.ui.components.cohra

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.ClickableText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cohra.browser.engine.ReaderArticle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import com.cohra.browser.engine.ReaderBlock
import com.cohra.browser.engine.ReaderSpan
import com.cohra.browser.engine.ReaderTheme
import com.cohra.browser.engine.ReaderTypeface
import com.cohra.browser.ui.components.CohraIcon
import com.cohra.browser.ui.icons.PixelIcons
import com.cohra.browser.ui.motion.cohraPress
import com.cohra.browser.ui.theme.Cohra
import com.cohra.browser.ui.theme.CohraMetrics
import com.cohra.browser.ui.theme.CohraType

@Immutable
private data class ReaderPalette(
    val bg: Color,
    val surface: Color,
    val border: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val accent: Color,
    val codeBg: Color,
)

private fun readerPaletteFor(theme: ReaderTheme, brandAccent: Color): ReaderPalette = when (theme) {
    ReaderTheme.DARK -> ReaderPalette(
        bg = Color(0xFF0A0B0E),
        surface = Color(0xFF13151B),
        border = Color(0xFF232732),
        textPrimary = Color(0xFFECEEF2),
        textSecondary = Color(0xFFB4B9C6),
        textMuted = Color(0xFF7B8294),
        accent = brandAccent,
        codeBg = Color(0xFF161922),
    )
    ReaderTheme.LIGHT -> ReaderPalette(
        bg = Color(0xFFFAFAFA),
        surface = Color(0xFFF0F1F4),
        border = Color(0xFFE0E3EA),
        textPrimary = Color(0xFF151821),
        textSecondary = Color(0xFF424958),
        textMuted = Color(0xFF6B7280),
        accent = brandAccent,
        codeBg = Color(0xFFECEEF3),
    )
    ReaderTheme.SEPIA -> ReaderPalette(
        bg = Color(0xFFF4ECD8),
        surface = Color(0xFFEBE0C6),
        border = Color(0xFFD8C9A6),
        textPrimary = Color(0xFF2C2418),
        textSecondary = Color(0xFF534532),
        textMuted = Color(0xFF7D6C54),
        accent = Color(0xFFC2591A),
        codeBg = Color(0xFFE8DCC2),
    )
}

private fun fontFamilyFor(typeface: ReaderTypeface): FontFamily = when (typeface) {
    ReaderTypeface.SANS -> FontFamily.SansSerif
    ReaderTypeface.SERIF -> FontFamily.Serif
    ReaderTypeface.MONO -> FontFamily.Monospace
}

private val READER_TEXT_STEPS = listOf(85, 95, 100, 110, 120, 130, 140)

/**
 * Full-screen distraction-free native Jetpack Compose Reader Mode overlay.
 * Renders sanitized [ReaderArticle] blocks at 120Hz with zero WebView overhead and 100% XSS safety.
 */
@Composable
fun ReaderModeOverlay(
    article: ReaderArticle,
    theme: ReaderTheme,
    typeface: ReaderTypeface,
    textSizePercent: Int,
    onSelectTheme: (ReaderTheme) -> Unit,
    onSelectTypeface: (ReaderTypeface) -> Unit,
    onSelectTextSizePercent: (Int) -> Unit,
    onOpenLink: (String) -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Cohra.colors
    val haptics = LocalHapticFeedback.current
    val palette = remember(theme, colors.brand500) { readerPaletteFor(theme, colors.brand500) }
    val fontFamily = remember(typeface) { fontFamilyFor(typeface) }
    val scale = (textSizePercent.coerceIn(85, 140)) / 100f
    var showAppearanceSheet by remember { mutableStateOf(false) }

    BackHandler(enabled = true) {
        if (showAppearanceSheet) {
            showAppearanceSheet = false
        } else {
            onExit()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.bg)
            .testTag("reader_mode_overlay"),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Minimal editorial top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val backInteraction = remember { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .cohraPress(backInteraction, targetScale = 0.94f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(
                            interactionSource = backInteraction,
                            indication = null,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onExit()
                            },
                        )
                        .padding(horizontal = 8.dp, vertical = 8.dp)
                        .testTag("reader_exit_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CohraIcon(
                        imageVector = PixelIcons.ArrowLeft,
                        contentDescription = "Exit reader view",
                        tint = palette.textPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                    BasicText(
                        text = "${article.readMinutes} min read",
                        style = CohraType.Caption.copy(
                            color = palette.textMuted,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                    )
                }

                val aaInteraction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .cohraPress(aaInteraction, targetScale = 0.94f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.surface)
                        .border(CohraMetrics.HairlineThin, palette.border, RoundedCornerShape(10.dp))
                        .clickable(
                            interactionSource = aaInteraction,
                            indication = null,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showAppearanceSheet = true
                            },
                        )
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                        .testTag("reader_appearance_button"),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = "Aa",
                        style = CohraType.Label.copy(
                            color = palette.textPrimary,
                            fontWeight = FontWeight.SemiBold,
                        ),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(CohraMetrics.HairlineThin)
                    .background(palette.border),
            )

            // Article body
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.TopCenter,
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 680.dp)
                        .navigationBarsPadding(),
                    contentPadding = PaddingValues(horizontal = 22.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item(key = "reader_header") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (article.siteName.isNotBlank()) {
                                BasicText(
                                    text = article.siteName.uppercase(),
                                    style = CohraType.Caption.copy(
                                        color = palette.accent,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 0.8.sp,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicText(
                                text = article.title,
                                style = TextStyle(
                                    fontFamily = fontFamily,
                                    fontSize = (26f * scale).sp,
                                    lineHeight = (33f * scale).sp,
                                    fontWeight = FontWeight.Bold,
                                    color = palette.textPrimary,
                                ),
                            )
                            val meta = buildList {
                                if (article.byline.isNotBlank()) add(article.byline)
                                add("${article.readMinutes} min read")
                            }.joinToString(" · ")
                            BasicText(
                                text = meta,
                                style = CohraType.Caption.copy(
                                    color = palette.textMuted,
                                ),
                            )
                            Spacer(Modifier.height(6.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(CohraMetrics.HairlineThin)
                                    .background(palette.border),
                            )
                        }
                    }

                    items(article.blocks) { block ->
                        ReaderBlockView(
                            block = block,
                            palette = palette,
                            fontFamily = fontFamily,
                            scale = scale,
                            onOpenLink = onOpenLink,
                        )
                    }

                    item(key = "reader_footer") {
                        Spacer(Modifier.height(32.dp))
                    }
                }
            }
        }

        // Unified GestureBottomSheet for Aa typography & theme controls (no X close button)
        GestureBottomSheet(
            visible = showAppearanceSheet,
            onDismiss = { showAppearanceSheet = false },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .testTag("reader_appearance_sheet"),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                // Theme selector
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BasicText(
                        text = "Theme",
                        style = CohraType.Caption.copy(
                            color = colors.textMuted,
                            fontWeight = FontWeight.SemiBold,
                        ),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ReaderTheme.entries.forEach { option ->
                            val selected = option == theme
                            val swatchBg = when (option) {
                                ReaderTheme.DARK -> Color(0xFF0A0B0E)
                                ReaderTheme.LIGHT -> Color(0xFFFAFAFA)
                                ReaderTheme.SEPIA -> Color(0xFFF4ECD8)
                            }
                            val swatchFg = when (option) {
                                ReaderTheme.DARK -> Color(0xFFECEEF2)
                                ReaderTheme.LIGHT -> Color(0xFF151821)
                                ReaderTheme.SEPIA -> Color(0xFF2C2418)
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(swatchBg)
                                    .border(
                                        width = if (selected) 1.5.dp else CohraMetrics.HairlineThin,
                                        color = if (selected) colors.brand500 else colors.borderDefault,
                                        shape = RoundedCornerShape(10.dp),
                                    )
                                    .clickable {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelectTheme(option)
                                    }
                                    .padding(vertical = 11.dp)
                                    .testTag("reader_theme_${option.key}"),
                                contentAlignment = Alignment.Center,
                            ) {
                                BasicText(
                                    text = option.label,
                                    style = CohraType.Label.copy(
                                        color = swatchFg,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    ),
                                )
                            }
                        }
                    }
                }

                // Typeface selector
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BasicText(
                        text = "Typeface",
                        style = CohraType.Caption.copy(
                            color = colors.textMuted,
                            fontWeight = FontWeight.SemiBold,
                        ),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ReaderTypeface.entries.forEach { option ->
                            val selected = option == typeface
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (selected) colors.brand500.copy(alpha = 0.14f) else colors.bgInput)
                                    .border(
                                        width = if (selected) 1.5.dp else CohraMetrics.HairlineThin,
                                        color = if (selected) colors.brand500 else colors.borderDefault,
                                        shape = RoundedCornerShape(10.dp),
                                    )
                                    .clickable {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelectTypeface(option)
                                    }
                                    .padding(vertical = 11.dp)
                                    .testTag("reader_font_${option.key}"),
                                contentAlignment = Alignment.Center,
                            ) {
                                BasicText(
                                    text = option.label,
                                    style = TextStyle(
                                        fontFamily = fontFamilyFor(option),
                                        fontSize = 14.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (selected) colors.brand500 else colors.textDefault,
                                    ),
                                )
                            }
                        }
                    }
                }

                // Text size stepper (85% - 140%)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BasicText(
                        text = "Text size",
                        style = CohraType.Caption.copy(
                            color = colors.textMuted,
                            fontWeight = FontWeight.SemiBold,
                        ),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.bgInput)
                            .border(CohraMetrics.HairlineThin, colors.borderDefault, RoundedCornerShape(12.dp))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        val currentIdx = READER_TEXT_STEPS.indexOfFirst { it >= textSizePercent }
                            .let { if (it < 0) READER_TEXT_STEPS.lastIndex else it }
                        val canDecrease = currentIdx > 0
                        val canIncrease = currentIdx < READER_TEXT_STEPS.lastIndex

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = canDecrease) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectTextSizePercent(READER_TEXT_STEPS[(currentIdx - 1).coerceAtLeast(0)])
                                }
                                .padding(horizontal = 18.dp, vertical = 8.dp)
                                .testTag("reader_size_minus"),
                            contentAlignment = Alignment.Center,
                        ) {
                            BasicText(
                                text = "−",
                                style = CohraType.Heading.copy(
                                    color = if (canDecrease) colors.textDefault else colors.textHint,
                                ),
                            )
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = textSizePercent != 100) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectTextSizePercent(100)
                                }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            BasicText(
                                text = "${textSizePercent}%",
                                style = CohraType.Tabular.copy(
                                    color = if (textSizePercent != 100) colors.brand500 else colors.textDefault,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                            )
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = canIncrease) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectTextSizePercent(READER_TEXT_STEPS[(currentIdx + 1).coerceAtMost(READER_TEXT_STEPS.lastIndex)])
                                }
                                .padding(horizontal = 18.dp, vertical = 8.dp)
                                .testTag("reader_size_plus"),
                            contentAlignment = Alignment.Center,
                        ) {
                            BasicText(
                                text = "+",
                                style = CohraType.Heading.copy(
                                    color = if (canIncrease) colors.textDefault else colors.textHint,
                                ),
                            )
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun ReaderBlockView(
    block: ReaderBlock,
    palette: ReaderPalette,
    fontFamily: FontFamily,
    scale: Float,
    onOpenLink: (String) -> Unit,
) {
    val bodyStyle = TextStyle(
        fontFamily = fontFamily,
        fontSize = (17f * scale).sp,
        lineHeight = (27f * scale).sp,
        color = palette.textPrimary,
    )

    when (block) {
        is ReaderBlock.Heading -> {
            val sizeSp = when (block.level) {
                1 -> 23f
                2 -> 20f
                3 -> 18f
                else -> 16.5f
            }
            val style = TextStyle(
                fontFamily = fontFamily,
                fontSize = (sizeSp * scale).sp,
                lineHeight = ((sizeSp + 7f) * scale).sp,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary,
            )
            ReaderSpansText(
                spans = block.spans,
                style = style,
                palette = palette,
                onOpenLink = onOpenLink,
                modifier = Modifier.padding(top = 6.dp),
            )
        }

        is ReaderBlock.Paragraph -> {
            ReaderSpansText(
                spans = block.spans,
                style = bodyStyle,
                palette = palette,
                onOpenLink = onOpenLink,
            )
        }

        is ReaderBlock.Blockquote -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(palette.surface.copy(alpha = 0.55f))
                    .padding(vertical = 10.dp, horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(22.dp)
                        .background(palette.accent, RoundedCornerShape(2.dp)),
                )
                ReaderSpansText(
                    spans = block.spans,
                    style = bodyStyle.copy(
                        fontStyle = FontStyle.Italic,
                        color = palette.textSecondary,
                    ),
                    palette = palette,
                    onOpenLink = onOpenLink,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        is ReaderBlock.CodeBlock -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.codeBg)
                    .border(CohraMetrics.HairlineThin, palette.border, RoundedCornerShape(10.dp))
                    .horizontalScroll(rememberScrollState())
                    .padding(14.dp),
            ) {
                BasicText(
                    text = block.code,
                    style = TextStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = (13.5f * scale).sp,
                        lineHeight = (20f * scale).sp,
                        color = palette.textPrimary,
                    ),
                )
            }
        }

        is ReaderBlock.BulletItem -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BasicText(
                    text = "•",
                    style = bodyStyle.copy(color = palette.accent, fontWeight = FontWeight.Bold),
                )
                ReaderSpansText(
                    spans = block.spans,
                    style = bodyStyle,
                    palette = palette,
                    onOpenLink = onOpenLink,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        is ReaderBlock.OrderedItem -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BasicText(
                    text = "${block.index}.",
                    style = bodyStyle.copy(color = palette.accent, fontWeight = FontWeight.SemiBold),
                )
                ReaderSpansText(
                    spans = block.spans,
                    style = bodyStyle,
                    palette = palette,
                    onOpenLink = onOpenLink,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        is ReaderBlock.ImageBlock -> {
            ReaderRemoteImage(
                src = block.src,
                alt = block.alt,
                palette = palette,
            )
        }
    }
}

@Composable
private fun ReaderRemoteImage(
    src: String,
    alt: String,
    palette: ReaderPalette,
) {
    var imageBitmap by remember(src) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(src) {
        imageBitmap = withContext(Dispatchers.IO) {
            runCatching {
                val conn = (URL(src).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5_000
                    readTimeout = 6_000
                    instanceFollowRedirects = true
                }
                try {
                    if (conn.responseCode in 200..299) {
                        val bytes = conn.inputStream.use { it.readBytes() }
                        if (bytes.size <= 6 * 1024 * 1024) {
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                        } else {
                            null
                        }
                    } else {
                        null
                    }
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()
        }
    }
    val bmp = imageBitmap ?: return
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Image(
            bitmap = bmp,
            contentDescription = alt.ifBlank { null },
            contentScale = ContentScale.FillWidth,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(palette.surface),
        )
        if (alt.isNotBlank()) {
            BasicText(
                text = alt,
                style = CohraType.Caption.copy(color = palette.textMuted),
            )
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun ReaderSpansText(
    spans: List<ReaderSpan>,
    style: TextStyle,
    palette: ReaderPalette,
    onOpenLink: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasLinks = remember(spans) { spans.any { it is ReaderSpan.Link } }
    val annotated: AnnotatedString = remember(spans, palette) {
        buildAnnotatedString {
            spans.forEach { span ->
                when (span) {
                    is ReaderSpan.Text -> append(span.text)
                    is ReaderSpan.Bold -> {
                        val start = length
                        append(span.text)
                        addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, length)
                    }
                    is ReaderSpan.Italic -> {
                        val start = length
                        append(span.text)
                        addStyle(SpanStyle(fontStyle = FontStyle.Italic), start, length)
                    }
                    is ReaderSpan.Code -> {
                        val start = length
                        append(span.text)
                        addStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Monospace,
                                background = palette.codeBg,
                            ),
                            start,
                            length,
                        )
                    }
                    is ReaderSpan.Link -> {
                        val start = length
                        append(span.text)
                        addStyle(
                            SpanStyle(
                                color = palette.accent,
                                textDecoration = TextDecoration.Underline,
                            ),
                            start,
                            length,
                        )
                        addStringAnnotation(
                            tag = "URL",
                            annotation = span.url,
                            start = start,
                            end = length,
                        )
                    }
                }
            }
        }
    }

    if (hasLinks) {
        ClickableText(
            text = annotated,
            style = style,
            modifier = modifier,
            onClick = { offset ->
                annotated.getStringAnnotations(tag = "URL", start = offset, end = offset)
                    .firstOrNull()
                    ?.let { onOpenLink(it.item) }
            },
        )
    } else {
        BasicText(
            text = annotated,
            style = style,
            modifier = modifier,
        )
    }
}
