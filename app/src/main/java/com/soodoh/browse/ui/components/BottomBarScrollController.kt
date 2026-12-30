package com.soodoh.browse.ui.components

import android.animation.ValueAnimator
import android.os.Handler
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
    private val mainHandler = Handler(Looper.getMainLooper())
    private val settleRunnable = Runnable {
        if (!pullLocked && !drivenByFallbackGesture && fractionState.floatValue in 0.001f..0.999f) {
            snapFromCurrentPosition()
        }
    }
    private var lastScrollY: Int = 0
    private var lastDy: Int = 0
    private var hasSeenScrollOffset: Boolean = false
    private var isFlung: Boolean = false
    private var drivenByFallbackGesture: Boolean = false
    private var pullLocked: Boolean = false
    private var fallbackAccumPx: Float = 0f
    private var targetSnap: Float = 0f

    // Smooth, fluid ease-out matching natural browser bottom-bar motion (no harsh snap/jitter).
    private val snapInterpolator = PathInterpolator(0.22f, 1.0f, 0.36f, 1.0f)

    fun setPullLocked(locked: Boolean) {
        pullLocked = locked
        if (locked) {
            mainHandler.removeCallbacks(settleRunnable)
            isFlung = false
            drivenByFallbackGesture = false
            fallbackAccumPx = 0f
            if (targetSnap != 0f || fractionState.floatValue > 0.001f) {
                animateTo(0f)
            }
        }
    }

    /**
     * Driven directly by Chromium's `GestureStateListener.onScrollOffsetOrExtentChanged`
     * with `RootScrollOffsetUpdateFrequency.ALL_UPDATES`.
     */
    fun onCompositorScroll(
        scrollY: Int,
        maxScrollY: Int,
        isDraggingOrFlinging: Boolean,
    ) {
        if (pullLocked) return
        val safeTravel = travelPx.coerceAtLeast(1f)
        val clampedMax = maxScrollY.coerceAtLeast(0)

        // Short / non-scrollable root document (common on Shorts / Reels / TikTok inner scrollers).
        // When fallback touch tracking is already hiding/managing the bar, ignore root (0,0) events
        // emitted when the feed switches URLs between items!
        if (clampedMax < (safeTravel * 0.6f).toInt()) {
            if (!drivenByFallbackGesture) {
                mainHandler.removeCallbacks(settleRunnable)
                lastScrollY = scrollY.coerceAtLeast(0)
                lastDy = 0
                hasSeenScrollOffset = false
                if (targetSnap != 0f || fractionState.floatValue > 0.001f) animateTo(0f)
            }
            return
        }

        // Top deadzone: never flicker or nudge the bottom bar from top-edge overscroll bounce.
        if (scrollY <= 32) {
            if (drivenByFallbackGesture) return
            mainHandler.removeCallbacks(settleRunnable)
            lastScrollY = scrollY.coerceAtLeast(0)
            lastDy = 0
            hasSeenScrollOffset = true
            if (targetSnap != 0f || fractionState.floatValue > 0.001f) animateTo(0f)
            return
        }

        if (drivenByFallbackGesture) {
            drivenByFallbackGesture = false
            lastScrollY = scrollY
            lastDy = 0
            hasSeenScrollOffset = true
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
            mainHandler.removeCallbacks(settleRunnable)
            if (dy > 4) animateTo(1f)
            else if (dy < -4) animateTo(0f)
            return
        }

        // Continuous 1:1 finger tracking (direct draw-phase float update, zero coroutine overhead).
        if (isDraggingOrFlinging || fractionState.floatValue in 0.001f..0.999f || abs(dy) >= 2) {
            val next = (fractionState.floatValue + dy / safeTravel).coerceIn(0f, 1f)
            snapTo(next)
            if (next in 0.001f..0.999f) {
                scheduleSettleCheck()
            } else {
                mainHandler.removeCallbacks(settleRunnable)
            }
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
        if (pullLocked) return
        if (drivenByFallbackGesture && scrollY <= 16) return
        if (maxScrollY < (travelPx * 0.6f).toInt()) return
        if (scrollY <= 32) {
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
        mainHandler.removeCallbacks(settleRunnable)
        if (pullLocked) return
        // Inner-container SPAs (YouTube Shorts, Instagram Reels, TikTok) fire root onScrollEnded(0, 0)
        // right after a swipe-up flick. Never let that snap the hidden bar back up!
        if (drivenByFallbackGesture) return
        if (scrollY <= 16 || maxScrollY < (travelPx * 0.6f).toInt()) {
            animateTo(0f)
            return
        }
        snapFromCurrentPosition()
    }

    /**
     * Fluid gesture-based bottom-bar control for inner-`div` / `overflow: auto` / `scroll-snap` SPAs
     * where Chromium's root document `maxVerticalScroll` is ~0.
     * Accumulates gesture direction and smoothly animates hide/show instead of jittering per frame.
     * `dyPx > 0` means finger moved up (hide bar); `dyPx < 0` means finger moved down (show bar).
     */
    fun onFallbackDrag(dyPx: Int) {
        if (pullLocked || abs(dyPx) < 2) return
        // Already fully shown and pulling down, or already hidden and pushing up: do nothing (prevents PTR flicker!).
        if (dyPx < 0 && fractionState.floatValue <= 0.001f && targetSnap <= 0.001f) return
        if (dyPx > 0 && fractionState.floatValue >= 0.999f && targetSnap >= 0.999f) return
        mainHandler.removeCallbacks(settleRunnable)
        drivenByFallbackGesture = true
        lastDy = dyPx
        fallbackAccumPx += dyPx
        val commitThreshold = (travelPx * 0.36f).coerceAtLeast(36f)
        if (fallbackAccumPx >= commitThreshold && targetSnap != 1f) {
            fallbackAccumPx = 0f
            animateTo(1f)
        } else if (fallbackAccumPx <= -commitThreshold && targetSnap != 0f) {
            fallbackAccumPx = 0f
            animateTo(0f)
        }
    }

    /**
     * Fluid snap on `ACTION_UP`/`ACTION_CANCEL` for inner-`div` SPAs.
     * `yVelocityPxPerSec < 0` means finger flicked up (hide bar); `> 0` means flicked down (show bar).
     */
    fun onFallbackDragEnd(yVelocityPxPerSec: Float) {
        if (pullLocked) {
            fallbackAccumPx = 0f
            return
        }
        val accum = fallbackAccumPx
        fallbackAccumPx = 0f
        // Never latch fallback mode when the bar is already completely shown and user swiped/released downward.
        if (yVelocityPxPerSec >= 0f && fractionState.floatValue <= 0.001f && targetSnap <= 0.001f && accum <= 24f) {
            return
        }
        drivenByFallbackGesture = true
        when {
            yVelocityPxPerSec <= -minFlingVelocityPx * 0.7f -> animateTo(1f)
            yVelocityPxPerSec >= minFlingVelocityPx * 0.7f -> animateTo(0f)
            accum > 24f -> animateTo(1f)
            accum < -24f -> animateTo(0f)
            else -> snapFromCurrentPosition()
        }
    }

    private fun snapFromCurrentPosition() {
        val current = fractionState.floatValue
        val nextTarget = when {
            lastDy > 2 && current >= 0.12f -> 1f
            lastDy < -2 && current <= 0.88f -> 0f
            current >= 0.5f -> 1f
            else -> 0f
        }
        animateTo(nextTarget)
    }

    fun show() {
        mainHandler.removeCallbacks(settleRunnable)
        isFlung = false
        drivenByFallbackGesture = false
        fallbackAccumPx = 0f
        animateTo(0f)
    }

    fun reset() {
        mainHandler.removeCallbacks(settleRunnable)
        isFlung = false
        drivenByFallbackGesture = false
        pullLocked = false
        fallbackAccumPx = 0f
        lastScrollY = 0
        lastDy = 0
        hasSeenScrollOffset = false
        animateTo(0f)
    }

    fun cancel() {
        mainHandler.removeCallbacks(settleRunnable)
        animator?.cancel()
        animator = null
    }

    private fun scheduleSettleCheck() {
        mainHandler.removeCallbacks(settleRunnable)
        mainHandler.postDelayed(settleRunnable, 160L)
    }

    private fun snapTo(value: Float) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { snapTo(value) }
            return
        }
        animator?.cancel()
        animator = null
        targetSnap = value
        if (fractionState.floatValue != value) {
            fractionState.floatValue = value
        }
    }

    private fun animateTo(target: Float) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { animateTo(target) }
            return
        }
        mainHandler.removeCallbacks(settleRunnable)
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
        // Smooth, fluid distance-scaled duration (200 ms micro-settle up to 310 ms full slide).
        val durationMs = (distance * 310f).toLong().coerceIn(200L, 310L)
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
