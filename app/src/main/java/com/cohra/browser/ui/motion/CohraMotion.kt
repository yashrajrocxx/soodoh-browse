package com.cohra.browser.ui.motion

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.cohra.browser.ui.theme.LocalCohraReducedMotion

/**
 * Centralized 120Hz iOS-grade physical motion tokens.
 *
 * Rules:
 * - Spatial motion (translation, scale, sheet height/offset) uses springs exclusively.
 * - Tweens are reserved strictly for pure opacity/color fades (120–180 ms).
 */
object MotionTokens {
    const val PRESS_SCALE = 0.97f
    const val PARENT_PARALLAX_FRACTION = 0.28f
    const val PARENT_SCRIM_MAX_ALPHA = 0.30f
    const val SHEET_DISMISS_FRACTION = 0.35f
    const val SHEET_DISMISS_VELOCITY_DP_PER_SEC = 900f
    const val SHEET_RUBBER_BAND_RESISTANCE = 180f

    /** Crisp, zero-wobble spring for hierarchical screen push/pop and nested navigation. */
    val PushPopSpring: SpringSpec<Float> = spring(
        dampingRatio = 1.0f,
        stiffness = 760f,
    )

    /** Instant, fluid settle for modal bottom sheet presentation (pixel-space threshold avoids invisible tail). */
    val SheetOpenSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.96f,
        stiffness = 860f,
        visibilityThreshold = 1.5f,
    )

    /** Fast, clean exit spring for bottom sheet dismissal (accepts release fling velocity). */
    val SheetDismissSpring: SpringSpec<Float> = spring(
        dampingRatio = 1.0f,
        stiffness = 1050f,
        visibilityThreshold = 1.5f,
    )

    /** Tactile 0.97f press scale spring on interactive cards and pills. */
    val PressScaleSpring: SpringSpec<Float> = spring(
        dampingRatio = 1.0f,
        stiffness = 1800f,
    )

    /** Responsive recovery spring when a swipe-back or sheet drag is canceled. */
    val SwipeCancelSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.94f,
        stiffness = 920f,
        visibilityThreshold = 1.5f,
    )

    fun <T> pushPopSpring(): SpringSpec<T> = spring(dampingRatio = 1.0f, stiffness = 820f)
    fun <T> sheetOpenSpring(): SpringSpec<T> = spring(dampingRatio = 0.96f, stiffness = 860f)
    fun <T> sheetDismissSpring(): SpringSpec<T> = spring(dampingRatio = 1.0f, stiffness = 1050f)
    fun <T> pressScaleSpring(): SpringSpec<T> = spring(dampingRatio = 1.0f, stiffness = 1800f)
    fun <T> swipeCancelSpring(): SpringSpec<T> = spring(dampingRatio = 0.94f, stiffness = 920f)

    /** Opacity/color fade-only tweens (120–180 ms). */
    fun <T> fadeInSpec(durationMillis: Int = 150): TweenSpec<T> = tween(durationMillis = durationMillis)
    fun <T> fadeOutSpec(durationMillis: Int = 120): TweenSpec<T> = tween(durationMillis = durationMillis)

    fun floatSpec(reducedMotion: Boolean, springSpec: SpringSpec<Float>): AnimationSpec<Float> =
        if (reducedMotion) snap() else springSpec

    /** Logarithmic rubber-band upward overscroll curve: `-overscroll / (1 + overscroll / 180)`. */
    fun rubberBandUpward(overscrollPx: Float, density: Float): Float {
        if (overscrollPx <= 0f) return 0f
        val resistancePx = SHEET_RUBBER_BAND_RESISTANCE * density
        return -overscrollPx / (1f + overscrollPx / resistancePx)
    }
}

/**
 * Production 120Hz motion facade for Cohra Jetpack Compose UI.
 * Backed by [MotionTokens] springs for all spatial motion and 120–180 ms tweens for pure fades.
 */
object CohraMotion {
    const val PRESS_SCALE = MotionTokens.PRESS_SCALE

    /** Single shared press-and-hold delay used consistently across tabs, Speed Dial, and folders. */
    const val HOLD_GESTURE_DELAY_MS = 260L

    /** Critically damped fluid spring for panels, sheets, and layout transitions. */
    fun <T> smoothSpring(): SpringSpec<T> = MotionTokens.pushPopSpring()

    /** Crisp critically damped spring for buttons, tab indicators, and immediate controls. */
    fun <T> snappySpring(): SpringSpec<T> = spring(
        dampingRatio = 1.0f,
        stiffness = 780f,
    )

    val SheetEasing = CubicBezierEasing(0.20f, 0.0f, 0.0f, 1.0f)

    /** Pure opacity/color fade spec (120–180 ms). Do NOT use for spatial translation/scale. */
    fun <T> fadeEase(durationMillis: Int = 150): TweenSpec<T> = tween(
        durationMillis = durationMillis.coerceIn(120, 180),
        easing = SheetEasing,
    )

    /** Tactile press down (0.97f) and release using [MotionTokens.PressScaleSpring]. */
    fun <T> press(): SpringSpec<T> = MotionTokens.pressScaleSpring()
    fun <T> release(): SpringSpec<T> = MotionTokens.pressScaleSpring()

    /** Tab switcher cards and panel switch transitions (matching v0.6-beta crisp scale+fade). */
    val TabPanelEnter: EnterTransition =
        fadeIn(snappySpring()) + scaleIn(smoothSpring(), initialScale = 0.97f)
    val TabPanelExit: ExitTransition =
        fadeOut(tween(120, easing = SheetEasing)) + scaleOut(tween(120), targetScale = 0.98f)

    /** Search suggestions and collapsible section transitions — spring spatial + fade. */
    val ExpandEnter: EnterTransition =
        fadeIn(MotionTokens.fadeInSpec(130)) +
            expandVertically(MotionTokens.pushPopSpring<IntSize>())
    val ExpandExit: ExitTransition =
        fadeOut(MotionTokens.fadeOutSpec(120)) +
            shrinkVertically(MotionTokens.sheetDismissSpring<IntSize>())

    /** Modal and dialog transitions — spring scale + crisp opacity fade. */
    val ModalEnter: EnterTransition =
        fadeIn(MotionTokens.fadeInSpec(140)) +
            scaleIn(MotionTokens.sheetOpenSpring(), initialScale = 0.97f)
    val ModalExit: ExitTransition =
        fadeOut(MotionTokens.fadeOutSpec(120))

    /** Dimmed modal and sheet backdrop transitions — pure opacity fades. */
    val BackdropEnter: EnterTransition = fadeIn(MotionTokens.fadeInSpec(150))
    val BackdropExit: ExitTransition = fadeOut(MotionTokens.fadeOutSpec(120))

    /** Sheet slide motion — spring-driven spatial travel. */
    val SheetEnter: EnterTransition = slideInVertically(MotionTokens.sheetOpenSpring()) { it }
    val SheetExit: ExitTransition = slideOutVertically(MotionTokens.sheetDismissSpring()) { it }

    fun sheetEnter(reducedMotion: Boolean): EnterTransition = if (reducedMotion) {
        fadeIn(snap())
    } else {
        slideInVertically(MotionTokens.sheetOpenSpring()) { it }
    }

    fun sheetExit(reducedMotion: Boolean): ExitTransition = if (reducedMotion) {
        fadeOut(snap())
    } else {
        slideOutVertically(MotionTokens.sheetDismissSpring()) { it }
    }

    fun backdropEnter(reducedMotion: Boolean): EnterTransition = if (reducedMotion) {
        fadeIn(snap())
    } else {
        BackdropEnter
    }

    fun backdropExit(reducedMotion: Boolean): ExitTransition = if (reducedMotion) {
        fadeOut(snap())
    } else {
        BackdropExit
    }

    fun bottomBarEnter(reducedMotion: Boolean): EnterTransition = if (reducedMotion) {
        fadeIn(snap())
    } else {
        fadeIn(MotionTokens.fadeInSpec(120)) +
            slideInVertically(MotionTokens.sheetOpenSpring()) { it }
    }

    fun bottomBarExit(reducedMotion: Boolean): ExitTransition = if (reducedMotion) {
        fadeOut(snap())
    } else {
        fadeOut(MotionTokens.fadeOutSpec(120)) +
            slideOutVertically(MotionTokens.sheetDismissSpring()) { it }
    }

    fun settleFloat(reducedMotion: Boolean): AnimationSpec<Float> =
        MotionTokens.floatSpec(reducedMotion, MotionTokens.SwipeCancelSpring)

    fun <T> smooth(): SpringSpec<T> = smoothSpring()
    fun <T> snappy(): SpringSpec<T> = snappySpring()
    fun <T> bouncy(): SpringSpec<T> = MotionTokens.sheetOpenSpring()

    val SmoothFloat: SpringSpec<Float> = smoothSpring()
    val SnappyFloat: SpringSpec<Float> = snappySpring()
    val BouncyFloat: SpringSpec<Float> = bouncy()
    val SmoothDp: SpringSpec<Dp> = smoothSpring()
    val SnappyDp: SpringSpec<Dp> = snappySpring()
    val SmoothOffset: SpringSpec<IntOffset> = smoothSpring()
    val SnappyOffset: SpringSpec<IntOffset> = snappySpring()
}

/**
 * Draw-phase tactile press scale (0.97f on press) using [MotionTokens.PressScaleSpring].
 * Respects system reduced-motion preference by disabling scale travel when animator scale is 0.
 */
fun Modifier.cohraPress(
    interactionSource: InteractionSource,
    targetScale: Float = MotionTokens.PRESS_SCALE,
): Modifier = composed {
    val reducedMotion = LocalCohraReducedMotion.current
    if (reducedMotion) return@composed this
    val pressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (pressed) targetScale else 1f,
        animationSpec = MotionTokens.PressScaleSpring,
        label = "cohra_press",
    )
    this.graphicsLayer {
        val s = scaleState.value
        scaleX = s
        scaleY = s
    }
}
