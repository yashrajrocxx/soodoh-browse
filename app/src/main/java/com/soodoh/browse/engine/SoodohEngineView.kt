package com.soodoh.browse.engine

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import kotlin.math.abs

/**
 * Hardware-accelerated host view for a [SoodohTabSession].
 * Embeds Cefrium's [com.cefrium.CefriumSurfaceContainer] cleanly in XML or Compose `AndroidView`.
 *
 * Root scrolling is observed directly from Chromium's compositor (`GestureStateListener` in
 * [SoodohTabSession]). This view's passive `dispatchTouchEvent` observer serves strictly as a
 * 1:1 finger-tracking + `VelocityTracker` fallback for inner-`div` (`overflow: auto`) SPAs where
 * the root document has no scroll range. It never intercepts or delays Chromium's touch pipeline.
 */
class SoodohEngineView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    private var attachedSession: SoodohTabSession? = null
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var lastY = 0f
    private var trackingVerticalDrag = false
    private var rejectedAsHorizontal = false
    private var velocityTracker: VelocityTracker? = null

    /** Called during fallback drag on non-root-scrollable SPAs (+dy = finger up / scroll down). */
    var onFallbackDrag: ((dyPx: Int) -> Unit)? = null

    /** Called on gesture end/cancel during fallback drag with vertical velocity (px/s). */
    var onFallbackDragEnd: ((yVelocityPxPerSec: Float) -> Unit)? = null

    fun attach(session: SoodohTabSession) {
        val prev = attachedSession
        if (prev != null && prev !== session) {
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

        val act = findActivity(context) ?: return
        val b = session.ensureBrowser(act)
        val container = b.surfaceContainer

        if (container.parent !== this) {
            (container.parent as? ViewGroup)?.removeView(container)
            removeAllViews()
            addView(container, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }

        if (!sameSession) {
            b.setPageVisible(true)
            b.resumeMedia()
        }
    }

    fun detach() {
        releaseVelocityTracker()
        attachedSession?.let { session ->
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
        val dragListener = onFallbackDrag
        val endListener = onFallbackDragEnd
        val session = attachedSession
        if (dragListener != null && endListener != null && session != null) {
            if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
                session.ensureScrollObserver()
                session.compositorMovedThisGesture = false
            }
            val useFallback = !session.isRootScrollable() && !session.compositorMovedThisGesture
            if (useFallback) {
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        releaseVelocityTracker()
                        velocityTracker = VelocityTracker.obtain().also { it.addMovement(ev) }
                        downX = ev.rawX
                        downY = ev.rawY
                        lastY = ev.rawY
                        trackingVerticalDrag = false
                        rejectedAsHorizontal = false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        velocityTracker?.addMovement(ev)
                        if (ev.pointerCount == 1 && !rejectedAsHorizontal) {
                            val dx = abs(ev.rawX - downX)
                            val cumulativeY = downY - ev.rawY
                            val dyRaw = lastY - ev.rawY
                            if (!trackingVerticalDrag) {
                                val absCumY = abs(cumulativeY)
                                if (dx > touchSlop && dx > absCumY * 1.15f) {
                                    rejectedAsHorizontal = true
                                } else if (absCumY > touchSlop) {
                                    trackingVerticalDrag = true
                                    dragListener.invoke(cumulativeY.toInt())
                                }
                            } else if (dyRaw != 0f) {
                                dragListener.invoke(dyRaw.toInt())
                            }
                            lastY = ev.rawY
                        }
                    }
                    MotionEvent.ACTION_POINTER_DOWN -> {
                        trackingVerticalDrag = false
                        rejectedAsHorizontal = true
                        releaseVelocityTracker()
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        if (trackingVerticalDrag) {
                            velocityTracker?.let { vt ->
                                vt.addMovement(ev)
                                vt.computeCurrentVelocity(1000)
                                endListener.invoke(vt.yVelocity)
                            } ?: endListener.invoke(0f)
                        }
                        trackingVerticalDrag = false
                        rejectedAsHorizontal = false
                        releaseVelocityTracker()
                    }
                }
            } else if (velocityTracker != null) {
                releaseVelocityTracker()
                trackingVerticalDrag = false
                rejectedAsHorizontal = false
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun releaseVelocityTracker() {
        velocityTracker?.recycle()
        velocityTracker = null
    }

    private tailrec fun findActivity(ctx: Context?): Activity? = when (ctx) {
        is Activity -> ctx
        is ContextWrapper -> findActivity(ctx.baseContext)
        else -> null
    }
}
