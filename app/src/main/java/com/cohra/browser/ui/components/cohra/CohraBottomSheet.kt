package com.cohra.browser.ui.components.cohra

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.cohra.browser.ui.components.CohraIcon
import com.cohra.browser.ui.motion.MotionTokens
import com.cohra.browser.ui.theme.Cohra
import com.cohra.browser.ui.theme.CohraMetrics
import com.cohra.browser.ui.theme.CohraRadii
import com.cohra.browser.ui.theme.CohraType
import com.cohra.browser.ui.theme.LocalCohraReducedMotion
import kotlinx.coroutines.launch

/**
 * Unified, instant, zero-jitter bottom sheet container (native max display refresh rate):
 * - Direct synchronous 1:1 draw-phase drag tracking (zero per-frame coroutine launches or recompositions).
 * - Centered 36.dp × 4.dp drag handle pill (`textDefault` at 22% alpha) in a full-width 30.dp drag target.
 * - Continuous [NestedScrollConnection] handoff from scrollable lists into sheet drag.
 * - Logarithmic upward rubber-band overscroll (`-overscroll / (1 + overscroll / 180)`).
 * - Dismiss on `dragOffset > sheetHeight * 0.35f` OR downward fling `> 900.dp/s`, passing
 *   release velocity into [MotionTokens.SheetDismissSpring].
 * - Instant [BackHandler] dismiss (no predictive-back scrub jitter) and non-swallowing exit scrim.
 */
@Composable
fun GestureBottomSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    scrollable: Boolean = false,
    handleBack: Boolean = true,
    contentPaddingHorizontal: Dp = 12.dp,
    contentPaddingBottom: Dp = 14.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = Cohra.colors
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val reducedMotion = LocalCohraReducedMotion.current
    val scope = rememberCoroutineScope()
    val latestOnDismiss by rememberUpdatedState(onDismiss)

    val flingDismissVelocityPx = with(density) { MotionTokens.SHEET_DISMISS_VELOCITY_DP_PER_SEC.dp.toPx() }
    val fallbackHeightPx = with(density) { 520.dp.toPx() }

    var keepMounted by remember { mutableStateOf(visible) }
    var sheetHeightPx by remember { mutableFloatStateOf(0f) }
    var isDismissing by remember { mutableStateOf(false) }
    var crossedDismissDetent by remember { mutableStateOf(false) }

    // Synchronous raw drag state for 1:1 zero-jitter tracking on 90/120/144Hz displays.
    var isDragging by remember { mutableStateOf(false) }
    var rawDragY by remember { mutableFloatStateOf(0f) }
    var rawOverscrollUp by remember { mutableFloatStateOf(0f) }

    // 0f = fully open, positive = dragged/dismissed downward, negative = rubber-band upward overscroll.
    val sheetOffsetY = remember { Animatable(if (visible) 0f else fallbackHeightPx) }

    fun effectiveSheetHeight(): Float = if (sheetHeightPx > 1f) sheetHeightPx else fallbackHeightPx

    fun triggerDismissWithVelocity(velocityY: Float = 0f) {
        if (isDismissing) return
        isDismissing = true
        val startY = if (isDragging) rawDragY else sheetOffsetY.value
        isDragging = false
        rawOverscrollUp = 0f
        crossedDismissDetent = false
        scope.launch {
            sheetOffsetY.snapTo(startY)
            val target = effectiveSheetHeight()
            if (reducedMotion) {
                sheetOffsetY.snapTo(target)
            } else {
                sheetOffsetY.animateTo(
                    targetValue = target,
                    animationSpec = MotionTokens.SheetDismissSpring,
                    initialVelocity = velocityY.coerceAtLeast(0f),
                )
            }
            latestOnDismiss()
        }
    }

    fun settleOrDismiss(releaseVelocityY: Float) {
        val currentY = if (isDragging) rawDragY else sheetOffsetY.value
        val h = effectiveSheetHeight()
        val shouldDismiss = currentY > h * MotionTokens.SHEET_DISMISS_FRACTION ||
            (releaseVelocityY > flingDismissVelocityPx && currentY > 12f)
        rawOverscrollUp = 0f
        crossedDismissDetent = false
        if (shouldDismiss) {
            triggerDismissWithVelocity(releaseVelocityY)
        } else {
            isDragging = false
            scope.launch {
                sheetOffsetY.snapTo(currentY)
                if (reducedMotion) {
                    sheetOffsetY.snapTo(0f)
                } else {
                    sheetOffsetY.animateTo(
                        targetValue = 0f,
                        animationSpec = MotionTokens.SwipeCancelSpring,
                        initialVelocity = releaseVelocityY,
                    )
                }
            }
        }
    }

    LaunchedEffect(visible, reducedMotion) {
        if (visible) {
            isDismissing = false
            isDragging = false
            rawDragY = 0f
            rawOverscrollUp = 0f
            crossedDismissDetent = false
            if (!keepMounted) {
                keepMounted = true
                val startY = effectiveSheetHeight()
                sheetOffsetY.snapTo(if (reducedMotion) 0f else startY)
            }
            if (reducedMotion) {
                sheetOffsetY.snapTo(0f)
            } else {
                sheetOffsetY.animateTo(0f, MotionTokens.SheetOpenSpring)
            }
        } else if (keepMounted) {
            isDismissing = true
            isDragging = false
            val target = effectiveSheetHeight()
            if (reducedMotion) {
                sheetOffsetY.snapTo(target)
            } else if (sheetOffsetY.value < target - 1f) {
                sheetOffsetY.animateTo(target, MotionTokens.SheetDismissSpring)
            }
            isDismissing = false
            keepMounted = false
        }
    }

    BackHandler(enabled = handleBack && visible && !isDismissing) {
        triggerDismissWithVelocity(0f)
    }

    if (!keepMounted) return

    val nestedScrollConnection = remember(density, reducedMotion) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (isDismissing || source != NestedScrollSource.UserInput) return Offset.Zero
                val dy = available.y
                val currentY = if (isDragging) rawDragY else sheetOffsetY.value
                if (dy < 0f && currentY > 0f) {
                    if (!isDragging) scope.launch { sheetOffsetY.stop() }
                    isDragging = true
                    val nextY = (currentY + dy).coerceAtLeast(0f)
                    val consumedY = nextY - currentY
                    rawDragY = nextY
                    val threshold = effectiveSheetHeight() * MotionTokens.SHEET_DISMISS_FRACTION
                    if (crossedDismissDetent && nextY < threshold * 0.92f) {
                        crossedDismissDetent = false
                    }
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (isDismissing || source != NestedScrollSource.UserInput) return Offset.Zero
                val dy = available.y
                if (dy > 0f) {
                    val baseY = if (isDragging) rawDragY else sheetOffsetY.value
                    if (!isDragging) scope.launch { sheetOffsetY.stop() }
                    isDragging = true
                    rawOverscrollUp = 0f
                    val nextY = (baseY + dy).coerceAtLeast(0f)
                    rawDragY = nextY
                    val threshold = effectiveSheetHeight() * MotionTokens.SHEET_DISMISS_FRACTION
                    if (!crossedDismissDetent && nextY >= threshold) {
                        crossedDismissDetent = true
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    return Offset(0f, dy)
                } else if (dy < 0f && consumed.y == 0f && (if (isDragging) rawDragY else sheetOffsetY.value) <= 0f) {
                    if (!isDragging) scope.launch { sheetOffsetY.stop() }
                    isDragging = true
                    rawOverscrollUp += -dy
                    rawDragY = MotionTokens.rubberBandUpward(rawOverscrollUp, density.density)
                    return Offset(0f, dy)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (isDismissing) return Velocity.Zero
                val currentY = if (isDragging) rawDragY else sheetOffsetY.value
                if (isDragging || currentY != 0f) {
                    settleOrDismiss(available.y)
                    return available
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (isDismissing) return Velocity.Zero
                val currentY = if (isDragging) rawDragY else sheetOffsetY.value
                if (isDragging || currentY != 0f) {
                    settleOrDismiss(available.y)
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    val sheetShape = remember {
        RoundedCornerShape(
            topStart = CohraRadii.SheetTop,
            topEnd = CohraRadii.SheetTop,
            bottomStart = 0.dp,
            bottomEnd = 0.dp,
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Dimmed backdrop: alpha computed purely in graphicsLayer; touch disabled immediately when dismissing.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val h = if (sheetHeightPx > 1f) sheetHeightPx else fallbackHeightPx
                    val currentY = if (isDragging) rawDragY else sheetOffsetY.value
                    val offsetFrac = (currentY / h).coerceIn(0f, 1f)
                    alpha = (1f - offsetFrac).coerceIn(0f, 1f)
                }
                .background(colors.backdropScrim)
                .then(
                    if (visible && !isDismissing) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { triggerDismissWithVelocity(0f) },
                        )
                    } else {
                        Modifier
                    },
                ),
        )

        val sheetHorizontalSafe = WindowInsets.displayCutout
            .only(WindowInsetsSides.Horizontal)
            .union(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(sheetHorizontalSafe)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .onSizeChanged { size ->
                    if (size.height > 0) {
                        sheetHeightPx = size.height.toFloat()
                    }
                }
                .nestedScroll(nestedScrollConnection)
                .graphicsLayer {
                    translationY = if (isDragging) rawDragY else sheetOffsetY.value
                }
                .clip(sheetShape)
                .background(colors.bgMenu)
                .border(CohraMetrics.Hairline, colors.borderDefault, sheetShape)
                .navigationBarsPadding()
                .padding(
                    start = contentPaddingHorizontal,
                    end = contentPaddingHorizontal,
                    bottom = contentPaddingBottom,
                )
                .testTag("cohra_bottom_sheet"),
        ) {
            // Unified 30.dp full-width drag target with centered 36.dp × 4.dp pill (textDefault @ 22% alpha).
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(visible, isDismissing) {
                        if (!visible || isDismissing) return@pointerInput
                        val vt = VelocityTracker()
                        detectVerticalDragGestures(
                            onDragStart = {
                                vt.resetTracking()
                                scope.launch { sheetOffsetY.stop() }
                                rawDragY = sheetOffsetY.value
                                rawOverscrollUp = 0f
                                isDragging = true
                            },
                            onDragEnd = {
                                settleOrDismiss(vt.calculateVelocity().y)
                            },
                            onDragCancel = {
                                val y = rawDragY
                                isDragging = false
                                rawOverscrollUp = 0f
                                crossedDismissDetent = false
                                scope.launch {
                                    sheetOffsetY.snapTo(y)
                                    if (reducedMotion) {
                                        sheetOffsetY.snapTo(0f)
                                    } else {
                                        sheetOffsetY.animateTo(0f, MotionTokens.SwipeCancelSpring)
                                    }
                                }
                            },
                            onVerticalDrag = { change, amt ->
                                change.consume()
                                vt.addPosition(change.uptimeMillis, change.position)
                                if (rawDragY > 0f || amt > 0f) {
                                    rawOverscrollUp = 0f
                                    val nextY = (rawDragY + amt).coerceAtLeast(0f)
                                    rawDragY = nextY
                                    val threshold = effectiveSheetHeight() * MotionTokens.SHEET_DISMISS_FRACTION
                                    if (!crossedDismissDetent && nextY >= threshold) {
                                        crossedDismissDetent = true
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    } else if (crossedDismissDetent && nextY < threshold * 0.92f) {
                                        crossedDismissDetent = false
                                    }
                                } else {
                                    rawOverscrollUp += -amt
                                    rawDragY = MotionTokens.rubberBandUpward(rawOverscrollUp, density.density)
                                }
                            },
                        )
                    },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(30.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(36.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(colors.textDefault.copy(alpha = 0.22f)),
                    )
                }
                if (title != null) {
                    BasicText(
                        text = title,
                        style = CohraType.Title.copy(
                            color = colors.textSubtle,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 8.dp),
                    )
                }
            }

            CompositionLocalProvider(LocalOverscrollFactory provides null) {
                if (scrollable) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 540.dp)
                            .verticalScroll(rememberScrollState()),
                        content = content,
                    )
                } else {
                    content()
                }
            }
        }
    }
}

/**
 * Primary Cohra bottom sheet entry point delegating to the unified [GestureBottomSheet].
 */
@Composable
fun CohraBottomSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    scrollable: Boolean = false,
    handleBack: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    GestureBottomSheet(
        visible = visible,
        onDismiss = onDismiss,
        modifier = modifier,
        title = title,
        scrollable = scrollable,
        handleBack = handleBack,
        content = content,
    )
}

/**
 * Sheet row built with PixelIcons glyph + label using TactileButton feel.
 */
@Composable
fun CohraSheetRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailingText: String? = null,
    destructive: Boolean = false,
) {
    val colors = Cohra.colors
    val fg = if (destructive) colors.danger else colors.textDefault
    TactileButton(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                contentDescription = if (trailingText != null) "$label, $trailingText" else label
            },
        variant = TactileButtonVariant.Ghost,
        size = TactileButtonSize.Large,
        horizontalPadding = 10.dp,
    ) { _ ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 42.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CohraIcon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(18.dp),
            )
            BasicText(
                text = label,
                style = CohraType.Body.copy(
                    color = fg,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (trailingText != null) {
                BasicText(
                    text = trailingText,
                    style = CohraType.Caption.copy(color = colors.textMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 128.dp),
                )
            }
        }
    }
}
