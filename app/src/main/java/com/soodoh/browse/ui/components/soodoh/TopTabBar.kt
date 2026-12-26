package com.soodoh.browse.ui.components.soodoh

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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.soodoh.browse.state.TabBarStyle
import com.soodoh.browse.state.TabState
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
import kotlin.math.abs

private const val TAB_HOLD_DELAY_MS = 200L

/**
 * Compact compact top tab bar with tight consistent spacing above the webpage:
 *  - No inline close (×) button - swipe up OR down on any tab chip to close it smoothly
 *  - Long-press any tab chip to open the Tab Actions sheet (Pin, Duplicate, Close others, Close)
 *  - Supports Settings toggle between Favicon-only (`ICON_ONLY`) and Favicon + site name (`ICON_AND_TITLE`)
 *  - Outer backdrop smoothly tracks webpage meta theme-color; chips and [+] stay 100% solid Soodoh tokens
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TopTabBar(
    tabs: List<TabState>,
    activeTabId: String,
    tabBarStyle: TabBarStyle,
    barBackground: Color,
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
    val colors = Soodoh.colors
    val listState = rememberLazyListState()
    val haptics = LocalHapticFeedback.current
    var openMenuTabId by remember { mutableStateOf<String?>(null) }
    val activeIdx = remember(tabs, activeTabId) {
        tabs.indexOfFirst { it.id == activeTabId }.coerceAtLeast(0)
    }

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

    val animatedProgress by animateFloatAsState(
        targetValue = if (activeTabLoading) activeTabProgress.coerceIn(0.06f, 0.98f) else 0f,
        animationSpec = SoodohMotion.snappySpring(),
        label = "top_load_progress",
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(barBackground)
            .statusBarsPadding()
            .testTag("top_tab_bar"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 10.dp)
                .height(32.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LazyRow(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentPadding = PaddingValues(vertical = 0.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items(tabs, key = { it.id }) { tab ->
                    val otherUnpinnedCount = remember(tabs, tab.id) {
                        tabs.count { it.id != tab.id && !it.isPinned }
                    }
                    TopTabChip(
                        tab = tab,
                        isActive = tab.id == activeTabId,
                        style = tabBarStyle,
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
                            fadeInSpec = SoodohMotion.snappySpring(),
                            fadeOutSpec = tween(120),
                            placementSpec = SoodohMotion.smoothSpring(),
                        ),
                    )
                }
            }

            // Solid, fixed Soodoh [+] button - tap opens a new tab with the URL sheet ready
            val plusShape = remember { RoundedCornerShape(SoodohRadii.Button) }
            val plusInteraction = remember { MutableInteractionSource() }
            val plusPressed by plusInteraction.collectIsPressedAsState()
            val plusElev by animateDpAsState(
                targetValue = if (plusPressed) 1.dp else 3.dp,
                animationSpec = SoodohMotion.snappySpring(),
                label = "plus_elev",
            )
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .soodohPress(plusInteraction, targetScale = 0.92f)
                    .shadow(
                        elevation = plusElev,
                        shape = plusShape,
                        ambientColor = colors.shadowAmbient,
                        spotColor = colors.shadowSpot,
                    )
                    .clip(plusShape)
                    .background(colors.bgCard)
                    .border(SoodohMetrics.Hairline, colors.borderDarker, plusShape)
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
                SoodohIcon(
                    imageVector = PixelIcons.Plus,
                    contentDescription = null,
                    tint = colors.textDefault,
                    modifier = Modifier.size(14.dp),
                )
            }
        }

        // Ultra-slim loading progress bar pinned cleanly right on top of the viewport gap
        if (animatedProgress > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(SoodohMetrics.ProgressBarHeight)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.basicGrayAlpha8),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedProgress)
                        .fillMaxHeight()
                        .background(colors.brand500),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TopTabChip(
    tab: TabState,
    isActive: Boolean,
    style: TabBarStyle,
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
    val colors = Soodoh.colors
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val chipShape = remember { RoundedCornerShape(SoodohRadii.Button) }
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
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && !isDragging) 0.94f else 1f,
        animationSpec = SoodohMotion.snappySpring(),
        label = "tab_chip_press",
    )

    val effectiveDragY = if (isDragging) rawDragY else settleY.value
    val dragProgress = (abs(effectiveDragY) / dismissDistancePx).coerceIn(0f, 1f)

    // Solid fixed Soodoh surface tokens - zero transparency, zero website tint bleed
    val bgColor by animateColorAsState(
        targetValue = when {
            menuExpanded -> colors.bgCard
            isActive -> colors.bgCard
            else -> colors.bgSidebarSubtle
        },
        animationSpec = SoodohMotion.snappySpring(),
        label = "tab_chip_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            menuExpanded -> colors.brand500.copy(alpha = 0.65f)
            isActive -> colors.borderDarker
            else -> colors.borderDefault
        },
        animationSpec = SoodohMotion.snappySpring(),
        label = "tab_chip_border",
    )
    val elevation by animateDpAsState(
        targetValue = when {
            menuExpanded -> 5.dp
            pressed -> 1.dp
            isActive -> 3.dp
            else -> 1.dp
        },
        animationSpec = SoodohMotion.snappySpring(),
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
                translationY = effectiveDragY
                alpha = (1f - dragProgress * 0.85f).coerceIn(0f, 1f)
                val s = (1f - dragProgress * 0.14f) * pressScale
                scaleX = s
                scaleY = s
            }
            .shadow(
                elevation = elevation,
                shape = chipShape,
                ambientColor = colors.shadowAmbient,
                spotColor = colors.shadowSpot,
            )
            .clip(chipShape)
            .background(bgColor)
            .border(
                width = if (isActive) SoodohMetrics.Hairline else SoodohMetrics.HairlineThin,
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
                        delay(TAB_HOLD_DELAY_MS)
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
                                            settleY.animateTo(dir * dismissDistancePx, tween(110))
                                            latestOnClose()
                                        }
                                    } else {
                                        scope.launch {
                                            settleY.snapTo(finalY)
                                            settleY.animateTo(0f, SoodohMotion.snappySpring())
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
                                    settleY.animateTo(0f, SoodohMotion.snappySpring())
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
                            .background(colors.bgInputSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (tab.isPrivate) {
                            SoodohIcon(
                                imageVector = PixelIcons.Shield,
                                contentDescription = null,
                                tint = if (isActive) colors.textDefault else colors.textSubtle,
                                modifier = Modifier.size(11.dp),
                            )
                        } else {
                            BasicText(
                                text = badgeChar,
                                style = SoodohType.Caption.copy(
                                    color = if (isActive) colors.textDefault else colors.textSubtle,
                                    fontWeight = FontWeight.SemiBold,
                                ),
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
                    style = SoodohType.Caption.copy(
                        color = if (isActive) colors.textDefault else colors.textSubtle,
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
                    .background(colors.textSubtle),
            )
        }

        // Anchored soodoh-ui popup DropdownMenu right underneath the long-pressed tab chip
        SoodohDropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = onDismissMenu,
        ) {
            SoodohDropdownHeader(
                title = chipLabel,
                subtitle = if (tab.isNewTab) "Speed dial" else tab.domain.removePrefix("www.").ifBlank { null },
            )
            SoodohDropdownDivider()
            SoodohDropdownItem(
                icon = PixelIcons.Pin,
                label = if (tab.isPinned) "Unpin tab" else "Pin tab",
                onClick = onTogglePin,
            )
            SoodohDropdownItem(
                icon = PixelIcons.Copy,
                label = "Duplicate tab",
                onClick = onDuplicate,
            )
            SoodohDropdownItem(
                icon = PixelIcons.Plus,
                label = "New tab",
                onClick = onNewTab,
            )
            if (otherUnpinnedCount > 0) {
                SoodohDropdownItem(
                    icon = PixelIcons.Tabs,
                    label = "Close others",
                    trailingText = "$otherUnpinnedCount",
                    onClick = onCloseOthers,
                )
            }
            SoodohDropdownDivider()
            SoodohDropdownItem(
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
