package com.soodoh.browse.engine

import android.app.ActivityManager
import android.content.Context
import com.cefrium.CefriumSecureDnsMode
import com.cefrium.CefriumWebRtcIpPolicy
import com.soodoh.browse.BuildConfig

/**
 * Centralized performance, RAM, and privacy flags for the Cefrium Chromium 158 engine.
 * Applied before [com.cefrium.Cefrium.initialize] and when configuring profiles/browsers.
 */
data class SoodohEngineConfig(
    /** Prefetch libcef.so pages off the main thread during startup. */
    val libraryPrefetchEnabled: Boolean = true,
    /**
     * Keep false (--in-process-gpu): uses hardware Vulkan/GLES compositing inside the
     * browser process (like Android System WebView), saving ~40-80 MB PSS RAM and
     * eliminating separate GPU process launch & IPC overhead.
     */
    val gpuProcessEnabled: Boolean = false,
    /** Disable background Chromium component updater network/CPU overhead. */
    val componentUpdatesEnabled: Boolean = false,
    /** Disable startup background network-time queries. */
    val networkTimeQueriesEnabled: Boolean = false,
    /** Disable Widevine DRM preprovisioning at startup to cut cold-start latency. */
    val drmPreprovisioningAtStartupEnabled: Boolean = false,
    /** Enable remote debugging only in debug builds. */
    val remoteDebuggingEnabled: Boolean = BuildConfig.DEBUG,
    /** Automatic DNS-over-HTTPS upgrade when supported by the network. */
    val secureDnsMode: CefriumSecureDnsMode = CefriumSecureDnsMode.AUTOMATIC,
    val secureDnsTemplate: String = "",
    /** Prevent local LAN IP leaks over WebRTC. */
    val webRtcIpPolicy: CefriumWebRtcIpPolicy = CefriumWebRtcIpPolicy.PUBLIC_INTERFACE_ONLY,
    /** Hard cap on simultaneously live native Chromium browser instances. */
    val maxLiveBrowsers: Int = 4,
    /** Cap Chromium's internal renderer process pool to prevent multi-iframe RAM spikes. */
    val rendererProcessLimit: Int = 3,
    /** Bound HTTP disk cache (50 MB) and media cache (20 MB) to keep footprint lean. */
    val diskCacheSizeBytes: Long = 50L * 1024L * 1024L,
    val mediaCacheSizeBytes: Long = 20L * 1024L * 1024L,
    /** Chromium boolean switches applied before Cefrium.initialize(). */
    val chromiumSwitches: List<String> = listOf(
        "enable-quic",
        "enable-gpu-rasterization",
        "enable-zero-copy",
        "disable-background-networking",
        "disable-sync",
        "disable-breakpad",
        "disable-domain-reliability",
    ),
    /** Chromium --enable-features merged safely with Cefrium's own features. */
    val enableFeatures: List<String> = listOf(
        "BackForwardCache",
        "ParallelDownloading",
        "QuickIntensiveWakeUpThrottlingAfterLoading",
    ),
    /** Chromium --disable-features merged safely with Cefrium's own features. */
    val disableFeatures: List<String> = listOf(
        "OptimizationHints",
        "MediaRouter",
        "AutofillServerCommunication",
        "InterestFeedContentSuggestions",
        "Translate",
    ),
    /** Require user gesture before media autoplay to save CPU and battery. */
    val mediaPlaybackRequiresUserGesture: Boolean = true,
    /** Enable native pull-to-refresh gesture. */
    val pullToRefreshEnabled: Boolean = true,
    /** Enable pinch-to-zoom. */
    val pinchToZoomEnabled: Boolean = true,
    /** Default canvas background for dark mode (eliminates white flash before first paint). */
    val darkSurfaceColor: Int = 0xFF111318.toInt(),
    val lightSurfaceColor: Int = 0xFFFFFFFF.toInt(),
) {
    companion object {
        /**
         * Auto-tunes renderer and browser pool caps based on the device's RAM class and total memory.
         */
        fun forDevice(context: Context): SoodohEngineConfig {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val lowRam = am?.isLowRamDevice == true
            val memInfo = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(memInfo)
            val totalBytes = memInfo.totalMem
            return when {
                lowRam || (totalBytes in 1L..(3L * 1024L * 1024L * 1024L)) -> SoodohEngineConfig(
                    maxLiveBrowsers = 2,
                    rendererProcessLimit = 2,
                    diskCacheSizeBytes = 25L * 1024L * 1024L,
                    mediaCacheSizeBytes = 10L * 1024L * 1024L,
                )
                totalBytes in 1L..(5L * 1024L * 1024L * 1024L) -> SoodohEngineConfig(
                    maxLiveBrowsers = 3,
                    rendererProcessLimit = 2,
                    diskCacheSizeBytes = 36L * 1024L * 1024L,
                    mediaCacheSizeBytes = 14L * 1024L * 1024L,
                )
                else -> SoodohEngineConfig()
            }
        }
    }
}
