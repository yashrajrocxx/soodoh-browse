package com.soodoh.browse.ui.components.soodoh

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soodoh.browse.engine.AdBlockFilterManager
import com.soodoh.browse.engine.SoodohPreferences
import com.soodoh.browse.state.HomeWidget
import com.soodoh.browse.state.HomeWidgetSize
import com.soodoh.browse.state.HomeWidgetType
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
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.WeekFields
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val WIDGET_RADIUS = 18.dp

/** Tracks whether the Speed Dial home surface is actively visible (not covered by overlays/webpages). */
val LocalHomeVisible = staticCompositionLocalOf { true }

/** Controls whether Home widgets render atmospheric accent gradient backdrops (Appearance setting). */
val LocalWidgetGradientsEnabled = staticCompositionLocalOf { true }

/**
 * Returns `true` only when the widget is on the visible Home screen, the Activity is RESUMED,
 * and reduced-motion is off. All continuous widget animations gate on this so zero work runs
 * behind webpages, search sheets, or backgrounded apps.
 */
@Composable
private fun rememberHomeWidgetAnimated(): Boolean {
    val homeVisible = LocalHomeVisible.current
    val reducedMotion = Soodoh.reducedMotion
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, _ ->
            isResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }
    return homeVisible && isResumed && !reducedMotion
}

/**
 * Returns `true` when the widget is on the visible Home screen and the Activity is RESUMED
 * (used for 1-second clock/date ticks even when reduced motion is enabled).
 */
@Composable
private fun rememberHomeWidgetVisible(): Boolean {
    val homeVisible = LocalHomeVisible.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, _ ->
            isResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }
    return homeVisible && isResumed
}

/**
 * Consistent Soodoh pixel-minimalism widget card rendered inside the 4-column Speed Dial grid.
 *
 * - Identical 18.dp corner radius, hairline rim, and warm atmospheric orange gradient backdrop.
 * - Long-press activates persistent edge resize handles (1x2 <-> 2x2 <-> 2x4) and Delete menu.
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
            colors.bgCard.copy(alpha = if (colors.isLight) 0.90f else 0.86f)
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
                    HomeWidgetType.CALENDAR -> CalendarWidgetContent(size = liveSize)
                }
            }
        }

        // Fixed directional resize bars stay active across multiple resizes until Back or empty tap
        if (resizing) {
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

// =================================================================================================
// Atmospheric Orange Gradient Backdrops (inspired by warm horizon / eclipse / radial ember glow)
// =================================================================================================

private enum class WidgetGradientStyle {
    HORIZON,
    ECLIPSE,
    ORB,
}

@Composable
private fun WidgetAtmosphericBackdrop(
    style: WidgetGradientStyle,
    accent: Color,
    isAnimated: Boolean,
    modifier: Modifier = Modifier,
) {
    // Early-exit when gradients are disabled in Appearance: zero animation, zero draw calls, zero GPU cost.
    if (!LocalWidgetGradientsEnabled.current) return

    val isLight = Soodoh.colors.isLight
    val breathState = if (isAnimated) {
        val transition = rememberInfiniteTransition(label = "widget_glow_${style.name}")
        transition.animateFloat(
            initialValue = 0.86f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 4400, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "glow_breath",
        )
    } else {
        null
    }

    // Layered accent ramp derived from brand500 (#FA500F): sunlit core -> vibrant mid -> deep amber falloff
    val coreHighlight = remember(accent, isLight) {
        lerp(accent, if (isLight) Color(0xFFFFB07C) else Color(0xFFFFC59E), 0.42f)
    }
    val deepFalloff = remember(accent, isLight) {
        lerp(accent, if (isLight) Color(0xFFFF8A4C) else Color(0xFF7A1E00), 0.48f)
    }

    val coreAlpha = if (isLight) 0.22f else 0.36f
    val midAlpha = if (isLight) 0.12f else 0.22f
    val deepAlpha = if (isLight) 0.045f else 0.09f

    // Cache gradient Brush shaders via drawWithCache (rebuilt only on size/theme/accent change);
    // breathing modulates render-thread graphicsLayer alpha with zero recompositions or allocations.
    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = breathState?.value ?: 0.96f
            }
            .drawWithCache {
                val w = size.width
                val h = size.height
                if (w <= 0f || h <= 0f) {
                    onDrawBehind { }
                } else {
                    val primaryBrush: Brush
                    val secondaryBrush: Brush
                    when (style) {
                        WidgetGradientStyle.HORIZON -> {
                            primaryBrush = Brush.radialGradient(
                                colorStops = arrayOf(
                                    0.0f to coreHighlight.copy(alpha = coreAlpha),
                                    0.32f to accent.copy(alpha = midAlpha),
                                    0.66f to deepFalloff.copy(alpha = deepAlpha),
                                    1.0f to Color.Transparent,
                                ),
                                center = Offset(w * 0.50f, h * 1.16f),
                                radius = maxOf(w, h) * 0.96f,
                            )
                            secondaryBrush = Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to Color.Transparent,
                                    0.80f to Color.Transparent,
                                    0.94f to accent.copy(alpha = midAlpha * 0.55f),
                                    1.0f to coreHighlight.copy(alpha = coreAlpha * 0.70f),
                                ),
                            )
                        }
                        WidgetGradientStyle.ECLIPSE -> {
                            primaryBrush = Brush.radialGradient(
                                colorStops = arrayOf(
                                    0.0f to coreHighlight.copy(alpha = coreAlpha * 0.95f),
                                    0.34f to accent.copy(alpha = midAlpha),
                                    0.68f to deepFalloff.copy(alpha = deepAlpha),
                                    1.0f to Color.Transparent,
                                ),
                                center = Offset(w * 0.92f, h * 0.14f),
                                radius = maxOf(w, h) * 0.92f,
                            )
                            secondaryBrush = Brush.radialGradient(
                                colorStops = arrayOf(
                                    0.0f to accent.copy(alpha = midAlpha * 0.55f),
                                    0.48f to deepFalloff.copy(alpha = deepAlpha * 0.65f),
                                    1.0f to Color.Transparent,
                                ),
                                center = Offset(w * 0.08f, h * 0.96f),
                                radius = maxOf(w, h) * 0.66f,
                            )
                        }
                        WidgetGradientStyle.ORB -> {
                            primaryBrush = Brush.radialGradient(
                                colorStops = arrayOf(
                                    0.0f to coreHighlight.copy(alpha = coreAlpha * 0.90f),
                                    0.34f to accent.copy(alpha = midAlpha * 0.92f),
                                    0.68f to deepFalloff.copy(alpha = deepAlpha),
                                    1.0f to Color.Transparent,
                                ),
                                center = Offset(w * 0.18f, h * 0.20f),
                                radius = maxOf(w, h) * 0.88f,
                            )
                            secondaryBrush = Brush.radialGradient(
                                colorStops = arrayOf(
                                    0.0f to accent.copy(alpha = midAlpha * 0.52f),
                                    0.56f to deepFalloff.copy(alpha = deepAlpha * 0.55f),
                                    1.0f to Color.Transparent,
                                ),
                                center = Offset(w * 0.88f, h * 0.88f),
                                radius = maxOf(w, h) * 0.64f,
                            )
                        }
                    }
                    onDrawBehind {
                        drawRect(brush = primaryBrush)
                        drawRect(brush = secondaryBrush)
                    }
                }
            },
    )
}

// =================================================================================================
// Crisp 5x7 Pixel Dot-Matrix Renderer (zero font assets, sharp at all DPIs)
// =================================================================================================

private object DotMatrixGlyphs {
    // Each glyph is 7 rows of 5-bit masks (MSB = leftmost column).
    private val map: Map<Char, IntArray> = mapOf(
        '0' to intArrayOf(0b01110, 0b10001, 0b10011, 0b10101, 0b11001, 0b10001, 0b01110),
        '1' to intArrayOf(0b00100, 0b01100, 0b00100, 0b00100, 0b00100, 0b00100, 0b01110),
        '2' to intArrayOf(0b01110, 0b10001, 0b00001, 0b00110, 0b01000, 0b10000, 0b11111),
        '3' to intArrayOf(0b01110, 0b10001, 0b00001, 0b00110, 0b00001, 0b10001, 0b01110),
        '4' to intArrayOf(0b00010, 0b00110, 0b01010, 0b10010, 0b11111, 0b00010, 0b00010),
        '5' to intArrayOf(0b11111, 0b10000, 0b11110, 0b00001, 0b00001, 0b10001, 0b01110),
        '6' to intArrayOf(0b00110, 0b01000, 0b10000, 0b11110, 0b10001, 0b10001, 0b01110),
        '7' to intArrayOf(0b11111, 0b00001, 0b00010, 0b00100, 0b01000, 0b01000, 0b01000),
        '8' to intArrayOf(0b01110, 0b10001, 0b10001, 0b01110, 0b10001, 0b10001, 0b01110),
        '9' to intArrayOf(0b01110, 0b10001, 0b10001, 0b01111, 0b00001, 0b00010, 0b01100),
        ':' to intArrayOf(0b00000, 0b00100, 0b00100, 0b00000, 0b00100, 0b00100, 0b00000),
        '.' to intArrayOf(0b00000, 0b00000, 0b00000, 0b00000, 0b00000, 0b00100, 0b00100),
        ',' to intArrayOf(0b00000, 0b00000, 0b00000, 0b00000, 0b00000, 0b00100, 0b01000),
        'K' to intArrayOf(0b10001, 0b10010, 0b10100, 0b11000, 0b10100, 0b10010, 0b10001),
        'M' to intArrayOf(0b10001, 0b11011, 0b10101, 0b10101, 0b10001, 0b10001, 0b10001),
        '+' to intArrayOf(0b00000, 0b00100, 0b00100, 0b11111, 0b00100, 0b00100, 0b00000),
        '-' to intArrayOf(0b00000, 0b00000, 0b00000, 0b11111, 0b00000, 0b00000, 0b00000),
        ' ' to intArrayOf(0b00000, 0b00000, 0b00000, 0b00000, 0b00000, 0b00000, 0b00000),
    )

    fun rowsFor(ch: Char): IntArray = map[ch.uppercaseChar()] ?: map[' ']!!

    fun colsFor(ch: Char): Int = when (ch) {
        ':', '.', ',' -> 2
        ' ' -> 3
        else -> 5
    }
}

@Composable
private fun DotMatrixText(
    text: String,
    color: Color,
    dotSize: Dp,
    dotGap: Dp,
    modifier: Modifier = Modifier,
    colonColor: Color = color,
    colonAlpha: Float = 1f,
    inactiveDotColor: Color = Color.Transparent,
) {
    val totalCols = remember(text) {
        if (text.isEmpty()) 0
        else text.sumOf { DotMatrixGlyphs.colsFor(it) } + (text.length - 1)
    }
    val pitch = dotSize + dotGap
    val widthDp = if (totalCols > 0) pitch * totalCols - dotGap else 0.dp
    val heightDp = pitch * 7 - dotGap

    Canvas(modifier = modifier.size(width = widthDp, height = heightDp)) {
        val dPx = dotSize.toPx()
        val pPx = pitch.toPx()
        val radius = dPx * 0.5f
        var colCursor = 0
        for (idx in text.indices) {
            val ch = text[idx]
            val rows = DotMatrixGlyphs.rowsFor(ch)
            val cols = DotMatrixGlyphs.colsFor(ch)
            val isColon = ch == ':'
            val activeColor = if (isColon) colonColor.copy(alpha = colonColor.alpha * colonAlpha) else color
            val bitOffset = if (cols == 2) 2 else 0 // center narrow glyphs (:, .)

            for (r in 0 until 7) {
                val mask = rows[r]
                val cy = r * pPx + radius
                for (c in 0 until cols) {
                    val bit = 4 - (c + bitOffset)
                    val on = ((mask shr bit) and 1) == 1
                    val cx = (colCursor + c) * pPx + radius
                    if (on) {
                        drawCircle(color = activeColor, radius = radius, center = Offset(cx, cy))
                    } else if (inactiveDotColor.alpha > 0f && !isColon && ch != ' ') {
                        drawCircle(color = inactiveDotColor, radius = radius * 0.72f, center = Offset(cx, cy))
                    }
                }
            }
            colCursor += cols + 1
        }
    }
}

@Composable
private fun PixelMicroLabel(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    fontSizeSp: Float = 9.5f,
    fontWeight: FontWeight = FontWeight.SemiBold,
) {
    BasicText(
        text = text,
        style = SoodohType.Caption.copy(
            color = color,
            fontSize = fontSizeSp.sp,
            fontWeight = fontWeight,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 0.9.sp,
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

// =================================================================================================
// 1. AD SHIELD WIDGET (1x2, 2x2, 2x4) — Pixel Minimalism + Eclipse Glow + Animated Dot Bars / Radar
// =================================================================================================

@Composable
private fun AdBlockStatsWidgetContent(size: HomeWidgetSize) {
    val colors = Soodoh.colors
    val blockedTotal by AdBlockFilterManager.blockedTotal.collectAsStateWithLifecycle()
    val status by AdBlockFilterManager.status.collectAsStateWithLifecycle()
    val shieldsOn by SoodohPreferences.adBlockEnabled.collectAsStateWithLifecycle()
    val isAnimated = rememberHomeWidgetAnimated()

    val formattedCount = remember(blockedTotal) {
        when {
            blockedTotal >= 1_000_000L -> String.format(Locale.US, "%.1fM", blockedTotal / 1_000_000.0)
            blockedTotal >= 10_000L -> String.format(Locale.US, "%.1fK", blockedTotal / 1_000.0)
            blockedTotal >= 1_000L -> String.format(Locale.US, "%.1fK", blockedTotal / 1_000.0)
            else -> NumberFormat.getIntegerInstance(Locale.US).format(blockedTotal)
        }
    }
    val ruleCountLabel = remember(status.totalRules) {
        val c = status.totalRules
        when {
            c <= 0 -> "READY"
            c >= 1_000_000 -> String.format(Locale.US, "%.1fM RULES", c / 1_000_000.0)
            c >= 1_000 -> "${c / 1_000}K RULES"
            else -> "$c RULES"
        }
    }

    val accent = if (shieldsOn) colors.brand500 else colors.textMuted
    val phase = rememberWidgetWavePhase(isAnimated && shieldsOn, durationMs = 2600)

    Box(modifier = Modifier.fillMaxSize()) {
        WidgetAtmosphericBackdrop(
            style = WidgetGradientStyle.ECLIPSE,
            accent = accent,
            isAnimated = isAnimated && shieldsOn,
        )

        when (size) {
            HomeWidgetSize.COMPACT -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PixelMicroLabel(text = "SHIELD", color = colors.textMuted)
                        PixelMicroLabel(
                            text = if (shieldsOn) "ON" else "OFF",
                            color = if (shieldsOn) colors.brand500 else colors.textMuted,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        DotMatrixText(
                            text = formattedCount,
                            color = colors.textDefault,
                            dotSize = 3.2.dp,
                            dotGap = 1.4.dp,
                        )
                        DotMatrixShieldCrest(
                            phase = phase,
                            active = shieldsOn,
                            accent = colors.brand500,
                            ink = colors.textDefault,
                            modifier = Modifier.size(width = 28.dp, height = 31.dp),
                        )
                    }
                }
            }

            HomeWidgetSize.SQUARE -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PixelMicroLabel(text = "AD SHIELD", color = colors.textMuted)
                        PixelMicroLabel(
                            text = if (shieldsOn) "ACTIVE" else "PAUSED",
                            color = if (shieldsOn) colors.brand500 else colors.textMuted,
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        DotMatrixText(
                            text = formattedCount,
                            color = colors.textDefault,
                            dotSize = 3.8.dp,
                            dotGap = 1.5.dp,
                        )
                        PixelMicroLabel(text = "BLOCKED", color = colors.textMuted, fontSizeSp = 8.5f)
                    }

                    // Pixel packet-intercept firewall: incoming tracker dots stopped at the orange shield wall
                    DotMatrixPacketFirewall(
                        rows = 5,
                        columns = 12,
                        phase = phase,
                        active = shieldsOn,
                        accent = colors.brand500,
                        ink = colors.textDefault,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp),
                    )

                    PixelMicroLabel(text = ruleCountLabel, color = colors.textSubtle, fontSizeSp = 9f)
                }
            }

            HomeWidgetSize.WIDE -> {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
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
                            PixelMicroLabel(text = "AD SHIELD", color = colors.textMuted)
                            PixelMicroLabel(
                                text = if (shieldsOn) "ACTIVE" else "PAUSED",
                                color = if (shieldsOn) colors.brand500 else colors.textMuted,
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            DotMatrixText(
                                text = formattedCount,
                                color = colors.textDefault,
                                dotSize = 4.0.dp,
                                dotGap = 1.6.dp,
                            )
                            PixelMicroLabel(
                                text = "TRACKERS BLOCKED",
                                color = colors.textMuted,
                                fontSizeSp = 8.5f,
                            )
                        }

                        DotMatrixPacketFirewall(
                            rows = 3,
                            columns = 12,
                            phase = phase,
                            active = shieldsOn,
                            accent = colors.brand500,
                            ink = colors.textDefault,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(20.dp),
                        )
                    }

                    Spacer(Modifier.width(14.dp))

                    DotMatrixShieldPerimeterRing(
                        phase = phase,
                        active = shieldsOn,
                        accent = colors.brand500,
                        ink = colors.textDefault,
                        modifier = Modifier.size(96.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun rememberWidgetWavePhase(enabled: Boolean, durationMs: Int): Float {
    if (!enabled) return 0.35f
    val transition = rememberInfiniteTransition(label = "widget_wave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMs, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "wave_phase",
    )
    return phase
}

/**
 * 9x10 dot-matrix shield emblem with an active top-to-bottom orange defense scan wave.
 */
@Composable
private fun DotMatrixShieldCrest(
    phase: Float,
    active: Boolean,
    accent: Color,
    ink: Color,
    modifier: Modifier = Modifier,
) {
    // 9 columns x 10 rows: 2 = shield rim, 1 = inner core, 0 = empty
    val matrix = remember {
        arrayOf(
            intArrayOf(0, 0, 0, 2, 2, 2, 0, 0, 0),
            intArrayOf(0, 2, 2, 1, 1, 1, 2, 2, 0),
            intArrayOf(2, 1, 1, 1, 1, 1, 1, 1, 2),
            intArrayOf(2, 1, 1, 1, 1, 1, 1, 1, 2),
            intArrayOf(2, 1, 1, 1, 1, 1, 1, 1, 2),
            intArrayOf(2, 1, 1, 1, 1, 1, 1, 1, 2),
            intArrayOf(0, 2, 1, 1, 1, 1, 1, 2, 0),
            intArrayOf(0, 2, 1, 1, 1, 1, 1, 2, 0),
            intArrayOf(0, 0, 2, 1, 1, 1, 2, 0, 0),
            intArrayOf(0, 0, 0, 2, 2, 2, 0, 0, 0),
        )
    }

    Canvas(modifier = modifier) {
        val rows = matrix.size
        val cols = matrix[0].size
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        val stepX = size.width / cols
        val stepY = size.height / rows
        val r = minOf(stepX, stepY) * 0.34f
        val scanRow = phase * (rows + 2) - 1f

        for (row in 0 until rows) {
            val cy = stepY * (row + 0.5f)
            val distToScan = abs(row - scanRow)
            for (col in 0 until cols) {
                val cell = matrix[row][col]
                if (cell == 0) continue
                val cx = stepX * (col + 0.5f)
                val dotColor = when {
                    !active && cell == 2 -> ink.copy(alpha = 0.28f)
                    !active -> ink.copy(alpha = 0.08f)
                    distToScan < 1.1f -> accent
                    distToScan < 2.2f -> accent.copy(alpha = 0.52f)
                    cell == 2 -> ink.copy(alpha = 0.72f)
                    else -> ink.copy(alpha = 0.20f)
                }
                val dotRadius = if (active && distToScan < 1.1f) r * 1.16f else r
                drawCircle(color = dotColor, radius = dotRadius, center = Offset(cx, cy))
            }
        }
    }
}

private val FIREWALL_LANE_OFFSETS = floatArrayOf(0.0f, 0.37f, 0.68f, 0.19f, 0.53f)

/**
 * Pixel-minimal packet firewall: incoming tracker dots stream left-to-right across staggered lanes
 * and are intercepted & dissolved at a glowing orange vertical shield barrier, keeping the
 * protected right zone calm and clean.
 */
@Composable
private fun DotMatrixPacketFirewall(
    rows: Int,
    columns: Int,
    phase: Float,
    active: Boolean,
    accent: Color,
    ink: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        if (columns < 6 || rows <= 0 || size.width <= 0f || size.height <= 0f) return@Canvas
        val stepX = size.width / columns
        val stepY = size.height / rows
        val baseR = minOf(stepX, stepY) * 0.27f
        val barrierCol = (columns * 0.72f).roundToInt().coerceIn(3, columns - 2)
        val dimDot = ink.copy(alpha = 0.11f)

        for (r in 0 until rows) {
            val cy = stepY * (r + 0.5f)
            val lanePhase = (phase + FIREWALL_LANE_OFFSETS[r % FIREWALL_LANE_OFFSETS.size]) % 1f
            // Incoming packet travels from col 0 up to barrierCol, then flashes on impact
            val packetPos = lanePhase * (barrierCol + 0.6f)
            val impactFlash = if (active && packetPos >= barrierCol - 0.85f && packetPos <= barrierCol + 0.45f) {
                1f - (abs(packetPos - (barrierCol - 0.2f)) / 0.75f).coerceIn(0f, 1f)
            } else {
                0f
            }

            for (c in 0 until columns) {
                val cx = stepX * (c + 0.5f)
                when {
                    c == barrierCol -> {
                        // Glowing orange pixel shield barrier wall
                        val wallAlpha = if (active) (0.72f + 0.28f * impactFlash) else 0.22f
                        val wallColor = if (active) accent.copy(alpha = wallAlpha) else ink.copy(alpha = wallAlpha)
                        val wallR = if (active && impactFlash > 0.25f) baseR * (1.0f + 0.35f * impactFlash) else baseR * 1.05f
                        drawCircle(color = wallColor, radius = wallR, center = Offset(cx, cy))
                    }
                    c < barrierCol -> {
                        // Threat zone: incoming tracker packet + short trailing tail
                        val distBehind = packetPos - c
                        val dotColor = when {
                            !active -> dimDot
                            distBehind in -0.35f..0.45f -> ink.copy(alpha = 0.82f)
                            distBehind in 0.45f..1.45f -> ink.copy(alpha = 0.38f)
                            c == barrierCol - 1 && impactFlash > 0.2f -> accent.copy(alpha = 0.65f * impactFlash)
                            else -> dimDot
                        }
                        val dotR = if (active && distBehind in -0.35f..0.45f) baseR * 1.12f else baseR
                        drawCircle(color = dotColor, radius = dotR, center = Offset(cx, cy))
                    }
                    else -> {
                        // Protected clean zone behind the barrier: calm dim dots, zero threats pass
                        drawCircle(
                            color = ink.copy(alpha = if (active) 0.14f else 0.08f),
                            radius = baseR * 0.85f,
                            center = Offset(cx, cy),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Circular 24-dot protective perimeter ring enclosing a pixel dot-matrix shield crest.
 */
@Composable
private fun DotMatrixShieldPerimeterRing(
    phase: Float,
    active: Boolean,
    accent: Color,
    ink: Color,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val outerR = minOf(cx, cy) * 0.88f
            val outerDots = 24
            val sweepIndex = (phase * outerDots).toInt() % outerDots

            for (i in 0 until outerDots) {
                val rad = (i.toDouble() / outerDots) * 2.0 * PI - PI / 2.0
                val x = cx + (cos(rad) * outerR).toFloat()
                val y = cy + (sin(rad) * outerR).toFloat()
                val dist = (outerDots + sweepIndex - i) % outerDots
                val color = when {
                    active && dist == 0 -> accent
                    active && dist in 1..4 -> accent.copy(alpha = 1f - dist * 0.19f)
                    else -> ink.copy(alpha = if (active) 0.22f else 0.12f)
                }
                val r = if (active && dist <= 1) 2.2.dp.toPx() else 1.6.dp.toPx()
                drawCircle(color = color, radius = r, center = Offset(x, y))
            }
        }
        DotMatrixShieldCrest(
            phase = phase,
            active = active,
            accent = accent,
            ink = ink,
            modifier = Modifier.size(width = 34.dp, height = 38.dp),
        )
    }
}

// =================================================================================================
// 2. DIGITAL CLOCK WIDGET (1x2, 2x2, 2x4) — Pixel Dot-Matrix Numerals + Horizon Glow + Live Ring
// =================================================================================================

@Composable
private fun DigitalClockWidgetContent(size: HomeWidgetSize) {
    val colors = Soodoh.colors
    val context = LocalContext.current
    val isVisible = rememberHomeWidgetVisible()
    val isAnimated = rememberHomeWidgetAnimated()

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(isVisible) {
        if (!isVisible) return@LaunchedEffect
        nowMs = System.currentTimeMillis()
        while (isActive) {
            val sleepMs = 1000L - (System.currentTimeMillis() % 1000L)
            delay(sleepMs.coerceIn(50L, 1000L))
            nowMs = System.currentTimeMillis()
        }
    }

    val is24h = remember(context) { DateFormat.is24HourFormat(context) }
    val cal = remember(nowMs) { Calendar.getInstance().apply { timeInMillis = nowMs } }
    val hour24 = cal.get(Calendar.HOUR_OF_DAY)
    val hourDisplay = if (is24h) hour24 else {
        val h12 = hour24 % 12
        if (h12 == 0) 12 else h12
    }
    val minute = cal.get(Calendar.MINUTE)
    val second = cal.get(Calendar.SECOND)
    val amPm = if (is24h) "24H" else if (hour24 < 12) "AM" else "PM"

    val hourStr = String.format(Locale.US, "%02d", hourDisplay)
    val minStr = String.format(Locale.US, "%02d", minute)
    val secStr = String.format(Locale.US, "%02d", second)

    val dayKey = cal.get(Calendar.DAY_OF_YEAR) + cal.get(Calendar.YEAR) * 1000
    val dayName = remember(dayKey) { SimpleDateFormat("EEEE", Locale.getDefault()).format(Date(nowMs)).uppercase(Locale.getDefault()) }
    val shortDay = remember(dayKey) { SimpleDateFormat("EEE", Locale.getDefault()).format(Date(nowMs)).uppercase(Locale.getDefault()) }
    val shortDate = remember(dayKey) { SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(nowMs)).uppercase(Locale.getDefault()) }

    val colonAlpha by animateFloatAsState(
        targetValue = if (!isAnimated || second % 2 == 0) 1f else 0.25f,
        animationSpec = tween(durationMillis = 220, easing = SoodohMotion.SheetEasing),
        label = "clock_colon",
    )

    Box(modifier = Modifier.fillMaxSize()) {
        WidgetAtmosphericBackdrop(
            style = WidgetGradientStyle.HORIZON,
            accent = colors.brand500,
            isAnimated = isAnimated,
        )

        when (size) {
            HomeWidgetSize.COMPACT -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PixelMicroLabel(text = "$shortDay · $shortDate", color = colors.textMuted)
                        PixelMicroLabel(text = ":$secStr", color = colors.brand500)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        DotMatrixText(
                            text = "$hourStr:$minStr",
                            color = colors.textDefault,
                            colonColor = colors.brand500,
                            colonAlpha = colonAlpha,
                            dotSize = 3.2.dp,
                            dotGap = 1.3.dp,
                        )
                        PixelMicroLabel(text = amPm, color = colors.textMuted, fontSizeSp = 8.5f)
                    }
                }
            }

            HomeWidgetSize.SQUARE -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PixelMicroLabel(text = shortDay, color = colors.textMuted)
                        PixelMicroLabel(text = amPm, color = colors.brand500)
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DotMatrixText(
                            text = hourStr,
                            color = colors.textDefault,
                            dotSize = 4.4.dp,
                            dotGap = 1.7.dp,
                        )
                        DotMatrixText(
                            text = minStr,
                            color = colors.textSubtle,
                            dotSize = 4.4.dp,
                            dotGap = 1.7.dp,
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        DotMatrixSecondsStrip(
                            second = second,
                            accent = colors.brand500,
                            ink = colors.textDefault,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            PixelMicroLabel(text = shortDate, color = colors.textMuted, fontSizeSp = 9f)
                            PixelMicroLabel(text = ":$secStr", color = colors.brand500, fontSizeSp = 9f)
                        }
                    }
                }
            }

            HomeWidgetSize.WIDE -> {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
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
                            PixelMicroLabel(text = dayName, color = colors.textMuted)
                            PixelMicroLabel(text = amPm, color = colors.brand500)
                        }

                        DotMatrixText(
                            text = "$hourStr:$minStr",
                            color = colors.textDefault,
                            colonColor = colors.brand500,
                            colonAlpha = colonAlpha,
                            dotSize = 3.8.dp,
                            dotGap = 1.5.dp,
                        )

                        PixelMicroLabel(text = shortDate, color = colors.textSubtle, fontSizeSp = 9f)
                    }

                    Spacer(Modifier.width(14.dp))

                    DotMatrixSecondsRing(
                        second = second,
                        secStr = secStr,
                        accent = colors.brand500,
                        ink = colors.textDefault,
                        modifier = Modifier.size(96.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun DotMatrixSecondsStrip(
    second: Int,
    accent: Color,
    ink: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val count = 12
        val litCount = ((second + 1) * count) / 60
        val step = size.width / count
        val r = minOf(step * 0.28f, size.height * 0.42f)
        val cy = size.height / 2f
        for (i in 0 until count) {
            val cx = step * (i + 0.5f)
            val color = when {
                i == litCount.coerceIn(0, count - 1) -> accent
                i < litCount -> ink.copy(alpha = 0.55f)
                else -> ink.copy(alpha = 0.14f)
            }
            drawCircle(color = color, radius = r, center = Offset(cx, cy))
        }
    }
}

@Composable
private fun DotMatrixSecondsRing(
    second: Int,
    secStr: String,
    accent: Color,
    ink: Color,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val radius = minOf(cx, cy) * 0.86f
            val dots = 24
            val litDots = ((second / 60f) * dots).roundToInt().coerceIn(0, dots)
            for (i in 0 until dots) {
                val rad = (i.toDouble() / dots) * 2.0 * PI - PI / 2.0
                val x = cx + (cos(rad) * radius).toFloat()
                val y = cy + (sin(rad) * radius).toFloat()
                val isTip = i == (litDots % dots)
                val isFilled = i < litDots
                val color = when {
                    isTip -> accent
                    isFilled -> accent.copy(alpha = 0.55f)
                    else -> ink.copy(alpha = 0.16f)
                }
                val r = if (isTip) 2.6.dp.toPx() else 1.8.dp.toPx()
                drawCircle(color = color, radius = r, center = Offset(x, y))
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            PixelMicroLabel(text = secStr, color = accent, fontSizeSp = 13f)
            PixelMicroLabel(text = "SEC", color = ink.copy(alpha = 0.48f), fontSizeSp = 8f)
        }
    }
}

// =================================================================================================
// 3. CALENDAR WIDGET (1x2, 2x2, 2x4) — Pixel Date + Dot-Matrix Month Grid + Warm Orb Glow
// =================================================================================================

@Composable
private fun CalendarWidgetContent(size: HomeWidgetSize) {
    val colors = Soodoh.colors
    val isVisible = rememberHomeWidgetVisible()
    val isAnimated = rememberHomeWidgetAnimated()

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(isVisible) {
        if (!isVisible) return@LaunchedEffect
        nowMs = System.currentTimeMillis()
        while (isActive) {
            delay(60_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    val localDate = remember(nowMs) {
        Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault()).toLocalDate()
    }
    val year = localDate.year
    val today = localDate.dayOfMonth
    val dayOfWeek = (localDate.dayOfWeek.value % 7) + 1 // 1=Sun..7=Sat
    val weekOfYear = localDate.get(WeekFields.ISO.weekOfWeekBasedYear())
    val dayOfYear = localDate.dayOfYear
    val daysInMonth = localDate.lengthOfMonth()
    val firstDayOffset = remember(year, localDate.monthValue) {
        localDate.withDayOfMonth(1).dayOfWeek.value % 7 // 0=Sun..6=Sat
    }

    val dayKey = year * 1000 + dayOfYear
    val locale = Locale.getDefault()
    val shortDay = remember(dayKey) { localDate.format(DateTimeFormatter.ofPattern("EEE", locale)).uppercase(locale) }
    val fullDay = remember(dayKey) { localDate.format(DateTimeFormatter.ofPattern("EEEE", locale)).uppercase(locale) }
    val shortMonth = remember(dayKey) { localDate.format(DateTimeFormatter.ofPattern("MMM", locale)).uppercase(locale) }
    val fullMonth = remember(dayKey) { localDate.format(DateTimeFormatter.ofPattern("MMMM", locale)).uppercase(locale) }
    val todayStr = String.format(Locale.US, "%02d", today)

    val todayPulse: Float = if (isAnimated) {
        val transition = rememberInfiniteTransition(label = "cal_today_pulse")
        val v by transition.animateFloat(
            initialValue = 0.72f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1600, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "cal_pulse",
        )
        v
    } else {
        1f
    }

    Box(modifier = Modifier.fillMaxSize()) {
        WidgetAtmosphericBackdrop(
            style = WidgetGradientStyle.ORB,
            accent = colors.brand500,
            isAnimated = isAnimated,
        )

        when (size) {
            HomeWidgetSize.COMPACT -> {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    DotMatrixText(
                        text = todayStr,
                        color = colors.textDefault,
                        dotSize = 4.0.dp,
                        dotGap = 1.5.dp,
                    )

                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        PixelMicroLabel(text = shortDay, color = colors.brand500, fontSizeSp = 10f)
                        PixelMicroLabel(text = "$shortMonth $year", color = colors.textMuted, fontSizeSp = 8.5f)
                        // 7-dot week progress strip (S M T W T F S)
                        Canvas(modifier = Modifier.size(width = 62.dp, height = 8.dp)) {
                            val step = this.size.width / 7f
                            val cy = this.size.height / 2f
                            for (i in 0 until 7) {
                                val isToday = i == (dayOfWeek - 1)
                                val isPast = i < (dayOfWeek - 1)
                                val r = if (isToday) 2.7.dp.toPx() else 1.7.dp.toPx()
                                val c = when {
                                    isToday -> colors.brand500.copy(alpha = todayPulse)
                                    isPast -> colors.textDefault.copy(alpha = 0.45f)
                                    else -> colors.textDefault.copy(alpha = 0.16f)
                                }
                                drawCircle(color = c, radius = r, center = Offset(step * (i + 0.5f), cy))
                            }
                        }
                    }
                }
            }

            HomeWidgetSize.SQUARE -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PixelMicroLabel(text = "$shortMonth $year", color = colors.textMuted)
                        PixelMicroLabel(text = shortDay, color = colors.brand500)
                    }

                    // Crisp 7-column pixel dot-matrix month calendar
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(vertical = 8.dp),
                    ) {
                        val cols = 7
                        val totalCells = firstDayOffset + daysInMonth
                        val rows = ((totalCells + 6) / 7).coerceAtLeast(5)
                        val stepX = this.size.width / cols
                        val stepY = this.size.height / rows
                        val baseR = minOf(stepX, stepY) * 0.24f

                        for (day in 1..daysInMonth) {
                            val cellIdx = firstDayOffset + (day - 1)
                            val col = cellIdx % 7
                            val row = cellIdx / 7
                            val cx = stepX * (col + 0.5f)
                            val cy = stepY * (row + 0.5f)
                            when {
                                day == today -> {
                                    drawCircle(
                                        color = colors.brand500.copy(alpha = 0.24f * todayPulse),
                                        radius = baseR * 1.9f,
                                        center = Offset(cx, cy),
                                    )
                                    drawCircle(
                                        color = colors.brand500,
                                        radius = baseR * 1.25f,
                                        center = Offset(cx, cy),
                                    )
                                }
                                day < today -> {
                                    drawCircle(
                                        color = colors.textDefault.copy(alpha = 0.50f),
                                        radius = baseR,
                                        center = Offset(cx, cy),
                                    )
                                }
                                else -> {
                                    drawCircle(
                                        color = colors.textDefault.copy(alpha = 0.16f),
                                        radius = baseR,
                                        center = Offset(cx, cy),
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        PixelMicroLabel(text = "TODAY · $todayStr", color = colors.textDefault, fontSizeSp = 9f)
                        PixelMicroLabel(text = "W$weekOfYear", color = colors.textMuted, fontSizeSp = 9f)
                    }
                }
            }

            HomeWidgetSize.WIDE -> {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .width(106.dp)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        PixelMicroLabel(text = "$shortMonth $year", color = colors.textMuted)
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            DotMatrixText(
                                text = todayStr,
                                color = colors.textDefault,
                                dotSize = 4.6.dp,
                                dotGap = 1.8.dp,
                            )
                            PixelMicroLabel(text = fullDay, color = colors.brand500, fontSizeSp = 9f)
                        }
                        PixelMicroLabel(
                            text = "WK $weekOfYear · D$dayOfYear",
                            color = colors.textMuted,
                            fontSizeSp = 8.5f,
                        )
                    }

                    // Full 7-column month grid
                    val weekHeaders = remember { listOf("S", "M", "T", "W", "T", "F", "S") }
                    val totalCells = firstDayOffset + daysInMonth
                    val numRows = (totalCells + 6) / 7
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(modifier = Modifier.fillMaxWidth()) {
                            weekHeaders.forEach { d ->
                                BasicText(
                                    text = d,
                                    style = SoodohType.Caption.copy(
                                        color = colors.textMuted,
                                        fontSize = 8.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        fontFamily = FontFamily.Monospace,
                                        textAlign = TextAlign.Center,
                                    ),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        for (r in 0 until numRows) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                for (c in 0 until 7) {
                                    val dayNum = r * 7 + c - firstDayOffset + 1
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(18.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (dayNum in 1..daysInMonth) {
                                            val isToday = dayNum == today
                                            Box(
                                                modifier = Modifier
                                                    .size(18.dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        if (isToday) colors.brand500.copy(alpha = todayPulse)
                                                        else Color.Transparent,
                                                    ),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                BasicText(
                                                    text = dayNum.toString(),
                                                    style = SoodohType.Tabular.copy(
                                                        color = when {
                                                            isToday -> colors.onBrand
                                                            dayNum < today -> colors.textMuted
                                                            else -> colors.textDefault
                                                        },
                                                        fontSize = 9.5.sp,
                                                        fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
                                                        fontFamily = FontFamily.Monospace,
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
            }
        }
    }
}

// =================================================================================================
// Widgets Bottom Sheet — Full-Size Unclipped Previews with Appearance-Matched Sliding Selector
// =================================================================================================

/**
 * Clean Widgets bottom sheet displaying full-size, unclipped real previews for all widgets
 * (Clock, Ad shield, Calendar) at the selected size (Compact, Square, or Wide).
 */
@Composable
fun WidgetsSheet(
    visible: Boolean,
    activeFolderName: String,
    widgetGradientsEnabled: Boolean = true,
    onAddWidget: (HomeWidgetType, HomeWidgetSize) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = Soodoh.colors
    val haptics = LocalHapticFeedback.current
    val sizes = remember { listOf(HomeWidgetSize.COMPACT, HomeWidgetSize.SQUARE, HomeWidgetSize.WIDE) }
    val sizeLabels = remember { listOf("Compact", "Square", "Wide") }
    var selectedSize by remember { mutableStateOf(HomeWidgetSize.SQUARE) }

    SoodohBottomSheet(
        visible = visible,
        onDismiss = onDismiss,
    ) {
        CompositionLocalProvider(
            LocalHomeVisible provides visible,
            LocalWidgetGradientsEnabled provides widgetGradientsEnabled,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp),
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

            // Sliding segmented size selector matching Settings -> Appearance (neutral surface, zero orange)
            WidgetSizeSegmentedControl(
                options = sizeLabels,
                selectedIndex = sizes.indexOf(selectedSize).coerceAtLeast(0),
                onSelect = { idx ->
                    selectedSize = sizes[idx]
                },
                modifier = Modifier.padding(bottom = 16.dp),
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 510.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                WidgetSheetFullPreviewItem(
                    title = "Digital clock",
                    type = HomeWidgetType.CLOCK,
                    size = selectedSize,
                    onPick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onAddWidget(HomeWidgetType.CLOCK, selectedSize)
                        onDismiss()
                    },
                )
                WidgetSheetFullPreviewItem(
                    title = "Ad shield",
                    type = HomeWidgetType.AD_BLOCK_STATS,
                    size = selectedSize,
                    onPick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onAddWidget(HomeWidgetType.AD_BLOCK_STATS, selectedSize)
                        onDismiss()
                    },
                )
                WidgetSheetFullPreviewItem(
                    title = "Calendar",
                    type = HomeWidgetType.CALENDAR,
                    size = selectedSize,
                    onPick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onAddWidget(HomeWidgetType.CALENDAR, selectedSize)
                        onDismiss()
                    },
                )
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

/**
 * Fluid sliding-thumb segmented control matching Settings -> Appearance theme mode selector.
 */
@Composable
private fun WidgetSizeSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (options.isEmpty()) return
    val colors = Soodoh.colors
    val haptics = LocalHapticFeedback.current
    val safeIndex = selectedIndex.coerceIn(0, options.lastIndex)
    val trackShape = remember { RoundedCornerShape(10.dp) }
    val thumbShape = remember { RoundedCornerShape(7.dp) }
    val animatedIndexState = animateFloatAsState(
        targetValue = safeIndex.toFloat(),
        animationSpec = SoodohMotion.snappySpring(),
        label = "widget_size_thumb",
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(trackShape)
            .background(colors.bgInputSoft)
            .border(SoodohMetrics.HairlineThin, colors.borderDefault, trackShape)
            .padding(3.dp),
    ) {
        val segmentWidth = maxWidth / options.size
        val segmentWidthPx = with(LocalDensity.current) { segmentWidth.toPx() }

        // Sliding elevated neutral card thumb (matches Appearance selector)
        Box(
            modifier = Modifier
                .offset { IntOffset((animatedIndexState.value * segmentWidthPx).roundToInt(), 0) }
                .width(segmentWidth)
                .fillMaxHeight()
                .shadow(
                    elevation = 2.dp,
                    shape = thumbShape,
                    ambientColor = colors.shadowAmbient,
                    spotColor = colors.shadowSpot,
                )
                .clip(thumbShape)
                .background(colors.bgCard)
                .border(SoodohMetrics.HairlineThin, colors.borderDefault, thumbShape),
        )

        Row(modifier = Modifier.fillMaxSize()) {
            options.forEachIndexed { idx, label ->
                val selected = idx == safeIndex
                val textColor by animateColorAsState(
                    targetValue = if (selected) colors.textDefault else colors.textMuted,
                    animationSpec = tween(140),
                    label = "widget_size_lbl_$idx",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(thumbShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                if (!selected) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelect(idx)
                                }
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = label,
                        style = SoodohType.Caption.copy(
                            color = textColor,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun WidgetSheetFullPreviewItem(
    title: String,
    type: HomeWidgetType,
    size: HomeWidgetSize,
    onPick: () -> Unit,
) {
    val colors = Soodoh.colors
    val stageShape = remember { RoundedCornerShape(22.dp) }
    val widgetShape = remember { RoundedCornerShape(WIDGET_RADIUS) }
    val pillShape = remember { RoundedCornerShape(999.dp) }
    val interaction = remember { MutableInteractionSource() }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = title,
                style = SoodohType.Label.copy(
                    color = colors.textDefault,
                    fontWeight = FontWeight.SemiBold,
                ),
            )
            Box(
                modifier = Modifier
                    .clip(pillShape)
                    .background(colors.bgInputSoft)
                    .border(SoodohMetrics.HairlineThin, colors.borderDefault, pillShape)
                    .clickable(onClick = onPick)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    text = "+ Add",
                    style = SoodohType.Caption.copy(
                        color = colors.textSubtle,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                    ),
                )
            }
        }

        // Clean full-bleed stage displaying the widget at its true unclipped dimensions
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(stageShape)
                .background(colors.bgInputSoft.copy(alpha = 0.55f))
                .border(SoodohMetrics.HairlineThin, colors.borderDefault.copy(alpha = 0.7f), stageShape)
                .padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            val previewModifier = when (size) {
                HomeWidgetSize.COMPACT -> Modifier
                    .width(200.dp)
                    .height(90.dp)
                HomeWidgetSize.SQUARE -> Modifier
                    .width(182.dp)
                    .height(182.dp)
                HomeWidgetSize.WIDE -> Modifier
                    .fillMaxWidth()
                    .height(168.dp)
            }
            Box(
                modifier = previewModifier
                    .soodohPress(interaction, targetScale = 0.96f)
                    .shadow(3.dp, widgetShape, ambientColor = colors.shadowAmbient, spotColor = colors.shadowSpot)
                    .clip(widgetShape)
                    .background(colors.bgCard)
                    .border(SoodohMetrics.HairlineThin, colors.borderDefault, widgetShape)
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        onClick = onPick,
                    ),
            ) {
                when (type) {
                    HomeWidgetType.CLOCK -> DigitalClockWidgetContent(size = size)
                    HomeWidgetType.AD_BLOCK_STATS -> AdBlockStatsWidgetContent(size = size)
                    HomeWidgetType.CALENDAR -> CalendarWidgetContent(size = size)
                }
            }
        }
    }
}
