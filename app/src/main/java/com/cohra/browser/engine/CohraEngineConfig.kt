package com.cohra.browser.engine

import android.app.ActivityManager
import android.content.Context
import com.cefrium.CefriumSecureDnsMode
import com.cefrium.CefriumWebRtcIpPolicy
import com.cohra.browser.BuildConfig

/**
 * Centralized performance, RAM, and privacy flags for the Cefrium Chromium 158 engine.
 * Applied before [com.cefrium.Cefrium.initialize] and when configuring profiles/browsers.
 */
data class CohraEngineConfig(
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
    /** Bound HTTP disk cache (100 MB) for fast repeat loads. */
    val diskCacheSizeBytes: Long = 100L * 1024L * 1024L,
    /** Chromium boolean switches applied before Cefrium.initialize() (all verified in libcef.so). */
    val chromiumSwitches: List<String> = listOf(
        "enable-quic",
        "ignore-gpu-blocklist",
        "enable-gpu-rasterization",
        "enable-zero-copy",
        "disable-background-networking",
        "disable-component-extensions-with-background-pages",
        "disable-default-apps",
        "disable-sync",
        "disable-breakpad",
        "disable-domain-reliability",
    ),
    /** Chromium --enable-features merged safely with Cefrium's own features (all verified in libcef.so). */
    val enableFeatures: List<String> = listOf(
        "BackForwardCache",
        "CacheControlNoStoreEnterBackForwardCache",
        "ParallelDownloading",
        "WebAssemblyLazyCompilation",
        "Prerender2",
        "Prerender2FallbackPrefetchSpecRules",
        "Prerender2WarmUpCompositor",
        "ZstdCompression",
        "PreconnectToSearch",
        "PreconnectOnTabCreation",
        "PreconnectFromKeyedService",
        "PrewarmDefaultSearchEngine",
        "HttpDiskCachePrewarming",
        "HappyEyeballsV3",
        "UseDnsHttpsSvcb",
        "CompressionDictionaryTransport",
        "SpareRendererForSitePerProcess",
        "AndroidWarmUpSpareRendererWithTimeout",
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
        fun forDevice(context: Context): CohraEngineConfig {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val lowRam = am?.isLowRamDevice == true
            val memInfo = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(memInfo)
            val totalBytes = memInfo.totalMem
            val mb = 1024L * 1024L
            return when {
                // <= 3.5 GB / Android Go: stay lean (drop warm spare renderer & heavy prerender)
                lowRam || (totalBytes in 1L..(3584L * mb)) -> CohraEngineConfig(
                    maxLiveBrowsers = 2,
                    rendererProcessLimit = 2,
                    diskCacheSizeBytes = 48L * mb,
                    enableFeatures = listOf(
                        "BackForwardCache",
                        "ParallelDownloading",
                        "WebAssemblyLazyCompilation",
                        "ZstdCompression",
                        "PreconnectToSearch",
                        "HttpDiskCachePrewarming",
                        "HappyEyeballsV3",
                        "UseDnsHttpsSvcb",
                        "CompressionDictionaryTransport",
                    ),
                )
                // 4–5 GB mid-range
                totalBytes in 1L..(5632L * mb) -> CohraEngineConfig(
                    maxLiveBrowsers = 3,
                    rendererProcessLimit = 2,
                    diskCacheSizeBytes = 64L * mb,
                )
                // 6 GB+ standard & flagship (matching v0.6-beta: snappy switching without bloated renderer pool)
                else -> CohraEngineConfig()
            }
        }
    }
}
