package com.cohra.browser.ui.components.cohra

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cohra.browser.state.TabBarStyle
import com.cohra.browser.state.TabState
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
import kotlin.math.abs

/**
 * Adaptive surface palette derived from the live top bar backdrop so tabs and the [+] button
 * blend naturally with dark, saturated, and light websites while keeping crisp contrast.
 */
private data class TopBarPalette(
    val isDark: Boolean,
    val isDefaultSurface: Boolean,
    val activeBg: Color,
    val inactiveBg: Color,
    val activeBorder: Color,
    val inactiveBorder: Color,
    val activeText: Color,
    val inactiveText: Color,
    val badgeBg: Color,
    val plusBg: Color,
    val plusBorder: Color,
    val plusIcon: Color,
    val progressTrack: Color,
    val shadowScale: Float,
)

@Composable
private fun rememberTopBarPalette(barBackground: Color): TopBarPalette {
    val colors = Cohra.colors
    return remember(barBackground, colors) {
        val dr = abs(barBackground.red - colors.bgSidebar.red)
        val dg = abs(barBackground.green - colors.bgSidebar.green)
        val db = abs(barBackground.blue - colors.bgSidebar.blue)
        val isDefault = dr < 0.03f && dg < 0.03f && db < 0.03f
        if (isDefault) {
            TopBarPalette(
                isDark = colors.bgSidebar.luminance() < 0.45f,
                isDefaultSurface = true,
                activeBg = colors.bgCard,
                inactiveBg = colors.bgSidebarSubtle.copy(alpha = 0.6f),
                activeBorder = colors.borderDarker,
                inactiveBorder = colors.borderDefault.copy(alpha = 0.45f),
                activeText = colors.textDefault,
                inactiveText = colors.textMuted,
                badgeBg = colors.bgInputSoft,
                plusBg = colors.bgCard,
                plusBorder = colors.borderDarker,
                plusIcon = colors.textDefault,
                progressTrack = colors.basicGrayAlpha8,
                shadowScale = 1f,
            )
        } else {
            val lum = barBackground.luminance()
            val maxC = maxOf(barBackground.red, barBackground.green, barBackground.blue)
            val minC = minOf(barBackground.red, barBackground.green, barBackground.blue)
            val isSaturated = (maxC - minC) > 0.16f
            val isDark = lum < 0.46f
            if (isDark) {
                TopBarPalette(
                    isDark = true,
                    isDefaultSurface = false,
                    activeBg = Color.White.copy(alpha = if (isSaturated) 0.22f else 0.16f),
                    inactiveBg = Color.White.copy(alpha = if (isSaturated) 0.11f else 0.075f),
                    activeBorder = Color.White.copy(alpha = if (isSaturated) 0.30f else 0.22f),
                    inactiveBorder = Color.White.copy(alpha = if (isSaturated) 0.16f else 0.11f),
                    activeText = Color.White.copy(alpha = 0.96f),
                    inactiveText = Color.White.copy(alpha = 0.72f),
                    badgeBg = Color.White.copy(alpha = 0.14f),
                    plusBg = Color.White.copy(alpha = if (isSaturated) 0.20f else 0.14f),
                    plusBorder = Color.White.copy(alpha = if (isSaturated) 0.28f else 0.20f),
                    plusIcon = Color.White.copy(alpha = 0.95f),
                    progressTrack = Color.White.copy(alpha = 0.16f),
                    shadowScale = 0f,
                )
            } else {
                TopBarPalette(
                    isDark = false,
                    isDefaultSurface = false,
                    activeBg = Color.White.copy(alpha = if (isSaturated) 0.90f else 0.92f),
                    inactiveBg = Color.Black.copy(alpha = if (isSaturated) 0.06f else 0.045f),
                    activeBorder = Color.Black.copy(alpha = if (isSaturated) 0.16f else 0.13f),
                    inactiveBorder = Color.Black.copy(alpha = 0.08f),
                    activeText = Color(0xFF141416),
                    inactiveText = Color(0xFF141416).copy(alpha = 0.68f),
                    badgeBg = Color.Black.copy(alpha = 0.07f),
                    plusBg = Color.White.copy(alpha = 0.86f),
                    plusBorder = Color.Black.copy(alpha = 0.13f),
                    plusIcon = Color(0xFF141416),
                    progressTrack = Color.Black.copy(alpha = 0.09f),
                    shadowScale = 0.75f,
                )
            }
        }
    }
}

/**
 * Compact top tab bar with tight consistent spacing above the webpage:
 *  - No inline close (x) button: swipe up OR down on any tab chip to close it smoothly
 *  - Long-press any tab chip to open the Tab Actions dropdown (Pin, Duplicate, Close others, Close)
 *  - Supports Settings toggle between Favicon-only (`ICON_ONLY`) and Favicon + site name (`ICON_AND_TITLE`)
 *  - Outer backdrop smoothly tracks webpage meta theme-color; chips and [+] adapt contrast and translucency
 *  - Scrolling tabs fade smoothly into the backdrop along the left edge of [+] (and left edge when scrolled)
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TopTabBar(
    tabs: List<TabState>,
    activeTabId: String,
    tabBarStyle: TabBarStyle,
    barBackground: Color,
    targetBarBackground: Color = barBackground,
    activeTabLoading: Boolean,
    activeTabProgress: Float,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onTogglePinTab: (String) -> Unit,
    onDuplicateTab: (String) -> Unit,
    onCloseOtherTabs: (String) -> Unit,
    onNewTab: () -> Unit,
    onNewPrivateTab: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Cohra.colors
    // Derive palette from the stable TARGET backdrop color so chips never flicker across luminance cliffs mid-animation.
    val palette = rememberTopBarPalette(targetBarBackground)
    val listState = rememberLazyListState()
    val haptics = LocalHapticFeedback.current
    var openMenuTabId by remember { mutableStateOf<String?>(null) }
    val activeIdx = remember(tabs, activeTabId) {
        tabs.indexOfFirst { it.id == activeTabId }.coerceAtLeast(0)
    }
    val canScrollBack by remember { derivedStateOf { listState.canScrollBackward } }
    val canScrollFwd by remember { derivedStateOf { listState.canScrollForward } }
    val leftFadeAlphaState = animateFloatAsState(
        targetValue = if (canScrollBack) 1f else 0f,
        animationSpec = tween(160),
        label = "top_tab_left_fade",
    )
    val rightFadeAlphaState = animateFloatAsState(
        targetValue = if (canScrollFwd) 1f else 0f,
        animationSpec = tween(160),
        label = "top_tab_right_fade",
    )
    val density = LocalDensity.current
    val leftFadePx = with(density) { 18.dp.toPx() }
    val rightFadePx = with(density) { 30.dp.toPx() }

    LaunchedEffect(activeIdx, tabs.size) {
        if (tabs.isNotEmpty()) {
            listState.animateScrollToItem(activeIdx)
        }
    }

    LaunchedEffect(tabs) {
        if (openMenuTabId != null && tabs.none { it.id == openMenuTabId }) {
            openMenuTabId = null
        }
    }

    // Progress hairline is rendered directly on the viewport top arch border in MainActivity
    // so loading never causes a vertical layout shift.
    @Suppress("UNUSED_EXPRESSION")
    activeTabLoading
    @Suppress("UNUSED_EXPRESSION")
    activeTabProgress

    val isCompactHeight = LocalConfiguration.current.screenHeightDp < 500
    val horizontalSafeInsets = WindowInsets.displayCutout
        .only(WindowInsetsSides.Horizontal)
        .union(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(barBackground)
            .statusBarsPadding()
            .windowInsetsPadding(horizontalSafeInsets)
            .testTag("top_tab_bar"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 12.dp,
                    end = 12.dp,
                    top = if (isCompactHeight) 6.dp else 8.dp,
                    bottom = if (isCompactHeight) 6.dp else 10.dp,
                )
                .height(32.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .graphicsLayer {
                        val needsFade = leftFadeAlphaState.value > 0.01f || rightFadeAlphaState.value > 0.01f
                        compositingStrategy = if (needsFade) {
                            CompositingStrategy.Offscreen
                        } else {
                            CompositingStrategy.Auto
                        }
                    }
                    .drawWithContent {
                        drawContent()
                        val leftFadeAlpha = leftFadeAlphaState.value
                        val rightFadeAlpha = rightFadeAlphaState.value
                        if (leftFadeAlpha > 0.01f && size.width > leftFadePx) {
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        Color.Black.copy(alpha = 1f - leftFadeAlpha),
                                        Color.Black,
                                    ),
                                    startX = 0f,
                                    endX = leftFadePx,
                                ),
                                topLeft = Offset.Zero,
                                size = Size(leftFadePx, size.height),
                                blendMode = BlendMode.DstIn,
                            )
                        }
                        if (rightFadeAlpha > 0.01f && size.width > rightFadePx) {
                            val startX = size.width - rightFadePx
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        Color.Black,
                                        Color.Black.copy(alpha = 1f - rightFadeAlpha),
                                    ),
                                    startX = startX,
                                    endX = size.width,
                                ),
                                topLeft = Offset(startX, 0f),
                                size = Size(rightFadePx, size.height),
                                blendMode = BlendMode.DstIn,
                            )
                        }
                    },
            ) {
                LazyRow(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(),
                    contentPadding = PaddingValues(end = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items(tabs, key = { it.id }, contentType = { "tab_pill" }) { tab ->
                        val otherUnpinnedCount = remember(tabs, tab.id) {
                            tabs.count { it.id != tab.id && !it.isPinned }
                        }
                        TopTabChip(
                            tab = tab,
                            isActive = tab.id == activeTabId,
                            style = tabBarStyle,
                            palette = palette,
                            menuExpanded = openMenuTabId == tab.id,
                            otherUnpinnedCount = otherUnpinnedCount,
                            onSelect = { onSelectTab(tab.id) },
                            onClose = { onCloseTab(tab.id) },
                            onLongPress = { openMenuTabId = tab.id },
                            onDismissMenu = { openMenuTabId = null },
                            onTogglePin = {
                                openMenuTabId = null
                                onTogglePinTab(tab.id)
                            },
                            onDuplicate = {
                                openMenuTabId = null
                                onDuplicateTab(tab.id)
                            },
                            onNewTab = {
                                openMenuTabId = null
                                onNewTab()
                            },
                            onCloseOthers = {
                                openMenuTabId = null
                                onCloseOtherTabs(tab.id)
                            },
                            modifier = Modifier.animateItem(
                                fadeInSpec = tween(140),
                                fadeOutSpec = tween(100),
                                placementSpec = com.cohra.browser.ui.motion.MotionTokens.pushPopSpring(),
                            ),
                        )
                    }
                }
            }

            // Adaptive [+] button matching the live top bar palette
            val plusShape = remember { RoundedCornerShape(CohraRadii.Button) }
            val plusInteraction = remember { MutableInteractionSource() }
            val plusPressed by plusInteraction.collectIsPressedAsState()
            val plusElevState = animateDpAsState(
                targetValue = (if (plusPressed) 1.dp else 3.dp) * palette.shadowScale,
                animationSpec = CohraMotion.snappySpring(),
                label = "plus_elev",
            )
            val plusBg by animateColorAsState(
                targetValue = palette.plusBg,
                animationSpec = tween(durationMillis = 180, easing = CohraMotion.SheetEasing),
                label = "plus_bg",
            )
            val plusBorder by animateColorAsState(
                targetValue = palette.plusBorder,
                animationSpec = tween(durationMillis = 180, easing = CohraMotion.SheetEasing),
                label = "plus_border",
            )
            val plusIconTint by animateColorAsState(
                targetValue = palette.plusIcon,
                animationSpec = tween(durationMillis = 180, easing = CohraMotion.SheetEasing),
                label = "plus_icon",
            )
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .cohraPress(plusInteraction, targetScale = 0.92f)
                    .graphicsLayer {
                        shadowElevation = plusElevState.value.toPx().coerceAtLeast(0f)
                        shape = plusShape
                        clip = false
                        ambientShadowColor = colors.shadowAmbient
                        spotShadowColor = colors.shadowSpot
                    }
                    .clip(plusShape)
                    .background(plusBg)
                    .border(CohraMetrics.Hairline, plusBorder, plusShape)
                    .semantics { contentDescription = "New tab" }
                    .combinedClickable(
                        interactionSource = plusInteraction,
                        indication = null,
                        onClick = onNewTab,
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onNewPrivateTab()
                        },
                    )
                    .testTag("top_new_tab_button"),
                contentAlignment = Alignment.Center,
            ) {
                CohraIcon(
                    imageVector = PixelIcons.Plus,
                    contentDescription = null,
                    tint = plusIconTint,
                    modifier = Modifier.size(14.dp),
                )
            }
        }

        // Loading progress hairline is overlaid directly on the top viewport border in MainActivity
        // so starting/finishing a page load never shifts webpage layout height.
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TopTabChip(
    tab: TabState,
    isActive: Boolean,
    style: TabBarStyle,
    palette: TopBarPalette,
    menuExpanded: Boolean,
    otherUnpinnedCount: Int,
    onSelect: () -> Unit,
    onClose: () -> Unit,
    onLongPress: () -> Unit,
    onDismissMenu: () -> Unit,
    onTogglePin: () -> Unit,
    onDuplicate: () -> Unit,
    onNewTab: () -> Unit,
    onCloseOthers: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Cohra.colors
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val chipShape = remember { RoundedCornerShape(CohraRadii.Button) }
    var pressed by remember(tab.id) { mutableStateOf(false) }
    val latestOnSelect by rememberUpdatedState(onSelect)
    val latestOnClose by rememberUpdatedState(onClose)
    val latestOnLongPress by rememberUpdatedState(onLongPress)

    val settleY = remember(tab.id) { Animatable(0f) }
    var isDragging by remember(tab.id) { mutableStateOf(false) }
    var rawDragY by remember(tab.id) { mutableFloatStateOf(0f) }
    var closing by remember(tab.id) { mutableStateOf(false) }
    val closeThresholdPx = with(density) { 22.dp.toPx() }
    val dismissDistancePx = with(density) { 48.dp.toPx() }
    val pressScaleState = animateFloatAsState(
        targetValue = if (pressed && !isDragging) 0.94f else 1f,
        animationSpec = CohraMotion.snappySpring(),
        label = "tab_chip_press",
    )

    // Adaptive surface tokens blended smoothly in lockstep with barBg (180ms SheetEasing)
    val bgColor by animateColorAsState(
        targetValue = when {
            menuExpanded -> palette.activeBg
            isActive -> palette.activeBg
            else -> palette.inactiveBg
        },
        animationSpec = tween(durationMillis = 180, easing = CohraMotion.SheetEasing),
        label = "tab_chip_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            menuExpanded -> colors.brand500.copy(alpha = 0.72f)
            isActive -> palette.activeBorder
            else -> palette.inactiveBorder
        },
        animationSpec = tween(durationMillis = 180, easing = CohraMotion.SheetEasing),
        label = "tab_chip_border",
    )
    val textColor by animateColorAsState(
        targetValue = if (isActive || menuExpanded) palette.activeText else palette.inactiveText,
        animationSpec = tween(durationMillis = 180, easing = CohraMotion.SheetEasing),
        label = "tab_chip_text",
    )
    val elevationState = animateDpAsState(
        targetValue = (when {
            menuExpanded -> 5.dp
            pressed && isActive -> 1.dp
            isActive -> 3.dp
            else -> 0.dp
        }) * palette.shadowScale,
        animationSpec = CohraMotion.snappySpring(),
        label = "tab_chip_elev",
    )

    val badgeChar = remember(tab.title, tab.domain, tab.isNewTab, tab.isPrivate) {
        when {
            tab.isPrivate -> "P"
            tab.isNewTab -> "N"
            tab.domain.isNotBlank() -> tab.domain.removePrefix("www.").firstOrNull()?.uppercase() ?: "•"
            else -> tab.title.firstOrNull()?.uppercase() ?: "•"
        }
    }

    val chipLabel = remember(tab.title, tab.domain, tab.isNewTab, tab.isPrivate) {
        when {
            tab.isNewTab && tab.isPrivate -> "Private"
            tab.isNewTab -> "Home"
            tab.title.isNotBlank() && !tab.title.equals("New Tab", ignoreCase = true) -> tab.title
            tab.domain.isNotBlank() -> tab.domain.removePrefix("www.")
            else -> "Tab"
        }
    }

    val showTitle = style == TabBarStyle.ICON_AND_TITLE
    val sizeModifier = if (showTitle) {
        Modifier.widthIn(min = 68.dp, max = 140.dp)
    } else {
        Modifier.width(32.dp)
    }

    Box(
        modifier = modifier
            .then(sizeModifier)
            .height(32.dp)
            .graphicsLayer {
                val effectiveDragY = if (isDragging) rawDragY else settleY.value
                val dragProgress = (abs(effectiveDragY) / dismissDistancePx).coerceIn(0f, 1f)
                translationY = effectiveDragY
                alpha = (1f - dragProgress * 0.85f).coerceIn(0f, 1f)
                val s = (1f - dragProgress * 0.14f) * pressScaleState.value
                scaleX = s
                scaleY = s
                val elevPx = elevationState.value.toPx().coerceAtLeast(0f)
                shadowElevation = if (isActive || menuExpanded) elevPx else 0f
                shape = chipShape
                clip = false
                ambientShadowColor = colors.shadowAmbient
                spotShadowColor = colors.shadowSpot
            }
            .clip(chipShape)
            .background(bgColor)
            .border(
                width = if (isActive) CohraMetrics.Hairline else CohraMetrics.HairlineThin,
                color = borderColor,
                shape = chipShape,
            )
            .pointerInput(tab.id, menuExpanded) {
                if (menuExpanded) return@pointerInput
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (closing) return@awaitEachGesture
                    val startPos = down.position
                    var holdTriggered = false
                    var cancelledByScroll = false
                    var draggingLocal = false
                    var currentDragY = settleY.value
                    pressed = true

                    val holdJob = scope.launch {
                        delay(CohraMotion.HOLD_GESTURE_DELAY_MS)
                        if (!draggingLocal && !cancelledByScroll && !closing) {
                            holdTriggered = true
                            pressed = false
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            latestOnLongPress()
                        }
                    }

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                                ?: break
                            if (!change.pressed) {
                                holdJob.cancel()
                                pressed = false
                                if (draggingLocal) {
                                    isDragging = false
                                    val finalY = currentDragY
                                    if (abs(finalY) >= closeThresholdPx) {
                                        closing = true
                                        val dir = if (finalY >= 0f) 1f else -1f
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        scope.launch {
                                            settleY.snapTo(finalY)
                                            settleY.animateTo(
                                                targetValue = dir * dismissDistancePx,
                                                animationSpec = tween(
                                                    durationMillis = 75,
                                                    easing = androidx.compose.animation.core.FastOutLinearInEasing,
                                                ),
                                            )
                                            latestOnClose()
                                        }
                                    } else {
                                        scope.launch {
                                            settleY.snapTo(finalY)
                                            settleY.animateTo(0f, CohraMotion.snappySpring())
                                        }
                                    }
                                } else if (!holdTriggered && !cancelledByScroll && !closing) {
                                    change.consume()
                                    latestOnSelect()
                                }
                                break
                            }

                            if (holdTriggered) {
                                continue
                            }

                            if (draggingLocal) {
                                val dy = change.positionChange().y
                                change.consume()
                                currentDragY = (currentDragY + dy).coerceIn(-dismissDistancePx * 1.1f, dismissDistancePx * 1.1f)
                                rawDragY = currentDragY
                            } else if (!cancelledByScroll) {
                                val dx = change.position.x - startPos.x
                                val dy = change.position.y - startPos.y
                                if (abs(dx) > touchSlop && abs(dx) > abs(dy)) {
                                    holdJob.cancel()
                                    pressed = false
                                    cancelledByScroll = true
                                } else if (abs(dy) > touchSlop) {
                                    holdJob.cancel()
                                    pressed = false
                                    draggingLocal = true
                                    isDragging = true
                                    currentDragY = (settleY.value + dy).coerceIn(-dismissDistancePx * 1.1f, dismissDistancePx * 1.1f)
                                    rawDragY = currentDragY
                                    change.consume()
                                }
                            }
                        }
                    } finally {
                        holdJob.cancel()
                        pressed = false
                        if (draggingLocal && isDragging) {
                            val finalY = currentDragY
                            isDragging = false
                            if (!closing) {
                                scope.launch {
                                    settleY.snapTo(finalY)
                                    settleY.animateTo(0f, CohraMotion.snappySpring())
                                }
                            }
                        }
                    }
                }
            }
            .semantics {
                contentDescription = "${chipLabel}${if (tab.isPinned) " (pinned)" else ""}. Swipe up or down to close, long press for options."
            }
            .testTag("top_tab_chip_${tab.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxHeight()
                .align(if (showTitle) Alignment.CenterStart else Alignment.Center)
                .padding(horizontal = if (showTitle) 7.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (tab.isNewTab || tab.isPrivate) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(palette.badgeBg),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (tab.isPrivate) {
                            CohraIcon(
                                imageVector = PixelIcons.Shield,
                                contentDescription = null,
                                tint = textColor,
                                modifier = Modifier.size(11.dp),
                            )
                        } else {
                            CohraIcon(
                                imageVector = PixelIcons.Home,
                                contentDescription = null,
                                tint = textColor,
                                modifier = Modifier.size(12.dp),
                            )
                        }
                    }
                } else {
                    SiteFavicon(
                        domainOrUrl = tab.domain,
                        fallbackLabel = badgeChar,
                        size = 18.dp,
                        cornerRadius = 4.dp,
                    )
                }
            }

            if (showTitle) {
                BasicText(
                    text = chipLabel,
                    style = CohraType.Caption.copy(
                        color = textColor,
                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Subtle top-right dot for pinned tabs (only accent marker aside from active bar)
        if (tab.isPinned) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .size(4.5.dp)
                    .clip(CircleShape)
                    .background(palette.inactiveText),
            )
        }

        // Anchored cohra-ui popup DropdownMenu right underneath the long-pressed tab chip
        CohraDropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = onDismissMenu,
        ) {
            CohraDropdownHeader(
                title = chipLabel,
                subtitle = if (tab.isNewTab) "Speed dial" else tab.domain.removePrefix("www.").ifBlank { null },
            )
            CohraDropdownDivider()
            CohraDropdownItem(
                icon = PixelIcons.Pin,
                label = if (tab.isPinned) "Unpin tab" else "Pin tab",
                onClick = onTogglePin,
            )
            CohraDropdownItem(
                icon = PixelIcons.Copy,
                label = "Duplicate tab",
                onClick = onDuplicate,
            )
            CohraDropdownItem(
                icon = PixelIcons.Plus,
                label = "New tab",
                onClick = onNewTab,
            )
            if (otherUnpinnedCount > 0) {
                CohraDropdownItem(
                    icon = PixelIcons.Tabs,
                    label = "Close others",
                    trailingText = "$otherUnpinnedCount",
                    onClick = onCloseOthers,
                )
            }
            CohraDropdownDivider()
            CohraDropdownItem(
                icon = PixelIcons.Trash,
                label = "Close tab",
                destructive = true,
                onClick = {
                    onDismissMenu()
                    onClose()
                },
            )
        }
    }
}
