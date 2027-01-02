package com.cohra.browser.engine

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
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsAnimationCompat
import androidx.core.view.WindowInsetsCompat
import kotlin.math.abs
import kotlin.math.tanh

/**
 * Hardware-accelerated host view for a [CohraTabSession].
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
class CohraEngineView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    private var attachedSession: CohraTabSession? = null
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

    /**
     * When `true` (default), live IME insets shrink/grow Chromium's `WebContents` viewport
     * smoothly in lockstep with the keyboard while the `SurfaceView` stays at full height.
     * Set to `false` when a browser overlay (search/settings/sheets) owns the keyboard.
     */
    var imeInsetEnabled: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                applyCurrentImeInset()
            }
        }

    private var lastRawImeBottomPx: Int = 0
    private var lastAppliedImeBottomPx: Int = 0
    private var compositorBackdropColor: Int = android.graphics.Color.WHITE
    private var surfaceHiddenForLock: Boolean = false
    private val locationOnScreen = IntArray(2)

    /**
     * Explicitly hides/shows the underlying `SurfaceView` container so locked Private tabs
     * can NEVER punch through or flash behind Compose lock overlays.
     */
    fun setViewportHidden(hidden: Boolean) {
        if (surfaceHiddenForLock == hidden) return
        surfaceHiddenForLock = hidden
        val targetVis = if (hidden) View.INVISIBLE else View.VISIBLE
        visibility = targetVis
        for (i in 0 until childCount) {
            getChildAt(i)?.visibility = targetVis
        }
        attachedSession?.browser?.surfaceContainer?.visibility = targetVis
    }

    init {
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_YES
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            lastRawImeBottomPx = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            applyCurrentImeInset()
            insets
        }
        ViewCompat.setWindowInsetsAnimationCallback(
            this,
            object : WindowInsetsAnimationCompat.Callback(DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
                override fun onProgress(
                    insets: WindowInsetsCompat,
                    runningAnimations: MutableList<WindowInsetsAnimationCompat>,
                ): WindowInsetsCompat {
                    val hasIme = runningAnimations.any {
                        (it.typeMask and WindowInsetsCompat.Type.ime()) != 0
                    }
                    if (hasIme) {
                        lastRawImeBottomPx = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
                        applyCurrentImeInset()
                    }
                    return insets
                }

                override fun onEnd(animation: WindowInsetsAnimationCompat) {
                    if ((animation.typeMask and WindowInsetsCompat.Type.ime()) != 0) {
                        lastRawImeBottomPx = ViewCompat.getRootWindowInsets(this@CohraEngineView)
                            ?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
                        applyCurrentImeInset()
                    }
                }
            },
        )
    }

    fun setCompositorBackdropColor(argb: Int) {
        if (compositorBackdropColor == argb) return
        compositorBackdropColor = argb
        setBackgroundColor(argb)
        attachedSession?.setCompositorBackdropColor(argb)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0 && lastRawImeBottomPx > 0) {
            lastAppliedImeBottomPx = -1
            applyCurrentImeInset()
        }
    }

    /**
     * Driven directly by the Activity root window's [WindowInsetsAnimationCompat.Callback]
     * so Chromium's viewport tracks the IME smoothly at 120Hz even on devices where child
     * views inside Compose `AndroidView` drop animation progress callbacks.
     */
    internal fun updateWindowImeInset(rawImeBottomPx: Int, animationEnded: Boolean) {
        lastRawImeBottomPx = rawImeBottomPx.coerceAtLeast(0)
        applyCurrentImeInset()
        if (animationEnded && imeInsetEnabled && lastAppliedImeBottomPx > 0) {
            attachedSession?.scrollFocusedEditableNodeIntoView()
        }
    }

    private fun applyCurrentImeInset() {
        val session = attachedSession ?: return
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return
        // Skip synchronous view-tree walk and WebContents.setSize() IPC when IME is closed.
        if (lastRawImeBottomPx <= 0 && lastAppliedImeBottomPx <= 0) return
        val effectiveImePx = if (!imeInsetEnabled || lastRawImeBottomPx <= 0) {
            0
        } else {
            val rootH = rootView?.height ?: 0
            if (rootH > 0) {
                getLocationInWindow(locationOnScreen)
                val bottomGapBelowView = (rootH - (locationOnScreen[1] + h)).coerceAtLeast(0)
                (lastRawImeBottomPx - bottomGapBelowView).coerceAtLeast(0)
            } else {
                lastRawImeBottomPx
            }
        }
        if (effectiveImePx == lastAppliedImeBottomPx) return
        lastAppliedImeBottomPx = effectiveImePx
        session.applyViewportImeInset(w, h, effectiveImePx)
    }

    fun attach(session: CohraTabSession, overlayMode: Boolean = false) {
        val prev = attachedSession
        val sameSession = prev === session && session.hasLiveBrowser()
        if (sameSession && session.browser?.surfaceContainer?.parent === this) {
            return
        }
        if (prev != null && prev !== session) {
            prev.onNativePullStarted = null
            prev.onNativePullReset = null
            prev.markBackgrounded()
            prev.browser?.let { oldBrowser ->
                runCatching {
                    oldBrowser.setPageVisible(false)
                    val keepAudio = CohraPreferences.backgroundAudioEnabled.value &&
                        runCatching { oldBrowser.isPlayingAudio }.getOrDefault(false)
                    if (!keepAudio) {
                        oldBrowser.suspendMedia()
                    }
                }
            }
        }
        attachedSession = session
        CohraEngine.markActive(session)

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
        container.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_YES
        container.visibility = if (surfaceHiddenForLock) View.INVISIBLE else View.VISIBLE

        if (container.parent !== this) {
            (container.parent as? ViewGroup)?.removeView(container)
            // Swap SurfaceView immediately (matching v0.6-beta) so SurfaceFlinger never composites
            // two overlapping hardware SurfaceView layers during a tab switch.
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
        session.setCompositorBackdropColor(compositorBackdropColor)
        val curIme = ViewCompat.getRootWindowInsets(this)
            ?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
        lastAppliedImeBottomPx = 0
        if (curIme > 0) {
            lastRawImeBottomPx = curIme
            applyCurrentImeInset()
        } else {
            lastRawImeBottomPx = 0
        }
    }

    fun detach() {
        if (attachedSession == null && childCount == 0) return
        cancelPull(notify = true)
        releaseVelocityTracker()
        attachedSession?.let { session ->
            session.onNativePullStarted = null
            session.onNativePullReset = null
            session.markBackgrounded()
            session.browser?.let { b ->
                runCatching {
                    b.setPageVisible(false)
                    val keepAudio = CohraPreferences.backgroundAudioEnabled.value &&
                        runCatching { b.isPlayingAudio }.getOrDefault(false)
                    if (!keepAudio) {
                        b.suspendMedia()
                    }
                }
            }
        }
        attachedSession = null
        removeAllViews()
        CohraEngine.scheduleIdleHibernationSweep()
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

    override fun onDetachedFromWindow() {
        releaseVelocityTracker()
        super.onDetachedFromWindow()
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
