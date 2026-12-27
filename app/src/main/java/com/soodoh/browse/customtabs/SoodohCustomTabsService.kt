package com.soodoh.browse.customtabs

import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.browser.customtabs.CustomTabsCallback
import androidx.browser.customtabs.CustomTabsService
import androidx.browser.customtabs.CustomTabsSessionToken
import com.soodoh.browse.engine.SoodohEngine
import java.util.concurrent.ConcurrentHashMap

/**
 * In-memory registry mapping CustomTabsSessionToken instances bound by host apps
 * (messaging, social, mail) to callbacks invoked by LinkViewerActivity.
 */
object CustomTabSessionRegistry {
    private val sessions = ConcurrentHashMap<CustomTabsSessionToken, CustomTabsSessionToken>()

    fun register(token: CustomTabsSessionToken) {
        sessions[token] = token
    }

    fun unregister(token: CustomTabsSessionToken) {
        sessions.remove(token)
    }

    fun resolve(token: CustomTabsSessionToken?): CustomTabsSessionToken? {
        if (token == null) return null
        return sessions[token] ?: token
    }

    fun notifyNavigationEvent(token: CustomTabsSessionToken?, event: Int, extras: Bundle = Bundle.EMPTY) {
        resolve(token)?.callback?.onNavigationEvent(event, extras)
    }

    fun notifyTabShown(token: CustomTabsSessionToken?) {
        notifyNavigationEvent(token, CustomTabsCallback.TAB_SHOWN)
    }

    fun notifyTabHidden(token: CustomTabsSessionToken?) {
        notifyNavigationEvent(token, CustomTabsCallback.TAB_HIDDEN)
    }
}

/**
 * Official Android Custom Tabs bound service (`android.support.customtabs.action.CustomTabsService`).
 * Lets external apps discover soodoh-browse as a Custom Tabs provider, pre-warm Chromium before
 * a link is tapped, preconnect likely URLs via `mayLaunchUrl`, and receive navigation callbacks.
 */
class SoodohCustomTabsService : CustomTabsService() {
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun warmup(flags: Long): Boolean {
        val ctx = applicationContext
        mainHandler.post {
            runCatching { SoodohEngine.ensureInitialized(ctx) }
        }
        return true
    }

    override fun newSession(sessionToken: CustomTabsSessionToken): Boolean {
        CustomTabSessionRegistry.register(sessionToken)
        return true
    }

    override fun mayLaunchUrl(
        sessionToken: CustomTabsSessionToken,
        url: Uri?,
        extras: Bundle?,
        otherLikelyBundles: List<Bundle>?,
    ): Boolean {
        url?.toString()?.takeIf { it.startsWith("http://") || it.startsWith("https://") }?.let {
            SoodohEngine.preconnect(it)
        }
        otherLikelyBundles?.forEach { bundle ->
            @Suppress("DEPRECATION")
            val likely = bundle.getParcelable<Uri>(KEY_URL)?.toString()
            if (!likely.isNullOrBlank() && (likely.startsWith("http://") || likely.startsWith("https://"))) {
                SoodohEngine.preconnect(likely)
            }
        }
        return true
    }

    override fun extraCommand(commandName: String, args: Bundle?): Bundle? = null

    override fun updateVisuals(sessionToken: CustomTabsSessionToken, bundle: Bundle?): Boolean = true

    override fun requestPostMessageChannel(
        sessionToken: CustomTabsSessionToken,
        postMessageOrigin: Uri,
    ): Boolean = false

    override fun postMessage(
        sessionToken: CustomTabsSessionToken,
        message: String,
        extras: Bundle?,
    ): Int = RESULT_FAILURE_DISALLOWED

    override fun validateRelationship(
        sessionToken: CustomTabsSessionToken,
        relation: Int,
        origin: Uri,
        extras: Bundle?,
    ): Boolean = false

    override fun receiveFile(
        sessionToken: CustomTabsSessionToken,
        uri: Uri,
        purpose: Int,
        extras: Bundle?,
    ): Boolean = false

    override fun cleanUpSession(sessionToken: CustomTabsSessionToken): Boolean {
        CustomTabSessionRegistry.unregister(sessionToken)
        return super.cleanUpSession(sessionToken)
    }
}
