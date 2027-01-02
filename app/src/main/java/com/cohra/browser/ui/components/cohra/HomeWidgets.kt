package com.cohra.browser.ui.components.cohra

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
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cohra.browser.engine.AdBlockFilterManager
import com.cohra.browser.engine.CohraPreferences
import com.cohra.browser.state.HomeWidget
import com.cohra.browser.state.HomeWidgetSize
import com.cohra.browser.state.HomeWidgetType
import com.cohra.browser.ui.icons.PixelIcons
import com.cohra.browser.ui.motion.CohraMotion
import com.cohra.browser.ui.motion.cohraPress
import com.cohra.browser.ui.theme.Cohra
import com.cohra.browser.ui.theme.CohraMetrics
import com.cohra.browser.ui.theme.CohraType
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

private val WIDGET_RADIUS = 26.dp
private val SHAPE_WIDGET_CARD = RoundedCornerShape(WIDGET_RADIUS)
private val SHAPE_18 = RoundedCornerShape(18.dp)
private val SHAPE_16 = RoundedCornerShape(16.dp)
private val SHAPE_14 = RoundedCornerShape(14.dp)
private val SHAPE_5 = RoundedCornerShape(5.dp)
private val SHAPE_4 = RoundedCornerShape(4.dp)
private val WEEKDAY_LABELS = listOf("M", "T", "W", "T", "F", "S", "S")
private val TWO_DIGITS = Array(60) { i -> if (i < 10) "0$i" else "$i" }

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
private fun rememberHomeWidgetAnimated(): Boolean =
    rememberHomeWidgetVisible() && !Cohra.reducedMotion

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
 * Consistent Cohra pixel-minimalism widget card rendered inside the 4-column Speed Dial grid.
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
    val colors = Cohra.colors
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val hThresholdPx = with(density) { 40.dp.toPx() }
    val vThresholdPx = with(density) { 32.dp.toPx() }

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
        animationSpec = CohraMotion.snappySpring(),
        label = "widget_border",
    )
    val elevState = animateDpAsState(
        targetValue = when {
            isDragging -> 16.dp
            resizing -> 8.dp
            else -> 2.dp
        },
        animationSpec = CohraMotion.snappySpring(),
        label = "widget_elev",
    )

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    shadowElevation = elevState.value.toPx()
                    shape = SHAPE_WIDGET_CARD
                    clip = false
                    ambientShadowColor = colors.shadowAmbient
                    spotShadowColor = colors.shadowSpot
                }
                .clip(SHAPE_WIDGET_CARD)
                .background(surfaceColor)
                .border(
                    width = if (isDragging || resizing || menuExpanded) 1.5.dp else CohraMetrics.HairlineThin,
                    color = borderColor,
                    shape = SHAPE_WIDGET_CARD,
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
            val baseDensity = LocalDensity.current
            val widgetDensity = remember(baseDensity) {
                androidx.compose.ui.unit.Density(
                    density = baseDensity.density,
                    fontScale = baseDensity.fontScale.coerceAtMost(1.05f),
                )
            }
            val reducedMotion = com.cohra.browser.ui.theme.LocalCohraReducedMotion.current
            androidx.compose.runtime.CompositionLocalProvider(LocalDensity provides widgetDensity) {
                AnimatedContent(
                    targetState = widget.size,
                    transitionSpec = {
                        if (reducedMotion) {
                            fadeIn(androidx.compose.animation.core.snap()) togetherWith
                                fadeOut(androidx.compose.animation.core.snap())
                        } else {
                            (fadeIn(com.cohra.browser.ui.motion.MotionTokens.fadeInSpec(150)) +
                                scaleIn(com.cohra.browser.ui.motion.MotionTokens.pushPopSpring(), initialScale = 0.96f))
                                .togetherWith(
                                    fadeOut(com.cohra.browser.ui.motion.MotionTokens.fadeOutSpec(120)) +
                                        scaleOut(com.cohra.browser.ui.motion.MotionTokens.sheetDismissSpring(), targetScale = 0.98f),
                                )
                        }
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

        CohraDropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = onDismissMenu,
        ) {
            CohraDropdownHeader(
                title = widget.type.label,
                subtitle = widget.size.label,
            )
            CohraDropdownDivider()
            CohraDropdownItem(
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
    val colors = Cohra.colors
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
    val colors = Cohra.colors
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
// Cohra Mascot Widget System (Warm Alabaster, Matte Obsidian, Signal Orange & 12x10 Voxel Companion)
// =================================================================================================

private object MascotWidgetPalette {
    val SignalOrange = Color(0xFFFA500F)
    val OrangeBright = Color(0xFFFF6326)
    val OrangeDeep = Color(0xFFDD3E04)

    // Crisp, clean matte surfaces (zero muddy beige or stained orange background fog)
    val ObsidianCard = Color(0xFF131316)
    val ObsidianStage = Color(0xFF1B1B21)
    val ObsidianWell = Color(0xFF23232A)

    val PaperCard = Color(0xFFFFFFFF)
    val PaperWell = Color(0xFFF3F3F5)
    val PaperBorder = Color(0xFFE6E6EA)

    val CreamInk = Color(0xFFFAF7F2)
    val EspressoInk = Color(0xFF111114)
    val MutedDark = Color(0xFF8E8E98)
    val MutedLight = Color(0xFF6E6E77)

    val PausedStageDark = Color(0xFF222228)
    val PausedStageLight = Color(0xFFEBEBEE)
}

private data class MascotColors(
    val bevel: Color,
    val face: Color,
    val highlight: Color,
    val innerSide: Color,
    val side: Color,
    val eye: Color,
    val mouth: Color,
    val shadow: Color,
)

private enum class MascotPaletteKind {
    DARK,
    LIGHT,
    BRAND,
    PAUSED_DARK,
    PAUSED_LIGHT,
}

private enum class MascotMood {
    IDLE,
    SLEEPY,
    CURIOUS,
}

private val MascotDarkColors = MascotColors(
    bevel = Color(0xFFFF8A55),
    face = Color(0xFFFFD6BE),
    highlight = Color(0xFFFFF2EA),
    innerSide = Color(0xFFFF7034),
    side = Color(0xFFFA500F),
    eye = Color(0xFF3A1100),
    mouth = Color(0xFFF37D4A),
    shadow = Color(0x55000000),
)

private val MascotLightColors = MascotColors(
    bevel = Color(0xFFFF8147),
    face = Color(0xFFFFD5BC),
    highlight = Color(0xFFFFF3EB),
    innerSide = Color(0xFFFF6C2E),
    side = Color(0xFFFA500F),
    eye = Color(0xFF461400),
    mouth = Color(0xFFEF7642),
    shadow = Color(0x28FA500F),
)

private val MascotBrandColors = MascotColors(
    bevel = Color(0xFFFFD8C4),
    face = Color(0xFFFAF7F0),
    highlight = Color(0xFFFFFFFF),
    innerSide = Color(0xFFE8B59B),
    side = Color(0xFFBD3B08),
    eye = Color(0xFF1F0A02),
    mouth = Color(0xFFFA500F),
    shadow = Color(0x407A1D02),
)

private val MascotPausedDarkColors = MascotColors(
    bevel = Color(0xFF5A5A60),
    face = Color(0xFF303036),
    highlight = Color(0xFF44444C),
    innerSide = Color(0xFF3B3B42),
    side = Color(0xFF212126),
    eye = Color(0xFFC8C8CE),
    mouth = Color(0xFF7A7A82),
    shadow = Color(0x48000000),
)

private val MascotPausedLightColors = MascotColors(
    bevel = Color(0xFFB8B4AC),
    face = Color(0xFFE8E5DE),
    highlight = Color(0xFFF7F5F0),
    innerSide = Color(0xFFCFCBC2),
    side = Color(0xFF99958C),
    eye = Color(0xFF32302C),
    mouth = Color(0xFF75716A),
    shadow = Color(0x1E000000),
)

private fun mascotColorsFor(kind: MascotPaletteKind): MascotColors = when (kind) {
    MascotPaletteKind.DARK -> MascotDarkColors
    MascotPaletteKind.LIGHT -> MascotLightColors
    MascotPaletteKind.BRAND -> MascotBrandColors
    MascotPaletteKind.PAUSED_DARK -> MascotPausedDarkColors
    MascotPaletteKind.PAUSED_LIGHT -> MascotPausedLightColors
}

/**
 * Exact 12x10 3D-extruded voxel companion matching Cohra's launcher icons and VoiceBlobCanvas.
 * Precomputed once as flat integer runs for zero draw-phase allocations.
 */
private val MASCOT_GRID = arrayOf(
    "...BBBBBB...",
    "..BHHHHFSD..",
    ".BHFFFFFSSD.",
    "BHFFFFFFFSSD",
    "BFFFFFFFFFSD",
    "BFFFFFFFFFSD",
    "BFFFFFFFFFSD",
    ".BFFFFFFFSD.",
    "..BFFFFFSD..",
    "...BBBBDD...",
)

private data class MascotRun(val row: Int, val startCol: Int, val endCol: Int, val kind: Char, val padR: Boolean, val padB: Boolean)

private val MASCOT_RUNS: List<MascotRun> = buildList {
    val h = MASCOT_GRID.size
    val w = MASCOT_GRID[0].length
    for (r in 0 until h) {
        val row = MASCOT_GRID[r]
        var c = 0
        while (c < w) {
            val ch = row[c]
            if (ch == '.') {
                c++
                continue
            }
            val start = c
            while (c < w && row[c] == ch) c++
            val hasRight = c < w && row[c] != '.'
            val hasBottom = r + 1 < h && (start until c).any { MASCOT_GRID[r + 1][it] != '.' }
            add(MascotRun(r, start, c, ch, hasRight, hasBottom))
        }
    }
}

@Composable
private fun rememberWidgetAnimClock(enabled: Boolean, durationMs: Int): Float {
    if (!enabled) return 0f
    val transition = rememberInfiniteTransition(label = "mascot_widget_clock")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMs, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "mascot_phase",
    )
    return phase
}

/**
 * Crisp 3D-extruded 12x10 pixel Mascot companion snapped cleanly to exact pixel boundaries.
 * Zero allocations during draw; all animation stops strictly when [animated] is false.
 */
@Composable
private fun PixelMascotCompanion(
    paletteKind: MascotPaletteKind,
    mood: MascotMood,
    animated: Boolean,
    widthDp: Dp,
    modifier: Modifier = Modifier,
    showShadow: Boolean = true,
    gazeOverrideX: Float = 0f,
) {
    val palette = remember(paletteKind) { mascotColorsFor(paletteKind) }
    val phase = rememberWidgetAnimClock(animated, durationMs = if (mood == MascotMood.SLEEPY) 5600 else 4400)
    val heightDp = widthDp * (if (showShadow) 11.2f / 12f else 10f / 12f)

    Canvas(modifier = modifier.size(width = widthDp, height = heightDp)) {
        val u = kotlin.math.floor((this.size.width / 12f) * 2f) / 2f
        val drawW = u * 12f
        val xOrigin = (this.size.width - drawW) * 0.5f
        val pad = 0.55f

        val bobPx = if (animated) {
            val amp = if (mood == MascotMood.SLEEPY) u * 0.12f else u * 0.22f
            (sin(phase * 2.0 * PI).toFloat() * 0.5f + 0.5f) * amp
        } else {
            0f
        }

        if (showShadow) {
            val bobRatio = if (animated) (bobPx / (u * 0.22f)).coerceIn(0f, 1f) else 0.5f
            val sw = u * (5.6f + bobRatio * 0.5f)
            val sh = (u * 0.48f).coerceAtLeast(2f)
            drawRect(
                color = palette.shadow,
                topLeft = Offset(xOrigin + (drawW - sw) * 0.5f, u * 10.55f),
                size = Size(sw, sh),
            )
        }

        val yBase = if (showShadow) u * 0.25f - bobPx else -bobPx
        val runs = MASCOT_RUNS
        for (i in runs.indices) {
            val run = runs[i]
            val fill = when (run.kind) {
                'B' -> palette.bevel
                'H' -> palette.highlight
                'F' -> palette.face
                'S' -> palette.innerSide
                else -> palette.side
            }
            val rw = (run.endCol - run.startCol) * u + if (run.padR) pad else 0f
            val rh = u + if (run.padB) pad else 0f
            drawRect(
                color = fill,
                topLeft = Offset(xOrigin + run.startCol * u, yBase + run.row * u),
                size = Size(rw, rh),
            )
        }

        val isBlinking = animated && mood != MascotMood.SLEEPY && phase > 0.90f && phase < 0.955f
        val eyeGazeX = when {
            gazeOverrideX != 0f -> gazeOverrideX.coerceIn(-0.42f, 0.42f) * u
            animated && mood == MascotMood.CURIOUS -> sin(phase * 2.0 * PI).toFloat() * (u * 0.24f)
            else -> 0f
        }

        val eyeY = yBase + u * 3f
        val ex1 = xOrigin + u * 4f + eyeGazeX
        val ex2 = xOrigin + u * 6f + eyeGazeX
        if (mood == MascotMood.SLEEPY || isBlinking) {
            val slitH = (u * 0.42f).coerceAtLeast(1.5f)
            val slitY = eyeY + u * (if (mood == MascotMood.SLEEPY) 0.36f else 0.42f)
            drawRect(color = palette.eye, topLeft = Offset(ex1, slitY), size = Size(u, slitH))
            drawRect(color = palette.eye, topLeft = Offset(ex2, slitY), size = Size(u, slitH))
        } else {
            drawRect(color = palette.eye, topLeft = Offset(ex1, eyeY), size = Size(u, u))
            drawRect(color = palette.eye, topLeft = Offset(ex2, eyeY), size = Size(u, u))
        }

        val mouthX = xOrigin + u * 5f + eyeGazeX * 0.7f
        val mouthH = if (mood == MascotMood.SLEEPY) u * 0.44f else u * 0.88f
        val mouthY = yBase + u * (if (mood == MascotMood.SLEEPY) 4.42f else 4.2f)
        drawRect(color = palette.mouth, topLeft = Offset(mouthX, mouthY), size = Size(u, mouthH))
    }
}

/**
 * Clean, crisp card backdrop — pure paper white in light mode, deep matte obsidian in dark mode.
 * Zero muddy beige/orange wash behind text or mascots.
 */
private fun Modifier.mascotCardSurface(
    isLight: Boolean,
    gradientsEnabled: Boolean,
): Modifier = this.drawWithCache {
    val bgBrush = if (gradientsEnabled) {
        if (isLight) {
            Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFF9F9FB)))
        } else {
            Brush.verticalGradient(listOf(Color(0xFF17171B), Color(0xFF101013)))
        }
    } else null
    val flatBg = if (isLight) MascotWidgetPalette.PaperCard else MascotWidgetPalette.ObsidianCard
    onDrawBehind {
        if (bgBrush != null) drawRect(brush = bgBrush) else drawRect(color = flatBg)
    }
}

/**
 * Crisp 90-degree stepped pixel-block progress rail matching the mascot geometry.
 */
@Composable
private fun PixelSegmentRail(
    segments: Int,
    filledFraction: Float,
    activeColor: Color,
    inactiveColor: Color,
    heightDp: Dp = 6.dp,
    gapDp: Dp = 3.dp,
    modifier: Modifier = Modifier,
) {
    val activeCount = (filledFraction.coerceIn(0f, 1f) * segments)
        .roundToInt()
        .coerceAtLeast(if (filledFraction > 0f && segments > 0) 1 else 0)
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(gapDp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until segments) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(heightDp)
                    .background(if (i < activeCount) activeColor else inactiveColor),
            )
        }
    }
}

/**
 * Crisp square pixel weekday strip (M T W T F S S) matching the mascot voxel aesthetic:
 * - Today: solid signal orange pixel block with white glyph
 * - Past: warm muted filled block
 * - Upcoming: razor-thin pixel outline square
 */
@Composable
private fun PixelWeekdayStrip(
    todayIndexSun0: Int,
    isLight: Boolean,
    cellSize: Dp,
    pixelUnitDp: Dp,
    modifier: Modifier = Modifier,
) {
    val todayMon0 = (todayIndexSun0 + 6) % 7
        val pastFill = if (isLight) MascotWidgetPalette.PaperWell else MascotWidgetPalette.ObsidianWell
    val pastText = if (isLight) MascotWidgetPalette.EspressoInk else MascotWidgetPalette.CreamInk
    val futureStroke = if (isLight) MascotWidgetPalette.EspressoInk.copy(alpha = 0.22f) else MascotWidgetPalette.CreamInk.copy(alpha = 0.24f)
    val futureText = if (isLight) MascotWidgetPalette.MutedLight else MascotWidgetPalette.MutedDark
    
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WEEKDAY_LABELS.forEachIndexed { idx, letter ->
            val isToday = idx == todayMon0
            val isPast = idx < todayMon0
            Box(
                modifier = Modifier
                    .size(cellSize)
                    .clip(SHAPE_5)
                    .then(
                        when {
                            isToday -> Modifier.background(MascotWidgetPalette.SignalOrange)
                            isPast -> Modifier.background(pastFill)
                            else -> Modifier.border(1.dp, futureStroke, SHAPE_5)
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                PixelMiniText(
                    text = letter,
                    color = when {
                        isToday -> MascotWidgetPalette.CreamInk
                        isPast -> pastText
                        else -> futureText
                    },
                    unitDp = pixelUnitDp,
                )
            }
        }
    }
}

/**
 * Tiny crisp brand-orange header badge carrying sharp pixel text (e.g. ON, AM, PM, MON).
 */
@Composable
private fun PixelTagBadge(
    text: String,
    bgColor: Color,
    fgColor: Color,
    unitDp: Dp = 1.25.dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(SHAPE_4)
            .background(bgColor)
            .padding(horizontal = 6.dp, vertical = 3.5.dp),
        contentAlignment = Alignment.Center,
    ) {
        PixelBlockText(
            text = text,
            color = fgColor,
            unitDp = unitDp,
        )
    }
}

// =================================================================================================
// Bespoke Pixel Diorama Props (3D Shield, Time-of-Day Sun/Moon/Stars, Calendar Binding Pegs)
// All grids are precomputed once at top level into flat runs for zero draw-phase allocations.
// =================================================================================================

private data class PixelRun(val row: Int, val startCol: Int, val endCol: Int, val kind: Char, val padR: Boolean, val padB: Boolean)

private fun compilePixelRuns(grid: Array<String>): List<PixelRun> = buildList {
    val h = grid.size
    val w = grid[0].length
    for (r in 0 until h) {
        val row = grid[r]
        var c = 0
        while (c < w) {
            val ch = row[c]
            if (ch == '.') {
                c++
                continue
            }
            val start = c
            while (c < w && row[c] == ch) c++
            val hasRight = c < w && row[c] != '.'
            val hasBottom = r + 1 < h && (start until c).any { grid[r + 1][it] != '.' }
            add(PixelRun(r, start, c, ch, hasRight, hasBottom))
        }
    }
}

// Classic 11x12 flat-top heraldic/tactical pixel shield with vertical 3D split & sharp checkmark.
private val SHIELD_GRID = arrayOf(
    "HHHHHHHHHHD",
    "HFFFFSSSSSD",
    "HFFFFSSSSSD",
    "HFFFFSSSWSD",
    "HFFFFSSWWSD",
    "HFWWFSWWSSD",
    "HFWWWWWSSSD",
    ".HFFWWSSSD.",
    "..HFSSSSD..",
    "...HSSSD...",
    "....HSD....",
    ".....D.....",
)
private val SHIELD_RUNS = compilePixelRuns(SHIELD_GRID)

private val SUN_GRID = arrayOf(
    "...Y...",
    ".Y.Y.Y.",
    "..HHH..",
    "YHHFHHY",
    "..HHH..",
    ".Y.Y.Y.",
    "...Y...",
)
private val SUN_RUNS = compilePixelRuns(SUN_GRID)

private val MOON_GRID = arrayOf(
    "..MMM..",
    ".MMM...",
    "MMM....",
    "MMM....",
    "MMMM...",
    ".MMMMM.",
    "..MMM..",
)
private val MOON_RUNS = compilePixelRuns(MOON_GRID)

private val STAR_GRID = arrayOf(
    ".S.",
    "SSS",
    ".S.",
)
private val STAR_RUNS = compilePixelRuns(STAR_GRID)

private enum class DayPhase(val label: String) {
    MORNING("MORNING"),
    DAY("DAY"),
    EVENING("EVENING"),
    NIGHT("NIGHT"),
}

private fun dayPhaseForHour(hour24: Int): DayPhase = when (hour24) {
    in 5..11 -> DayPhase.MORNING
    in 12..16 -> DayPhase.DAY
    in 17..20 -> DayPhase.EVENING
    else -> DayPhase.NIGHT
}

private fun daySkyBrush(phase: DayPhase, isLight: Boolean, gradientsEnabled: Boolean): Brush {
    val stops = when (phase) {
        DayPhase.MORNING -> if (isLight) listOf(Color(0xFFFFF0E0), Color(0xFFFFCFA8)) else listOf(Color(0xFF281A33), Color(0xFF7B3B48))
        DayPhase.DAY -> if (isLight) listOf(Color(0xFFDCF0FF), Color(0xFFB3DAFF)) else listOf(Color(0xFF0E233A), Color(0xFF1A3F66))
        DayPhase.EVENING -> listOf(Color(0xFFFF6D36), Color(0xFFC93414))
        DayPhase.NIGHT -> listOf(Color(0xFF151626), Color(0xFF0B0C14))
    }
    return if (gradientsEnabled) {
        Brush.verticalGradient(stops)
    } else {
        Brush.verticalGradient(listOf(stops.first(), stops.first()))
    }
}

/**
 * Crisp 3D-extruded 11x12 flat-top tactical pixel shield with two-tone heraldic split & checkmark.
 * Switches cleanly between live Signal Orange, high-contrast Obsidian-on-Orange, and muted Slate.
 */
@Composable
private fun PixelShieldProp(
    active: Boolean,
    invertedOnBrand: Boolean,
    isLight: Boolean,
    widthDp: Dp,
    modifier: Modifier = Modifier,
) {
    val heightDp = widthDp * (12f / 11f)
    Canvas(modifier = modifier.size(width = widthDp, height = heightDp)) {
        val u = this.size.width / 11f
        val pad = (u * 0.055f).coerceAtLeast(0.45f)
        val hi: Color
        val face: Color
        val split: Color
        val dark: Color
        val emblem: Color
        when {
            invertedOnBrand && active -> {
                hi = Color(0xFF5C2612)
                face = Color(0xFF2A120A)
                split = Color(0xFF1B0B06)
                dark = Color(0xFF0E0503)
                emblem = Color(0xFFFA500F)
            }
            active -> {
                hi = Color(0xFFFFA070)
                face = Color(0xFFFA500F)
                split = Color(0xFFD93B04)
                dark = Color(0xFF9B2600)
                emblem = Color(0xFFFFF8F3)
            }
            isLight -> {
                hi = Color(0xFFC5C1B9)
                face = Color(0xFF9E9A92)
                split = Color(0xFF7D7972)
                dark = Color(0xFF585550)
                emblem = Color(0xFFF2EFE9)
            }
            else -> {
                hi = Color(0xFF6D6D76)
                face = Color(0xFF45454E)
                split = Color(0xFF313138)
                dark = Color(0xFF1E1E24)
                emblem = Color(0xFFD0D0D6)
            }
        }
        val runs = SHIELD_RUNS
        for (i in runs.indices) {
            val run = runs[i]
            val fill = when (run.kind) {
                'H' -> hi
                'F' -> face
                'S' -> split
                'W' -> emblem
                else -> dark
            }
            val rw = (run.endCol - run.startCol) * u + if (run.padR) pad else 0f
            val rh = u + if (run.padB) pad else 0f
            drawRect(fill, Offset(run.startCol * u, run.row * u), Size(rw, rh))
        }
    }
}

/** Crisp pixel Sun (morning/day/evening) or Crescent Moon + twinkling stars (night). */
@Composable
private fun PixelSkyEmblem(
    phase: DayPhase,
    animated: Boolean,
    sizeDp: Dp,
    modifier: Modifier = Modifier,
) {
    val anim = rememberWidgetAnimClock(animated, durationMs = 4200)
    Canvas(modifier = modifier.size(sizeDp)) {
        val u = size.width / 7f
        val pad = (u * 0.05f).coerceAtLeast(0.4f)
        val isNight = phase == DayPhase.NIGHT
        if (isNight) {
            val moonCol = Color(0xFFFAF3DE)
            for (i in MOON_RUNS.indices) {
                val run = MOON_RUNS[i]
                drawRect(
                    color = moonCol,
                    topLeft = Offset(run.startCol * u, run.row * u),
                    size = Size((run.endCol - run.startCol) * u + if (run.padR) pad else 0f, u + if (run.padB) pad else 0f),
                )
            }
            val twinkle1 = if (animated) (0.35f + 0.65f * (sin(anim * 2.0 * PI).toFloat() * 0.5f + 0.5f)) else 0.9f
            val twinkle2 = if (animated) (0.35f + 0.65f * (sin((anim + 0.5f) * 2.0 * PI).toFloat() * 0.5f + 0.5f)) else 0.65f
            drawRect(Color(0xFFFFD9A0).copy(alpha = twinkle1), Offset(u * 5.2f, u * 1.2f), Size(u * 0.9f, u * 0.9f))
            drawRect(Color(0xFFFAF7F0).copy(alpha = twinkle2), Offset(u * 4.5f, u * 3.8f), Size(u * 0.65f, u * 0.65f))
        } else {
            val coreCol = when (phase) {
                DayPhase.MORNING -> Color(0xFFFF9A4D)
                DayPhase.DAY -> Color(0xFFFA500F)
                else -> Color(0xFFFF6E2E)
            }
            val hiCol = Color(0xFFFFE6C2)
            val rayAlpha = if (animated) (0.55f + 0.45f * (sin(anim * 2.0 * PI).toFloat() * 0.5f + 0.5f)) else 0.9f
            val rayCol = coreCol.copy(alpha = rayAlpha)
            for (i in SUN_RUNS.indices) {
                val run = SUN_RUNS[i]
                val fill = when (run.kind) {
                    'F' -> hiCol
                    'H' -> coreCol
                    else -> rayCol
                }
                drawRect(
                    color = fill,
                    topLeft = Offset(run.startCol * u, run.row * u),
                    size = Size((run.endCol - run.startCol) * u + if (run.padR) pad else 0f, u + if (run.padB) pad else 0f),
                )
            }
        }
    }
}

/** Crisp 3x3 pixel sparkle star for weekend badges & celebratory accents. */
@Composable
private fun PixelSparkle(
    color: Color,
    sizeDp: Dp = 9.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(sizeDp)) {
        val u = size.width / 3f
        for (i in STAR_RUNS.indices) {
            val run = STAR_RUNS[i]
            drawRect(
                color = color,
                topLeft = Offset(run.startCol * u, run.row * u),
                size = Size((run.endCol - run.startCol) * u + 0.35f, u + 0.35f),
            )
        }
    }
}

/** Tactile pixel tear-off binding pegs for desktop calendar headers. */
@Composable
private fun PixelCalendarPegs(
    pegColor: Color,
    holeColor: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(2) {
            Box(
                modifier = Modifier
                    .size(width = 6.dp, height = 9.dp)
                    .background(pegColor),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 4.dp, height = 2.dp)
                        .background(holeColor),
                )
            }
        }
    }
}

// =================================================================================================
// Crisp Sharp-Cornered Rectilinear Pixel Font (Matches PixelIcons.kt — Zero Rounded Corners)
// =================================================================================================

private object PixelBlockFont {
    // 5×7 rectilinear glyphs (exact sharp square blocks, variable width for punctuation)
    private val glyphs5x7: Map<Char, Array<String>> = mapOf(
        '0' to arrayOf("11111", "10001", "10011", "10101", "11001", "10001", "11111"),
        '1' to arrayOf("00100", "01100", "00100", "00100", "00100", "00100", "01110"),
        '2' to arrayOf("11111", "00001", "00001", "11111", "10000", "10000", "11111"),
        '3' to arrayOf("11111", "00001", "00001", "01111", "00001", "00001", "11111"),
        '4' to arrayOf("10001", "10001", "10001", "11111", "00001", "00001", "00001"),
        '5' to arrayOf("11111", "10000", "10000", "11111", "00001", "00001", "11111"),
        '6' to arrayOf("11111", "10000", "10000", "11111", "10001", "10001", "11111"),
        '7' to arrayOf("11111", "00001", "00010", "00100", "00100", "00100", "00100"),
        '8' to arrayOf("11111", "10001", "10001", "11111", "10001", "10001", "11111"),
        '9' to arrayOf("11111", "10001", "10001", "11111", "00001", "00001", "11111"),
        'A' to arrayOf("01110", "10001", "10001", "11111", "10001", "10001", "10001"),
        'B' to arrayOf("11110", "10001", "10001", "11110", "10001", "10001", "11110"),
        'C' to arrayOf("11111", "10000", "10000", "10000", "10000", "10000", "11111"),
        'D' to arrayOf("11110", "10001", "10001", "10001", "10001", "10001", "11110"),
        'E' to arrayOf("11111", "10000", "10000", "11110", "10000", "10000", "11111"),
        'F' to arrayOf("11111", "10000", "10000", "11110", "10000", "10000", "10000"),
        'G' to arrayOf("11111", "10000", "10000", "10111", "10001", "10001", "11111"),
        'H' to arrayOf("10001", "10001", "10001", "11111", "10001", "10001", "10001"),
        'I' to arrayOf("111", "010", "010", "010", "010", "010", "111"),
        'J' to arrayOf("00111", "00010", "00010", "00010", "10010", "10010", "01100"),
        'K' to arrayOf("10001", "10010", "10100", "11000", "10100", "10010", "10001"),
        'L' to arrayOf("10000", "10000", "10000", "10000", "10000", "10000", "11111"),
        'M' to arrayOf("10001", "11011", "10101", "10101", "10001", "10001", "10001"),
        'N' to arrayOf("10001", "11001", "10101", "10011", "10001", "10001", "10001"),
        'O' to arrayOf("11111", "10001", "10001", "10001", "10001", "10001", "11111"),
        'P' to arrayOf("11110", "10001", "10001", "11110", "10000", "10000", "10000"),
        'Q' to arrayOf("11111", "10001", "10001", "10001", "10101", "10010", "11101"),
        'R' to arrayOf("11110", "10001", "10001", "11110", "10100", "10010", "10001"),
        'S' to arrayOf("11111", "10000", "10000", "11111", "00001", "00001", "11111"),
        'T' to arrayOf("11111", "00100", "00100", "00100", "00100", "00100", "00100"),
        'U' to arrayOf("10001", "10001", "10001", "10001", "10001", "10001", "11111"),
        'V' to arrayOf("10001", "10001", "10001", "10001", "10001", "01010", "00100"),
        'W' to arrayOf("10001", "10001", "10001", "10101", "10101", "11011", "10001"),
        'X' to arrayOf("10001", "10001", "01010", "00100", "01010", "10001", "10001"),
        'Y' to arrayOf("10001", "10001", "01010", "00100", "00100", "00100", "00100"),
        'Z' to arrayOf("11111", "00001", "00010", "00100", "01000", "10000", "11111"),
        ':' to arrayOf("0", "1", "1", "0", "1", "1", "0"),
        '.' to arrayOf("0", "0", "0", "0", "0", "1", "1"),
        ',' to arrayOf("00", "00", "00", "00", "00", "01", "10"),
        '·' to arrayOf("0", "0", "0", "1", "0", "0", "0"),
        '-' to arrayOf("000", "000", "000", "111", "000", "000", "000"),
        '/' to arrayOf("0001", "0001", "0010", "0010", "0100", "1000", "1000"),
        '+' to arrayOf("000", "010", "010", "111", "010", "010", "000"),
        '%' to arrayOf("11001", "11010", "00100", "00100", "01011", "10011", "00000"),
        ' ' to arrayOf("00", "00", "00", "00", "00", "00", "00"),
    )

    // Ultra-crisp 3×5 rectilinear mini glyphs for dense calendar numerals & weekday headers
    private val glyphs3x5: Map<Char, Array<String>> = mapOf(
        '0' to arrayOf("111", "101", "101", "101", "111"),
        '1' to arrayOf("010", "110", "010", "010", "111"),
        '2' to arrayOf("111", "001", "111", "100", "111"),
        '3' to arrayOf("111", "001", "111", "001", "111"),
        '4' to arrayOf("101", "101", "111", "001", "001"),
        '5' to arrayOf("111", "100", "111", "001", "111"),
        '6' to arrayOf("111", "100", "111", "101", "111"),
        '7' to arrayOf("111", "001", "001", "010", "010"),
        '8' to arrayOf("111", "101", "111", "101", "111"),
        '9' to arrayOf("111", "101", "111", "001", "111"),
        'S' to arrayOf("111", "100", "111", "001", "111"),
        'M' to arrayOf("101", "111", "111", "101", "101"),
        'T' to arrayOf("111", "010", "010", "010", "010"),
        'W' to arrayOf("101", "101", "111", "111", "101"),
        'F' to arrayOf("111", "100", "110", "100", "100"),
        '/' to arrayOf("001", "001", "010", "100", "100"),
    )

    fun glyph5x7(ch: Char): Array<String> = glyphs5x7[ch.uppercaseChar()] ?: glyphs5x7[' ']!!
    fun glyph3x5(ch: Char): Array<String> = glyphs3x5[ch.uppercaseChar()] ?: arrayOf("00", "00", "00", "00", "00")

    fun measureCols5x7(text: String, letterGapCols: Int = 1): Int {
        if (text.isEmpty()) return 0
        var total = 0
        text.forEachIndexed { idx, ch ->
            total += glyph5x7(ch)[0].length
            if (idx < text.lastIndex) total += letterGapCols
        }
        return total
    }

    fun measureCols3x5(text: String, letterGapCols: Int = 1): Int {
        if (text.isEmpty()) return 0
        var total = 0
        text.forEachIndexed { idx, ch ->
            total += glyph3x5(ch)[0].length
            if (idx < text.lastIndex) total += letterGapCols
        }
        return total
    }
}

/**
 * Razor-sharp rectilinear pixel-block text matching PixelIcons.kt (pure 90-degree square rects,
 * zero rounded corners, zero circular dots). Optional [colonAlpha] animates clock colons smoothly.
 */
@Composable
private fun PixelBlockText(
    text: String,
    color: Color,
    unitDp: Dp,
    modifier: Modifier = Modifier,
    letterGapCols: Int = 1,
    colonAlpha: Float = 1f,
) {
    val cols = remember(text, letterGapCols) { PixelBlockFont.measureCols5x7(text, letterGapCols) }
    val widthDp = unitDp * cols.coerceAtLeast(1)
    val heightDp = unitDp * 7
    Canvas(modifier = modifier.size(width = widthDp, height = heightDp)) {
        val u = unitDp.toPx()
        val pad = 0.28f // fuse adjacent rectilinear pixel blocks cleanly without hairline cracks
        val colonColor = if (colonAlpha < 0.999f) color.copy(alpha = color.alpha * colonAlpha) else color
        var cursorCol = 0
        text.forEach { ch ->
            val g = PixelBlockFont.glyph5x7(ch)
            val gw = g[0].length
            val drawCol = if (ch == ':') colonColor else color
            for (r in 0 until 7) {
                val rowStr = g[r]
                for (c in 0 until gw) {
                    if (rowStr[c] == '1') {
                        drawRect(
                            color = drawCol,
                            topLeft = Offset((cursorCol + c) * u, r * u),
                            size = Size(u + pad, u + pad),
                        )
                    }
                }
            }
            cursorCol += gw + letterGapCols
        }
    }
}

/** Ultra-crisp 3×5 sharp rectilinear pixel text for compact calendar cells & weekday headers. */
@Composable
private fun PixelMiniText(
    text: String,
    color: Color,
    unitDp: Dp,
    modifier: Modifier = Modifier,
    letterGapCols: Int = 1,
) {
    val cols = remember(text, letterGapCols) { PixelBlockFont.measureCols3x5(text, letterGapCols) }
    val widthDp = unitDp * cols.coerceAtLeast(1)
    val heightDp = unitDp * 5
    Canvas(modifier = modifier.size(width = widthDp, height = heightDp)) {
        val u = unitDp.toPx()
        val pad = 0.25f
        var cursorCol = 0
        text.forEach { ch ->
            val g = PixelBlockFont.glyph3x5(ch)
            val gw = g[0].length
            for (r in 0 until 5) {
                val rowStr = g[r]
                for (c in 0 until gw) {
                    if (rowStr[c] == '1') {
                        drawRect(
                            color = color,
                            topLeft = Offset((cursorCol + c) * u, r * u),
                            size = Size(u + pad, u + pad),
                        )
                    }
                }
            }
            cursorCol += gw + letterGapCols
        }
    }
}

// =================================================================================================
// 1. AD SHIELD WIDGET (Compact, Square, Wide) — Clean High-Contrast Stage + Mascot + Tactical Shield
// =================================================================================================

@Composable
private fun AdBlockStatsWidgetContent(size: HomeWidgetSize) {
    val colors = Cohra.colors
    val isLight = colors.isLight
    val gradientsEnabled = LocalWidgetGradientsEnabled.current
    val blockedTotal by AdBlockFilterManager.blockedTotal.collectAsStateWithLifecycle()
    val status by AdBlockFilterManager.status.collectAsStateWithLifecycle()
    val shieldsOn by CohraPreferences.adBlockEnabled.collectAsStateWithLifecycle()
    val isAnimated = rememberHomeWidgetAnimated()

    val formattedCount = remember(blockedTotal) {
        when {
            blockedTotal >= 1_000_000L -> String.format(Locale.US, "%.1fM", blockedTotal / 1_000_000.0)
            blockedTotal >= 1_000L -> String.format(Locale.US, "%.1fK", blockedTotal / 1_000.0)
            else -> NumberFormat.getIntegerInstance(Locale.US).format(blockedTotal)
        }
    }
    val ruleCountShort = remember(status.totalRules) {
        val c = status.totalRules
        when {
            c <= 0 -> ""
            c >= 1_000_000 -> String.format(Locale.US, "%.1fM", c / 1_000_000.0)
            c >= 1_000 -> "${c / 1_000}K"
            else -> "$c"
        }
    }
    val ruleCountLabel = if (ruleCountShort.isNotEmpty()) "$ruleCountShort RULES" else ""

    val primaryInk = if (isLight) MascotWidgetPalette.EspressoInk else MascotWidgetPalette.CreamInk
    val mutedInk = if (isLight) MascotWidgetPalette.MutedLight else MascotWidgetPalette.MutedDark
    val wellColor = if (isLight) MascotWidgetPalette.PaperWell else MascotWidgetPalette.ObsidianWell
    val accentColor = if (shieldsOn) MascotWidgetPalette.SignalOrange else mutedInk

    val stageDarkBrush = remember(shieldsOn, isLight, gradientsEnabled) {
        when {
            shieldsOn && isLight && gradientsEnabled -> Brush.verticalGradient(listOf(Color(0xFF1F1F26), Color(0xFF111115)))
            shieldsOn && isLight -> Brush.verticalGradient(listOf(Color(0xFF16161B), Color(0xFF16161B)))
            shieldsOn && gradientsEnabled -> Brush.verticalGradient(listOf(Color(0xFF282832), Color(0xFF1D1D25)))
            shieldsOn -> Brush.verticalGradient(listOf(Color(0xFF22222A), Color(0xFF22222A)))
            isLight -> Brush.verticalGradient(listOf(MascotWidgetPalette.PausedStageLight, MascotWidgetPalette.PausedStageLight))
            else -> Brush.verticalGradient(listOf(MascotWidgetPalette.PausedStageDark, MascotWidgetPalette.PausedStageDark))
        }
    }
    val stageRimColor = if (isLight) Color.Transparent else Color.White.copy(alpha = 0.08f)
    val brandStageBrush = remember(shieldsOn, isLight, gradientsEnabled) {
        when {
            shieldsOn && gradientsEnabled -> Brush.linearGradient(listOf(MascotWidgetPalette.OrangeBright, MascotWidgetPalette.OrangeDeep))
            shieldsOn -> Brush.linearGradient(listOf(MascotWidgetPalette.SignalOrange, MascotWidgetPalette.SignalOrange))
            isLight -> Brush.linearGradient(listOf(MascotWidgetPalette.PausedStageLight, MascotWidgetPalette.PausedStageLight))
            else -> Brush.linearGradient(listOf(MascotWidgetPalette.PausedStageDark, MascotWidgetPalette.PausedStageDark))
        }
    }
    val mascotOnDark = if (shieldsOn) MascotPaletteKind.DARK else if (isLight) MascotPaletteKind.PAUSED_LIGHT else MascotPaletteKind.PAUSED_DARK
    val mascotMood = if (shieldsOn) MascotMood.IDLE else MascotMood.SLEEPY

    val surfaceModifier = Modifier
        .fillMaxSize()
        .mascotCardSurface(isLight = isLight, gradientsEnabled = gradientsEnabled)

    when (size) {
        HomeWidgetSize.COMPACT -> {
            BoxWithConstraints(modifier = surfaceModifier) {
                val narrow = maxWidth < 170.dp
                val countUnit = when {
                    formattedCount.length > 4 -> if (narrow) 2.05.dp else 2.4.dp
                    narrow -> 2.75.dp
                    else -> 3.1.dp
                }

                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = if (narrow) 10.dp else 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    // Sleek obsidian app-icon tile framing crisp Mascot + mini corner tactical shield
                    Box(modifier = Modifier.size(width = if (narrow) 56.dp else 62.dp, height = 56.dp)) {
                        Box(
                            modifier = Modifier
                                .size(if (narrow) 48.dp else 52.dp)
                                .align(Alignment.CenterStart)
                                .clip(SHAPE_14)
                                .background(stageDarkBrush)
                                .then(if (!isLight) Modifier.border(0.75.dp, stageRimColor, SHAPE_14) else Modifier),
                            contentAlignment = Alignment.Center,
                        ) {
                            PixelMascotCompanion(
                                paletteKind = mascotOnDark,
                                mood = mascotMood,
                                animated = isAnimated,
                                widthDp = if (narrow) 34.dp else 38.dp,
                                showShadow = false,
                                gazeOverrideX = if (shieldsOn) 0.22f else 0f,
                            )
                        }
                        PixelShieldProp(
                            active = shieldsOn,
                            invertedOnBrand = false,
                            isLight = isLight,
                            widthDp = 21.dp,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .offset(x = (-1).dp, y = 1.dp),
                        )
                    }

                    Column(
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                        horizontalAlignment = Alignment.End,
                    ) {
                        PixelBlockText(
                            text = formattedCount,
                            color = if (shieldsOn) MascotWidgetPalette.SignalOrange else mutedInk,
                            unitDp = countUnit,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Box(modifier = Modifier.size(5.dp).background(accentColor))
                            PixelBlockText(
                                text = if (shieldsOn) "BLOCKED" else "PAUSED",
                                color = mutedInk,
                                unitDp = if (narrow) 1.1.dp else 1.2.dp,
                            )
                        }
                    }
                }
            }
        }

        HomeWidgetSize.SQUARE -> {
            BoxWithConstraints(modifier = surfaceModifier) {
                val tight = maxWidth < 168.dp
                val pad = if (tight) 12.dp else 14.dp
                val countUnit = when {
                    formattedCount.length > 4 -> if (tight) 2.3.dp else 2.65.dp
                    tight -> 2.95.dp
                    else -> 3.35.dp
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(pad),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PixelTagBadge(
                            text = if (shieldsOn) "ON" else "OFF",
                            bgColor = if (shieldsOn) MascotWidgetPalette.SignalOrange else wellColor,
                            fgColor = if (shieldsOn) MascotWidgetPalette.CreamInk else mutedInk,
                            unitDp = 1.1.dp,
                        )
                        if (ruleCountShort.isNotEmpty()) {
                            PixelBlockText(
                                text = ruleCountShort,
                                color = mutedInk,
                                unitDp = 1.15.dp,
                            )
                        }
                    }

                    // Clean dark hero stage framing Mascot + tactical Shield cleanly side by side
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (tight) 68.dp else 74.dp)
                            .clip(SHAPE_16)
                            .background(stageDarkBrush)
                            .then(if (!isLight) Modifier.border(0.75.dp, stageRimColor, SHAPE_16) else Modifier)
                            .padding(horizontal = if (tight) 12.dp else 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PixelMascotCompanion(
                            paletteKind = mascotOnDark,
                            mood = mascotMood,
                            animated = isAnimated,
                            widthDp = if (tight) 46.dp else 52.dp,
                            showShadow = false,
                            gazeOverrideX = if (shieldsOn) 0.25f else 0f,
                        )
                        PixelShieldProp(
                            active = shieldsOn,
                            invertedOnBrand = false,
                            isLight = isLight,
                            widthDp = if (tight) 33.dp else 38.dp,
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            PixelBlockText(
                                text = formattedCount,
                                color = primaryInk,
                                unitDp = countUnit,
                            )
                            PixelBlockText(
                                text = if (shieldsOn) "BLOCKED" else "PAUSED",
                                color = if (shieldsOn) MascotWidgetPalette.SignalOrange else mutedInk,
                                unitDp = if (tight) 1.15.dp else 1.25.dp,
                                modifier = Modifier.padding(bottom = 2.dp),
                            )
                        }
                        PixelSegmentRail(
                            segments = 8,
                            filledFraction = if (shieldsOn) 1f else 0.15f,
                            activeColor = MascotWidgetPalette.SignalOrange,
                            inactiveColor = wellColor,
                            heightDp = 4.dp,
                            gapDp = 2.5.dp,
                        )
                    }
                }
            }
        }

        HomeWidgetSize.WIDE -> {
            Row(
                modifier = surfaceModifier.padding(13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Crisp vibrant Brand-orange stage: cream Mascot + obsidian tactical Shield side by side
                Row(
                    modifier = Modifier
                        .weight(0.44f)
                        .fillMaxHeight()
                        .clip(SHAPE_18)
                        .background(brandStageBrush)
                        .padding(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PixelMascotCompanion(
                        paletteKind = if (shieldsOn) MascotPaletteKind.BRAND else mascotOnDark,
                        mood = mascotMood,
                        animated = isAnimated,
                        widthDp = 58.dp,
                        showShadow = false,
                        gazeOverrideX = if (shieldsOn) 0.25f else 0f,
                    )
                    PixelShieldProp(
                        active = shieldsOn,
                        invertedOnBrand = shieldsOn,
                        isLight = isLight,
                        widthDp = 42.dp,
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(0.56f)
                        .fillMaxHeight()
                        .padding(end = 3.dp, top = 2.dp, bottom = 2.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.Start,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(modifier = Modifier.size(6.dp).background(accentColor))
                            PixelBlockText(
                                text = if (shieldsOn) "SHIELD" else "PAUSED",
                                color = mutedInk,
                                unitDp = 1.3.dp,
                            )
                        }
                        if (ruleCountLabel.isNotEmpty()) {
                            PixelBlockText(
                                text = ruleCountLabel,
                                color = mutedInk,
                                unitDp = 1.1.dp,
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        PixelBlockText(
                            text = formattedCount,
                            color = primaryInk,
                            unitDp = if (formattedCount.length > 4) 3.45.dp else 4.15.dp,
                        )
                        PixelBlockText(
                            text = if (shieldsOn) "BLOCKED" else "OFFLINE",
                            color = if (shieldsOn) MascotWidgetPalette.SignalOrange else mutedInk,
                            unitDp = 1.35.dp,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(3.5.dp),
                    ) {
                        val pulsePhase = rememberWidgetAnimClock(isAnimated && shieldsOn, durationMs = 3600)
                        val activeHead = (pulsePhase * 10f).toInt() % 10
                        for (i in 0 until 10) {
                            val blockColor = when {
                                !shieldsOn -> wellColor
                                isAnimated && i == activeHead -> MascotWidgetPalette.OrangeBright
                                i < 7 -> MascotWidgetPalette.SignalOrange
                                else -> wellColor
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(5.dp)
                                    .background(blockColor),
                            )
                        }
                    }
                }
            }
        }
    }
}

// =================================================================================================
// 2. DIGITAL CLOCK WIDGET (Compact, Square, Wide) — Clean Time-of-Day Sky & Crisp Centered Time
// =================================================================================================

@Composable
private fun DigitalClockWidgetContent(size: HomeWidgetSize) {
    val colors = Cohra.colors
    val isLight = colors.isLight
    val gradientsEnabled = LocalWidgetGradientsEnabled.current
    val context = LocalContext.current
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }
    val isVisible = rememberHomeWidgetVisible()
    val isAnimated = isVisible && !Cohra.reducedMotion

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(isVisible) {
        if (!isVisible) return@LaunchedEffect
        nowMs = System.currentTimeMillis()
        while (isActive) {
            val msIntoSecond = System.currentTimeMillis() % 1000L
            delay((1000L - msIntoSecond).coerceIn(100L, 1000L))
            nowMs = System.currentTimeMillis()
        }
    }

    val cal = remember { Calendar.getInstance() }
    cal.timeInMillis = nowMs
    val hour24 = cal.get(Calendar.HOUR_OF_DAY)
    val hour12Raw = cal.get(Calendar.HOUR)
    val hourNum = if (is24Hour) hour24 else if (hour12Raw == 0) 12 else hour12Raw
    val minute = cal.get(Calendar.MINUTE)
    val second = cal.get(Calendar.SECOND)
    val hourStr = TWO_DIGITS[hourNum.coerceIn(0, 59)]
    val minStr = TWO_DIGITS[minute.coerceIn(0, 59)]
    val secStr = TWO_DIGITS[second.coerceIn(0, 59)]
    val amPm = if (is24Hour) "" else if (cal.get(Calendar.AM_PM) == Calendar.AM) "AM" else "PM"
    val dayPhase = remember(hour24) { dayPhaseForHour(hour24) }

    val dayKey = cal.get(Calendar.YEAR) * 1000 + cal.get(Calendar.DAY_OF_YEAR)
    val shortDate = remember(dayKey) {
        SimpleDateFormat("EEE dd", Locale.getDefault()).format(Date(nowMs)).uppercase(Locale.getDefault())
    }
    val longDate = remember(dayKey) {
        SimpleDateFormat("EEE dd MMM", Locale.getDefault()).format(Date(nowMs)).uppercase(Locale.getDefault())
    }

    val primaryInk = if (isLight) MascotWidgetPalette.EspressoInk else MascotWidgetPalette.CreamInk
    val mutedInk = if (isLight) MascotWidgetPalette.MutedLight else MascotWidgetPalette.MutedDark
    val wellColor = if (isLight) MascotWidgetPalette.PaperWell else MascotWidgetPalette.ObsidianWell
    val skyMascotPalette = when (dayPhase) {
        DayPhase.NIGHT -> MascotPaletteKind.DARK
        DayPhase.EVENING -> MascotPaletteKind.BRAND
        else -> if (isLight) MascotPaletteKind.LIGHT else MascotPaletteKind.DARK
    }
    val skyBrush = remember(dayPhase, isLight, gradientsEnabled) {
        daySkyBrush(dayPhase, isLight, gradientsEnabled)
    }
    val secFraction = ((second + 1) / 60f).coerceIn(0f, 1f)
    val colonAlpha = if (isAnimated && (second % 2 == 1)) 0.36f else 1f

    val surfaceModifier = Modifier
        .fillMaxSize()
        .mascotCardSurface(isLight = isLight, gradientsEnabled = gradientsEnabled)

    when (size) {
        HomeWidgetSize.COMPACT -> {
            BoxWithConstraints(modifier = surfaceModifier) {
                val narrow = maxWidth < 170.dp
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = if (narrow) 10.dp else 12.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = if (narrow) 52.dp else 56.dp, height = 54.dp)
                                .clip(SHAPE_18)
                                .background(skyBrush),
                        ) {
                            PixelSkyEmblem(
                                phase = dayPhase,
                                animated = isAnimated,
                                sizeDp = 19.dp,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 5.dp, end = 5.dp),
                            )
                            PixelMascotCompanion(
                                paletteKind = skyMascotPalette,
                                mood = if (dayPhase == DayPhase.NIGHT) MascotMood.SLEEPY else MascotMood.CURIOUS,
                                animated = isAnimated,
                                widthDp = 32.dp,
                                showShadow = false,
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(start = 4.dp, bottom = 3.dp),
                            )
                        }

                        Column(
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                            horizontalAlignment = Alignment.End,
                        ) {
                            PixelBlockText(
                                text = "$hourStr:$minStr",
                                color = primaryInk,
                                unitDp = if (narrow) 2.6.dp else 2.95.dp,
                                colonAlpha = colonAlpha,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                PixelBlockText(
                                    text = shortDate,
                                    color = mutedInk,
                                    unitDp = if (narrow) 1.05.dp else 1.2.dp,
                                )
                                if (amPm.isNotEmpty()) {
                                    PixelTagBadge(
                                        text = amPm,
                                        bgColor = MascotWidgetPalette.SignalOrange,
                                        fgColor = MascotWidgetPalette.CreamInk,
                                        unitDp = 0.95.dp,
                                    )
                                }
                            }
                        }
                    }

                    PixelSegmentRail(
                        segments = 12,
                        filledFraction = secFraction,
                        activeColor = MascotWidgetPalette.SignalOrange,
                        inactiveColor = wellColor,
                        heightDp = 3.dp,
                        gapDp = 2.5.dp,
                    )
                }
            }
        }

        HomeWidgetSize.SQUARE -> {
            BoxWithConstraints(modifier = surfaceModifier) {
                val tight = maxWidth < 168.dp
                val skyH = if (tight) 62.dp else 68.dp
                val timeUnit = if (tight) 3.35.dp else 3.75.dp

                Column(modifier = Modifier.fillMaxSize()) {
                    // Crisp sky window with sun/moon + badge + mascot cleanly spaced inside
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(skyH)
                            .background(skyBrush)
                            .padding(horizontal = if (tight) 12.dp else 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PixelSkyEmblem(
                            phase = dayPhase,
                            animated = isAnimated,
                            sizeDp = if (tight) 26.dp else 30.dp,
                        )
                        PixelMascotCompanion(
                            paletteKind = skyMascotPalette,
                            mood = if (dayPhase == DayPhase.NIGHT) MascotMood.SLEEPY else MascotMood.CURIOUS,
                            animated = isAnimated,
                            widthDp = if (tight) 42.dp else 46.dp,
                            showShadow = false,
                        )
                        PixelTagBadge(
                            text = if (amPm.isNotEmpty()) amPm else secStr,
                            bgColor = if (dayPhase == DayPhase.NIGHT) Color.White.copy(alpha = 0.16f) else MascotWidgetPalette.SignalOrange,
                            fgColor = MascotWidgetPalette.CreamInk,
                            unitDp = 1.0.dp,
                        )
                    }

                    // Balanced lower clock face with centered time + seconds rail
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(horizontal = if (tight) 12.dp else 14.dp, vertical = if (tight) 11.dp else 13.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        PixelBlockText(
                            text = "$hourStr:$minStr",
                            color = primaryInk,
                            unitDp = timeUnit,
                            colonAlpha = colonAlpha,
                        )

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                PixelBlockText(
                                    text = shortDate,
                                    color = mutedInk,
                                    unitDp = if (tight) 1.15.dp else 1.25.dp,
                                )
                                PixelBlockText(
                                    text = secStr,
                                    color = MascotWidgetPalette.SignalOrange,
                                    unitDp = 1.15.dp,
                                )
                            }
                            PixelSegmentRail(
                                segments = 12,
                                filledFraction = secFraction,
                                activeColor = MascotWidgetPalette.SignalOrange,
                                inactiveColor = wellColor,
                                heightDp = 4.dp,
                                gapDp = 2.5.dp,
                            )
                        }
                    }
                }
            }
        }

        HomeWidgetSize.WIDE -> {
            val hillColor = when (dayPhase) {
                DayPhase.NIGHT -> Color(0xFF0A0B12)
                DayPhase.EVENING -> Color(0xFF5A1B0C)
                DayPhase.DAY -> if (isLight) Color(0xFF6BA6D6) else Color(0xFF0B1C2E)
                DayPhase.MORNING -> if (isLight) Color(0xFFE0A47A) else Color(0xFF2E1A26)
            }

            Row(
                modifier = surfaceModifier.padding(13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(0.42f)
                        .fillMaxHeight()
                        .clip(SHAPE_18)
                        .background(skyBrush),
                ) {
                    PixelSkyEmblem(
                        phase = dayPhase,
                        animated = isAnimated,
                        sizeDp = 34.dp,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 12.dp, end = 14.dp),
                    )
                    // Clean stepped horizon ridge
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = this.size.width
                        val h = this.size.height
                        drawRect(hillColor, Offset(0f, h * 0.72f), Size(w * 0.52f, h * 0.28f))
                        drawRect(hillColor, Offset(w * 0.44f, h * 0.80f), Size(w * 0.56f, h * 0.20f))
                    }
                    PixelMascotCompanion(
                        paletteKind = skyMascotPalette,
                        mood = if (dayPhase == DayPhase.NIGHT) MascotMood.SLEEPY else MascotMood.CURIOUS,
                        animated = isAnimated,
                        widthDp = 56.dp,
                        showShadow = false,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 14.dp, bottom = 14.dp),
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(0.58f)
                        .fillMaxHeight()
                        .padding(end = 3.dp, top = 2.dp, bottom = 2.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.End,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PixelBlockText(
                            text = dayPhase.label,
                            color = mutedInk,
                            unitDp = 1.25.dp,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            if (amPm.isNotEmpty()) {
                                PixelTagBadge(
                                    text = amPm,
                                    bgColor = MascotWidgetPalette.SignalOrange,
                                    fgColor = MascotWidgetPalette.CreamInk,
                                    unitDp = 1.05.dp,
                                )
                            }
                            PixelBlockText(
                                text = secStr,
                                color = mutedInk,
                                unitDp = 1.4.dp,
                            )
                        }
                    }

                    PixelBlockText(
                        text = "$hourStr:$minStr",
                        color = primaryInk,
                        unitDp = 4.0.dp,
                        colonAlpha = colonAlpha,
                    )

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        PixelBlockText(
                            text = longDate,
                            color = mutedInk,
                            unitDp = 1.25.dp,
                        )
                        PixelSegmentRail(
                            segments = 15,
                            filledFraction = secFraction,
                            activeColor = MascotWidgetPalette.SignalOrange,
                            inactiveColor = wellColor,
                            heightDp = 4.5.dp,
                            gapDp = 2.5.dp,
                        )
                    }
                }
            }
        }
    }
}

// =================================================================================================
// 3. CALENDAR WIDGET (Compact, Square, Wide) — Clean Bound Desk Calendar & Balanced Typography
// =================================================================================================

@Composable
private fun CalendarWidgetContent(size: HomeWidgetSize) {
    val colors = Cohra.colors
    val isLight = colors.isLight
    val gradientsEnabled = LocalWidgetGradientsEnabled.current
    val isVisible = rememberHomeWidgetVisible()
    val isAnimated = isVisible && !Cohra.reducedMotion

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(isVisible) {
        if (!isVisible) return@LaunchedEffect
        while (isActive) {
            val now = System.currentTimeMillis()
            nowMs = now
            val nextMidnightMs = Instant.ofEpochMilli(now)
                .atZone(ZoneId.systemDefault())
                .toLocalDate()
                .plusDays(1)
                .atStartOfDay(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()
            delay((nextMidnightMs - now + 100L).coerceIn(1_000L, 24L * 60L * 60L * 1000L))
        }
    }

    val localDate = remember(nowMs) {
        Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault()).toLocalDate()
    }
    val year = localDate.year
    val today = localDate.dayOfMonth
    val dayOfWeekIndex = localDate.dayOfWeek.value % 7
    val isWeekend = dayOfWeekIndex == 0 || dayOfWeekIndex == 6
    val daysInMonth = localDate.lengthOfMonth()
    val firstDayMon0 = (localDate.withDayOfMonth(1).dayOfWeek.value - 1)

    val dayKey = year * 1000 + localDate.dayOfYear
    val locale = Locale.getDefault()
    val shortDay = remember(dayKey) { localDate.format(DateTimeFormatter.ofPattern("EEE", locale)).uppercase(locale) }
    val shortMonth = remember(dayKey) { localDate.format(DateTimeFormatter.ofPattern("MMM", locale)).uppercase(locale) }
    val todayStr = String.format(Locale.US, "%02d", today)
    val monthFrac = (today.toFloat() / daysInMonth.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)

    val primaryInk = if (isLight) MascotWidgetPalette.EspressoInk else MascotWidgetPalette.CreamInk
    val mutedInk = if (isLight) MascotWidgetPalette.MutedLight else MascotWidgetPalette.MutedDark
    val wellColor = if (isLight) MascotWidgetPalette.PaperWell else MascotWidgetPalette.ObsidianWell
    val mascotPalette = if (isLight) MascotPaletteKind.LIGHT else MascotPaletteKind.DARK
    val pegHoleColor = MascotWidgetPalette.OrangeDeep

    val orangeHeaderBrush = remember(gradientsEnabled) {
        if (gradientsEnabled) {
            Brush.linearGradient(listOf(MascotWidgetPalette.OrangeBright, MascotWidgetPalette.OrangeDeep))
        } else {
            Brush.linearGradient(listOf(MascotWidgetPalette.SignalOrange, MascotWidgetPalette.SignalOrange))
        }
    }

    val surfaceModifier = Modifier
        .fillMaxSize()
        .mascotCardSurface(isLight = isLight, gradientsEnabled = gradientsEnabled)

    when (size) {
        HomeWidgetSize.COMPACT -> {
            BoxWithConstraints(modifier = surfaceModifier) {
                val narrow = maxWidth < 170.dp

                PixelMascotCompanion(
                    paletteKind = mascotPalette,
                    mood = MascotMood.IDLE,
                    animated = isAnimated,
                    widthDp = if (narrow) 30.dp else 34.dp,
                    showShadow = false,
                    gazeOverrideX = -0.22f,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 11.dp, end = if (narrow) 10.dp else 12.dp),
                )

                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = if (narrow) 10.dp else 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (narrow) 10.dp else 12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = if (narrow) 56.dp else 60.dp, height = 58.dp)
                            .clip(SHAPE_14)
                            .background(orangeHeaderBrush),
                    ) {
                        PixelCalendarPegs(
                            pegColor = MascotWidgetPalette.CreamInk,
                            holeColor = pegHoleColor,
                            modifier = Modifier.align(Alignment.TopCenter),
                        )
                        PixelBlockText(
                            text = todayStr,
                            color = MascotWidgetPalette.CreamInk,
                            unitDp = if (narrow) 2.95.dp else 3.25.dp,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(top = 6.dp),
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            PixelBlockText(
                                text = shortDay,
                                color = primaryInk,
                                unitDp = if (narrow) 1.4.dp else 1.55.dp,
                            )
                            if (isWeekend) {
                                PixelSparkle(color = MascotWidgetPalette.SignalOrange, sizeDp = 8.dp)
                            }
                        }
                        PixelBlockText(
                            text = shortMonth,
                            color = mutedInk,
                            unitDp = if (narrow) 1.15.dp else 1.25.dp,
                        )
                        val todayMon0 = (dayOfWeekIndex + 6) % 7
                        val futureStroke = if (isLight) {
                            MascotWidgetPalette.EspressoInk.copy(alpha = 0.22f)
                        } else {
                            MascotWidgetPalette.CreamInk.copy(alpha = 0.22f)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(2.5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            for (i in 0 until 7) {
                                val isToday = i == todayMon0
                                val isPast = i < todayMon0
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(if (isToday) 6.dp else 5.dp)
                                        .then(
                                            when {
                                                isToday -> Modifier.background(MascotWidgetPalette.SignalOrange)
                                                isPast -> Modifier.background(wellColor)
                                                else -> Modifier.border(1.dp, futureStroke)
                                            },
                                        ),
                                )
                            }
                        }
                    }
                }
            }
        }

        HomeWidgetSize.SQUARE -> {
            BoxWithConstraints(modifier = surfaceModifier) {
                val tight = maxWidth < 168.dp
                val headerH = if (tight) 38.dp else 42.dp

                Column(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(headerH)
                            .background(orangeHeaderBrush),
                    ) {
                        PixelCalendarPegs(
                            pegColor = MascotWidgetPalette.CreamInk.copy(alpha = 0.92f),
                            holeColor = pegHoleColor,
                            modifier = Modifier.align(Alignment.TopCenter),
                        )
                        PixelBlockText(
                            text = shortMonth,
                            color = MascotWidgetPalette.CreamInk,
                            unitDp = if (tight) 1.55.dp else 1.75.dp,
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .padding(start = if (tight) 12.dp else 14.dp, top = 4.dp),
                        )
                        PixelMascotCompanion(
                            paletteKind = MascotPaletteKind.BRAND,
                            mood = MascotMood.IDLE,
                            animated = isAnimated,
                            widthDp = if (tight) 28.dp else 32.dp,
                            showShadow = false,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(end = if (tight) 12.dp else 14.dp, top = 4.dp),
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(horizontal = if (tight) 12.dp else 14.dp, vertical = if (tight) 10.dp else 12.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PixelBlockText(
                                text = todayStr,
                                color = primaryInk,
                                unitDp = if (tight) 4.8.dp else 5.4.dp,
                            )
                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    if (isWeekend) {
                                        PixelSparkle(color = MascotWidgetPalette.SignalOrange, sizeDp = 9.dp)
                                    }
                                    PixelBlockText(
                                        text = shortDay,
                                        color = MascotWidgetPalette.SignalOrange,
                                        unitDp = if (tight) 1.4.dp else 1.55.dp,
                                    )
                                }
                                PixelMiniText(
                                    text = "$year",
                                    color = mutedInk,
                                    unitDp = 1.2.dp,
                                )
                                PixelMiniText(
                                    text = "$today/$daysInMonth",
                                    color = mutedInk.copy(alpha = 0.78f),
                                    unitDp = 1.15.dp,
                                )
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            PixelSegmentRail(
                                segments = 8,
                                filledFraction = monthFrac,
                                activeColor = MascotWidgetPalette.SignalOrange,
                                inactiveColor = wellColor,
                                heightDp = 3.5.dp,
                                gapDp = 2.5.dp,
                            )
                            PixelWeekdayStrip(
                                todayIndexSun0 = dayOfWeekIndex,
                                isLight = isLight,
                                cellSize = if (tight) 17.dp else 19.dp,
                                pixelUnitDp = if (tight) 1.25.dp else 1.4.dp,
                            )
                        }
                    }
                }
            }
        }

        HomeWidgetSize.WIDE -> {
            val totalCells = firstDayMon0 + daysInMonth
            val weekRows = ((totalCells + 6) / 7).coerceIn(4, 6)

            Row(
                modifier = surfaceModifier.padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier
                        .weight(0.41f)
                        .fillMaxHeight()
                        .clip(SHAPE_16)
                        .background(wellColor),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(36.dp)
                            .background(orangeHeaderBrush),
                    ) {
                        PixelCalendarPegs(
                            pegColor = MascotWidgetPalette.CreamInk.copy(alpha = 0.92f),
                            holeColor = pegHoleColor,
                            modifier = Modifier.align(Alignment.TopCenter),
                        )
                        PixelBlockText(
                            text = shortMonth,
                            color = MascotWidgetPalette.CreamInk,
                            unitDp = 1.4.dp,
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .padding(start = 10.dp, top = 4.dp),
                        )
                        PixelMascotCompanion(
                            paletteKind = MascotPaletteKind.BRAND,
                            mood = MascotMood.IDLE,
                            animated = isAnimated,
                            widthDp = 26.dp,
                            showShadow = false,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(end = 9.dp, top = 4.dp),
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        PixelBlockText(
                            text = todayStr,
                            color = primaryInk,
                            unitDp = 4.2.dp,
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    if (isWeekend) {
                                        PixelSparkle(color = MascotWidgetPalette.SignalOrange, sizeDp = 7.dp)
                                    }
                                    PixelBlockText(
                                        text = shortDay,
                                        color = MascotWidgetPalette.SignalOrange,
                                        unitDp = 1.25.dp,
                                    )
                                }
                                PixelMiniText(
                                    text = "$today/$daysInMonth",
                                    color = mutedInk,
                                    unitDp = 1.15.dp,
                                )
                            }
                            PixelSegmentRail(
                                segments = 8,
                                filledFraction = monthFrac,
                                activeColor = MascotWidgetPalette.SignalOrange,
                                inactiveColor = if (isLight) Color(0xFFDCDDDE) else Color(0xFF32323B),
                                heightDp = 3.5.dp,
                                gapDp = 2.5.dp,
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(0.59f)
                        .fillMaxHeight()
                        .padding(vertical = 2.dp, horizontal = 2.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        WEEKDAY_LABELS.forEachIndexed { idx, letter ->
                            val isWkndCol = idx >= 5
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.Center,
                            ) {
                                PixelMiniText(
                                    text = letter,
                                    color = if (isWkndCol) MascotWidgetPalette.SignalOrange else mutedInk,
                                    unitDp = 1.2.dp,
                                )
                            }
                        }
                    }

                    for (week in 0 until weekRows) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            for (dow in 0 until 7) {
                                val cellIndex = week * 7 + dow
                                val dayNum = cellIndex - firstDayMon0 + 1
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (dayNum in 1..daysInMonth) {
                                        val isToday = dayNum == today
                                        val isPast = dayNum < today
                                        val cellInk = when {
                                            isToday -> MascotWidgetPalette.CreamInk
                                            isPast -> mutedInk.copy(alpha = 0.50f)
                                            else -> primaryInk
                                        }
                                        Box(
                                            modifier = Modifier
                                                .then(
                                                    if (isToday) {
                                                        Modifier
                                                            .size(width = 21.dp, height = 16.dp)
                                                            .clip(SHAPE_4)
                                                            .background(MascotWidgetPalette.SignalOrange)
                                                    } else {
                                                        Modifier
                                                    },
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            PixelMiniText(
                                                text = "$dayNum",
                                                color = cellInk,
                                                unitDp = 1.15.dp,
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

// =================================================================================================
// Single-Sheet Widgets Picker — All Widgets & Sizes in One Sheet (Tap to Add OR Hold & Drag to Home)
// =================================================================================================

private data class DraggingWidgetGhost(
    val type: HomeWidgetType,
    val size: HomeWidgetSize,
    val originRootOffset: Offset,
    val widthPx: Float,
    val heightPx: Float,
    val dragDelta: Offset,
)

/**
 * Unified single-sheet Widgets picker showing Clock, Ad shield, and Calendar across all sizes
 * (Square, Compact, Wide) with zero tab switching. Tap any widget to add it immediately, or
 * press-and-hold to lift and drag it smoothly onto the Home screen.
 */
@Composable
fun WidgetsSheet(
    visible: Boolean,
    activeFolderName: String,
    widgetGradientsEnabled: Boolean = true,
    onAddWidget: (HomeWidgetType, HomeWidgetSize) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = Cohra.colors
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    var activeGhost by remember { mutableStateOf<DraggingWidgetGhost?>(null) }

    LaunchedEffect(visible) {
        if (!visible) activeGhost = null
    }

    val sheetGhostAlpha by animateFloatAsState(
        targetValue = if (activeGhost != null) 0.08f else 1f,
        animationSpec = com.cohra.browser.ui.motion.MotionTokens.fadeInSpec(130),
        label = "widgets_sheet_drag_fade",
    )

    Box(modifier = Modifier.fillMaxSize()) {
        CohraBottomSheet(
            visible = visible,
            onDismiss = onDismiss,
            modifier = Modifier.graphicsLayer { alpha = sheetGhostAlpha },
        ) {
            CompositionLocalProvider(
                LocalHomeVisible provides visible,
                LocalWidgetGradientsEnabled provides widgetGradientsEnabled,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 620.dp),
                ) {
                    // Unified sticky header matching Settings / Extensions / Filter Lists
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        BasicText(
                            text = "Widgets",
                            style = CohraType.Heading.copy(color = colors.textDefault),
                        )
                        BasicText(
                            text = "Tap or drag to $activeFolderName",
                            style = CohraType.Caption.copy(color = colors.textMuted),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(CohraMetrics.HairlineThin)
                            .background(colors.borderDefault),
                    )

                    val scrollState = rememberScrollState()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(scrollState, enabled = activeGhost == null)
                            .padding(horizontal = 4.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        val sections = remember {
                            listOf(
                                "Clock" to HomeWidgetType.CLOCK,
                                "Ad shield" to HomeWidgetType.AD_BLOCK_STATS,
                                "Calendar" to HomeWidgetType.CALENDAR,
                            )
                        }

                        sections.forEach { (sectionTitle, widgetType) ->
                            WidgetShowcaseSection(
                                title = sectionTitle,
                                type = widgetType,
                                onTapPick = { sz ->
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onAddWidget(widgetType, sz)
                                    onDismiss()
                                },
                                onDragStart = { sz, origin, wPx, hPx ->
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    activeGhost = DraggingWidgetGhost(
                                        type = widgetType,
                                        size = sz,
                                        originRootOffset = origin,
                                        widthPx = wPx,
                                        heightPx = hPx,
                                        dragDelta = Offset.Zero,
                                    )
                                },
                                onDragBy = { delta ->
                                    activeGhost = activeGhost?.let { g ->
                                        g.copy(dragDelta = g.dragDelta + delta)
                                    }
                                },
                                onDragEnd = {
                                    val g = activeGhost
                                    activeGhost = null
                                    if (g != null) {
                                        val movedPx = kotlin.math.sqrt(
                                            g.dragDelta.x * g.dragDelta.x + g.dragDelta.y * g.dragDelta.y,
                                        )
                                        val dropThresholdPx = with(density) { 28.dp.toPx() }
                                        if (movedPx >= dropThresholdPx) {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onAddWidget(g.type, g.size)
                                            onDismiss()
                                        }
                                    }
                                },
                                onDragCancel = {
                                    activeGhost = null
                                },
                            )
                        }
                    }
                }
            }
        }

        // Floating dragged widget ghost over the visible Home screen
        val ghost = activeGhost
        if (ghost != null) {
            val ghostW = with(density) { ghost.widthPx.toDp() }
            val ghostH = with(density) { ghost.heightPx.toDp() }
            CompositionLocalProvider(
                LocalHomeVisible provides true,
                LocalWidgetGradientsEnabled provides widgetGradientsEnabled,
            ) {
                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                x = (ghost.originRootOffset.x + ghost.dragDelta.x).roundToInt(),
                                y = (ghost.originRootOffset.y + ghost.dragDelta.y).roundToInt(),
                            )
                        }
                        .size(width = ghostW, height = ghostH)
                        .graphicsLayer {
                            scaleX = 1.04f
                            scaleY = 1.04f
                            shadowElevation = 18.dp.toPx()
                            shape = SHAPE_WIDGET_CARD
                            clip = true
                        }
                        .background(colors.bgCard)
                        .border(1.5.dp, colors.brand500, SHAPE_WIDGET_CARD),
                ) {
                    when (ghost.type) {
                        HomeWidgetType.CLOCK -> DigitalClockWidgetContent(size = ghost.size)
                        HomeWidgetType.AD_BLOCK_STATS -> AdBlockStatsWidgetContent(size = ghost.size)
                        HomeWidgetType.CALENDAR -> CalendarWidgetContent(size = ghost.size)
                    }
                }
            }
        }
    }
}

@Composable
private fun WidgetShowcaseSection(
    title: String,
    type: HomeWidgetType,
    onTapPick: (HomeWidgetSize) -> Unit,
    onDragStart: (HomeWidgetSize, Offset, Float, Float) -> Unit,
    onDragBy: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
) {
    val colors = Cohra.colors
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BasicText(
            text = title.uppercase(Locale.getDefault()),
            style = CohraType.Caption.copy(
                color = colors.textMuted,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.7.sp,
            ),
            modifier = Modifier.padding(horizontal = 2.dp),
        )

        // Row 1: Square (left) + Compact (right, vertically centered)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WidgetDraggablePreviewTile(
                type = type,
                size = HomeWidgetSize.SQUARE,
                modifier = Modifier
                    .weight(1f)
                    .height(166.dp),
                onTap = { onTapPick(HomeWidgetSize.SQUARE) },
                onDragStart = { origin, w, h -> onDragStart(HomeWidgetSize.SQUARE, origin, w, h) },
                onDragBy = onDragBy,
                onDragEnd = onDragEnd,
                onDragCancel = onDragCancel,
            )
            WidgetDraggablePreviewTile(
                type = type,
                size = HomeWidgetSize.COMPACT,
                modifier = Modifier
                    .weight(1f)
                    .height(88.dp),
                onTap = { onTapPick(HomeWidgetSize.COMPACT) },
                onDragStart = { origin, w, h -> onDragStart(HomeWidgetSize.COMPACT, origin, w, h) },
                onDragBy = onDragBy,
                onDragEnd = onDragEnd,
                onDragCancel = onDragCancel,
            )
        }

        // Row 2: Wide full-width showcase
        WidgetDraggablePreviewTile(
            type = type,
            size = HomeWidgetSize.WIDE,
            modifier = Modifier
                .fillMaxWidth()
                .height(152.dp),
            onTap = { onTapPick(HomeWidgetSize.WIDE) },
            onDragStart = { origin, w, h -> onDragStart(HomeWidgetSize.WIDE, origin, w, h) },
            onDragBy = onDragBy,
            onDragEnd = onDragEnd,
            onDragCancel = onDragCancel,
        )
    }
}

@Composable
private fun WidgetDraggablePreviewTile(
    type: HomeWidgetType,
    size: HomeWidgetSize,
    modifier: Modifier,
    onTap: () -> Unit,
    onDragStart: (Offset, Float, Float) -> Unit,
    onDragBy: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
) {
    val colors = Cohra.colors
    val interaction = remember { MutableInteractionSource() }
    var rootOrigin by remember { mutableStateOf(Offset.Zero) }
    var tileW by remember { mutableFloatStateOf(0f) }
    var tileH by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                rootOrigin = coords.positionInRoot()
                tileW = coords.size.width.toFloat()
                tileH = coords.size.height.toFloat()
            }
            .cohraPress(interaction, targetScale = 0.96f)
            .clip(SHAPE_WIDGET_CARD)
            .background(colors.bgCard)
            .border(CohraMetrics.HairlineThin, colors.borderDefault, SHAPE_WIDGET_CARD)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onTap,
            )
            .pointerInput(type, size) {
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        onDragStart(rootOrigin, tileW, tileH)
                    },
                    onDragEnd = onDragEnd,
                    onDragCancel = onDragCancel,
                    onDrag = { change, dragAmount ->
                        change.consume()
                        onDragBy(dragAmount)
                    },
                )
            },
    ) {
        val baseDensity = LocalDensity.current
        val widgetDensity = remember(baseDensity) {
            androidx.compose.ui.unit.Density(
                density = baseDensity.density,
                fontScale = baseDensity.fontScale.coerceAtMost(1.05f),
            )
        }
        androidx.compose.runtime.CompositionLocalProvider(LocalDensity provides widgetDensity) {
            when (type) {
                HomeWidgetType.CLOCK -> DigitalClockWidgetContent(size = size)
                HomeWidgetType.AD_BLOCK_STATS -> AdBlockStatsWidgetContent(size = size)
                HomeWidgetType.CALENDAR -> CalendarWidgetContent(size = size)
            }
        }
    }
}
