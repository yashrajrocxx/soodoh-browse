package com.soodoh.browse.engine

import com.cefrium.CefriumSecureDnsMode
import com.cefrium.CefriumWebRtcIpPolicy
import com.soodoh.browse.BuildConfig

/**
 * Centralized performance, memory, and privacy flags for the Cefrium Chromium engine.
 * Applied before [com.cefrium.Cefrium.initialize] and when configuring profiles/browsers.
 */
data class SoodohEngineConfig(
    /** Prefetch libcef.so pages off the main thread during startup. */
    val libraryPrefetchEnabled: Boolean = true,
    /** Keep dedicated hardware-accelerated GPU process enabled. */
    val gpuProcessEnabled: Boolean = true,
    /** Disable background Chromium component updater network/CPU overhead. */
    val componentUpdatesEnabled: Boolean = false,
    /** Disable startup background network-time queries. */
    val networkTimeQueriesEnabled: Boolean = false,
    /** Disable Widevine DRM preprovisioning at startup to cut cold-start latency. */
    val drmPreprovisioningAtStartupEnabled: Boolean = false,
    /** Enable Chrome DevTools remote debugging only in debug builds. */
    val remoteDebuggingEnabled: Boolean = BuildConfig.DEBUG,
    /** Automatic DNS-over-HTTPS upgrade when supported by the network. */
    val secureDnsMode: CefriumSecureDnsMode = CefriumSecureDnsMode.AUTOMATIC,
    val secureDnsTemplate: String = "",
    /** Prevent local LAN IP leaks over WebRTC. */
    val webRtcIpPolicy: CefriumWebRtcIpPolicy = CefriumWebRtcIpPolicy.PUBLIC_INTERFACE_ONLY,
    /** Hard cap on simultaneously live native Chromium browser instances. */
    val maxLiveBrowsers: Int = 4,
    /** Require user gesture before media autoplay to save CPU and battery. */
    val mediaPlaybackRequiresUserGesture: Boolean = true,
    /** Enable native pull-to-refresh gesture. */
    val pullToRefreshEnabled: Boolean = true,
    /** Enable pinch-to-zoom. */
    val pinchToZoomEnabled: Boolean = true,
    /** Default canvas background for dark mode (eliminates white flash before first paint). */
    val darkSurfaceColor: Int = 0xFF111318.toInt(),
    val lightSurfaceColor: Int = 0xFFFFFFFF.toInt(),
)
