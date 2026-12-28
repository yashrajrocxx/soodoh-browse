package com.soodoh.browse.ui.components

import android.animation.ValueAnimator
import android.os.Looper
import android.view.animation.PathInterpolator
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableFloatStateOf
import kotlin.math.abs

/**
 * Native 60/90/120 Hz bottom-bar scroll controller using a continuous
 * `0f..1f` `hideFraction`:
 *  - `0f` = bottom bar fully visible above the navigation bar
 *  - `1f` = bottom bar fully translated off the bottom edge
 *
 * Uses Android's VSYNC-locked [ValueAnimator] (zero coroutine / `MonotonicFrameClock` dependency,
 * zero per-frame allocations) paired with a Compose [mutableFloatStateOf] read strictly inside
 * `graphicsLayer { ... }` (draw-phase only, zero recompositions).
 */
@Stable
class BottomBarScrollController(
    private val travelPx: Float,
    private val minFlingVelocityPx: Float,
) {
    private val fractionState = mutableFloatStateOf(0f)

    /** Continuous `0f` (shown) .. `1f` (hidden) progress. Read in draw phase (`graphicsLayer`). */
    val hideFraction: Float
        get() = fractionState.floatValue

    private var animator: ValueAnimator? = null
    private var lastScrollY: Int = 0
    private var lastDy: Int = 0
    private var hasSeenScrollOffset: Boolean = false
    private var isFlung: Boolean = false
    private var drivenByFallbackGesture: Boolean = false
    private var targetSnap: Float = 0f

    // Crisp fast-out deceleration matching native native bottom-bar snap motion.
    private val snapInterpolator = PathInterpolator(0.22f, 1.0f, 0.36f, 1.0f)

    /**
     * Driven directly by Chromium's `GestureStateListener.onScrollOffsetOrExtentChanged`
     * with `RootScrollOffsetUpdateFrequency.ALL_UPDATES`.
     */
    fun onCompositorScroll(
        scrollY: Int,
        maxScrollY: Int,
        isDraggingOrFlinging: Boolean,
    ) {
        val safeTravel = travelPx.coerceAtLeast(1f)
        val clampedMax = maxScrollY.coerceAtLeast(0)

        // Short / non-scrollable root document (common on Shorts / Reels / TikTok inner scrollers).
        // When fallback touch tracking is already hiding/managing the bar, ignore root (0,0) events
        // emitted when the feed switches URLs between items!
        if (clampedMax < (safeTravel * 0.6f).toInt()) {
            if (!drivenByFallbackGesture) {
                lastScrollY = scrollY.coerceAtLeast(0)
                lastDy = 0
                hasSeenScrollOffset = false
                if (targetSnap != 0f || fractionState.floatValue > 0f) animateTo(0f)
            }
            return
        }
        drivenByFallbackGesture = false

        // At top of page: always reveal cleanly.
        if (scrollY <= 8) {
            lastScrollY = scrollY.coerceAtLeast(0)
            lastDy = 0
            hasSeenScrollOffset = true
            if (targetSnap != 0f || fractionState.floatValue > 0f) animateTo(0f)
            return
        }

        if (!hasSeenScrollOffset) {
            hasSeenScrollOffset = true
            lastScrollY = scrollY
            return
        }

        val dy = scrollY - lastScrollY
        lastScrollY = scrollY
        if (dy == 0) return

        // Ignore bottom overscroll bounce jitter near the end of document.
        if (scrollY >= clampedMax - 2 && dy > 0) return

        lastDy = dy

        // During a fling, snap immediately in the fling direction on fling.
        if (isFlung) {
            if (dy > 4) animateTo(1f)
            else if (dy < -4) animateTo(0f)
            return
        }

        // Continuous 1:1 finger tracking (direct draw-phase float update, zero coroutine overhead).
        if (isDraggingOrFlinging || fractionState.floatValue in 0.001f..0.999f || abs(dy) >= 2) {
            val next = (fractionState.floatValue + dy / safeTravel).coerceIn(0f, 1f)
            snapTo(next)
        }
    }

    /** Called by Chromium's `GestureStateListener.onScrollStarted`. */
    fun onCompositorScrollStarted(scrollY: Int) {
        isFlung = false
        lastScrollY = scrollY
        hasSeenScrollOffset = true
    }

    /** Called by Chromium's `GestureStateListener.onFlingStartGesture`. */
    fun onCompositorFlingStart(scrollY: Int, maxScrollY: Int) {
        if (maxScrollY < (travelPx * 0.6f).toInt()) return
        if (scrollY <= 8) {
            animateTo(0f)
            return
        }
        isFlung = true
        when {
            lastDy > 2 -> animateTo(1f)
            lastDy < -2 -> animateTo(0f)
            else -> snapFromCurrentPosition()
        }
    }

    /** Called by Chromium's `GestureStateListener.onScrollEnded` / `onFlingEndGesture`. */
    fun onCompositorScrollEnded(scrollY: Int, maxScrollY: Int) {
        isFlung = false
        if (scrollY <= 16 || maxScrollY < (travelPx * 0.6f).toInt()) {
            animateTo(0f)
            return
        }
        snapFromCurrentPosition()
    }

    /**
     * Fallback 1:1 finger tracking strictly for inner-`div` / `overflow: auto` SPAs
     * where Chromium's root document `maxVerticalScroll` is ~0.
     * `dyPx > 0` means finger moved up (scrolling content down → hide bar).
     */
    fun onFallbackDrag(dyPx: Int) {
        if (dyPx == 0) return
        drivenByFallbackGesture = true
        val safeTravel = travelPx.coerceAtLeast(1f)
        lastDy = dyPx
        snapTo((fractionState.floatValue + dyPx / safeTravel).coerceIn(0f, 1f))
    }

    /**
     * Fallback snap on `ACTION_UP`/`ACTION_CANCEL` for inner-`div` SPAs.
     * `yVelocityPxPerSec < 0` means finger flicked up (scrolling down → hide bar).
     */
    fun onFallbackDragEnd(yVelocityPxPerSec: Float) {
        drivenByFallbackGesture = true
        if (abs(yVelocityPxPerSec) >= minFlingVelocityPx) {
            animateTo(if (yVelocityPxPerSec < 0f) 1f else 0f)
        } else {
            snapFromCurrentPosition()
        }
    }

    private fun snapFromCurrentPosition() {
        val current = fractionState.floatValue
        val nextTarget = when {
            lastDy > 4 && current >= 0.16f -> 1f
            lastDy < -4 && current <= 0.84f -> 0f
            current >= 0.5f -> 1f
            else -> 0f
        }
        animateTo(nextTarget)
    }

    fun show() {
        isFlung = false
        drivenByFallbackGesture = false
        animateTo(0f)
    }

    fun reset() {
        isFlung = false
        drivenByFallbackGesture = false
        lastScrollY = 0
        lastDy = 0
        hasSeenScrollOffset = false
        animateTo(0f)
    }

    fun cancel() {
        animator?.cancel()
        animator = null
    }

    private fun snapTo(value: Float) {
        if (Looper.myLooper() != Looper.getMainLooper()) return
        animator?.cancel()
        animator = null
        targetSnap = value
        if (fractionState.floatValue != value) {
            fractionState.floatValue = value
        }
    }

    private fun animateTo(target: Float) {
        if (Looper.myLooper() != Looper.getMainLooper()) return
        val start = fractionState.floatValue
        val distance = abs(target - start)
        if (distance < 0.002f) {
            animator?.cancel()
            animator = null
            targetSnap = target
            fractionState.floatValue = target
            return
        }
        if (targetSnap == target && animator?.isRunning == true) return

        animator?.cancel()
        targetSnap = target
        // Speedy distance-scaled duration: 95 ms for tiny snaps, up to 185 ms for full slide.
        val durationMs = (distance * 185f).toLong().coerceIn(95L, 185L)
        animator = ValueAnimator.ofFloat(start, target).apply {
            duration = durationMs
            interpolator = snapInterpolator
            addUpdateListener { anim ->
                fractionState.floatValue = anim.animatedValue as Float
            }
            start()
        }
    }
}
