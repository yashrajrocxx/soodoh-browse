package com.soodoh.browse.engine

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.AttributeSet
import android.view.ViewGroup
import android.widget.FrameLayout

/**
 * Hardware-accelerated host view for a [SoodohTabSession].
 * Your new UI can embed this directly in XML or via Compose `AndroidView`.
 */
class SoodohEngineView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    private var attachedSession: SoodohTabSession? = null

    fun attach(session: SoodohTabSession) {
        val prev = attachedSession
        if (prev != null && prev !== session) {
            prev.markBackgrounded()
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
        attachedSession?.let { session ->
            session.markBackgrounded()
            session.browser?.let { b ->
                b.setPageVisible(false)
                if (!runCatching { b.isPlayingAudio }.getOrDefault(false)) {
                    b.suspendMedia()
                }
            }
        }
        attachedSession = null
        removeAllViews()
        SoodohEngine.scheduleIdleHibernationSweep()
    }

    private tailrec fun findActivity(ctx: Context?): Activity? = when (ctx) {
        is Activity -> ctx
        is ContextWrapper -> findActivity(ctx.baseContext)
        else -> null
    }
}
