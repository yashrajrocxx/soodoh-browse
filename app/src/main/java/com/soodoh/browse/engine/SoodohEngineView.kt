package com.soodoh.browse.engine

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.SurfaceView
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.tanh

/**
 * Hardware-accelerated host view for a [SoodohTabSession].
 * Embeds Cefrium's [com.cefrium.CefriumSurfaceContainer] cleanly in XML or Compose `AndroidView`.
 *
 * Two passive, non-blocking gesture observers run alongside Chromium's touch pipeline:
 *  1. **Universal Top-Edge Pull-to-Refresh:** Activates whenever the user pulls straight down
 *     from the top boundary (`currentScrollYPx() <= 12`) OR whenever Chromium fires
 *     `OverscrollRefreshHandler.start(PULL_TO_REFRESH)`. Works mid-load, after load, and on
 *     every site with zero async-IPC cutoff, deliberate `88.dp` arming threshold, haptic tick,
 *     slide-back cancel, and reliable reload on `ACTION_UP`.
 *  2. **Hybrid Bottom-Bar Swipe Tracking:** Drives the floating bottom bar on inner-`div` /
 *     JS-carousel SPAs (Reels, YouTube Shorts, YouTube Mix playlists, etc.) whenever Chromium's
 *     root document scroll offset doesn't move.
 */
class SoodohEngineView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    private var attachedSession: SoodohTabSession? = null
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val density = context.resources.displayMetrics.density
    private val pullTriggerPx = 88f * density
    private val pullVisualMaxPx = 116f * density
    private val topEdgeTolerancePx = 32
    // Matches BottomBarScrollController's travelPx * 0.6f threshold (~53.dp).
    private val minRootScrollPx = (53f * density).toInt()

    private var downX = 0f
    private var downY = 0f
    private var lastY = 0f
    private var pointerDownNow = false
    private var trackingVerticalDrag = false
    private var rejectedAsHorizontal = false
    private var gestureOnRootScrollable = false
    private var velocityTracker: VelocityTracker? = null

    private var pullEligible = false
    private var ptrActive = false
    private var ptrTriggeredThisGesture = false
    private var ptrAnchorY = 0f
    private var ptrArmed = false
    private var lastReportedPullP = 0f
    private var lastReportedPullArmed = false

    /** Called during fallback drag on inner-container SPAs (+dy = finger up / scroll down). */
    var onFallbackDrag: ((dyPx: Int) -> Unit)? = null

    /** Called on gesture end/cancel during fallback drag with vertical velocity (px/s). */
    var onFallbackDragEnd: ((yVelocityPxPerSec: Float) -> Unit)? = null

    /** Called during a pull-to-refresh gesture with `0f..1f` damped progress and `armed` state. */
    var onPullProgress: ((progress: Float, armed: Boolean) -> Unit)? = null

    /** Called when finger lifts or gesture cancels (`shouldRefresh = true` only past `88.dp`). */
    var onPullRelease: ((shouldRefresh: Boolean) -> Unit)? = null

    /** Optional check so swipe-down reveals a hidden bottom bar before arming pull-to-refresh. */
    var isBottomBarHidden: (() -> Boolean)? = null

    /** Locks/unlocks the bottom bar during an active top-edge pull-to-refresh gesture. */
    var onPullLocked: ((Boolean) -> Unit)? = null

    fun attach(session: SoodohTabSession, overlayMode: Boolean = false) {
        val prev = attachedSession
        if (prev != null && prev !== session) {
            prev.onNativePullStarted = null
            prev.onNativePullReset = null
            prev.markBackgrounded()
            prev.browser?.let { oldBrowser ->
                runCatching {
                    oldBrowser.setPageVisible(false)
                    if (!runCatching { oldBrowser.isPlayingAudio }.getOrDefault(false)) {
                        oldBrowser.suspendMedia()
                    }
                }
            }
        }
        val sameSession = prev === session && session.hasLiveBrowser()
        attachedSession = session
        SoodohEngine.markActive(session)

        session.onNativePullStarted = {
            // Only honor native pull start when this gesture is actually eligible (never fight hidden bottom bar or jump anchor).
            if (pointerDownNow && pullEligible && !session.state.value.isFullscreen && !rejectedAsHorizontal && !ptrActive) {
                ptrActive = true
                ptrTriggeredThisGesture = true
                ptrAnchorY = lastY
                ptrArmed = false
                trackingVerticalDrag = false
                onPullLocked?.invoke(true)
            }
        }
        session.onNativePullReset = {
            if (!pointerDownNow && ptrActive) {
                cancelPull(notify = true)
            }
        }

        val act = findActivity(context) ?: return
        val b = session.ensureBrowser(act)
        val container = b.surfaceContainer

        if (container.parent !== this) {
            (container.parent as? ViewGroup)?.removeView(container)
            removeAllViews()
            addView(container, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }
        if (overlayMode) {
            applyMediaOverlayZOrder(container)
        }

        if (!sameSession) {
            b.setPageVisible(true)
            b.resumeMedia()
        }
    }

    fun detach() {
        cancelPull(notify = true)
        releaseVelocityTracker()
        attachedSession?.let { session ->
            session.onNativePullStarted = null
            session.onNativePullReset = null
            session.markBackgrounded()
            session.browser?.let { b ->
                runCatching {
                    b.setPageVisible(false)
                    if (!runCatching { b.isPlayingAudio }.getOrDefault(false)) {
                        b.suspendMedia()
                    }
                }
            }
        }
        attachedSession = null
        removeAllViews()
        SoodohEngine.scheduleIdleHibernationSweep()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val session = attachedSession
        if (session != null && !session.state.value.isFullscreen) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    pointerDownNow = true
                    session.ensureScrollObserver()
                    val curY = session.currentScrollYPx()
                    session.touchDownScrollYPx = curY
                    session.compositorMovedThisGesture = false
                    releaseVelocityTracker()
                    velocityTracker = VelocityTracker.obtain().also { it.addMovement(ev) }
                    downX = ev.rawX
                    downY = ev.rawY
                    lastY = ev.rawY
                    trackingVerticalDrag = false
                    rejectedAsHorizontal = false
                    ptrActive = false
                    ptrTriggeredThisGesture = false
                    ptrArmed = false
                    ptrAnchorY = downY
                    val barHidden = isBottomBarHidden?.invoke() == true
                    if (!session.hasScrollObserver()) {
                        session.ensureScrollObserver()
                    }
                    gestureOnRootScrollable = session.hasScrollObserver() && session.isRootScrollable(minRootScrollPx)
                    // Allow top-edge pull-to-refresh only when the bottom bar isn't currently hidden
                    // (so swipe-down on Shorts/Reels reveals the bottom bar cleanly instead of refreshing!).
                    pullEligible = curY <= topEdgeTolerancePx && !barHidden
                }

                MotionEvent.ACTION_MOVE -> {
                    velocityTracker?.addMovement(ev)
                    val prevY = lastY
                    lastY = ev.rawY
                    if (ev.pointerCount == 1 && !rejectedAsHorizontal) {
                        val dx = abs(ev.rawX - downX)
                        val dyRaw = prevY - ev.rawY
                        val totalDownFromStart = ev.rawY - downY

                        if (!gestureOnRootScrollable && session.currentMaxScrollYPx() >= minRootScrollPx && session.compositorMovedThisGesture) {
                            gestureOnRootScrollable = true
                            trackingVerticalDrag = false
                        }

                        // Start top-edge pull-to-refresh immediately on deliberate downward drag (no gap for fallback drag to steal).
                        if (!ptrActive &&
                            pullEligible &&
                            !session.compositorMovedThisGesture &&
                            session.currentScrollYPx() <= topEdgeTolerancePx &&
                            totalDownFromStart > touchSlop * 1.2f &&
                            totalDownFromStart > dx * 1.25f
                        ) {
                            ptrActive = true
                            ptrTriggeredThisGesture = true
                            ptrAnchorY = downY + touchSlop * 1.2f
                            ptrArmed = false
                            trackingVerticalDrag = false
                            onPullLocked?.invoke(true)
                        }

                        if (ptrActive) {
                            val pullFromAnchor = ev.rawY - ptrAnchorY
                            if (pullFromAnchor <= 0f) {
                                if (ptrArmed) ptrArmed = false
                                if (lastReportedPullP > 0f || lastReportedPullArmed) {
                                    lastReportedPullP = 0f
                                    lastReportedPullArmed = false
                                    onPullProgress?.invoke(0f, false)
                                }
                            } else {
                                val progress = tanh((pullFromAnchor / pullVisualMaxPx).toDouble())
                                    .toFloat()
                                    .coerceIn(0f, 1f)
                                val nowArmed = pullFromAnchor >= pullTriggerPx
                                if (nowArmed && !ptrArmed) {
                                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                }
                                ptrArmed = nowArmed
                                if (abs(progress - lastReportedPullP) >= 0.008f || nowArmed != lastReportedPullArmed) {
                                    lastReportedPullP = progress
                                    lastReportedPullArmed = nowArmed
                                    onPullProgress?.invoke(progress, nowArmed)
                                }
                            }
                        } else if (!gestureOnRootScrollable && !(pullEligible && ev.rawY > downY)) {
                            // Hybrid bottom-bar swipe tracking strictly for non-root-scrollable SPAs (Shorts/Reels).
                            // Never runs on normal scrollable pages (eliminates IPC race and bottom-bar flicker).
                            val dragListener = onFallbackDrag
                            if (dragListener != null) {
                                if (session.compositorMovedThisGesture) {
                                    trackingVerticalDrag = false
                                    pullEligible = false
                                    releaseVelocityTracker()
                                } else {
                                    val cumulativeUpY = downY - ev.rawY
                                    if (!trackingVerticalDrag) {
                                        val absCumY = abs(cumulativeUpY)
                                        if (dx > touchSlop && dx > absCumY * 1.15f) {
                                            rejectedAsHorizontal = true
                                            pullEligible = false
                                        } else if (absCumY > touchSlop * 1.3f && absCumY > dx * 1.25f) {
                                            trackingVerticalDrag = true
                                            dragListener.invoke(cumulativeUpY.toInt())
                                        }
                                    } else if (dyRaw != 0f) {
                                        dragListener.invoke(dyRaw.toInt())
                                    }
                                }
                            }
                        }
                    }
                }

                MotionEvent.ACTION_POINTER_DOWN -> {
                    trackingVerticalDrag = false
                    rejectedAsHorizontal = true
                    pullEligible = false
                    cancelPull(notify = true)
                    releaseVelocityTracker()
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    pointerDownNow = false
                    if (ptrActive) {
                        val shouldRefresh = ev.actionMasked == MotionEvent.ACTION_UP && ptrArmed
                        ptrActive = false
                        ptrArmed = false
                        pullEligible = false
                        lastReportedPullP = 0f
                        lastReportedPullArmed = false
                        onPullRelease?.invoke(shouldRefresh)
                        onPullLocked?.invoke(false)
                        if (shouldRefresh) {
                            session.reload()
                        }
                    } else if (ptrTriggeredThisGesture) {
                        onPullLocked?.invoke(false)
                    }
                    val absTotalY = abs(downY - ev.rawY)
                    if (!gestureOnRootScrollable &&
                        !ptrTriggeredThisGesture &&
                        (trackingVerticalDrag || (!rejectedAsHorizontal && !ptrActive && absTotalY > touchSlop * 2f)) &&
                        !session.compositorMovedThisGesture
                    ) {
                        val endListener = onFallbackDragEnd
                        if (endListener != null) {
                            velocityTracker?.let { vt ->
                                vt.addMovement(ev)
                                vt.computeCurrentVelocity(1000)
                                val vel = if (abs(vt.yVelocity) > 10f) vt.yVelocity else if (ev.rawY < downY) -900f else 900f
                                endListener.invoke(vel)
                            } ?: endListener.invoke(if (ev.rawY < downY) -900f else 900f)
                        }
                    }
                    trackingVerticalDrag = false
                    rejectedAsHorizontal = false
                    gestureOnRootScrollable = false
                    pullEligible = false
                    releaseVelocityTracker()
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun cancelPull(notify: Boolean) {
        if (ptrActive || ptrArmed || lastReportedPullP > 0f) {
            ptrActive = false
            ptrArmed = false
            lastReportedPullP = 0f
            lastReportedPullArmed = false
            if (notify) {
                onPullRelease?.invoke(false)
            }
            onPullLocked?.invoke(false)
        }
    }

    private fun releaseVelocityTracker() {
        velocityTracker?.recycle()
        velocityTracker = null
    }

    private fun applyMediaOverlayZOrder(view: View) {
        if (view is SurfaceView) {
            view.setZOrderMediaOverlay(true)
        } else if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                applyMediaOverlayZOrder(view.getChildAt(i))
            }
        }
    }

    private tailrec fun findActivity(ctx: Context?): Activity? = when (ctx) {
        is Activity -> ctx
        is ContextWrapper -> findActivity(ctx.baseContext)
        else -> null
    }
}
