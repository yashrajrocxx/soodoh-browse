package com.soodoh.browse.ui.motion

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
import com.soodoh.browse.ui.theme.LocalSoodohReducedMotion

/**
 * Motion tokens for soodoh-browse Jetpack Compose UI.
 * TactileButton presses scale cleanly to 0.97f.
 */
object SoodohMotion {
    const val PRESS_SCALE = 0.97f

    /** Single shared press-and-hold delay used consistently across tabs, Speed Dial, and folders. */
    const val HOLD_GESTURE_DELAY_MS = 260L

    /** Balanced, fluid sheet, panel, and layout spring. */
    fun <T> smoothSpring(): SpringSpec<T> = spring(
        dampingRatio = 0.86f,
        stiffness = 300f,
    )

    /** Crisp button, tab indicator, and focus reveal spring. */
    fun <T> snappySpring(): SpringSpec<T> = spring(
        dampingRatio = 0.88f,
        stiffness = 560f,
    )

    /** Smooth deceleration curve for bottom sheets and drawers. */
    val SheetEasing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

    fun <T> sheetEase(durationMillis: Int = 300): TweenSpec<T> = tween(
        durationMillis = durationMillis,
        easing = SheetEasing,
    )

    /** Tactile press down (0.97f) and spring release. */
    fun <T> press(): SpringSpec<T> = spring(
        dampingRatio = 1.0f,
        stiffness = 2200f,
    )

    fun <T> release(): SpringSpec<T> = spring(
        dampingRatio = 0.78f,
        stiffness = 620f,
    )

    /** Tab switcher cards and panel switch transitions. */
    val TabPanelEnter: EnterTransition =
        fadeIn(snappySpring()) + scaleIn(smoothSpring(), initialScale = 0.97f)
    val TabPanelExit: ExitTransition =
        fadeOut(tween(120, easing = SheetEasing)) + scaleOut(tween(120), targetScale = 0.98f)

    /** Search suggestions and collapsible section transitions. */
    val ExpandEnter: EnterTransition =
        fadeIn(tween(150, easing = SheetEasing)) + expandVertically(snappySpring())
    val ExpandExit: ExitTransition =
        fadeOut(tween(110, easing = SheetEasing)) + shrinkVertically(snappySpring())

    /** Modal and dialog transitions. */
    val ModalEnter: EnterTransition =
        fadeIn(tween(160, easing = SheetEasing)) + scaleIn(smoothSpring(), initialScale = 0.95f)
    val ModalExit: ExitTransition =
        fadeOut(tween(120, easing = SheetEasing)) + scaleOut(tween(120), targetScale = 0.96f)

    /** Dimmed modal and sheet backdrop transitions. */
    val BackdropEnter: EnterTransition = fadeIn(tween(180, easing = SheetEasing))
    val BackdropExit: ExitTransition = fadeOut(tween(150, easing = SheetEasing))

    /** Sheet slide motion. */
    val SheetEnter: EnterTransition = slideInVertically(sheetEase(300)) { it }
    val SheetExit: ExitTransition = slideOutVertically(sheetEase(220)) { it }

    /**
     * Reduced-motion-aware transitions adapted from OpenUI references:
     * - Normal motion: tight, critically damped spring (no sloppy overshoot) synced with IME arrival.
     * - Reduced motion: crisp opacity crossfade with zero vertical/horizontal travel or bounce.
     */
    fun sheetEnter(reducedMotion: Boolean): EnterTransition = if (reducedMotion) {
        fadeIn(tween(90))
    } else {
        fadeIn(tween(130, easing = SheetEasing)) +
            slideInVertically(spring(dampingRatio = 0.90f, stiffness = 460f)) { it }
    }

    fun sheetExit(reducedMotion: Boolean): ExitTransition = if (reducedMotion) {
        fadeOut(tween(75))
    } else {
        fadeOut(tween(120, easing = SheetEasing)) +
            slideOutVertically(sheetEase(190)) { it }
    }

    fun backdropEnter(reducedMotion: Boolean): EnterTransition = if (reducedMotion) {
        fadeIn(tween(80))
    } else {
        BackdropEnter
    }

    fun backdropExit(reducedMotion: Boolean): ExitTransition = if (reducedMotion) {
        fadeOut(tween(75))
    } else {
        BackdropExit
    }

    fun bottomBarEnter(reducedMotion: Boolean): EnterTransition = if (reducedMotion) {
        fadeIn(tween(90))
    } else {
        fadeIn(tween(150, easing = SheetEasing)) +
            slideInVertically(smoothSpring()) { it }
    }

    fun bottomBarExit(reducedMotion: Boolean): ExitTransition = if (reducedMotion) {
        fadeOut(tween(75))
    } else {
        fadeOut(tween(120, easing = SheetEasing)) +
            slideOutVertically(sheetEase(180)) { it }
    }

    fun settleFloat(reducedMotion: Boolean): AnimationSpec<Float> = if (reducedMotion) {
        snap()
    } else {
        spring(dampingRatio = 0.90f, stiffness = 560f)
    }

    fun <T> smooth(): SpringSpec<T> = smoothSpring()
    fun <T> snappy(): SpringSpec<T> = snappySpring()
    fun <T> bouncy(): SpringSpec<T> = spring(dampingRatio = 0.72f, stiffness = 440f)

    val SmoothFloat: SpringSpec<Float> = smoothSpring()
    val SnappyFloat: SpringSpec<Float> = snappySpring()
    val BouncyFloat: SpringSpec<Float> = bouncy()
    val SmoothDp: SpringSpec<Dp> = smoothSpring()
    val SnappyDp: SpringSpec<Dp> = snappySpring()
    val SmoothOffset: SpringSpec<IntOffset> = smoothSpring()
    val SnappyOffset: SpringSpec<IntOffset> = snappySpring()
}

/**
 * Draw-phase tactile press scale (0.97f on press).
 * Respects system reduced-motion preference by disabling scale travel when animator scale is 0.
 */
fun Modifier.soodohPress(
    interactionSource: InteractionSource,
    targetScale: Float = SoodohMotion.PRESS_SCALE,
): Modifier = composed {
    val reducedMotion = LocalSoodohReducedMotion.current
    if (reducedMotion) return@composed this
    val pressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (pressed) targetScale else 1f,
        animationSpec = if (pressed) SoodohMotion.press() else SoodohMotion.release(),
        label = "soodoh_press",
    )
    this.graphicsLayer {
        val s = scaleState.value
        scaleX = s
        scaleY = s
    }
}
