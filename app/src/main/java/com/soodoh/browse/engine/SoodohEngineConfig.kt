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
    /** Hard cap on simultaneously live native Chromium browser instances (standard 6 GB+ devices). */
    val maxLiveBrowsers: Int = 6,
    /** Cap Chromium's internal renderer process pool to balance isolation and RAM. */
    val rendererProcessLimit: Int = 4,
    /** Bound HTTP disk cache (100 MB) and media cache (32 MB) for fast repeat loads. */
    val diskCacheSizeBytes: Long = 100L * 1024L * 1024L,
    val mediaCacheSizeBytes: Long = 32L * 1024L * 1024L,
    /** Chromium boolean switches applied before Cefrium.initialize(). */
    val chromiumSwitches: List<String> = listOf(
        "enable-quic",
        "enable-gpu-rasterization",
        "enable-zero-copy",
        "disable-background-networking",
        "disable-component-extensions-with-background-pages",
        "disable-default-apps",
        "disable-sync",
        "disable-breakpad",
        "disable-domain-reliability",
        "no-pings",
    ),
    /** Chromium --enable-features merged safely with Cefrium's own features. */
    val enableFeatures: List<String> = listOf(
        "BackForwardCache",
        "ParallelDownloading",
        "WebAssemblyLazyCompilation",
        "Prerender2",
        "SpeculationRulesPrefetchFuture",
        "EarlyHintsPreloadForNavigation",
        "ZstdCompression",
        "PreconnectToSearch",
        "PreconnectOnTabCreation",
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
                    diskCacheSizeBytes = 48L * 1024L * 1024L,
                    mediaCacheSizeBytes = 16L * 1024L * 1024L,
                )
                totalBytes in 1L..(5L * 1024L * 1024L * 1024L) -> SoodohEngineConfig(
                    maxLiveBrowsers = 3,
                    rendererProcessLimit = 2,
                    diskCacheSizeBytes = 64L * 1024L * 1024L,
                    mediaCacheSizeBytes = 24L * 1024L * 1024L,
                )
                else -> SoodohEngineConfig()
            }
        }
    }
}
