package com.soodoh.browse.engine

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.cefrium.Cefrium
import com.cefrium.CefriumBrowser
import com.cefrium.CefriumProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicInteger

data class EngineDiagnostics(
    val cefriumVersion: String,
    val chromiumVersion: String,
    val isInitialized: Boolean,
    val liveBrowsers: Int,
    val activeRenderers: Int,
    val zeroFrameRenderers: Int,
    val totalRenderFrames: Int,
)

/**
 * Pure Cefrium Chromium engine manager.
 * Handles pre-init flag tuning, Chromium CommandLine injection, lazy initialization,
 * LRU + idle-timeout browser hibernation, idle renderer reaping, clear browsing data,
 * and live preferences.
 */
object SoodohEngine {
    @Volatile
    var config: SoodohEngineConfig = SoodohEngineConfig()
        private set

    /** Optional global fallback delegate for tab events (permissions, dialogs, SSL, downloads). */
    @Volatile
    var defaultTabDelegate: SoodohTabDelegate? = null

    /** Single shared IO scope for background engine work (ad rules, download staging, cleanup). */
    internal val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val mainHandler = Handler(Looper.getMainLooper())
    private val liveSessions: MutableSet<SoodohTabSession> =
        Collections.newSetFromMap(WeakHashMap())
    private val lruBrowsers = ArrayDeque<WeakReference<SoodohTabSession>>()

    private val idleSweepRunnable = Runnable { hibernateIdleTabs() }

    @Volatile
    private var flagsApplied = false

    @Volatile
    private var commandLineApplied = false

    @Volatile
    private var postInitConfigured = false

    @Volatile
    private var adRulesRequested = false

    @Volatile
    private var stagedCleanupScheduled = false

    @Volatile
    var activeSession: WeakReference<SoodohTabSession>? = null
        private set

    /**
     * Zero-blocking startup warm-up called from [android.app.Application.onCreate].
     * Applies pre-init Cefrium flags and initializes preferences without
     * blocking the main thread on full Chromium startup.
     */
    fun warmUp(context: Context, engineConfig: SoodohEngineConfig = SoodohEngineConfig.forDevice(context)) {
        val appCtx = context.applicationContext
        config = engineConfig
        SoodohPreferences.init(appCtx)
        applyPreInitFlags(engineConfig)
    }

    private fun applyPreInitFlags(cfg: SoodohEngineConfig) {
        if (flagsApplied) return
        synchronized(this) {
            if (flagsApplied) return
            Cefrium.setLibraryPrefetchEnabled(cfg.libraryPrefetchEnabled)
            Cefrium.setGpuProcessEnabled(cfg.gpuProcessEnabled)
            Cefrium.setComponentUpdatesEnabled(cfg.componentUpdatesEnabled)
            Cefrium.setNetworkTimeQueriesEnabled(cfg.networkTimeQueriesEnabled)
            Cefrium.setDrmPreprovisioningAtStartupEnabled(cfg.drmPreprovisioningAtStartupEnabled)
            Cefrium.setRemoteDebuggingEnabled(cfg.remoteDebuggingEnabled)
            flagsApplied = true
        }
    }

    /**
     * Injects tuned Chromium 158 switches and feature flags into `org.chromium.base.CommandLine`
     * before [Cefrium.initialize] starts native Chromium. Cefrium preserves any pre-initialized
     * CommandLine and merges its own features on top.
     */
    private fun applyChromiumCommandLine(cfg: SoodohEngineConfig) {
        if (commandLineApplied) return
        synchronized(this) {
            if (commandLineApplied) return
            runCatching {
                val clClass = Class.forName("org.chromium.base.CommandLine")
                val isInit = clClass.getMethod("isInitialized").invoke(null) as Boolean
                if (!isInit) {
                    clClass.getMethod("init", Array<String>::class.java).invoke(null, arrayOf<String>())
                }
                val instance = clClass.getMethod("getInstance").invoke(null)
                val appendSwitch = clClass.getMethod("appendSwitch", String::class.java)
                val appendSwitchWithValue =
                    clClass.getMethod("appendSwitchWithValue", String::class.java, String::class.java)
                val getSwitchValue =
                    clClass.getMethod("getSwitchValue", String::class.java, String::class.java)

                cfg.chromiumSwitches.forEach { sw ->
                    appendSwitch.invoke(instance, sw)
                }
                appendSwitchWithValue.invoke(instance, "renderer-process-limit", cfg.rendererProcessLimit.toString())
                appendSwitchWithValue.invoke(instance, "disk-cache-size", cfg.diskCacheSizeBytes.toString())
                appendSwitchWithValue.invoke(instance, "media-cache-size", cfg.mediaCacheSizeBytes.toString())

                fun mergeFeatureList(switchName: String, additions: List<String>) {
                    if (additions.isEmpty()) return
                    val existing = (getSwitchValue.invoke(instance, switchName, "") as? String).orEmpty()
                    val merged = buildSet {
                        if (existing.isNotBlank()) {
                            existing.split(',').map(String::trim).filter(String::isNotEmpty).forEach(::add)
                        }
                        addAll(additions)
                    }.joinToString(",")
                    appendSwitchWithValue.invoke(instance, switchName, merged)
                }

                mergeFeatureList("enable-features", cfg.enableFeatures)
                mergeFeatureList("disable-features", cfg.disableFeatures)
            }
            commandLineApplied = true
        }
    }

    /**
     * Lazily initializes Chromium on first tab attach, applies Chromium CommandLine + DNS & WebRTC
     * flags, asynchronously loads EasyList + YouTube ad-block rules, and sweeps any orphaned
     * download staging files from previous crashes.
     */
    fun ensureInitialized(context: Context) {
        val appCtx = context.applicationContext
        val cfg = config
        SoodohPreferences.init(appCtx)
        applyPreInitFlags(cfg)

        if (!Cefrium.isInitialized()) {
            applyChromiumCommandLine(cfg)
            Cefrium.initialize(appCtx)
        }

        if (!postInitConfigured) {
            synchronized(this) {
                if (!postInitConfigured) {
                    runCatching { Cefrium.setSecureDns(cfg.secureDnsMode, cfg.secureDnsTemplate) }
                    runCatching {
                        CefriumProfile.getDefault().setWebRtcIpHandlingPolicy(cfg.webRtcIpPolicy)
                    }
                    postInitConfigured = true
                }
            }
        }

        if (!stagedCleanupScheduled) {
            stagedCleanupScheduled = true
            ioScope.launch {
                runCatching {
                    val stageDir = File(appCtx.cacheDir, "dl_stage")
                    if (stageDir.isDirectory) {
                        stageDir.listFiles()?.forEach { it.delete() }
                    }
                }
            }
        }

        if (!adRulesRequested && SoodohPreferences.adBlockEnabled.value) {
            adRulesRequested = true
            ioScope.launch {
                runCatching { Cefrium.downloadAndLoadEasyList(appCtx) }
                runCatching { Cefrium.loadYouTubeAdRules() }
            }
        }
    }

    fun createSession(
        private: Boolean = false,
        delegate: SoodohTabDelegate? = null,
    ): SoodohTabSession = SoodohTabSession(isPrivate = private, delegate = delegate)

    fun profileFor(private: Boolean): CefriumProfile =
        if (private) CefriumProfile.incognito() else CefriumProfile.getDefault()

    fun preconnect(url: String) {
        if (!Cefrium.isInitialized() || url.isBlank()) return
        runCatching { CefriumProfile.getDefault().preconnect(url) }
    }

    /** Clears all cookies for the default or incognito profile and flushes cookie storage. */
    fun clearAllCookies(private: Boolean = false, onComplete: ((Int) -> Unit)? = null) {
        if (!Cefrium.isInitialized()) {
            onComplete?.invoke(0)
            return
        }
        runCatching {
            val cm = profileFor(private).cookieManager
            cm.removeAllCookies { removed ->
                cm.flush { onComplete?.invoke(removed) }
            }
        }.onFailure { onComplete?.invoke(0) }
    }

    /** Clears stored site data (localStorage, IndexedDB, Cache API, etc.) for a specific origin. */
    fun clearSiteData(origin: String, private: Boolean = false, onComplete: (() -> Unit)? = null) {
        if (!Cefrium.isInitialized() || origin.isBlank()) {
            onComplete?.invoke()
            return
        }
        runCatching {
            profileFor(private).clearSiteData(origin) { onComplete?.invoke() }
        }.onFailure { onComplete?.invoke() }
    }

    /** Clears the HTTP cache across all live browser sessions. */
    fun clearAllCaches() {
        synchronized(liveSessions) { liveSessions.toList() }.forEach { it.clearCache() }
    }

    /**
     * Clears cookies, HTTP cache, and all origin site data for the given profile.
     */
    fun clearAllBrowsingData(private: Boolean = false, onComplete: (() -> Unit)? = null) {
        if (!Cefrium.isInitialized()) {
            onComplete?.invoke()
            return
        }
        clearAllCaches()
        val profile = profileFor(private)
        clearAllCookies(private) {
            runCatching {
                profile.listSiteData { sites ->
                    if (sites.isNullOrEmpty()) {
                        onComplete?.invoke()
                        return@listSiteData
                    }
                    val remaining = AtomicInteger(sites.size)
                    sites.forEach { siteData ->
                        val origin = siteData.site
                        if (origin.isNullOrBlank()) {
                            if (remaining.decrementAndGet() == 0) onComplete?.invoke()
                        } else {
                            profile.clearSiteData(origin) {
                                if (remaining.decrementAndGet() == 0) onComplete?.invoke()
                            }
                        }
                    }
                }
            }.onFailure { onComplete?.invoke() }
        }
    }

    internal fun trackSession(session: SoodohTabSession) {
        synchronized(liveSessions) { liveSessions.add(session) }
    }

    internal fun markActive(session: SoodohTabSession) {
        val prev = activeSession?.get()
        if (prev != null && prev !== session && prev.hasLiveBrowser()) {
            prev.markBackgrounded()
        }
        session.markForegrounded()
        activeSession = WeakReference(session)
        synchronized(lruBrowsers) {
            lruBrowsers.removeAll { it.get() == null || it.get() === session }
            lruBrowsers.addLast(WeakReference(session))
        }
        scheduleIdleHibernationSweep()
    }

    internal fun evictIfNeeded(keep: SoodohTabSession) {
        val limit = config.maxLiveBrowsers.coerceAtLeast(1)
        val toHibernate = mutableListOf<SoodohTabSession>()
        synchronized(lruBrowsers) {
            lruBrowsers.removeAll { it.get() == null || !it.get()!!.hasLiveBrowser() }
            while (lruBrowsers.size >= limit) {
                val oldest = lruBrowsers.removeFirst().get() ?: continue
                if (oldest !== keep) toHibernate.add(oldest)
            }
        }
        if (toHibernate.isNotEmpty()) {
            toHibernate.forEach { it.hibernate() }
            reapIdleRenderers()
        }
    }

    /**
     * Schedules a single timer for the earliest background tab that will cross
     * [SoodohPreferences.tabHibernationTimeout]. Runs zero timers when no background tabs are live.
     */
    fun scheduleIdleHibernationSweep() {
        mainHandler.removeCallbacks(idleSweepRunnable)
        val timeoutMs = SoodohPreferences.tabHibernationTimeout.value.durationMs
        val keep = activeSession?.get()
        val now = SystemClock.elapsedRealtime()
        var nextDelayMs = Long.MAX_VALUE

        synchronized(lruBrowsers) {
            lruBrowsers.forEach { ref ->
                val s = ref.get() ?: return@forEach
                if (s !== keep && s.hasLiveBrowser() && s.lastBackgroundedAtMs > 0L) {
                    val remaining = (s.lastBackgroundedAtMs + timeoutMs) - now
                    if (remaining < nextDelayMs) nextDelayMs = remaining
                }
            }
        }

        if (nextDelayMs != Long.MAX_VALUE) {
            mainHandler.postDelayed(idleSweepRunnable, nextDelayMs.coerceAtLeast(0L))
        }
    }

    /**
     * Hibernates all non-active, non-audio background tabs that have been idle longer than
     * [SoodohPreferences.tabHibernationTimeout], then reaps unused renderer processes.
     */
    fun hibernateIdleTabs() {
        val timeoutMs = SoodohPreferences.tabHibernationTimeout.value.durationMs
        val keep = activeSession?.get()
        val now = SystemClock.elapsedRealtime()
        val toHibernate = mutableListOf<SoodohTabSession>()

        synchronized(lruBrowsers) {
            val it = lruBrowsers.iterator()
            while (it.hasNext()) {
                val s = it.next().get()
                if (s == null || !s.hasLiveBrowser()) {
                    it.remove()
                } else if (s !== keep && s.lastBackgroundedAtMs > 0L && (now - s.lastBackgroundedAtMs) >= timeoutMs) {
                    toHibernate.add(s)
                    it.remove()
                }
            }
        }

        if (toHibernate.isNotEmpty()) {
            toHibernate.forEach { it.hibernate() }
            reapIdleRenderers()
        }
        scheduleIdleHibernationSweep()
    }

    fun trimMemory(level: Int) {
        @Suppress("DEPRECATION")
        val isCritical = level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE
        @Suppress("DEPRECATION")
        val isPressure = isCritical ||
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
        if (!isPressure) return

        val keep = activeSession?.get()
        val toHibernate = mutableListOf<SoodohTabSession>()
        synchronized(lruBrowsers) {
            val it = lruBrowsers.iterator()
            while (it.hasNext()) {
                val s = it.next().get()
                if (s == null || !s.hasLiveBrowser()) {
                    it.remove()
                } else if (s !== keep) {
                    toHibernate.add(s)
                    it.remove()
                }
            }
        }
        toHibernate.forEach { it.hibernate() }
        if (isCritical) {
            clearAllCaches()
        }
        reapIdleRenderers()
        scheduleIdleHibernationSweep()
    }

    fun reapIdleRenderers() {
        if (!Cefrium.isInitialized()) return
        runCatching { CefriumBrowser.reapUnusedRenderers() }
    }

    fun applyGlobalAdBlock(enabled: Boolean) {
        synchronized(liveSessions) { liveSessions.toList() }.forEach { it.applyAdBlock(enabled) }
    }

    fun applyGlobalDarkMode(enabled: Boolean) {
        synchronized(liveSessions) { liveSessions.toList() }.forEach { it.applyDarkMode(enabled) }
    }

    fun applyGlobalDesktopMode(enabled: Boolean) {
        synchronized(liveSessions) { liveSessions.toList() }.forEach { it.applyDesktopMode(enabled) }
    }

    fun dispatchActivityResult(requestCode: Int, resultCode: Int, data: Intent?): Boolean =
        activeSession?.get()?.handleActivityResult(requestCode, resultCode, data) == true

    fun dispatchRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray,
    ): Boolean =
        activeSession?.get()?.handleRequestPermissionsResult(requestCode, permissions, grantResults) == true

    fun diagnostics(): EngineDiagnostics {
        val initialized = Cefrium.isInitialized()
        return EngineDiagnostics(
            cefriumVersion = runCatching { Cefrium.getVersion() }.getOrDefault("0.23.0"),
            chromiumVersion = runCatching { Cefrium.getChromiumVersion() }.getOrDefault("158.0.8127.18"),
            isInitialized = initialized,
            liveBrowsers = if (initialized) runCatching { CefriumBrowser.liveBrowserCount() }.getOrDefault(0) else 0,
            activeRenderers = if (initialized) runCatching { CefriumBrowser.activeRenderProcessCount() }.getOrDefault(0) else 0,
            zeroFrameRenderers = if (initialized) runCatching { CefriumBrowser.zeroFrameRenderProcessCount() }.getOrDefault(0) else 0,
            totalRenderFrames = if (initialized) runCatching { CefriumBrowser.totalRenderFrameHostCount() }.getOrDefault(0) else 0,
        )
    }
}
