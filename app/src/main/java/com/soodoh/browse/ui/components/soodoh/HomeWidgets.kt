package com.soodoh.browse.ui.components.soodoh

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soodoh.browse.engine.AdBlockFilterManager
import com.soodoh.browse.engine.SoodohPreferences
import com.soodoh.browse.state.HomeWidget
import com.soodoh.browse.state.HomeWidgetSize
import com.soodoh.browse.state.HomeWidgetType
import com.soodoh.browse.ui.components.SoodohIcon
import com.soodoh.browse.ui.icons.PixelIcons
import com.soodoh.browse.ui.motion.SoodohMotion
import com.soodoh.browse.ui.motion.soodohPress
import com.soodoh.browse.ui.theme.Soodoh
import com.soodoh.browse.ui.theme.SoodohMetrics
import com.soodoh.browse.ui.theme.SoodohType
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val WIDGET_RADIUS = 18.dp
private val WIDGET_DOT_SIZE = 7.dp
private val WIDGET_DOT_INSET = 14.dp

/** Tracks whether the Speed Dial home surface is actively visible (not covered by full-screen overlays). */
val LocalHomeVisible = staticCompositionLocalOf { true }

/**
 * Consistent Soodoh widget card rendered inside the invisible 4-column Speed Dial grid.
 *
 * Template invariants across ALL widget types and sizes (1x2, 2x2, 2x4):
 *  - Identical 18.dp corner radius, hairline rim, and wallpaper translucency.
 *  - Fixed brand500 accent dot pinned to the exact same top-right position (14.dp inset).
 *  - Long-press activates both the persistent edge resize handles (available directions)
 *    AND the anchored SoodohDropdownMenu (Delete).
 */
@Composable
fun HomeWidgetCard(
    widget: HomeWidget,
    hasWallpaper: Boolean,
    isDragging: Boolean,
    menuExpanded: Boolean,
    resizing: Boolean,
    onDismissMenu: () -> Unit,
    onResizeCommit: (HomeWidgetSize) -> Unit,
    onExitResize: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Soodoh.colors
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val hThresholdPx = with(density) { 40.dp.toPx() }
    val vThresholdPx = with(density) { 32.dp.toPx() }
    val cardShape = remember { RoundedCornerShape(WIDGET_RADIUS) }

    var dragHorizontalPx by remember(resizing, widget.size) { mutableFloatStateOf(0f) }
    var dragVerticalPx by remember(resizing, widget.size) { mutableFloatStateOf(0f) }

    val surfaceColor = remember(colors.bgCard, colors.isLight, hasWallpaper) {
        if (hasWallpaper) {
            colors.bgCard.copy(alpha = if (colors.isLight) 0.88f else 0.82f)
        } else {
            colors.bgCard
        }
    }
    val targetBorderColor = remember(
        isDragging,
        menuExpanded,
        resizing,
        colors.brand500,
        colors.borderDefault,
        colors.borderDarker,
        colors.isLight,
        hasWallpaper,
    ) {
        when {
            isDragging || resizing -> colors.brand500
            menuExpanded -> colors.borderDarker
            hasWallpaper -> if (colors.isLight) Color.Black.copy(alpha = 0.09f) else Color.White.copy(alpha = 0.12f)
            else -> colors.borderDefault
        }
    }
    val borderColor by animateColorAsState(
        targetValue = targetBorderColor,
        animationSpec = SoodohMotion.snappySpring(),
        label = "widget_border",
    )
    val elevState = animateDpAsState(
        targetValue = when {
            isDragging -> 16.dp
            resizing -> 8.dp
            else -> 2.dp
        },
        animationSpec = SoodohMotion.snappySpring(),
        label = "widget_elev",
    )

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    shadowElevation = elevState.value.toPx()
                    shape = cardShape
                    clip = false
                    ambientShadowColor = colors.shadowAmbient
                    spotShadowColor = colors.shadowSpot
                }
                .clip(cardShape)
                .background(surfaceColor)
                .border(
                    width = if (isDragging || resizing || menuExpanded) 1.5.dp else SoodohMetrics.HairlineThin,
                    color = borderColor,
                    shape = cardShape,
                )
                .then(
                    if (resizing && !menuExpanded) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onExitResize,
                        )
                    } else {
                        Modifier
                    },
                ),
        ) {
            AnimatedContent(
                targetState = widget.size,
                transitionSpec = {
                    (fadeIn(tween(170, easing = SoodohMotion.SheetEasing)) +
                        scaleIn(SoodohMotion.snappySpring(), initialScale = 0.96f))
                        .togetherWith(
                            fadeOut(tween(110, easing = SoodohMotion.SheetEasing)) +
                                scaleOut(tween(110), targetScale = 0.98f),
                        )
                },
                label = "widget_size_morph",
            ) { liveSize ->
                when (widget.type) {
                    HomeWidgetType.AD_BLOCK_STATS -> AdBlockStatsWidgetContent(size = liveSize)
                    HomeWidgetType.CLOCK -> DigitalClockWidgetContent(size = liveSize)
                }
            }
        }

        // Fixed directional resize bars stay active across multiple resizes until Back or empty tap
        if (resizing) {
            // Right edge: expand width (1x2/2x2 -> 2x4) or shrink width (2x4 -> 2x2)
            ResizeHorizontalHandle(
                alignment = Alignment.CenterEnd,
                onDragDelta = { dx ->
                    dragHorizontalPx += dx
                    val next = when {
                        widget.size != HomeWidgetSize.WIDE && dragHorizontalPx >= hThresholdPx -> HomeWidgetSize.WIDE
                        widget.size == HomeWidgetSize.WIDE && dragHorizontalPx <= -hThresholdPx -> HomeWidgetSize.SQUARE
                        else -> null
                    }
                    if (next != null) {
                        dragHorizontalPx = 0f
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onResizeCommit(next)
                    }
                },
                onDragEnd = { dragHorizontalPx = 0f },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 1.dp),
            )
            // Left edge: symmetric width resize
            ResizeHorizontalHandle(
                alignment = Alignment.CenterStart,
                onDragDelta = { dx ->
                    dragHorizontalPx += dx
                    val next = when {
                        widget.size != HomeWidgetSize.WIDE && dragHorizontalPx <= -hThresholdPx -> HomeWidgetSize.WIDE
                        widget.size == HomeWidgetSize.WIDE && dragHorizontalPx >= hThresholdPx -> HomeWidgetSize.SQUARE
                        else -> null
                    }
                    if (next != null) {
                        dragHorizontalPx = 0f
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onResizeCommit(next)
                    }
                },
                onDragEnd = { dragHorizontalPx = 0f },
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 1.dp),
            )
            // Bottom edge: height resize (1x2 <-> 2x2; 2x4 -> 1x2)
            ResizeVerticalHandle(
                onDragDelta = { dy ->
                    dragVerticalPx += dy
                    val next = when {
                        widget.size == HomeWidgetSize.COMPACT && dragVerticalPx >= vThresholdPx -> HomeWidgetSize.SQUARE
                        widget.size == HomeWidgetSize.SQUARE && dragVerticalPx <= -vThresholdPx -> HomeWidgetSize.COMPACT
                        widget.size == HomeWidgetSize.WIDE && dragVerticalPx <= -vThresholdPx -> HomeWidgetSize.COMPACT
                        else -> null
                    }
                    if (next != null) {
                        dragVerticalPx = 0f
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onResizeCommit(next)
                    }
                },
                onDragEnd = { dragVerticalPx = 0f },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 1.dp),
            )
        }

        // Exact same SoodohDropdownMenu style as tabs/shortcuts (Delete only; resize handles are live!)
        SoodohDropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = onDismissMenu,
        ) {
            SoodohDropdownHeader(
                title = widget.type.label,
                subtitle = widget.size.label,
            )
            SoodohDropdownDivider()
            SoodohDropdownItem(
                icon = PixelIcons.Trash,
                label = "Delete",
                destructive = true,
                onClick = onDelete,
            )
        }
    }
}

@Composable
private fun ResizeHorizontalHandle(
    alignment: Alignment,
    onDragDelta: (Float) -> Unit,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Soodoh.colors
    val currentOnDragDelta by rememberUpdatedState(onDragDelta)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    Box(
        modifier = modifier
            .width(30.dp)
            .height(56.dp)
            .pointerInput(alignment) {
                detectHorizontalDragGestures(
                    onDragEnd = { currentOnDragEnd() },
                    onDragCancel = { currentOnDragEnd() },
                    onHorizontalDrag = { change, amount ->
                        change.consume()
                        currentOnDragDelta(amount)
                    },
                )
            },
        contentAlignment = alignment,
    ) {
        Box(
            modifier = Modifier
                .width(5.dp)
                .height(28.dp)
                .shadow(3.dp, CircleShape)
                .clip(CircleShape)
                .background(colors.brand500),
        )
    }
}

@Composable
private fun ResizeVerticalHandle(
    onDragDelta: (Float) -> Unit,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Soodoh.colors
    val currentOnDragDelta by rememberUpdatedState(onDragDelta)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    Box(
        modifier = modifier
            .width(64.dp)
            .height(28.dp)
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = { currentOnDragEnd() },
                    onDragCancel = { currentOnDragEnd() },
                    onVerticalDrag = { change, amount ->
                        change.consume()
                        currentOnDragDelta(amount)
                    },
                )
            },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            modifier = Modifier
                .width(30.dp)
                .height(5.dp)
                .shadow(3.dp, CircleShape)
                .clip(CircleShape)
                .background(colors.brand500),
        )
    }
}

/** Fixed template accent dot pinned identically at the top-right of every widget. */
@Composable
private fun WidgetTemplateAccentDot(
    color: Color,
    alpha: Float = 1f,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .padding(top = WIDGET_DOT_INSET, end = WIDGET_DOT_INSET)
            .size(WIDGET_DOT_SIZE)
            .alpha(alpha)
            .clip(CircleShape)
            .background(color),
    )
}

@Composable
private fun AdBlockStatsWidgetContent(size: HomeWidgetSize) {
    val colors = Soodoh.colors
    val blockedTotal by AdBlockFilterManager.blockedTotal.collectAsState()
    val status by AdBlockFilterManager.status.collectAsState()
    val shieldsOn by SoodohPreferences.adBlockEnabled.collectAsState()

    val formattedCount = remember(blockedTotal) {
        when {
            blockedTotal >= 1_000_000L -> String.format(Locale.US, "%.1fM", blockedTotal / 1_000_000.0)
            blockedTotal >= 100_000L -> "${blockedTotal / 1_000L}k"
            else -> NumberFormat.getIntegerInstance(Locale.US).format(blockedTotal)
        }
    }
    val ruleCountLabel = remember(status.totalRules) {
        val c = status.totalRules
        when {
            c <= 0 -> "Ready"
            c >= 1_000_000 -> String.format(Locale.US, "%.1fM rules", c / 1_000_000.0)
            c >= 1_000 -> "${c / 1_000}k rules"
            else -> "$c rules"
        }
    }
    val dotColor = if (shieldsOn) colors.brand500 else colors.textMuted

    Box(modifier = Modifier.fillMaxSize()) {
        when (size) {
            HomeWidgetSize.COMPACT -> {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 14.dp, end = 24.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(colors.bgInputSoft)
                            .border(SoodohMetrics.HairlineThin, colors.borderDefault, RoundedCornerShape(9.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        SoodohIcon(
                            imageVector = PixelIcons.Shield,
                            contentDescription = null,
                            tint = if (shieldsOn) colors.textDefault else colors.textMuted,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                        BasicText(
                            text = formattedCount,
                            style = SoodohType.Tabular.copy(
                                color = colors.textDefault,
                                fontSize = 20.sp,
                                lineHeight = 22.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = (-0.6).sp,
                            ),
                            maxLines = 1,
                        )
                        BasicText(
                            text = "Blocked",
                            style = SoodohType.Caption.copy(
                                color = colors.textMuted,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            maxLines = 1,
                        )
                    }
                }
            }
            HomeWidgetSize.SQUARE -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(15.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.bgInputSoft)
                                .border(SoodohMetrics.HairlineThin, colors.borderDefault, RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            SoodohIcon(
                                imageVector = PixelIcons.Shield,
                                contentDescription = null,
                                tint = if (shieldsOn) colors.textDefault else colors.textMuted,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        BasicText(
                            text = if (shieldsOn) "SHIELD" else "PAUSED",
                            style = SoodohType.Caption.copy(
                                color = colors.textMuted,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.7.sp,
                            ),
                            maxLines = 1,
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        AnimatedContent(
                            targetState = formattedCount,
                            transitionSpec = {
                                (fadeIn(tween(180)) + slideInVertically(tween(180)) { it / 3 })
                                    .togetherWith(fadeOut(tween(120)) + slideOutVertically(tween(120)) { -it / 3 })
                            },
                            label = "adblock_count_sq",
                        ) { value ->
                            BasicText(
                                text = value,
                                style = SoodohType.Tabular.copy(
                                    color = colors.textDefault,
                                    fontSize = 31.sp,
                                    lineHeight = 33.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = (-1.0).sp,
                                ),
                                maxLines = 1,
                            )
                        }
                        BasicText(
                            text = "Blocked total",
                            style = SoodohType.Caption.copy(
                                color = colors.textSubtle,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(SoodohMetrics.HairlineThin)
                            .background(colors.borderDefault.copy(alpha = 0.65f)),
                    )

                    BasicText(
                        text = if (shieldsOn) "Active · $ruleCountLabel" else "Shield paused",
                        style = SoodohType.Caption.copy(
                            color = colors.textMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            HomeWidgetSize.WIDE -> {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 20.dp, end = 28.dp, top = 18.dp, bottom = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(colors.bgInputSoft)
                                    .border(SoodohMetrics.HairlineThin, colors.borderDefault, RoundedCornerShape(8.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                SoodohIcon(
                                    imageVector = PixelIcons.Shield,
                                    contentDescription = null,
                                    tint = if (shieldsOn) colors.textDefault else colors.textMuted,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                            BasicText(
                                text = if (shieldsOn) "SOODOH SHIELD" else "SHIELD PAUSED",
                                style = SoodohType.Caption.copy(
                                    color = colors.textMuted,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.8.sp,
                                ),
                                maxLines = 1,
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            AnimatedContent(
                                targetState = formattedCount,
                                transitionSpec = {
                                    (fadeIn(tween(180)) + slideInVertically(tween(180)) { it / 3 })
                                        .togetherWith(fadeOut(tween(120)) + slideOutVertically(tween(120)) { -it / 3 })
                                },
                                label = "adblock_count_wide",
                            ) { value ->
                                BasicText(
                                    text = value,
                                    style = SoodohType.Tabular.copy(
                                        color = colors.textDefault,
                                        fontSize = 38.sp,
                                        lineHeight = 40.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = (-1.3).sp,
                                    ),
                                    maxLines = 1,
                                )
                            }
                            BasicText(
                                text = "Ads & trackers blocked",
                                style = SoodohType.Caption.copy(
                                    color = colors.textSubtle,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                maxLines = 1,
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .width(SoodohMetrics.HairlineThin)
                            .fillMaxHeight()
                            .padding(vertical = 4.dp)
                            .background(colors.borderDefault.copy(alpha = 0.7f)),
                    )

                    Spacer(Modifier.width(18.dp))

                    Column(
                        modifier = Modifier.fillMaxHeight(),
                        verticalArrangement = Arrangement.Bottom,
                        horizontalAlignment = Alignment.End,
                    ) {
                        BasicText(
                            text = if (shieldsOn) "Active" else "Off",
                            style = SoodohType.Label.copy(
                                color = colors.textDefault,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            maxLines = 1,
                        )
                        BasicText(
                            text = ruleCountLabel,
                            style = SoodohType.Tabular.copy(
                                color = colors.textMuted,
                                fontSize = 11.5.sp,
                            ),
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        WidgetTemplateAccentDot(
            color = dotColor,
            modifier = Modifier.align(Alignment.TopEnd),
        )
    }
}

@Composable
private fun DigitalClockWidgetContent(size: HomeWidgetSize) {
    val colors = Soodoh.colors
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val homeVisible = LocalHomeVisible.current
    val is24h = remember(context) { DateFormat.is24HourFormat(context) }

    var isResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isResumed = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> isResumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val shouldTick = homeVisible && isResumed
    LaunchedEffect(shouldTick) {
        if (!shouldTick) return@LaunchedEffect
        while (isActive) {
            val current = System.currentTimeMillis()
            nowMs = current
            val nextTickDelay = (1000L - (current % 1000L)).coerceIn(200L, 1000L)
            delay(nextTickDelay)
        }
    }

    val cal = remember(nowMs) {
        Calendar.getInstance().apply { timeInMillis = nowMs }
    }
    val hourRaw = if (is24h) cal.get(Calendar.HOUR_OF_DAY) else cal.get(Calendar.HOUR).let { if (it == 0) 12 else it }
    val hourStr = remember(hourRaw) { String.format(Locale.US, "%02d", hourRaw) }
    val minStr = remember(cal.get(Calendar.MINUTE)) { String.format(Locale.US, "%02d", cal.get(Calendar.MINUTE)) }
    val secValue = cal.get(Calendar.SECOND)
    val secStr = remember(secValue) { String.format(Locale.US, "%02d", secValue) }
    val amPm = if (is24h) "" else if (cal.get(Calendar.AM_PM) == Calendar.AM) "AM" else "PM"

    val shortDate = remember(cal.get(Calendar.DAY_OF_YEAR), cal.get(Calendar.YEAR)) {
        SimpleDateFormat("EEE · MMM d", Locale.getDefault()).format(Date(nowMs)).uppercase(Locale.getDefault())
    }
    val dayName = remember(cal.get(Calendar.DAY_OF_YEAR), cal.get(Calendar.YEAR)) {
        SimpleDateFormat("EEEE", Locale.getDefault()).format(Date(nowMs))
    }
    val fullDate = remember(cal.get(Calendar.DAY_OF_YEAR), cal.get(Calendar.YEAR)) {
        SimpleDateFormat("MMMM d", Locale.getDefault()).format(Date(nowMs))
    }

    val colonAlpha by animateFloatAsState(
        targetValue = if (secValue % 2 == 0) 1f else 0.28f,
        animationSpec = tween(280, easing = SoodohMotion.SheetEasing),
        label = "clock_colon_pulse",
    )

    Box(modifier = Modifier.fillMaxSize()) {
        when (size) {
            HomeWidgetSize.COMPACT -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 14.dp, end = 22.dp, top = 11.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    BasicText(
                        text = shortDate,
                        style = SoodohType.Caption.copy(
                            color = colors.textMuted,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.5.sp,
                        ),
                        maxLines = 1,
                    )
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        ClockDigitSlot(text = hourStr, color = colors.textDefault, fontSizeSp = 28f)
                        BasicText(
                            text = ":",
                            style = SoodohType.Tabular.copy(
                                color = colors.textDefault,
                                fontSize = 24.sp,
                                lineHeight = 28.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            modifier = Modifier
                                .alpha(colonAlpha)
                                .padding(bottom = 2.dp),
                        )
                        ClockDigitSlot(text = minStr, color = colors.textSubtle, fontSizeSp = 28f)
                        if (amPm.isNotEmpty()) {
                            BasicText(
                                text = amPm,
                                style = SoodohType.Caption.copy(
                                    color = colors.textMuted,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                modifier = Modifier.padding(start = 3.dp, bottom = 4.dp),
                            )
                        }
                    }
                }
            }
            HomeWidgetSize.SQUARE -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(15.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    BasicText(
                        text = shortDate,
                        style = SoodohType.Caption.copy(
                            color = colors.textMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.6.sp,
                        ),
                        maxLines = 1,
                        modifier = Modifier.padding(end = 14.dp),
                    )

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy((-6).dp),
                    ) {
                        ClockDigitSlot(text = hourStr, color = colors.textDefault, fontSizeSp = 44f)
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            ClockDigitSlot(text = minStr, color = colors.textSubtle, fontSizeSp = 44f)
                            if (amPm.isNotEmpty()) {
                                BasicText(
                                    text = amPm,
                                    style = SoodohType.Caption.copy(
                                        color = colors.textMuted,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    modifier = Modifier.padding(bottom = 9.dp),
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicText(
                            text = dayName.take(3).uppercase(Locale.getDefault()),
                            style = SoodohType.Caption.copy(
                                color = colors.textMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.6.sp,
                            ),
                            maxLines = 1,
                        )
                        BasicText(
                            text = ":$secStr",
                            style = SoodohType.Tabular.copy(
                                color = colors.brand500,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            maxLines = 1,
                        )
                    }
                }
            }
            HomeWidgetSize.WIDE -> {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 22.dp, end = 28.dp, top = 20.dp, bottom = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        ClockDigitSlot(text = hourStr, color = colors.textDefault, fontSizeSp = 52f)
                        BasicText(
                            text = ":",
                            style = SoodohType.Tabular.copy(
                                color = colors.textDefault,
                                fontSize = 46.sp,
                                lineHeight = 52.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            modifier = Modifier
                                .alpha(colonAlpha)
                                .padding(bottom = 3.dp),
                        )
                        ClockDigitSlot(text = minStr, color = colors.textDefault, fontSizeSp = 52f)
                        Column(
                            modifier = Modifier.padding(start = 8.dp, top = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            BasicText(
                                text = secStr,
                                style = SoodohType.Tabular.copy(
                                    color = colors.brand500,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                maxLines = 1,
                            )
                            if (amPm.isNotEmpty()) {
                                BasicText(
                                    text = amPm,
                                    style = SoodohType.Caption.copy(
                                        color = colors.textMuted,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        BasicText(
                            text = dayName,
                            style = SoodohType.Label.copy(
                                color = colors.textDefault,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            maxLines = 1,
                        )
                        BasicText(
                            text = fullDate,
                            style = SoodohType.Caption.copy(
                                color = colors.textMuted,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        WidgetTemplateAccentDot(
            color = colors.brand500,
            alpha = colonAlpha,
            modifier = Modifier.align(Alignment.TopEnd),
        )
    }
}

@Composable
private fun ClockDigitSlot(
    text: String,
    color: Color,
    fontSizeSp: Float,
) {
    AnimatedContent(
        targetState = text,
        transitionSpec = {
            (fadeIn(tween(220, easing = SoodohMotion.SheetEasing)) +
                slideInVertically(tween(240, easing = SoodohMotion.SheetEasing)) { it / 4 })
                .togetherWith(
                    fadeOut(tween(150, easing = SoodohMotion.SheetEasing)) +
                        slideOutVertically(tween(160, easing = SoodohMotion.SheetEasing)) { -it / 4 },
                )
        },
        label = "clock_digit",
    ) { digits ->
        BasicText(
            text = digits,
            style = SoodohType.Tabular.copy(
                color = color,
                fontSize = fontSizeSp.sp,
                lineHeight = (fontSizeSp + 2f).sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-1.8).sp,
            ),
            maxLines = 1,
        )
    }
}

/**
 * Gallery-style Widgets bottom sheet showing REAL widget looks in 1x2, 2x2, and 2x4.
 * Tap any widget preview to drop it straight onto the active Speed Dial page.
 */
@Composable
fun WidgetsSheet(
    visible: Boolean,
    activeFolderName: String,
    onAddWidget: (HomeWidgetType, HomeWidgetSize) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = Soodoh.colors
    val haptics = LocalHapticFeedback.current

    SoodohBottomSheet(
        visible = visible,
        onDismiss = onDismiss,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                BasicText(
                    text = "Widgets",
                    style = SoodohType.Heading.copy(
                        color = colors.textDefault,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                )
                BasicText(
                    text = "Tap any widget to add to $activeFolderName",
                    style = SoodohType.Caption.copy(color = colors.textMuted),
                )
            }
            TactileIconButton(
                icon = PixelIcons.Close,
                contentDescription = "Close",
                variant = TactileButtonVariant.Soft,
                onClick = onDismiss,
                iconSize = 13.dp,
                visualSize = 32.dp,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            WidgetGalleryGroup(
                title = "Digital clock",
                type = HomeWidgetType.CLOCK,
                onPick = { size ->
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onAddWidget(HomeWidgetType.CLOCK, size)
                    onDismiss()
                },
            )
            WidgetGalleryGroup(
                title = "Ad shield",
                type = HomeWidgetType.AD_BLOCK_STATS,
                onPick = { size ->
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onAddWidget(HomeWidgetType.AD_BLOCK_STATS, size)
                    onDismiss()
                },
            )
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun WidgetGalleryGroup(
    title: String,
    type: HomeWidgetType,
    onPick: (HomeWidgetSize) -> Unit,
) {
    val colors = Soodoh.colors
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BasicText(
            text = title,
            style = SoodohType.Label.copy(
                color = colors.textSubtle,
                fontWeight = FontWeight.SemiBold,
            ),
            modifier = Modifier.padding(horizontal = 2.dp),
        )

        // Real 2x4 wide preview
        RealWidgetPreviewButton(
            type = type,
            size = HomeWidgetSize.WIDE,
            heightDp = 144,
            onClick = { onPick(HomeWidgetSize.WIDE) },
            modifier = Modifier.fillMaxWidth(),
        )

        // Real 2x2 square + 1x2 compact side-by-side
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            RealWidgetPreviewButton(
                type = type,
                size = HomeWidgetSize.SQUARE,
                heightDp = 152,
                onClick = { onPick(HomeWidgetSize.SQUARE) },
                modifier = Modifier.weight(1f),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                RealWidgetPreviewButton(
                    type = type,
                    size = HomeWidgetSize.COMPACT,
                    heightDp = 78,
                    onClick = { onPick(HomeWidgetSize.COMPACT) },
                    modifier = Modifier.fillMaxWidth(),
                )
                BasicText(
                    text = "1x2",
                    style = SoodohType.Caption.copy(color = colors.textMuted, fontSize = 10.5.sp),
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun RealWidgetPreviewButton(
    type: HomeWidgetType,
    size: HomeWidgetSize,
    heightDp: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Soodoh.colors
    val shape = remember { RoundedCornerShape(WIDGET_RADIUS) }
    val interaction = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .height(heightDp.dp)
            .soodohPress(interaction, targetScale = 0.96f)
            .shadow(2.dp, shape, ambientColor = colors.shadowAmbient, spotColor = colors.shadowSpot)
            .clip(shape)
            .background(colors.bgCard)
            .border(SoodohMetrics.HairlineThin, colors.borderDefault, shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
    ) {
        when (type) {
            HomeWidgetType.CLOCK -> DigitalClockWidgetContent(size = size)
            HomeWidgetType.AD_BLOCK_STATS -> AdBlockStatsWidgetContent(size = size)
        }
    }
}
