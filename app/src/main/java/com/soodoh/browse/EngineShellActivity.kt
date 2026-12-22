package com.soodoh.browse

import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import com.soodoh.browse.engine.SoodohEngine
import com.soodoh.browse.engine.SoodohEngineView
import com.soodoh.browse.engine.SoodohTabSession

/**
 * Minimal engine-only Activity shell.
 * Hosts a single hardware-accelerated [SoodohEngineView] until the new UI is built.
 */
class EngineShellActivity : ComponentActivity() {
    private lateinit var engineView: SoodohEngineView
    private var activeTab: SoodohTabSession? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        engineView = SoodohEngineView(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        setContentView(engineView)

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    val tab = activeTab
                    if (tab != null && tab.goBack()) return
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            },
        )

        val initialUrl = extractUrl(intent) ?: DEFAULT_URL
        val tab = SoodohEngine.createSession(private = false)
        activeTab = tab
        engineView.attach(tab)
        tab.loadUrl(initialUrl)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val url = extractUrl(intent) ?: return
        activeTab?.loadUrl(url)
    }

    override fun onResume() {
        super.onResume()
        activeTab?.onResume()
    }

    override fun onPause() {
        activeTab?.onPause()
        super.onPause()
    }

    @Deprecated("Forwarded to Cefrium for file chooser / external intents")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (!SoodohEngine.dispatchActivityResult(requestCode, resultCode, data)) {
            @Suppress("DEPRECATION")
            super.onActivityResult(requestCode, resultCode, data)
        }
    }

    @Deprecated("Forwarded to Cefrium for runtime permission requests")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray,
    ) {
        if (!SoodohEngine.dispatchRequestPermissionsResult(requestCode, permissions, grantResults)) {
            @Suppress("DEPRECATION")
            super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        }
    }

    override fun onDestroy() {
        engineView.detach()
        activeTab?.close()
        activeTab = null
        super.onDestroy()
    }

    private fun extractUrl(intent: Intent?): String? {
        if (intent?.action == Intent.ACTION_VIEW) {
            return intent.dataString?.takeIf { it.isNotBlank() }
        }
        return null
    }

    companion object {
        private const val DEFAULT_URL = "about:blank"
    }
}
