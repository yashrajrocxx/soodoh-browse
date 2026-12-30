package com.soodoh.browse.ui.components.soodoh

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.soodoh.browse.state.BookmarkEntry
import com.soodoh.browse.state.ClipboardHint
import com.soodoh.browse.state.ClipboardSuggestion
import com.soodoh.browse.state.HistoryEntry
import com.soodoh.browse.state.SearchEngine
import com.soodoh.browse.state.SearchSuggestion
import com.soodoh.browse.state.SiteSearchChip
import com.soodoh.browse.ui.components.SiteFavicon
import com.soodoh.browse.ui.components.SoodohIcon
import com.soodoh.browse.ui.icons.PixelIcons
import com.soodoh.browse.ui.motion.SoodohMotion
import com.soodoh.browse.ui.motion.soodohPress
import com.soodoh.browse.ui.theme.Soodoh
import com.soodoh.browse.ui.theme.SoodohMetrics
import com.soodoh.browse.ui.theme.SoodohRadii
import com.soodoh.browse.ui.theme.SoodohType
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Redesigned omnibox bottom sheet:
 *  - Auto-selects the entire URL when opened over an existing webpage so typing overwrites
 *    immediately (no cursor stuck on the left!).
 *  - Active webpage strip with favicon, domain, lock badge, Copy URL, and Share actions.
 *  - Visible active site-search chip pill with quick remove button.
 *  - Generous breathing room above the keyboard with clipboard paste, live suggestions,
 *    recent visits, and bookmarks.
 */
@Composable
fun UrlBottomSheet(
    visible: Boolean,
    query: String,
    activeSiteChip: SiteSearchChip?,
    clipboardHint: ClipboardHint? = null,
    clipboardSuggestion: ClipboardSuggestion?,
    suggestions: List<SearchSuggestion>,
    recentHistory: List<HistoryEntry>,
    bookmarks: List<BookmarkEntry>,
    searchEngine: SearchEngine,
    currentPageDomain: String = "",
    currentPageUrl: String = "",
    currentPageSecure: Boolean = true,
    onQueryChange: (String) -> Unit,
    onClearSiteChip: () -> Unit,
    onSubmit: () -> Unit,
    onCycleEngine: () -> Unit,
    onCopyCurrentUrl: () -> Unit,
    onShareCurrentUrl: () -> Unit,
    onClipboardGo: (ClipboardSuggestion) -> Unit,
    onClipboardPaste: () -> Unit = {},
    onSuggestionClick: (SearchSuggestion) -> Unit,
    onOpenUrl: (url: String, title: String?) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Soodoh.colors
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 64.dp.toPx() }
    val flingDismissVelocityPx = with(density) { 520.dp.toPx() }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val dragOffsetY = remember { Animatable(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var rawDragY by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }

    // Keep full TextFieldValue locally so we can select the entire URL on sheet open
    // without clobbering cursor placement while the user is typing.
    var fieldValue by remember { mutableStateOf(TextFieldValue(query)) }
    var copiedFeedback by remember { mutableStateOf(false) }

    // Sync external query resets (e.g., typing site-search keyword clears input).
    LaunchedEffect(query) {
        if (query != fieldValue.text) {
            fieldValue = TextFieldValue(
                text = query,
                selection = TextRange(query.length),
            )
        }
    }

    LaunchedEffect(visible) {
        if (visible) {
            copiedFeedback = false
            isDragging = false
            rawDragY = 0f
            dragOffsetY.snapTo(0f)
            // Select the entire prefilled URL so typing immediately replaces it.
            fieldValue = TextFieldValue(
                text = query,
                selection = TextRange(0, query.length),
            )
            delay(40L)
            focusRequester.requestFocus()
            keyboard?.show()
            // Re-assert select-all right after IME focus settles on Android text views.
            if (query.isNotEmpty()) {
                delay(30L)
                fieldValue = TextFieldValue(
                    text = query,
                    selection = TextRange(0, query.length),
                )
            }
        } else {
            keyboard?.hide()
        }
    }

    LaunchedEffect(copiedFeedback) {
        if (copiedFeedback) {
            delay(1200L)
            copiedFeedback = false
        }
    }

    val uniqueRecent = remember(recentHistory) {
        recentHistory
            .distinctBy { it.domain.removePrefix("www.").lowercase().ifBlank { it.url.trimEnd('/').lowercase() } }
            .take(4)
    }
    val uniqueBookmarks = remember(bookmarks, uniqueRecent) {
        val seen = uniqueRecent.map { it.domain.removePrefix("www.").lowercase() }.toSet()
        bookmarks
            .distinctBy { it.domain.removePrefix("www.").lowercase() }
            .filterNot { it.domain.removePrefix("www.").lowercase() in seen }
            .take(4)
    }
    val uniqueSuggestions = remember(suggestions) {
        suggestions
            .distinctBy { it.title.trim().lowercase() to it.targetUrl.trimEnd('/').lowercase() }
            .take(5)
    }

    val showCurrentPageStrip = currentPageUrl.startsWith("http") && activeSiteChip == null

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val dockedSheetHeight = (maxHeight * 0.42f).coerceIn(256.dp, 360.dp)

        AnimatedVisibility(
            visible = visible,
            enter = SoodohMotion.BackdropEnter,
            exit = SoodohMotion.BackdropExit,
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.backdropScrim)
                    .then(
                        if (visible) {
                            Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onDismiss,
                            )
                        } else {
                            Modifier
                        },
                    ),
            )
        }

        AnimatedVisibility(
            visible = visible,
            enter = SoodohMotion.SheetEnter,
            exit = SoodohMotion.SheetExit,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .imePadding(),
        ) {
            val sheetShape = remember {
                RoundedCornerShape(
                    topStart = 22.dp,
                    topEnd = 22.dp,
                    bottomStart = 0.dp,
                    bottomEnd = 0.dp,
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(dockedSheetHeight)
                    .graphicsLayer { translationY = if (isDragging) rawDragY else dragOffsetY.value }
                    .shadow(
                        elevation = 24.dp,
                        shape = sheetShape,
                        ambientColor = colors.shadowAmbient,
                        spotColor = colors.shadowSpot,
                    )
                    .clip(sheetShape)
                    .background(colors.bgMenu)
                    .border(SoodohMetrics.Hairline, colors.borderDefault, sheetShape)
                    .pointerInput(Unit) {
                        val vt = VelocityTracker()
                        detectVerticalDragGestures(
                            onDragStart = {
                                vt.resetTracking()
                                rawDragY = dragOffsetY.value
                                isDragging = true
                            },
                            onDragEnd = {
                                val y = rawDragY
                                val vy = vt.calculateVelocity().y
                                val shouldDismiss = y > dismissThresholdPx ||
                                    (vy > flingDismissVelocityPx && y > 12f)
                                scope.launch {
                                    dragOffsetY.snapTo(y)
                                    isDragging = false
                                    if (shouldDismiss) {
                                        onDismiss()
                                    } else {
                                        dragOffsetY.animateTo(0f, SoodohMotion.snappySpring())
                                    }
                                }
                            },
                            onDragCancel = {
                                val y = rawDragY
                                scope.launch {
                                    dragOffsetY.snapTo(y)
                                    isDragging = false
                                    dragOffsetY.animateTo(0f, SoodohMotion.snappySpring())
                                }
                            },
                            onVerticalDrag = { change, amount ->
                                if (amount > 0f || rawDragY > 0f) {
                                    change.consume()
                                    vt.addPosition(change.uptimeMillis, change.position)
                                    rawDragY = (rawDragY + amount).coerceAtLeast(0f)
                                }
                            },
                        )
                    }
                    .navigationBarsPadding()
                    .padding(top = 10.dp)
                    .testTag("url_bottom_sheet"),
            ) {
                // Drag handle
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(colors.borderDarker),
                )

                Spacer(Modifier.height(10.dp))

                // Current webpage quick-action strip (Copy / Share / Security) when editing an open site
                if (showCurrentPageStrip) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 12.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SiteFavicon(
                            domainOrUrl = currentPageDomain,
                            size = 16.dp,
                            cornerRadius = 4.dp,
                        )
                        if (currentPageSecure) {
                            SoodohIcon(
                                imageVector = PixelIcons.Lock,
                                contentDescription = "Secure",
                                tint = colors.textMuted,
                                modifier = Modifier.size(11.dp),
                            )
                        }
                        BasicText(
                            text = currentPageDomain.removePrefix("www."),
                            style = SoodohType.Caption.copy(
                                color = colors.textSubtle,
                                fontWeight = FontWeight.Medium,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        QuickMiniPill(
                            icon = if (copiedFeedback) PixelIcons.Check else PixelIcons.Copy,
                            label = if (copiedFeedback) "Copied" else "Copy",
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onCopyCurrentUrl()
                                copiedFeedback = true
                            },
                        )
                        QuickMiniPill(
                            icon = PixelIcons.Share,
                            label = "Share",
                            onClick = onShareCurrentUrl,
                        )
                    }
                }

                // Elevated omnibox input container
                val inputShape = remember { RoundedCornerShape(12.dp) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .height(48.dp)
                        .clip(inputShape)
                        .background(colors.bgInput)
                        .border(SoodohMetrics.Hairline, colors.borderDarker, inputShape)
                        .padding(start = 6.dp, end = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Animated search-engine switcher pill
                    val engineInteraction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .size(width = 34.dp, height = 34.dp)
                            .soodohPress(engineInteraction, targetScale = 0.92f)
                            .clip(RoundedCornerShape(SoodohRadii.Button))
                            .background(colors.bgInputSoft)
                            .border(SoodohMetrics.HairlineThin, colors.borderDefault, RoundedCornerShape(SoodohRadii.Button))
                            .clickable(
                                interactionSource = engineInteraction,
                                indication = null,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onCycleEngine()
                                },
                            )
                            .testTag("arc_engine_cycle"),
                        contentAlignment = Alignment.Center,
                    ) {
                        AnimatedContent(
                            targetState = searchEngine,
                            transitionSpec = {
                                fadeIn(tween(120)) togetherWith fadeOut(tween(100))
                            },
                            label = "engine_badge_swap",
                        ) { eng ->
                            BasicText(
                                text = eng.label.take(1).uppercase(),
                                style = SoodohType.Label.copy(
                                    color = colors.textDefault,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                            )
                        }
                    }

                    // Active site-search chip pill (e.g. Wikipedia ×)
                    if (activeSiteChip != null) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(colors.statePrimary)
                                .clickable(onClick = onClearSiteChip)
                                .padding(horizontal = 7.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            BasicText(
                                text = activeSiteChip.displayName,
                                style = SoodohType.Caption.copy(
                                    color = colors.textInverted,
                                    fontWeight = FontWeight.Medium,
                                ),
                                maxLines = 1,
                            )
                            SoodohIcon(
                                imageVector = PixelIcons.Close,
                                contentDescription = "Remove site search",
                                tint = colors.textInverted,
                                modifier = Modifier.size(10.dp),
                            )
                        }
                    }

                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (fieldValue.text.isEmpty()) {
                            BasicText(
                                text = if (activeSiteChip != null) {
                                    "Search ${activeSiteChip.displayName}…"
                                } else {
                                    "Search ${searchEngine.label} or enter URL"
                                },
                                style = SoodohType.Body.copy(color = colors.textHint),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = fieldValue,
                            onValueChange = { next ->
                                fieldValue = next
                                if (next.text != query) {
                                    onQueryChange(next.text)
                                }
                            },
                            singleLine = true,
                            textStyle = SoodohType.Body.copy(color = colors.textDefault),
                            cursorBrush = SolidColor(colors.brand500),
                            keyboardOptions = KeyboardOptions(
                                imeAction = ImeAction.Go,
                                keyboardType = KeyboardType.Uri,
                                autoCorrectEnabled = false,
                            ),
                            keyboardActions = KeyboardActions(onGo = { onSubmit() }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester)
                                .testTag("url_input"),
                        )
                    }

                    if (fieldValue.text.isNotEmpty()) {
                        TactileIconButton(
                            icon = PixelIcons.Close,
                            contentDescription = "Clear",
                            onClick = {
                                fieldValue = TextFieldValue("")
                                onQueryChange("")
                            },
                            iconSize = 13.dp,
                            visualSize = 26.dp,
                        )
                    }

                    TactileLabelButton(
                        label = "Go",
                        variant = TactileButtonVariant.Accent,
                        size = TactileButtonSize.Compact,
                        onClick = onSubmit,
                        modifier = Modifier.testTag("url_go_button"),
                    )
                }

                Spacer(Modifier.height(10.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .height(SoodohMetrics.HairlineThin)
                        .background(colors.borderDefault),
                )

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (clipboardHint != null && clipboardHint.hasPlainText && fieldValue.text.isEmpty()) {
                        item(key = "clipboard_hint") {
                            ArcSheetRow(
                                title = if (clipboardHint.isLikelyUrl) "Paste link & go" else "Paste from clipboard",
                                subtitle = if (clipboardHint.isLikelyUrl) "Open copied link" else "Search or open copied text",
                                domainForFavicon = null,
                                leadingIcon = PixelIcons.Copy,
                                highlight = clipboardHint.isLikelyUrl,
                                onClick = onClipboardPaste,
                                modifier = Modifier.animateItem(placementSpec = SoodohMotion.snappySpring()),
                            )
                        }
                    } else if (clipboardSuggestion != null && fieldValue.text.isEmpty()) {
                        item(key = "clipboard") {
                            ArcSheetRow(
                                title = clipboardSuggestion.displayLabel,
                                subtitle = clipboardSuggestion.rawText,
                                domainForFavicon = null,
                                leadingIcon = PixelIcons.Copy,
                                highlight = true,
                                onClick = { onClipboardGo(clipboardSuggestion) },
                                modifier = Modifier.animateItem(placementSpec = SoodohMotion.snappySpring()),
                            )
                        }
                    }

                    if (fieldValue.text.isNotBlank() && uniqueSuggestions.isNotEmpty()) {
                        items(uniqueSuggestions, key = { "sug_${it.id}" }) { s ->
                            ArcSheetRow(
                                title = s.title,
                                subtitle = s.subtitle,
                                domainForFavicon = s.domainForFavicon,
                                leadingIcon = PixelIcons.Search,
                                onClick = { onSuggestionClick(s) },
                                modifier = Modifier.animateItem(placementSpec = SoodohMotion.snappySpring()),
                            )
                        }
                    } else {
                        if (uniqueRecent.isNotEmpty()) {
                            item(key = "hdr_recent") {
                                SectionHint("Recent")
                            }
                            items(uniqueRecent, key = { "hist_${it.id}" }) { h ->
                                ArcSheetRow(
                                    title = h.title,
                                    subtitle = h.domain,
                                    domainForFavicon = h.domain,
                                    leadingIcon = PixelIcons.Globe,
                                    onClick = { onOpenUrl(h.url, h.title) },
                                    modifier = Modifier.animateItem(placementSpec = SoodohMotion.snappySpring()),
                                )
                            }
                        }
                        if (uniqueBookmarks.isNotEmpty()) {
                            item(key = "hdr_saved") {
                                SectionHint("Bookmarks")
                            }
                            items(uniqueBookmarks, key = { "bm_${it.id}" }) { bm ->
                                ArcSheetRow(
                                    title = bm.title,
                                    subtitle = bm.domain,
                                    domainForFavicon = bm.domain,
                                    leadingIcon = PixelIcons.Bookmark,
                                    onClick = { onOpenUrl(bm.url, bm.title) },
                                    modifier = Modifier.animateItem(placementSpec = SoodohMotion.snappySpring()),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickMiniPill(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    val colors = Soodoh.colors
    val interaction = remember { MutableInteractionSource() }
    val shape = remember { RoundedCornerShape(7.dp) }
    Row(
        modifier = Modifier
            .soodohPress(interaction, targetScale = 0.94f)
            .clip(shape)
            .background(colors.bgInputSoft)
            .border(SoodohMetrics.HairlineThin, colors.borderDefault, shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        SoodohIcon(
            imageVector = icon,
            contentDescription = label,
            tint = colors.textSubtle,
            modifier = Modifier.size(11.dp),
        )
        BasicText(
            text = label,
            style = SoodohType.Caption.copy(
                color = colors.textSubtle,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
        )
    }
}

@Composable
private fun SectionHint(label: String) {
    val colors = Soodoh.colors
    BasicText(
        text = label,
        style = SoodohType.Caption.copy(
            color = colors.textMuted,
            fontWeight = FontWeight.Medium,
        ),
        modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 2.dp),
    )
}

@Composable
private fun ArcSheetRow(
    title: String,
    subtitle: String?,
    domainForFavicon: String?,
    leadingIcon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlight: Boolean = false,
) {
    val colors = Soodoh.colors
    val interaction = remember { MutableInteractionSource() }
    val rowShape = remember { RoundedCornerShape(SoodohRadii.NavRow) }
    val bg = if (highlight) colors.bgInputSoft else colors.bgMenu
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(46.dp)
            .soodohPress(interaction, targetScale = 0.985f)
            .clip(rowShape)
            .background(bg)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(SoodohRadii.Favicon + 1.dp))
                .background(if (highlight) colors.bgCard else colors.bgInputSoft),
            contentAlignment = Alignment.Center,
        ) {
            if (!domainForFavicon.isNullOrBlank()) {
                SiteFavicon(
                    domainOrUrl = domainForFavicon,
                    fallbackLabel = title.firstOrNull()?.uppercase(),
                    size = 18.dp,
                    cornerRadius = 4.dp,
                )
            } else {
                SoodohIcon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = colors.textSubtle,
                    modifier = Modifier.size(13.dp),
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = title,
                style = SoodohType.Label.copy(
                    color = colors.textDefault,
                    fontWeight = if (highlight) FontWeight.SemiBold else FontWeight.Medium,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank() && !subtitle.equals(title, ignoreCase = true)) {
                BasicText(
                    text = subtitle.removePrefix("www."),
                    style = SoodohType.Caption.copy(color = colors.textMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        SoodohIcon(
            imageVector = PixelIcons.ArrowRight,
            contentDescription = null,
            tint = colors.textHint,
            modifier = Modifier.size(12.dp),
        )
    }
}
