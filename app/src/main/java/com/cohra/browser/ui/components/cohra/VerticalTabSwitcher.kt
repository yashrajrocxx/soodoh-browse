package com.cohra.browser.ui.components.cohra

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cohra.browser.state.TabState
import com.cohra.browser.ui.components.SiteFavicon
import com.cohra.browser.ui.components.CohraIcon
import com.cohra.browser.ui.icons.PixelIcons
import com.cohra.browser.ui.motion.CohraMotion
import com.cohra.browser.ui.motion.cohraPress
import com.cohra.browser.ui.theme.Cohra
import com.cohra.browser.ui.theme.CohraMetrics
import com.cohra.browser.ui.theme.CohraType
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Redesigned Cohra Tab Manager:
 *  - Compact editorial header with tab count pill, inline confirm Clear all, Archive shortcut, and Done
 *  - Dedicated pinned tab chip strip when any tab is pinned
 *  - Clean 2-column card grid with domain-tinted hero preview well, active accent ring,
 *    loading hairline, Private/Pin markers, and swipe-left/right to close
 *  - Floating tactile bottom action dock for New tab and Private tab
 */
@Composable
fun VerticalTabSwitcher(
    tabs: List<TabState>,
    activeTabId: String,
    archivedCount: Int = 0,
    isPrivateLocked: Boolean = false,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onTogglePinTab: ((String) -> Unit)? = null,
    onOpenArchive: (() -> Unit)? = null,
    onNewTab: () -> Unit,
    onNewPrivateTab: () -> Unit,
    onCloseAll: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Cohra.colors
    var confirmClear by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    androidx.compose.runtime.LaunchedEffect(tabs.size <= 5) {
        if (tabs.size <= 5 && searchQuery.isNotEmpty()) {
            searchQuery = ""
        }
    }

    val filteredTabs = remember(tabs, searchQuery, isPrivateLocked) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) tabs
        else tabs.filter {
            if (isPrivateLocked && it.isPrivate) {
                false
            } else {
                it.title.lowercase().contains(q) ||
                    it.domain.lowercase().contains(q) ||
                    it.url.lowercase().contains(q)
            }
        }
    }
    val pinnedTabs = remember(filteredTabs) { filteredTabs.filter { it.isPinned } }
    val regularTabs = remember(filteredTabs) { filteredTabs.filterNot { it.isPinned } }

    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val gridCols = when {
        screenWidthDp >= 780 -> 4
        screenWidthDp >= 560 -> 3
        else -> 2
    }
    val horizontalSafe = WindowInsets.displayCutout
        .only(WindowInsetsSides.Horizontal)
        .union(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgSidebar)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { if (confirmClear) confirmClear = false },
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .windowInsetsPadding(horizontalSafe)
            .testTag("vertical_tab_switcher"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .widthIn(max = 780.dp)
                .fillMaxWidth()
                .align(Alignment.TopCenter),
        ) {
            // Minimal editorial header (44.dp rhythm, zero heavy divider clutter)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .height(40.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    BasicText(
                        text = "Tabs",
                        style = CohraType.Heading.copy(
                            color = colors.textDefault,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                    )
                    BasicText(
                        text = "${tabs.size}",
                        style = CohraType.Tabular.copy(
                            color = colors.textMuted,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                    )
                }

                if (onOpenArchive != null && archivedCount > 0) {
                    TactileIconButton(
                        icon = PixelIcons.History,
                        contentDescription = "Archived tabs ($archivedCount)",
                        variant = TactileButtonVariant.Ghost,
                        onClick = onOpenArchive,
                        iconSize = 16.dp,
                        visualSize = 34.dp,
                    )
                }

                if (tabs.size > 1) {
                    AnimatedContent(
                        targetState = confirmClear,
                        transitionSpec = { fadeIn(tween(120)) togetherWith fadeOut(tween(100)) },
                        label = "clear_all_confirm",
                    ) { armed ->
                        if (armed) {
                            TactileLabelButton(
                                label = "Clear all",
                                variant = TactileButtonVariant.Danger,
                                size = TactileButtonSize.Compact,
                                onClick = {
                                    confirmClear = false
                                    onCloseAll()
                                },
                                modifier = Modifier.testTag("switcher_clear_all_confirm"),
                            )
                        } else {
                            TactileLabelButton(
                                label = "Clear",
                                variant = TactileButtonVariant.Ghost,
                                size = TactileButtonSize.Compact,
                                onClick = { confirmClear = true },
                                modifier = Modifier.testTag("switcher_clear_all"),
                            )
                        }
                    }
                }

                TactileLabelButton(
                    label = "Done",
                    variant = TactileButtonVariant.Soft,
                    size = TactileButtonSize.Compact,
                    onClick = onDismiss,
                    modifier = Modifier.testTag("switcher_done"),
                )
            }

            // Quiet search filter when many tabs are open
            if (tabs.size > 5) {
                CohraInputField(
                    value = searchQuery,
                    placeholder = "Search tabs",
                    onValueChange = { searchQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 10.dp),
                )
            }

            // Minimal pinned tab strip
            if (pinnedTabs.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(pinnedTabs, key = { "pin_${it.id}" }, contentType = { "pinned_tab" }) { tab ->
                        PinnedTabPill(
                            tab = tab,
                            isActive = tab.id == activeTabId,
                            isMasked = isPrivateLocked && tab.isPrivate,
                            onClick = { onSelectTab(tab.id) },
                            onUnpin = onTogglePinTab?.let { fn -> { fn(tab.id) } },
                        )
                    }
                }
            }

            if (regularTabs.isEmpty() && searchQuery.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = "No matching tabs",
                        style = CohraType.Body.copy(color = colors.textMuted),
                    )
                }
            } else {
                // Responsive minimal tab card grid (2 cols portrait, 3–4 cols landscape/tablet)
                LazyVerticalGrid(
                    columns = GridCells.Fixed(gridCols),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 88.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(regularTabs, key = { it.id }, contentType = { "regular_tab" }) { tab ->
                        TabGridCard(
                            tab = tab,
                            isActive = tab.id == activeTabId,
                            isMasked = isPrivateLocked && tab.isPrivate,
                            onClick = { onSelectTab(tab.id) },
                            onClose = {
                                confirmClear = false
                                onCloseTab(tab.id)
                            },
                            onTogglePin = onTogglePinTab?.let { fn -> { fn(tab.id) } },
                            modifier = Modifier.animateItem(
                                fadeInSpec = CohraMotion.snappySpring(),
                                fadeOutSpec = tween(70),
                                placementSpec = CohraMotion.snappySpring(),
                            ),
                        )
                    }
                }
            }
        }

        // Minimal floating bottom dock matching FloatingBottomBar geometry
        val actionShape = remember { RoundedCornerShape(14.dp) }
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TactileButton(
                onClick = onNewTab,
                variant = TactileButtonVariant.Primary,
                shape = actionShape,
                horizontalPadding = 20.dp,
                modifier = Modifier
                    .height(46.dp)
                    .testTag("switcher_new_tab"),
            ) { fg ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CohraIcon(
                        imageVector = PixelIcons.Plus,
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(15.dp),
                    )
                    BasicText(
                        text = "New tab",
                        style = CohraType.Label.copy(
                            color = fg,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                    )
                }
            }

            TactileButton(
                onClick = onNewPrivateTab,
                variant = TactileButtonVariant.Light,
                shape = actionShape,
                horizontalPadding = 0.dp,
                modifier = Modifier
                    .size(46.dp)
                    .testTag("switcher_new_private_tab"),
            ) { fg ->
                CohraIcon(
                    imageVector = PixelIcons.Shield,
                    contentDescription = "New private tab",
                    tint = fg,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
    }
}

@Composable
private fun PinnedTabPill(
    tab: TabState,
    isActive: Boolean,
    isMasked: Boolean = false,
    onClick: () -> Unit,
    onUnpin: (() -> Unit)?,
) {
    val colors = Cohra.colors
    val shape = remember { RoundedCornerShape(10.dp) }
    val interaction = remember { MutableInteractionSource() }
    val borderColor by animateColorAsState(
        targetValue = if (isActive) colors.brand500 else colors.borderDefault,
        animationSpec = CohraMotion.snappySpring(),
        label = "pinned_pill_border",
    )

    Row(
        modifier = Modifier
            .height(34.dp)
            .cohraPress(interaction, targetScale = 0.95f)
            .clip(shape)
            .background(colors.bgCard)
            .border(
                width = if (isActive) 1.5.dp else CohraMetrics.HairlineThin,
                color = borderColor,
                shape = shape,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (isMasked) {
            CohraIcon(
                imageVector = PixelIcons.Lock,
                contentDescription = "Private tab locked",
                tint = colors.textSubtle,
                modifier = Modifier.size(13.dp),
            )
        } else if (tab.isNewTab) {
            CohraIcon(
                imageVector = PixelIcons.Home,
                contentDescription = null,
                tint = colors.textSubtle,
                modifier = Modifier.size(13.dp),
            )
        } else {
            SiteFavicon(
                domainOrUrl = tab.domain,
                fallbackLabel = tab.title.firstOrNull()?.uppercase(),
                size = 15.dp,
                cornerRadius = 4.dp,
            )
        }
        BasicText(
            text = if (isMasked) "Private tab" else tab.title.ifBlank { if (tab.isNewTab) "Home" else tab.domain },
            style = CohraType.Caption.copy(
                color = colors.textDefault,
                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (onUnpin != null) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onUnpin),
                contentAlignment = Alignment.Center,
            ) {
                CohraIcon(
                    imageVector = PixelIcons.Pin,
                    contentDescription = "Unpin tab",
                    tint = colors.textMuted,
                    modifier = Modifier.size(11.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TabGridCard(
    tab: TabState,
    isActive: Boolean,
    isMasked: Boolean = false,
    onClick: () -> Unit,
    onClose: () -> Unit,
    onTogglePin: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = Cohra.colors
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val cardShape = remember { RoundedCornerShape(16.dp) }
    val interaction = remember { MutableInteractionSource() }

    val settleX = remember(tab.id) { Animatable(0f) }
    var dragging by remember(tab.id) { mutableStateOf(false) }
    var rawDx by remember(tab.id) { mutableFloatStateOf(0f) }
    var closing by remember(tab.id) { mutableStateOf(false) }
    val dismissThresholdPx = with(density) { 84.dp.toPx() }
    val flyOutPx = with(density) { 260.dp.toPx() }

    val borderColor = if (isActive) colors.brand500 else colors.borderDefault
    val titleText = remember(tab.title, tab.domain, tab.isNewTab, tab.isPrivate, isMasked) {
        when {
            isMasked -> "Private tab"
            tab.isNewTab && tab.isPrivate -> "Private Tab"
            tab.isNewTab -> "Home"
            tab.title.isNotBlank() -> tab.title
            else -> tab.domain.ifBlank { "Tab" }
        }
    }
    val subText = remember(tab.domain, tab.url, tab.isNewTab, tab.isPrivate, isMasked) {
        when {
            isMasked -> "Locked"
            tab.isNewTab && tab.isPrivate -> "Private browsing"
            tab.isNewTab -> "Speed dial"
            else -> tab.domain.removePrefix("www.").ifBlank { tab.url }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(112.dp)
            .graphicsLayer {
                val effectiveX = if (dragging) rawDx else settleX.value
                val dragFraction = (abs(effectiveX) / flyOutPx).coerceIn(0f, 1f)
                translationX = effectiveX
                rotationZ = (effectiveX / flyOutPx) * 4f
                alpha = (1f - dragFraction * 0.85f).coerceIn(0f, 1f)
            }
            .cohraPress(interaction, targetScale = 0.96f)
            .clip(cardShape)
            .background(colors.bgCard)
            .border(
                width = if (isActive) 1.5.dp else CohraMetrics.HairlineThin,
                color = borderColor,
                shape = cardShape,
            )
            .pointerInput(tab.id) {
                val velocityTracker = VelocityTracker()
                val flingDismissVelocityPx = with(density) { com.cohra.browser.ui.motion.MotionTokens.SHEET_DISMISS_VELOCITY_DP_PER_SEC.dp.toPx() }
                val minFlingDragPx = with(density) { 20.dp.toPx() }
                detectHorizontalDragGestures(
                    onDragStart = {
                        if (closing) return@detectHorizontalDragGestures
                        velocityTracker.resetTracking()
                        scope.launch { settleX.stop() }
                        dragging = true
                        rawDx = settleX.value
                    },
                    onDragEnd = {
                        if (closing) return@detectHorizontalDragGestures
                        val dx = rawDx
                        val vx = velocityTracker.calculateVelocity().x
                        dragging = false
                        val shouldDismiss = abs(dx) >= dismissThresholdPx ||
                            (abs(vx) >= flingDismissVelocityPx && abs(dx) >= minFlingDragPx)
                        if (shouldDismiss) {
                            closing = true
                            val dir = if (abs(vx) >= flingDismissVelocityPx && vx != 0f) {
                                if (vx > 0f) 1f else -1f
                            } else {
                                if (dx >= 0f) 1f else -1f
                            }
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            scope.launch {
                                settleX.snapTo(dx)
                                settleX.animateTo(
                                    targetValue = dir * flyOutPx,
                                    animationSpec = tween(
                                        durationMillis = 95,
                                        easing = androidx.compose.animation.core.FastOutLinearInEasing,
                                    ),
                                    initialVelocity = vx,
                                )
                                onClose()
                            }
                        } else {
                            scope.launch {
                                settleX.snapTo(dx)
                                settleX.animateTo(
                                    targetValue = 0f,
                                    animationSpec = com.cohra.browser.ui.motion.MotionTokens.SwipeCancelSpring,
                                    initialVelocity = vx,
                                )
                            }
                        }
                    },
                    onDragCancel = {
                        if (!closing) {
                            val dx = rawDx
                            dragging = false
                            scope.launch {
                                settleX.snapTo(dx)
                                settleX.animateTo(0f, com.cohra.browser.ui.motion.MotionTokens.SwipeCancelSpring)
                            }
                        }
                    },
                    onHorizontalDrag = { change, amount ->
                        if (closing) return@detectHorizontalDragGestures
                        change.consume()
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        rawDx += amount
                    },
                )
            }
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
                onLongClick = if (onTogglePin != null && !tab.isNewTab) {
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onTogglePin()
                    }
                } else {
                    null
                },
            )
            .testTag("tab_card_${tab.id}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top bar: favicon + optional active/private cue + clean close target
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when {
                    isMasked -> CohraIcon(
                        imageVector = PixelIcons.Lock,
                        contentDescription = "Private tab locked",
                        tint = colors.brand500,
                        modifier = Modifier.size(16.dp),
                    )
                    tab.isPrivate -> CohraIcon(
                        imageVector = PixelIcons.Shield,
                        contentDescription = "Private tab",
                        tint = colors.textSubtle,
                        modifier = Modifier.size(18.dp),
                    )
                    tab.isNewTab -> CohraIcon(
                        imageVector = PixelIcons.Home,
                        contentDescription = "Home",
                        tint = colors.textSubtle,
                        modifier = Modifier.size(18.dp),
                    )
                    else -> SiteFavicon(
                        domainOrUrl = tab.domain,
                        fallbackLabel = tab.title.firstOrNull()?.uppercase(),
                        size = 20.dp,
                        cornerRadius = 5.dp,
                    )
                }

                if (isActive) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(colors.brand500),
                    )
                } else if (tab.isPrivate) {
                    BasicText(
                        text = "Private",
                        style = CohraType.Caption.copy(
                            color = colors.textMuted,
                            fontSize = 10.sp,
                        ),
                        maxLines = 1,
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    CohraIcon(
                        imageVector = PixelIcons.Close,
                        contentDescription = "Close tab",
                        tint = colors.textMuted,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }

            // Bottom typography: crisp 2-line title + quiet host
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                BasicText(
                    text = titleText,
                    style = CohraType.Label.copy(
                        color = colors.textDefault,
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                BasicText(
                    text = subText,
                    style = CohraType.Caption.copy(
                        color = colors.textMuted,
                        fontSize = 10.5.sp,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (tab.isLoading) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(colors.basicGrayAlpha8),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(tab.loadProgress.coerceIn(0.08f, 0.98f))
                        .fillMaxHeight()
                        .background(colors.brand500),
                )
            }
        }
    }
}
