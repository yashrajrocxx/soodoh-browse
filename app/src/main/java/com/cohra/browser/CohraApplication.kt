package com.cohra.browser

import android.app.Application
import com.cohra.browser.engine.CohraEngine

class CohraApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Zero-I/O startup: apply Cefrium flags & load SharedPreferences only.
        // Full Chromium initialization runs lazily when the first tab attaches.
        CohraEngine.warmUp(this)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        CohraEngine.trimMemory(level)
    }

    override fun onLowMemory() {
        super.onLowMemory()
        @Suppress("DEPRECATION")
        CohraEngine.trimMemory(TRIM_MEMORY_RUNNING_CRITICAL)
    }
}
