package com.cohra.browser.ui.components.cohra

import android.content.Context
import android.graphics.Typeface
import android.os.Build
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewStructure
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.cohra.browser.engine.CohraSearchChips
import com.cohra.browser.state.BookmarkEntry
import com.cohra.browser.state.ClipboardHint
import com.cohra.browser.state.ClipboardSuggestion
import com.cohra.browser.state.HistoryEntry
import com.cohra.browser.state.SearchEngine
import com.cohra.browser.state.SearchSuggestion
import com.cohra.browser.state.SiteSearchChip
import com.cohra.browser.ui.components.SiteFavicon
import com.cohra.browser.ui.components.CohraIcon
import com.cohra.browser.ui.icons.PixelIcons
import com.cohra.browser.ui.motion.CohraMotion
import com.cohra.browser.ui.motion.cohraPress
import com.cohra.browser.ui.theme.Cohra
import com.cohra.browser.ui.theme.CohraMetrics
import com.cohra.browser.ui.theme.CohraRadii
import com.cohra.browser.ui.theme.CohraType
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
    onOpenSiteInfo: (() -> Unit)? = null,
    onClipboardGo: (ClipboardSuggestion) -> Unit,
    onClipboardPaste: () -> Unit = {},
    onSuggestionClick: (SearchSuggestion) -> Unit,
    onOpenUrl: (url: String, title: String?) -> Unit,
    onDismiss: () -> Unit,
    openerFocusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier,
) {
    val colors = Cohra.colors
    val reducedMotion = Cohra.reducedMotion
    val haptics = LocalHapticFeedback.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var wasVisible by remember { mutableStateOf(false) }
    var keyboardSelectedIndex by remember { mutableIntStateOf(-1) }
    var editTextRef by remember { mutableStateOf<NoAutofillUrlEditText?>(null) }

    // Keep local mirror of text so Compose UI (clear button, suggestions, morph preview) stays reactive.
    var fieldText by remember { mutableStateOf(query) }
    var copiedFeedback by remember { mutableStateOf(false) }

    // Sync external query resets (e.g., typing site-search keyword clears input).
    LaunchedEffect(query) {
        if (query != fieldText) {
            fieldText = query
            editTextRef?.setTextSilently(query, selectAll = false)
        }
        keyboardSelectedIndex = -1
    }

    LaunchedEffect(visible, editTextRef) {
        val et = editTextRef
        if (visible) {
            wasVisible = true
            copiedFeedback = false
            keyboardSelectedIndex = -1
            fieldText = query
            if (et != null) {
                et.setTextSilently(query, selectAll = query.isNotEmpty())
                delay(if (reducedMotion) 16L else 40L)
                et.requestFocus()
                val imm = et.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.showSoftInput(et, 0)
                if (query.isNotEmpty()) {
                    delay(30L)
                    et.selectAll()
                }
            }
        } else {
            et?.let {
                val imm = it.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.hideSoftInputFromWindow(it.windowToken, 0)
                it.clearFocus()
            }
            keyboard?.hide()
            if (wasVisible && openerFocusRequester != null) {
                wasVisible = false
                delay(if (reducedMotion) 20L else 120L)
                runCatching { openerFocusRequester.requestFocus() }
            }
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

    // Scroll-coupled active suggestion index (Arc Search 1575585293 pattern):
    // When scrolling through suggestions, track the lead suggestion without moving the caret.
    val scrollPreviewIndex by remember(uniqueSuggestions, fieldText) {
        derivedStateOf {
            if (fieldText.isBlank() || uniqueSuggestions.isEmpty()) {
                -1
            } else if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 12) {
                listState.firstVisibleItemIndex.coerceIn(0, uniqueSuggestions.lastIndex)
            } else {
                -1
            }
        }
    }
    val activeSuggestionIndex = when {
        keyboardSelectedIndex in uniqueSuggestions.indices -> keyboardSelectedIndex
        scrollPreviewIndex in uniqueSuggestions.indices -> scrollPreviewIndex
        else -> -1
    }
    val activePreviewSuggestion = uniqueSuggestions.getOrNull(activeSuggestionIndex)

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isCompactHeight = maxHeight < 500.dp
        val dockedSheetHeight = if (isCompactHeight) {
            (maxHeight * 0.72f).coerceIn(168.dp, 280.dp)
        } else {
            (maxHeight * 0.42f).coerceIn(256.dp, 360.dp)
        }

        GestureBottomSheet(
            visible = visible,
            onDismiss = onDismiss,
            contentPaddingHorizontal = 0.dp,
            contentPaddingBottom = 0.dp,
            modifier = Modifier
                .fillMaxSize()
                .imePadding(),
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .height(dockedSheetHeight)
                    .focusGroup()
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.Escape -> {
                                onDismiss()
                                true
                            }
                            Key.DirectionDown -> {
                                if (fieldText.isNotBlank() && uniqueSuggestions.isNotEmpty()) {
                                    val next = (keyboardSelectedIndex + 1).coerceAtMost(uniqueSuggestions.lastIndex)
                                    keyboardSelectedIndex = next
                                    scope.launch { listState.animateScrollToItem(next) }
                                    true
                                } else {
                                    false
                                }
                            }
                            Key.DirectionUp -> {
                                if (keyboardSelectedIndex >= 0) {
                                    val prev = keyboardSelectedIndex - 1
                                    keyboardSelectedIndex = prev
                                    if (prev >= 0) {
                                        scope.launch { listState.animateScrollToItem(prev) }
                                    }
                                    true
                                } else {
                                    false
                                }
                            }
                            Key.Enter, Key.NumPadEnter -> {
                                val picked = uniqueSuggestions.getOrNull(keyboardSelectedIndex)
                                if (picked != null) {
                                    onSuggestionClick(picked)
                                    true
                                } else {
                                    false
                                }
                            }
                            else -> false
                        }
                    }
                    .testTag("url_bottom_sheet"),
            ) {
                // Current webpage quick-action strip (Site info / Copy / Share) when editing an open site
                if (showCurrentPageStrip) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 12.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(6.dp))
                                .then(
                                    if (onOpenSiteInfo != null) {
                                        Modifier.clickable {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onOpenSiteInfo()
                                        }
                                    } else {
                                        Modifier
                                    },
                                )
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            SiteFavicon(
                                domainOrUrl = currentPageDomain,
                                size = 16.dp,
                                cornerRadius = 4.dp,
                            )
                            CohraIcon(
                                imageVector = if (currentPageSecure) PixelIcons.Lock else PixelIcons.Shield,
                                contentDescription = if (currentPageSecure) "Site info: secure" else "Site info: not secure",
                                tint = if (currentPageSecure) colors.textMuted else colors.brand500,
                                modifier = Modifier.size(11.dp),
                            )
                            BasicText(
                                text = currentPageDomain.removePrefix("www."),
                                style = CohraType.Caption.copy(
                                    color = colors.textSubtle,
                                    fontWeight = FontWeight.Medium,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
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
                        .border(CohraMetrics.Hairline, colors.borderDarker, inputShape)
                        .padding(start = 6.dp, end = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Animated search-engine switcher pill
                    val engineInteraction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .size(width = 34.dp, height = 34.dp)
                            .cohraPress(engineInteraction, targetScale = 0.92f)
                            .clip(RoundedCornerShape(CohraRadii.Button))
                            .background(colors.bgInputSoft)
                            .border(CohraMetrics.HairlineThin, colors.borderDefault, RoundedCornerShape(CohraRadii.Button))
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
                                style = CohraType.Label.copy(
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
                                style = CohraType.Caption.copy(
                                    color = colors.textInverted,
                                    fontWeight = FontWeight.Medium,
                                ),
                                maxLines = 1,
                            )
                            CohraIcon(
                                imageVector = PixelIcons.Close,
                                contentDescription = "Remove site search",
                                tint = colors.textInverted,
                                modifier = Modifier.size(10.dp),
                            )
                        }
                    }

                    val placeholderText = if (activeSiteChip != null) {
                        "Search ${activeSiteChip.displayName}…"
                    } else {
                        "Search ${searchEngine.label} or enter URL"
                    }
                    val textColorArgb = colors.textDefault.toArgb()
                    val hintColorArgb = colors.textHint.toArgb()
                    val highlightColorArgb = colors.brand500.copy(alpha = 0.28f).toArgb()

                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                NoAutofillUrlEditText(ctx).apply {
                                    layoutParams = ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.WRAP_CONTENT,
                                    )
                                    setTextColor(textColorArgb)
                                    setHintTextColor(hintColorArgb)
                                    highlightColor = highlightColorArgb
                                    hint = placeholderText
                                    onTextChangedByUser = { next ->
                                        fieldText = next
                                        if (next != query) {
                                            onQueryChange(next)
                                        }
                                    }
                                    onSubmitAction = { onSubmit() }
                                    setTextSilently(fieldText, selectAll = visible && fieldText.isNotEmpty())
                                    editTextRef = this
                                }
                            },
                            update = { et ->
                                editTextRef = et
                                et.setTextColor(textColorArgb)
                                et.setHintTextColor(hintColorArgb)
                                et.highlightColor = highlightColorArgb
                                if (et.hint?.toString() != placeholderText) {
                                    et.hint = placeholderText
                                }
                                et.onTextChangedByUser = { next ->
                                    fieldText = next
                                    if (next != query) {
                                        onQueryChange(next)
                                    }
                                }
                                et.onSubmitAction = { onSubmit() }
                                if (et.text?.toString() != fieldText) {
                                    et.setTextSilently(fieldText, selectAll = false)
                                }
                            },
                            onRelease = { et ->
                                if (editTextRef === et) editTextRef = null
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics {
                                    contentDescription = "Address bar"
                                }
                                .testTag("url_input"),
                        )
                    }

                    if (fieldText.isNotEmpty()) {
                        TactileIconButton(
                            icon = PixelIcons.Close,
                            contentDescription = "Clear",
                            onClick = {
                                fieldText = ""
                                editTextRef?.setTextSilently("", selectAll = false)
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

                Spacer(Modifier.height(8.dp))

                // Anchored scroll/keyboard autocomplete morph preview (Arc Search 1575585293):
                // Keeps typed prefix anchored while smoothly transitioning the changing suffix.
                AnimatedVisibility(
                    visible = activePreviewSuggestion != null,
                    enter = if (reducedMotion) {
                        fadeIn(androidx.compose.animation.core.snap())
                    } else {
                        fadeIn(com.cohra.browser.ui.motion.MotionTokens.fadeInSpec(120)) +
                            slideInVertically(com.cohra.browser.ui.motion.MotionTokens.pushPopSpring()) { -it / 3 }
                    },
                    exit = if (reducedMotion) {
                        fadeOut(androidx.compose.animation.core.snap())
                    } else {
                        fadeOut(com.cohra.browser.ui.motion.MotionTokens.fadeOutSpec(120)) +
                            slideOutVertically(com.cohra.browser.ui.motion.MotionTokens.sheetDismissSpring()) { -it / 3 }
                    },
                ) {
                    activePreviewSuggestion?.let { preview ->
                        val previewShape = remember { RoundedCornerShape(8.dp) }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp)
                                .padding(bottom = 6.dp)
                                .clip(previewShape)
                                .background(colors.bgInputSoft)
                                .border(CohraMetrics.HairlineThin, colors.brand500.copy(alpha = 0.35f), previewShape)
                                .clickable { onSuggestionClick(preview) }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                                .testTag("url_scroll_morph_preview"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            CohraIcon(
                                imageVector = PixelIcons.ArrowRight,
                                contentDescription = null,
                                tint = colors.brand500,
                                modifier = Modifier.size(11.dp),
                            )
                            AnimatedContent(
                                targetState = preview.title,
                                transitionSpec = {
                                    if (reducedMotion) {
                                        fadeIn(androidx.compose.animation.core.snap()) togetherWith
                                            fadeOut(androidx.compose.animation.core.snap())
                                    } else {
                                        (fadeIn(com.cohra.browser.ui.motion.MotionTokens.fadeInSpec(130)) +
                                            slideInVertically(com.cohra.browser.ui.motion.MotionTokens.pushPopSpring()) { it / 3 })
                                            .togetherWith(
                                                fadeOut(com.cohra.browser.ui.motion.MotionTokens.fadeOutSpec(120)) +
                                                    slideOutVertically(com.cohra.browser.ui.motion.MotionTokens.sheetDismissSpring()) { -it / 3 },
                                            )
                                    }
                                },
                                label = "scroll_morph_title",
                                modifier = Modifier.weight(1f),
                            ) { targetTitle ->
                                val typed = fieldText.trim()
                                val annotated = remember(targetTitle, typed, colors) {
                                    buildAnnotatedString {
                                        if (typed.isNotEmpty() && targetTitle.startsWith(typed, ignoreCase = true)) {
                                            withStyle(SpanStyle(color = colors.textSubtle, fontWeight = FontWeight.Normal)) {
                                                append(targetTitle.substring(0, typed.length))
                                            }
                                            withStyle(SpanStyle(color = colors.textDefault, fontWeight = FontWeight.SemiBold)) {
                                                append(targetTitle.substring(typed.length))
                                            }
                                        } else {
                                            withStyle(SpanStyle(color = colors.textDefault, fontWeight = FontWeight.Medium)) {
                                                append(targetTitle)
                                            }
                                        }
                                    }
                                }
                                BasicText(
                                    text = annotated,
                                    style = CohraType.Caption,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            val cleanPreviewDomain = preview.domainForFavicon
                                ?.removePrefix("www.")
                                ?.takeIf { dom ->
                                    dom.isNotBlank() &&
                                        !dom.equals(preview.title.removePrefix("www."), ignoreCase = true)
                                }
                            if (cleanPreviewDomain != null) {
                                BasicText(
                                    text = cleanPreviewDomain,
                                    style = CohraType.Caption.copy(color = colors.textMuted),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .height(CohraMetrics.HairlineThin)
                        .background(colors.borderDefault),
                )

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (clipboardHint != null && clipboardHint.hasPlainText && fieldText.isEmpty()) {
                        item(key = "clipboard_hint") {
                            ArcSheetRow(
                                title = if (clipboardHint.isLikelyUrl) "Paste link & go" else "Paste from clipboard",
                                subtitle = if (clipboardHint.isLikelyUrl) "Open copied link" else "Search or open copied text",
                                domainForFavicon = null,
                                leadingIcon = PixelIcons.Copy,
                                highlight = clipboardHint.isLikelyUrl,
                                onClick = onClipboardPaste,
                                modifier = Modifier.animateItem(placementSpec = CohraMotion.snappySpring()),
                            )
                        }
                    } else if (clipboardSuggestion != null && fieldText.isEmpty()) {
                        item(key = "clipboard") {
                            ArcSheetRow(
                                title = clipboardSuggestion.displayLabel,
                                subtitle = clipboardSuggestion.rawText,
                                domainForFavicon = null,
                                leadingIcon = PixelIcons.Copy,
                                highlight = true,
                                onClick = { onClipboardGo(clipboardSuggestion) },
                                modifier = Modifier.animateItem(placementSpec = CohraMotion.snappySpring()),
                            )
                        }
                    }

                    if (fieldText.isNotBlank() && uniqueSuggestions.isNotEmpty()) {
                        itemsIndexed(uniqueSuggestions, key = { _, it -> "sug_${it.id}" }, contentType = { _, _ -> "suggestion" }) { index, s ->
                            val isActiveRow = index == activeSuggestionIndex
                            ArcSheetRow(
                                title = s.title,
                                subtitle = s.subtitle,
                                domainForFavicon = s.domainForFavicon,
                                leadingIcon = PixelIcons.Search,
                                highlight = isActiveRow,
                                selected = isActiveRow,
                                onClick = { onSuggestionClick(s) },
                                modifier = Modifier.then(
                                    if (reducedMotion) Modifier else Modifier.animateItem(placementSpec = CohraMotion.snappySpring()),
                                ),
                            )
                        }
                    } else {
                        if (uniqueRecent.isNotEmpty()) {
                            item(key = "hdr_recent") {
                                SectionHint("Recent")
                            }
                            items(uniqueRecent, key = { "hist_${it.id}" }, contentType = { "history" }) { h ->
                                ArcSheetRow(
                                    title = h.title,
                                    subtitle = h.domain,
                                    domainForFavicon = h.domain,
                                    leadingIcon = PixelIcons.Globe,
                                    onClick = { onOpenUrl(h.url, h.title) },
                                    modifier = Modifier.animateItem(placementSpec = CohraMotion.snappySpring()),
                                )
                            }
                        }
                        if (uniqueBookmarks.isNotEmpty()) {
                            item(key = "hdr_saved") {
                                SectionHint("Bookmarks")
                            }
                            items(uniqueBookmarks, key = { "bm_${it.id}" }, contentType = { "bookmark" }) { bm ->
                                ArcSheetRow(
                                    title = bm.title,
                                    subtitle = bm.domain,
                                    domainForFavicon = bm.domain,
                                    leadingIcon = PixelIcons.Bookmark,
                                    onClick = { onOpenUrl(bm.url, bm.title) },
                                    modifier = Modifier.animateItem(placementSpec = CohraMotion.snappySpring()),
                                )
                            }
                        }
                    }
                }

                // Compact 1-tap search engine chip strip pinned right above the keyboard
                val showSearchChips = activeSiteChip == null && CohraSearchChips.shouldShowSearchChips(fieldText)
                val quickSearchChips = remember(searchEngine) {
                    CohraSearchChips.chipsForDefaultEngine(searchEngine)
                }
                AnimatedVisibility(
                    visible = showSearchChips && quickSearchChips.isNotEmpty(),
                    enter = if (reducedMotion) {
                        fadeIn(androidx.compose.animation.core.snap())
                    } else {
                        fadeIn(tween(110))
                    },
                    exit = if (reducedMotion) {
                        fadeOut(androidx.compose.animation.core.snap())
                    } else {
                        fadeOut(tween(90))
                    },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.bgMenu)
                            .border(CohraMetrics.HairlineThin, colors.borderDefault)
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                            .testTag("url_search_chips_strip"),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(
                            text = "Search on",
                            style = CohraType.Caption.copy(
                                color = colors.textMuted,
                                fontWeight = FontWeight.Medium,
                            ),
                            maxLines = 1,
                        )
                        quickSearchChips.forEach { chip ->
                            val chipInteraction = remember(chip) { MutableInteractionSource() }
                            val chipShape = remember { RoundedCornerShape(8.dp) }
                            Row(
                                modifier = Modifier
                                    .cohraPress(chipInteraction, targetScale = 0.94f)
                                    .clip(chipShape)
                                    .background(colors.bgInputSoft)
                                    .border(CohraMetrics.HairlineThin, colors.borderDefault, chipShape)
                                    .clickable(
                                        interactionSource = chipInteraction,
                                        indication = null,
                                        onClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            keyboard?.hide()
                                            onOpenUrl(chip.buildSearchUrl(fieldText), null)
                                        },
                                    )
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                                    .testTag("url_search_chip_${chip.name.lowercase()}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                BasicText(
                                    text = chip.label,
                                    style = CohraType.Caption.copy(
                                        color = colors.textDefault,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    maxLines = 1,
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
    val colors = Cohra.colors
    val interaction = remember { MutableInteractionSource() }
    val shape = remember { RoundedCornerShape(7.dp) }
    Row(
        modifier = Modifier
            .cohraPress(interaction, targetScale = 0.94f)
            .clip(shape)
            .background(colors.bgInputSoft)
            .border(CohraMetrics.HairlineThin, colors.borderDefault, shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        CohraIcon(
            imageVector = icon,
            contentDescription = label,
            tint = colors.textSubtle,
            modifier = Modifier.size(11.dp),
        )
        BasicText(
            text = label,
            style = CohraType.Caption.copy(
                color = colors.textSubtle,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
        )
    }
}

@Composable
private fun SectionHint(label: String) {
    val colors = Cohra.colors
    BasicText(
        text = label,
        style = CohraType.Caption.copy(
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
    selected: Boolean = false,
) {
    val colors = Cohra.colors
    val interaction = remember { MutableInteractionSource() }
    val rowShape = remember { RoundedCornerShape(CohraRadii.NavRow) }
    val bg = if (highlight) colors.bgInputSoft else colors.bgMenu
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(46.dp)
            .cohraPress(interaction, targetScale = 0.985f)
            .clip(rowShape)
            .background(bg)
            .then(
                if (selected) {
                    Modifier.border(CohraMetrics.Hairline, colors.brand500.copy(alpha = 0.45f), rowShape)
                } else {
                    Modifier
                },
            )
            .semantics {
                this.selected = selected
                contentDescription = if (subtitle.isNullOrBlank()) title else "$title, $subtitle"
            }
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
                .clip(RoundedCornerShape(CohraRadii.Favicon + 1.dp))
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
                CohraIcon(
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
                style = CohraType.Label.copy(
                    color = colors.textDefault,
                    fontWeight = if (highlight) FontWeight.SemiBold else FontWeight.Medium,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank() && !subtitle.equals(title, ignoreCase = true)) {
                BasicText(
                    text = subtitle.removePrefix("www."),
                    style = CohraType.Caption.copy(color = colors.textMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        CohraIcon(
            imageVector = PixelIcons.ArrowRight,
            contentDescription = null,
            tint = colors.textHint,
            modifier = Modifier.size(12.dp),
        )
    }
}

/**
 * Custom address-bar [EditText] that strictly opts out of Android's heuristic Autofill
 * (`IMPORTANT_FOR_AUTOFILL_NO`, `AUTOFILL_TYPE_NONE`, empty autofill structure) so password
 * managers like Bitwarden / AiAi never trigger on the Cohra URL bar while leaving
 * [com.cohra.browser.engine.CohraEngineView] web-page autofill 100% intact.
 */
private class NoAutofillUrlEditText(context: Context) : EditText(context) {
    private var suppressWatcher = false
    var onTextChangedByUser: ((String) -> Unit)? = null
    var onSubmitAction: (() -> Unit)? = null

    init {
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        background = null
        setPadding(0, 0, 0, 0)
        gravity = Gravity.CENTER_VERTICAL
        isSingleLine = true
        maxLines = 1
        setHorizontallyScrolling(true)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        typeface = Typeface.SANS_SERIF
        inputType = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_VARIATION_URI or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            isForceDarkAllowed = false
        }
        setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO ||
                actionId == EditorInfo.IME_ACTION_DONE ||
                actionId == EditorInfo.IME_ACTION_SEARCH ||
                actionId == EditorInfo.IME_NULL
            ) {
                onSubmitAction?.invoke()
                true
            } else {
                false
            }
        }
        addTextChangedListener(
            object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    if (suppressWatcher) return
                    onTextChangedByUser?.invoke(s?.toString().orEmpty())
                }
            },
        )
    }

    fun setTextSilently(value: String, selectAll: Boolean) {
        suppressWatcher = true
        try {
            if (text?.toString() != value) {
                setText(value)
            }
            if (selectAll && value.isNotEmpty()) {
                selectAll()
            } else {
                setSelection(value.length)
            }
        } finally {
            suppressWatcher = false
        }
    }

    override fun getAutofillType(): Int = View.AUTOFILL_TYPE_NONE

    override fun getAutofillHints(): Array<String>? = null

    override fun onProvideAutofillStructure(structure: ViewStructure, flags: Int) {
        // Intentionally empty: Cohra's address bar must never expose autofill nodes.
    }

    override fun onProvideAutofillVirtualStructure(structure: ViewStructure, flags: Int) {
        // Intentionally empty.
    }
}

