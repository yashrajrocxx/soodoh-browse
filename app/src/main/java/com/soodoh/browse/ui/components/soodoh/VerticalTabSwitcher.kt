package com.soodoh.browse.ui.components.soodoh

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soodoh.browse.state.TabState
import com.soodoh.browse.ui.components.SiteFavicon
import com.soodoh.browse.ui.components.SoodohIcon
import com.soodoh.browse.ui.icons.PixelIcons
import com.soodoh.browse.ui.motion.SoodohMotion
import com.soodoh.browse.ui.motion.soodohPress
import com.soodoh.browse.ui.theme.Soodoh
import com.soodoh.browse.ui.theme.SoodohMetrics
import com.soodoh.browse.ui.theme.SoodohType
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Redesigned Soodoh Tab Manager:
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
    val colors = Soodoh.colors
    var confirmClear by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    val filteredTabs = remember(tabs, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) tabs
        else tabs.filter {
            it.title.lowercase().contains(q) ||
                it.domain.lowercase().contains(q) ||
                it.url.lowercase().contains(q)
        }
    }
    val pinnedTabs = remember(filteredTabs) { filteredTabs.filter { it.isPinned } }
    val regularTabs = remember(filteredTabs) { filteredTabs.filterNot { it.isPinned } }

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
            .testTag("vertical_tab_switcher"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.TopCenter),
        ) {
            // Editorial header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BasicText(
                        text = "Tabs",
                        style = SoodohType.Heading.copy(
                            color = colors.textDefault,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                    )
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.bgCard)
                            .border(SoodohMetrics.HairlineThin, colors.borderDefault, CircleShape)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        BasicText(
                            text = "${tabs.size}",
                            style = SoodohType.Tabular.copy(
                                color = colors.textSubtle,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                        )
                    }
                }

                if (onOpenArchive != null && archivedCount > 0) {
                    TactileIconButton(
                        icon = PixelIcons.History,
                        contentDescription = "Archived tabs ($archivedCount)",
                        variant = TactileButtonVariant.Soft,
                        onClick = onOpenArchive,
                        iconSize = 14.dp,
                        visualSize = 32.dp,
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
                                label = "Confirm",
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
                                label = "Close all",
                                variant = TactileButtonVariant.DangerSoft,
                                size = TactileButtonSize.Compact,
                                onClick = { confirmClear = true },
                                modifier = Modifier.testTag("switcher_clear_all"),
                            )
                        }
                    }
                }

                TactileLabelButton(
                    label = "Done",
                    variant = TactileButtonVariant.Primary,
                    size = TactileButtonSize.Compact,
                    onClick = onDismiss,
                    modifier = Modifier.testTag("switcher_done"),
                )
            }

            // Optional search bar when many tabs are open
            if (tabs.size > 6) {
                SoodohInputField(
                    value = searchQuery,
                    placeholder = "Search ${tabs.size} tabs",
                    onValueChange = { searchQuery = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .padding(bottom = 6.dp),
                )
            }

            // Pinned tab strip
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
                            onClick = { onSelectTab(tab.id) },
                            onUnpin = onTogglePinTab?.let { fn -> { fn(tab.id) } },
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(SoodohMetrics.HairlineThin)
                    .background(colors.borderDefault),
            )

            // 2-column visual tab card grid
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 84.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(regularTabs, key = { it.id }, contentType = { "regular_tab" }) { tab ->
                    TabGridCard(
                        tab = tab,
                        isActive = tab.id == activeTabId,
                        onClick = { onSelectTab(tab.id) },
                        onClose = {
                            confirmClear = false
                            onCloseTab(tab.id)
                        },
                        onTogglePin = onTogglePinTab?.let { fn -> { fn(tab.id) } },
                        modifier = Modifier.animateItem(
                            fadeInSpec = SoodohMotion.snappySpring(),
                            fadeOutSpec = tween(140),
                            placementSpec = SoodohMotion.snappySpring(),
                        ),
                    )
                }
            }
        }

        // Clean standalone floating action pair matching FloatingBottomBar geometry
        val actionShape = remember { RoundedCornerShape(12.dp) }
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TactileButton(
                onClick = onNewTab,
                variant = TactileButtonVariant.Primary,
                shape = actionShape,
                horizontalPadding = 18.dp,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("switcher_new_tab"),
            ) { fg ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SoodohIcon(
                        imageVector = PixelIcons.Plus,
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(15.dp),
                    )
                    BasicText(
                        text = "New tab",
                        style = SoodohType.Label.copy(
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
                horizontalPadding = 16.dp,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("switcher_new_private_tab"),
            ) { fg ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SoodohIcon(
                        imageVector = PixelIcons.Shield,
                        contentDescription = null,
                        tint = colors.textSubtle,
                        modifier = Modifier.size(14.dp),
                    )
                    BasicText(
                        text = "Private",
                        style = SoodohType.Label.copy(
                            color = fg,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun PinnedTabPill(
    tab: TabState,
    isActive: Boolean,
    onClick: () -> Unit,
    onUnpin: (() -> Unit)?,
) {
    val colors = Soodoh.colors
    val shape = remember { RoundedCornerShape(10.dp) }
    val interaction = remember { MutableInteractionSource() }
    val borderColor by animateColorAsState(
        targetValue = if (isActive) colors.brand500 else colors.borderDefault,
        animationSpec = SoodohMotion.snappySpring(),
        label = "pinned_pill_border",
    )

    Row(
        modifier = Modifier
            .height(34.dp)
            .soodohPress(interaction, targetScale = 0.95f)
            .clip(shape)
            .background(colors.bgCard)
            .border(
                width = if (isActive) 1.5.dp else SoodohMetrics.HairlineThin,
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
        if (tab.isNewTab) {
            SoodohIcon(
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
            text = tab.title.ifBlank { if (tab.isNewTab) "Home" else tab.domain },
            style = SoodohType.Caption.copy(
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
                SoodohIcon(
                    imageVector = PixelIcons.Pin,
                    contentDescription = "Unpin tab",
                    tint = colors.textMuted,
                    modifier = Modifier.size(11.dp),
                )
            }
        }
    }
}

@Composable
private fun TabGridCard(
    tab: TabState,
    isActive: Boolean,
    onClick: () -> Unit,
    onClose: () -> Unit,
    onTogglePin: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = Soodoh.colors
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val cardShape = remember { RoundedCornerShape(16.dp) }
    val interaction = remember { MutableInteractionSource() }

    val settleX = remember(tab.id) { Animatable(0f) }
    var dragging by remember(tab.id) { mutableStateOf(false) }
    var rawDx by remember(tab.id) { mutableFloatStateOf(0f) }
    var closing by remember(tab.id) { mutableStateOf(false) }
    val dismissThresholdPx = with(density) { 88.dp.toPx() }
    val flyOutPx = with(density) { 260.dp.toPx() }

    val previewTint = remember(tab.domain, tab.themeColor, tab.isPrivate, tab.isNewTab, colors.bgInputSoft, colors.isLight) {
        when {
            tab.themeColor != null -> lerp(colors.bgCard, Color(tab.themeColor), if (colors.isLight) 0.14f else 0.24f)
            tab.isPrivate -> lerp(colors.bgCard, Color(0xFF3F3F46), if (colors.isLight) 0.10f else 0.35f)
            tab.isNewTab -> colors.bgInputSoft
            else -> {
                val hues = floatArrayOf(14f, 204f, 152f, 260f, 38f, 326f)
                val accent = Color.hsv(
                    hue = hues[abs(tab.domain.hashCode()) % hues.size],
                    saturation = if (colors.isLight) 0.30f else 0.28f,
                    value = if (colors.isLight) 0.94f else 0.56f,
                )
                lerp(colors.bgCard, accent, if (colors.isLight) 0.12f else 0.20f)
            }
        }
    }

    val borderColor = if (isActive) colors.brand500 else colors.borderDefault
    val titleText = remember(tab.title, tab.domain, tab.isNewTab, tab.isPrivate) {
        when {
            tab.isNewTab && tab.isPrivate -> "Private Tab"
            tab.isNewTab -> "Home"
            tab.title.isNotBlank() -> tab.title
            else -> tab.domain.ifBlank { "Tab" }
        }
    }
    val subText = remember(tab.domain, tab.url, tab.isNewTab) {
        if (tab.isNewTab) "Speed dial" else tab.domain.removePrefix("www.").ifBlank { tab.url }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(148.dp)
            .graphicsLayer {
                val effectiveX = if (dragging) rawDx else settleX.value
                val dragFraction = (abs(effectiveX) / flyOutPx).coerceIn(0f, 1f)
                translationX = effectiveX
                rotationZ = (effectiveX / flyOutPx) * 4.5f
                alpha = (1f - dragFraction * 0.85f).coerceIn(0f, 1f)
            }
            .soodohPress(interaction, targetScale = 0.96f)
            .shadow(
                elevation = if (isActive) 5.dp else 2.dp,
                shape = cardShape,
                ambientColor = colors.shadowAmbient,
                spotColor = colors.shadowSpot,
            )
            .clip(cardShape)
            .background(colors.bgCard)
            .border(
                width = if (isActive) 1.5.dp else SoodohMetrics.HairlineThin,
                color = borderColor,
                shape = cardShape,
            )
            .pointerInput(tab.id) {
                detectHorizontalDragGestures(
                    onDragStart = {
                        if (closing) return@detectHorizontalDragGestures
                        dragging = true
                        rawDx = settleX.value
                    },
                    onDragEnd = {
                        if (closing) return@detectHorizontalDragGestures
                        val dx = rawDx
                        dragging = false
                        if (abs(dx) >= dismissThresholdPx) {
                            closing = true
                            val dir = if (dx >= 0f) 1f else -1f
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            scope.launch {
                                settleX.snapTo(dx)
                                settleX.animateTo(dir * flyOutPx, tween(130))
                                onClose()
                            }
                        } else {
                            scope.launch {
                                settleX.snapTo(dx)
                                settleX.animateTo(0f, SoodohMotion.snappySpring())
                            }
                        }
                    },
                    onDragCancel = {
                        if (!closing) {
                            val dx = rawDx
                            dragging = false
                            scope.launch {
                                settleX.snapTo(dx)
                                settleX.animateTo(0f, SoodohMotion.snappySpring())
                            }
                        }
                    },
                    onHorizontalDrag = { change, amount ->
                        if (closing) return@detectHorizontalDragGestures
                        change.consume()
                        rawDx += amount
                    },
                )
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .testTag("tab_card_${tab.id}"),
    ) {
        // Preview header well
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(previewTint),
        ) {
            // Centered crisp brand emblem / favicon
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(46.dp)
                    .shadow(2.dp, RoundedCornerShape(12.dp), ambientColor = colors.shadowAmbient, spotColor = colors.shadowSpot)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.bgCard),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    tab.isPrivate -> SoodohIcon(
                        imageVector = PixelIcons.Shield,
                        contentDescription = "Private tab",
                        tint = colors.textSubtle,
                        modifier = Modifier.size(22.dp),
                    )
                    tab.isNewTab -> SoodohIcon(
                        imageVector = PixelIcons.Home,
                        contentDescription = "Home",
                        tint = colors.textSubtle,
                        modifier = Modifier.size(22.dp),
                    )
                    else -> SiteFavicon(
                        domainOrUrl = tab.domain,
                        fallbackLabel = tab.title.firstOrNull()?.uppercase(),
                        size = 28.dp,
                        cornerRadius = 7.dp,
                    )
                }
            }

            // Top-left active / private / pin badges
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isActive) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(colors.brand500),
                    )
                }
                if (tab.isPrivate) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.bgCard.copy(alpha = 0.92f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        BasicText(
                            text = "Private",
                            style = SoodohType.Caption.copy(color = colors.textSubtle, fontSize = 9.5.sp),
                        )
                    }
                }
            }

            // Top-right actions (pin & close)
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onTogglePin != null && !tab.isNewTab) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(colors.bgCard.copy(alpha = 0.88f))
                            .clickable(onClick = onTogglePin),
                        contentAlignment = Alignment.Center,
                    ) {
                        SoodohIcon(
                            imageVector = PixelIcons.Pin,
                            contentDescription = "Pin tab",
                            tint = colors.textMuted,
                            modifier = Modifier.size(11.dp),
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(colors.bgCard.copy(alpha = 0.90f))
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    SoodohIcon(
                        imageVector = PixelIcons.Close,
                        contentDescription = "Close tab",
                        tint = colors.textDefault,
                        modifier = Modifier.size(11.dp),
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

        // Card footer with crisp title & host
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.bgCard)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            BasicText(
                text = titleText,
                style = SoodohType.Label.copy(
                    color = colors.textDefault,
                    fontSize = 12.5.sp,
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (!tab.isNewTab && tab.isSecure) {
                    SoodohIcon(
                        imageVector = PixelIcons.Lock,
                        contentDescription = null,
                        tint = colors.textMuted,
                        modifier = Modifier.size(9.5.dp),
                    )
                }
                BasicText(
                    text = subText,
                    style = SoodohType.Caption.copy(
                        color = colors.textMuted,
                        fontSize = 10.5.sp,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
