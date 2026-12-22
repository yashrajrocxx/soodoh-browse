package com.soodoh.browse

import android.app.Application
import com.soodoh.browse.engine.SoodohEngine

class SoodohApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Zero-I/O startup: apply Cefrium flags & load SharedPreferences only.
        // Full Chromium initialization runs lazily when the first tab attaches.
        SoodohEngine.warmUp(this)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        SoodohEngine.trimMemory(level)
    }

    override fun onLowMemory() {
        super.onLowMemory()
        @Suppress("DEPRECATION")
        SoodohEngine.trimMemory(TRIM_MEMORY_RUNNING_CRITICAL)
    }
}
