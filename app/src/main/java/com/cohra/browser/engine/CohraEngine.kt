package com.cohra.browser.engine

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.cefrium.Cefrium
import com.cefrium.CefriumBrowser
import com.cefrium.CefriumProfile
import com.cefrium.CefriumRequestChange
import androidx.compose.runtime.Immutable
import com.cefrium.CefriumResourceInterceptor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicInteger

@Immutable
sealed interface PrefApplyState {
    data object WaitingForProfile : PrefApplyState
    data object AppliesOnFirstTab : PrefApplyState
    data object Applied : PrefApplyState
    data class Failed(val reason: String) : PrefApplyState
}

@Immutable
data class EngineDiagnostics(
    val cefriumVersion: String,
    val chromiumVersion: String,
    val isInitialized: Boolean,
    val liveBrowsers: Int,
    val activeRenderers: Int,
    val zeroFrameRenderers: Int,
    val totalRenderFrames: Int,
    val prefStatus: Map<String, Boolean> = emptyMap(),
    val prefStates: Map<String, PrefApplyState> = emptyMap(),
)

/**
 * Pure Cefrium Chromium engine manager.
 * Handles pre-init flag tuning, Chromium CommandLine injection, lazy initialization,
 * pluggable ad/tracker blocking (EasyList + YouTube rules + [CohraAdBlocker]),
 * third-party cookie blocking, LRU + idle-timeout browser hibernation,
 * idle renderer reaping, clear browsing data, and live preferences.
 */
object CohraEngine {
    @Volatile
    var config: CohraEngineConfig = CohraEngineConfig()
        private set

    /**
     * Pluggable network-thread ad/tracker blocker.
     * Powered by the native Rust `adblock-rust` (`0.14.0`) engine with configurable
     * EasyList, EasyPrivacy, uBlock, AdGuard Mobile, Peter Lowe, Fanboy Annoyances,
     * custom URL lists, and custom user rules.
     */
    @Volatile
    var adBlocker: CohraAdBlocker = AdBlockFilterManager

    /** Optional global fallback delegate for tab events (permissions, dialogs, SSL, downloads). */
    @Volatile
    var defaultTabDelegate: CohraTabDelegate? = null

    /** Single shared IO scope for background engine work (ad rules, download staging, cleanup). */
    internal val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val mainHandler = Handler(Looper.getMainLooper())
    private val liveSessions: MutableSet<CohraTabSession> =
        Collections.newSetFromMap(WeakHashMap())
    private val lruBrowsers = ArrayDeque<WeakReference<CohraTabSession>>()

    private val idleSweepRunnable = Runnable { hibernateIdleTabs() }

    internal val resourceInterceptor: CefriumResourceInterceptor = object : CefriumResourceInterceptor {
        override fun shouldBlockRequest(request: CefriumBrowser.ResourceRequest): Boolean {
            if (!CohraPreferences.adBlockEnabled.value) return false
            return adBlocker.shouldBlock(request)
        }

        override fun onBeforeSendRequest(request: CefriumBrowser.ResourceRequest): CefriumRequestChange? {
            if (!CohraPreferences.adBlockEnabled.value) return null
            return AdBlockFilterManager.maybeRewriteRequest(request)
        }

        override fun onCanSendCookie(
            url: String,
            firstPartyUrl: String,
            name: String,
            value: String,
        ): Boolean = allowCookie(url, firstPartyUrl)

        override fun onCanSaveCookie(
            url: String,
            firstPartyUrl: String,
            name: String,
            value: String,
        ): Boolean = allowCookie(url, firstPartyUrl)
    }

    @Volatile
    private var flagsApplied = false

    @Volatile
    private var commandLineApplied = false

    @Volatile
    private var postInitConfigured = false

    @Volatile
    private var incognitoConfigured = false

    @Volatile
    private var adRulesRequested = false

    @Volatile
    var activeAcceptLanguages: String = "en-US,en"
        private set

    @Volatile
    private var stagedCleanupScheduled = false

    private const val PRECONNECT_THROTTLE_MS = 15_000L
    private const val MAX_PRECONNECT_CACHE = 64

    @Volatile
    private var appContextRef: WeakReference<Context>? = null

    private val preconnectTimestamps = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val _prefStatus = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    private val _prefStates = MutableStateFlow<Map<String, PrefApplyState>>(
        mapOf(
            "async_dns.enabled" to PrefApplyState.WaitingForProfile,
            "net.network_prediction_options" to PrefApplyState.WaitingForProfile,
            "worker.service_worker_auto_preload_enabled" to PrefApplyState.WaitingForProfile,
            "safebrowsing.enabled" to PrefApplyState.WaitingForProfile,
        ),
    )
    val prefStates: StateFlow<Map<String, PrefApplyState>> = _prefStates.asStateFlow()

    @Volatile
    private var prefsFullyApplied = false

    @Volatile
    private var prefApplyAttempts = 0

    @Volatile
    private var warmupPredictorStarted = false

    private const val MAX_PREF_APPLY_ATTEMPTS = 4

    @Volatile
    var activeSession: WeakReference<CohraTabSession>? = null
        private set

    fun prefSupportSnapshot(): Map<String, Boolean> = _prefStatus.toMap()

    fun isSafeBrowsingSupported(): Boolean? = _prefStatus["safebrowsing.enabled"]

    private fun updatePrefState(key: String, state: PrefApplyState) {
        _prefStates.update { current ->
            if (current[key] == state) current else current + (key to state)
        }
    }

    /** Ensures profile-level Chromium prefs are applied before the first navigation or preconnect. */
    fun ensureEnginePrefsApplied() {
        if (!Cefrium.isInitialized() || prefsFullyApplied) return
        if (prefApplyAttempts >= MAX_PREF_APPLY_ATTEMPTS) return
        synchronized(this) {
            if (!Cefrium.isInitialized() || prefsFullyApplied) return
            if (prefApplyAttempts >= MAX_PREF_APPLY_ATTEMPTS) return
            prefApplyAttempts++
            runCatching { applyEngineProfilePreferences() }
                .onFailure { Log.w("CohraEngine", "ensureEnginePrefsApplied failed", it) }
        }
    }

    fun warmUp(context: Context, engineConfig: CohraEngineConfig = CohraEngineConfig.forDevice(context)) {
        val appCtx = context.applicationContext
        appContextRef = WeakReference(appCtx)
        config = engineConfig
        FaviconCache.init(appCtx)
        CohraPreferences.init(appCtx)
        CohraMediaCoordinator.attachAppContext(appCtx)
        CohraContentServer.init(appCtx)
        applyPreInitFlags(engineConfig)
        // Offload NotificationManager IPC, SharedPreferences parsing, and native libcohra_adblock.so
        // dlopen() to the IO pool so Application.onCreate() finishes with minimal main-thread blocking.
        ioScope.launch(Dispatchers.IO) {
            CohraDownloadManager.init(appCtx)
            AdBlockFilterManager.init(appCtx)
        }
    }

    private fun applyPreInitFlags(cfg: CohraEngineConfig) {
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
    private fun applyChromiumCommandLine(cfg: CohraEngineConfig) {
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
                appendSwitchWithValue.invoke(instance, "disable-blink-features", "AutomationControlled")
                // Tuned Chromium 158 CIELAB Auto Dark parameters (never pass --blink-settings=forceDarkModeEnabled=true).
                appendSwitchWithValue.invoke(instance, "dark-mode-settings", CohraDarkWebEngine.DARK_MODE_SETTINGS_SWITCH)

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
     * flags, installs the profile-level ad/tracker + 3rd-party cookie interceptor, asynchronously
     * loads EasyList + YouTube ad-block rules, and sweeps orphaned download staging files.
     */
    fun ensureInitialized(context: Context) {
        val appCtx = context.applicationContext
        val cfg = config
        CohraPreferences.init(appCtx)
        applyPreInitFlags(cfg)

        if (!Cefrium.isInitialized()) {
            applyChromiumCommandLine(cfg)
            Cefrium.initialize(appCtx)
        }

        if (!postInitConfigured) {
            synchronized(this) {
                if (!postInitConfigured) {
                    runCatching {
                        val (dnsMode, dnsTemplate) = CohraDnsConfig.resolveCefriumConfig(
                            CohraPreferences.secureDnsPreset.value,
                            CohraPreferences.secureDnsCustomUrl.value,
                        )
                        Cefrium.setSecureDns(dnsMode, dnsTemplate)
                    }
                    val acceptLangs = buildSystemAcceptLanguages(appCtx)
                    activeAcceptLanguages = acceptLangs
                    val defaultProfile = runCatching { CefriumProfile.getDefault() }
                        .onFailure { Log.w("CohraEngine", "getDefault profile failed", it) }
                        .getOrNull()
                    if (defaultProfile != null) {
                        runCatching { defaultProfile.setWebRtcIpHandlingPolicy(cfg.webRtcIpPolicy) }
                            .onFailure { Log.w("CohraEngine", "setWebRtcIpHandlingPolicy failed", it) }
                        runCatching { defaultProfile.setAcceptLanguages(acceptLangs) }
                            .onFailure { Log.w("CohraEngine", "setAcceptLanguages failed", it) }
                        runCatching { defaultProfile.setAdBlockExceptions(CohraPreferences.shieldDisabledHosts.value) }
                            .onFailure { Log.w("CohraEngine", "setAdBlockExceptions failed", it) }
                        runCatching { defaultProfile.registerContentServer(CohraContentServer.ORIGIN, CohraContentServer) }
                            .onFailure { Log.w("CohraEngine", "registerContentServer failed", it) }
                    }
                    runCatching { applyEngineProfilePreferences() }
                        .onFailure { Log.w("CohraEngine", "applyEngineProfilePreferences failed", it) }
                    CohraDownloadManager.attachProfileObserverIfReady()
                    ExtensionsManager.refresh()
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

        if (CohraPreferences.adBlockEnabled.value) {
            ensureAdRulesLoaded(appCtx)
        }
    }

    private fun ensureAdRulesLoaded(appCtx: Context) {
        if (adRulesRequested || !Cefrium.isInitialized()) return
        adRulesRequested = true
        // When the native Rust adblocker is loaded, let it own EasyList/uBlock/privacy lists
        // authoritatively so user-configured toggles and stats stay exact. Keep Cefrium's YouTube
        // media-level rules as a bonus layer.
        ioScope.launch {
            if (!RustAdBlockNative.isLibraryLoaded) {
                runCatching { Cefrium.downloadAndLoadEasyList(appCtx) }
            }
            if (com.cohra.browser.BuildConfig.ENABLE_YOUTUBE_AD_SKIP) {
                runCatching { Cefrium.loadYouTubeAdRules() }
            }
        }
    }

    /**
     * Schedules lazy Chromium initialization on the main-thread idle queue after the first UI frame
     * has rendered so Speed Dial launches instantaneously while the first site tap feels instant.
     */
    fun scheduleIdleWarmUp(
        context: Context,
        delayMs: Long = 260L,
        onReady: (() -> Unit)? = null,
    ) {
        if (Cefrium.isInitialized()) {
            onReady?.invoke()
            return
        }
        val appCtx = context.applicationContext
        mainHandler.postDelayed({
            if (Cefrium.isInitialized()) {
                onReady?.invoke()
                return@postDelayed
            }
            Looper.myQueue().addIdleHandler {
                if (!Cefrium.isInitialized()) {
                    ensureInitialized(appCtx)
                }
                onReady?.invoke()
                false
            }
        }, delayMs)
    }

    fun createSession(
        private: Boolean = false,
        delegate: CohraTabDelegate? = null,
    ): CohraTabSession = CohraTabSession(isPrivate = private, delegate = delegate)

    fun profileFor(private: Boolean): CefriumProfile {
        val profile = if (private) CefriumProfile.incognito() else CefriumProfile.getDefault()
        if (private && Cefrium.isInitialized() && !incognitoConfigured) {
            synchronized(this) {
                if (!incognitoConfigured) {
                    runCatching { profile.setWebRtcIpHandlingPolicy(config.webRtcIpPolicy) }
                        .onFailure { Log.w("CohraEngine", "incognito setWebRtcIpHandlingPolicy failed", it) }
                    runCatching { profile.setAcceptLanguages(activeAcceptLanguages) }
                        .onFailure { Log.w("CohraEngine", "incognito setAcceptLanguages failed", it) }
                    runCatching { profile.registerContentServer(CohraContentServer.ORIGIN, CohraContentServer) }
                        .onFailure { Log.w("CohraEngine", "incognito registerContentServer failed", it) }
                    runCatching { applyEngineProfilePreferences() }
                        .onFailure { Log.w("CohraEngine", "incognito applyEngineProfilePreferences failed", it) }
                    incognitoConfigured = true
                }
            }
        }
        return profile
    }

    /**
     * Builds a Chromium-compatible `Accept-Language` header list from Android's system locales
     * (e.g. `en-US,en,hi-IN,hi`) matching Cefrium's strict BCP-47 tag format.
     */
    fun buildSystemAcceptLanguages(context: Context): String {
        val locales = context.resources.configuration.locales
        val tagRegex = Regex("^[A-Za-z]{1,8}(-[A-Za-z0-9]{1,8})*$")
        val tags = LinkedHashSet<String>()
        for (i in 0 until locales.size()) {
            val loc = locales.get(i) ?: continue
            val rawTag = loc.toLanguageTag().replace('_', '-')
            if (tagRegex.matches(rawTag)) {
                tags.add(rawTag)
            }
            val langOnly = loc.language
            if (!langOnly.isNullOrBlank() && tagRegex.matches(langOnly)) {
                tags.add(langOnly)
            }
        }
        if (tags.isEmpty()) return "en-US,en"
        return tags.joinToString(",")
    }

    /** Re-syncs `Accept-Language` on live profiles when the user changes Android system language. */
    fun syncAcceptLanguages(context: Context) {
        val next = buildSystemAcceptLanguages(context.applicationContext)
        if (next == activeAcceptLanguages && Cefrium.isInitialized()) return
        activeAcceptLanguages = next
        if (!Cefrium.isInitialized()) return
        runCatching { CefriumProfile.getDefault().setAcceptLanguages(next) }
        if (incognitoConfigured) {
            runCatching { CefriumProfile.incognito().setAcceptLanguages(next) }
        }
    }

    private fun resolveRegularChromeProfile(): Any? = runCatching {
        val pmClass = Class.forName("org.chromium.chrome.browser.profiles.ProfileManager")
        val isInit = pmClass.getMethod("isInitialized").invoke(null) as? Boolean ?: true
        if (!isInit) return@runCatching null
        pmClass.getMethod("getLastUsedRegularProfile").invoke(null)
    }.getOrNull()

    private fun resolvePrefService(chromeProfile: Any?): Any? {
        if (chromeProfile == null) return null
        return runCatching {
            val upClass = Class.forName("org.chromium.components.user_prefs.UserPrefs")
            val handleClass = Class.forName("org.chromium.content_public.browser.BrowserContextHandle")
            upClass.getMethod("get", handleClass).invoke(null, chromeProfile)
        }.getOrNull()
    }

    private fun ensureWarmupPredictor(chromeProfile: Any?) {
        if (warmupPredictorStarted || chromeProfile == null) return
        if (CohraPreferences.preloadPagesMode.value == PreloadPagesMode.OFF) return
        warmupPredictorStarted = runCatching {
            val wmClass = Class.forName("org.chromium.chrome.browser.WarmupManager")
            val profileClass = Class.forName("org.chromium.chrome.browser.profiles.Profile")
            wmClass.getMethod("startPreconnectPredictorInitialization", profileClass)
                .invoke(null, chromeProfile)
            true
        }.getOrDefault(false)
    }

    private fun applyEngineProfilePreferences() {
        val chromeProfile = resolveRegularChromeProfile()
        val prefService = resolvePrefService(chromeProfile)
        if (chromeProfile == null && prefService == null) {
            val deferState = if (Cefrium.isInitialized()) {
                PrefApplyState.AppliesOnFirstTab
            } else {
                PrefApplyState.WaitingForProfile
            }
            updatePrefState("async_dns.enabled", deferState)
            updatePrefState("net.network_prediction_options", deferState)
            updatePrefState("worker.service_worker_auto_preload_enabled", deferState)
            updatePrefState("safebrowsing.enabled", deferState)
            return
        }
        val dnsOk = applyBoolPref(prefService, "async_dns.enabled", true)
        applyBoolPref(prefService, "async_dns.additional_dns_query_types_enabled", true)
        applyBoolPref(prefService, "net.quic_allowed", true)
        val preloadOk = applyPreloadingPrefsInternal(chromeProfile, prefService)
        val sbOk = applySafeBrowsingPrefsInternal(chromeProfile, prefService)
        ensureWarmupPredictor(chromeProfile)
        // Mark fully applied only when both profile and PrefService were live AND core prefs succeeded,
        // so we cleanly retry once the first tab creates the profile after cold restart.
        if (chromeProfile != null && prefService != null && dnsOk && preloadOk && sbOk) {
            prefsFullyApplied = true
        }
    }

    private fun applyBoolPref(prefService: Any?, key: String, value: Boolean): Boolean {
        if (prefService == null) {
            _prefStatus[key] = false
            updatePrefState(key, PrefApplyState.AppliesOnFirstTab)
            return false
        }
        val ok = runCatching {
            val psClass = prefService.javaClass
            // Note: Do NOT gate on hasPrefPath() — Chromium's HasPrefPath returns false whenever
            // a registered pref is still at its default value (e.g. on fresh install / cold start).
            psClass.getMethod("setBoolean", String::class.java, Boolean::class.javaPrimitiveType)
                .invoke(prefService, key, value)
            val readBack = psClass.getMethod("getBoolean", String::class.java).invoke(prefService, key) as? Boolean
            readBack == value
        }.getOrDefault(false)
        _prefStatus[key] = ok
        updatePrefState(key, if (ok) PrefApplyState.Applied else PrefApplyState.Failed("Not exposed by runtime"))
        Log.d("CohraEngine", "pref($key=$value) -> $ok")
        return ok
    }

    private fun applyIntPref(prefService: Any?, key: String, value: Int): Boolean {
        if (prefService == null) {
            _prefStatus[key] = false
            updatePrefState(key, PrefApplyState.AppliesOnFirstTab)
            return false
        }
        val ok = runCatching {
            val psClass = prefService.javaClass
            psClass.getMethod("setInteger", String::class.java, Int::class.javaPrimitiveType)
                .invoke(prefService, key, value)
            val readBack = psClass.getMethod("getInteger", String::class.java).invoke(prefService, key) as? Int
            readBack == value
        }.getOrDefault(false)
        _prefStatus[key] = ok
        updatePrefState(key, if (ok) PrefApplyState.Applied else PrefApplyState.Failed("Not exposed by runtime"))
        Log.d("CohraEngine", "pref($key=$value) -> $ok")
        return ok
    }

    private fun applyPreloadingPrefsInternal(chromeProfile: Any?, prefService: Any?): Boolean {
        val mode = CohraPreferences.preloadPagesMode.value
        val enabled = mode != PreloadPagesMode.OFF
        val bridgeOk = if (chromeProfile != null) {
            runCatching {
                val profileClass = Class.forName("org.chromium.chrome.browser.profiles.Profile")
                val bridgeClass = Class.forName("org.chromium.chrome.browser.prefetch.settings.PreloadPagesSettingsBridge")
                bridgeClass.getMethod("setState", profileClass, Int::class.javaPrimitiveType)
                    .invoke(null, chromeProfile, mode.preloadPagesState)
                val readBack = bridgeClass.getMethod("getState", profileClass)
                    .invoke(null, chromeProfile) as? Int
                readBack == mode.preloadPagesState
            }.getOrDefault(false)
        } else {
            false
        }
        val intPrefOk = applyIntPref(prefService, "net.network_prediction_options", mode.networkPredictionOption)
        val preloadOk = bridgeOk || intPrefOk
        _prefStatus["net.network_prediction_options"] = preloadOk
        updatePrefState(
            "net.network_prediction_options",
            if (preloadOk) PrefApplyState.Applied else PrefApplyState.Failed("Not exposed by runtime"),
        )
        applyBoolPref(prefService, "preloading.prefetch_with_service_worker_enabled", enabled)
        applyBoolPref(prefService, "worker.service_worker_auto_preload_enabled", enabled)
        if (enabled) ensureWarmupPredictor(chromeProfile)
        return preloadOk
    }

    private fun applySafeBrowsingPrefsInternal(chromeProfile: Any?, prefService: Any?): Boolean {
        val mode = CohraPreferences.safeBrowsingMode.value
        val enabled = mode != SafeBrowsingMode.OFF
        val enhanced = mode == SafeBrowsingMode.ENHANCED
        val bridgeOk = if (chromeProfile != null) {
            runCatching {
                val profileClass = Class.forName("org.chromium.chrome.browser.profiles.Profile")
                val sbClass = Class.forName("org.chromium.chrome.browser.safe_browsing.SafeBrowsingBridge")
                val bridge = sbClass.getConstructor(profileClass).newInstance(chromeProfile)
                sbClass.getMethod("setSafeBrowsingState", Int::class.javaPrimitiveType)
                    .invoke(bridge, mode.safeBrowsingState)
                runCatching { sbClass.getMethod("enableSafeBrowsingSettingSetLocallyPref").invoke(bridge) }
                val readBack = sbClass.getMethod("getSafeBrowsingState").invoke(bridge) as? Int
                readBack == mode.safeBrowsingState
            }.getOrDefault(false)
        } else {
            false
        }
        val boolOk = applyBoolPref(prefService, "safebrowsing.enabled", enabled)
        applyBoolPref(prefService, "safebrowsing.enhanced", enhanced)
        val sbOk = bridgeOk || boolOk
        _prefStatus["safebrowsing.enabled"] = sbOk
        updatePrefState(
            "safebrowsing.enabled",
            if (sbOk) PrefApplyState.Applied else PrefApplyState.Failed("Not exposed by runtime"),
        )
        return sbOk
    }

    fun applyPreloadingPrefs() {
        if (!Cefrium.isInitialized()) return
        runCatching {
            val chromeProfile = resolveRegularChromeProfile()
            val prefService = resolvePrefService(chromeProfile)
            applyPreloadingPrefsInternal(chromeProfile, prefService)
        }
    }

    fun applySafeBrowsingPrefs() {
        if (!Cefrium.isInitialized()) return
        runCatching {
            val chromeProfile = resolveRegularChromeProfile()
            val prefService = resolvePrefService(chromeProfile)
            applySafeBrowsingPrefsInternal(chromeProfile, prefService)
        }
    }

    private fun isDataSaverRestricted(): Boolean {
        val ctx = appContextRef?.get() ?: return false
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        return cm.isActiveNetworkMetered &&
            cm.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED
    }

    fun preconnect(url: String) {
        if (!Cefrium.isInitialized() || url.isBlank()) return
        ensureEnginePrefsApplied()
        val mode = CohraPreferences.preloadPagesMode.value
        if (mode == PreloadPagesMode.OFF) return
        if (mode == PreloadPagesMode.STANDARD && isDataSaverRestricted()) return
        val target = if (url.contains("://")) url else "https://$url"
        if (!target.startsWith("http://") && !target.startsWith("https://")) return
        val schemeEnd = target.indexOf("://")
        val pathStart = target.indexOf('/', schemeEnd + 3)
        val origin = if (pathStart > 0) target.substring(0, pathStart) else target
        val now = SystemClock.elapsedRealtime()
        val prev = preconnectTimestamps[origin]
        if (prev != null && (now - prev) < PRECONNECT_THROTTLE_MS) return
        if (preconnectTimestamps.size >= MAX_PRECONNECT_CACHE) {
            preconnectTimestamps.clear()
        }
        preconnectTimestamps[origin] = now
        runCatching { CefriumProfile.getDefault().preconnect(origin) }
        // In Extended mode also invoke Chromium's predictor-backed subresource preconnect & DNS warmup.
        if (mode == PreloadPagesMode.EXTENDED) {
            runCatching {
                val wmClass = Class.forName("org.chromium.chrome.browser.WarmupManager")
                val wm = wmClass.getMethod("getInstance").invoke(null)
                val chromeProfile = resolveRegularChromeProfile()
                if (chromeProfile != null) {
                    val profileClass = Class.forName("org.chromium.chrome.browser.profiles.Profile")
                    wmClass.getMethod("maybePreconnectUrlAndSubResources", profileClass, String::class.java)
                        .invoke(wm, chromeProfile, target)
                }
            }
        }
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

    internal fun trackSession(session: CohraTabSession) {
        synchronized(liveSessions) { liveSessions.add(session) }
    }

    internal fun markActive(session: CohraTabSession) {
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

    /** Collects all live opener sessions that must stay alive so window.opener / OAuth popups never break. */
    private fun protectedSessions(keep: CohraTabSession?): Set<CohraTabSession> {
        val protected = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<CohraTabSession, Boolean>())
        if (keep != null) protected.add(keep)
        val snapshot = synchronized(liveSessions) { liveSessions.toList() }
        val bgAudioEnabled = CohraPreferences.backgroundAudioEnabled.value
        // Protect any tab actively playing audio while Background audio playback is enabled.
        if (bgAudioEnabled) {
            snapshot.forEach { s ->
                if (s.hasLiveBrowser() &&
                    CohraMediaServicePolicy.shouldProtectFromHibernation(
                        isPlayingAudio = s.isPlayingAudio(),
                        backgroundAudioEnabled = true,
                    )
                ) {
                    protected.add(s)
                }
            }
        }
        // Protect openers of any live popup (and recursively if a popup opened another popup).
        var changed = true
        while (changed) {
            changed = false
            snapshot.forEach { s ->
                if (!s.hasLiveBrowser()) return@forEach
                val opener = s.openerSession?.get() ?: return@forEach
                if (opener.hasLiveBrowser() && protected.add(opener)) {
                    changed = true
                }
            }
        }
        return protected
    }

    internal fun evictIfNeeded(keep: CohraTabSession) {
        val limit = config.maxLiveBrowsers.coerceAtLeast(1)
        val protected = protectedSessions(keep)
        val toHibernate = mutableListOf<CohraTabSession>()
        synchronized(lruBrowsers) {
            lruBrowsers.removeAll { ref ->
                val s = ref.get()
                s == null || !s.hasLiveBrowser()
            }
            var remainingLive = lruBrowsers.size
            val it = lruBrowsers.iterator()
            while (it.hasNext() && remainingLive >= limit) {
                val candidate = it.next().get()
                if (candidate == null || !candidate.hasLiveBrowser()) {
                    it.remove()
                    remainingLive--
                    continue
                }
                if (candidate !in protected) {
                    toHibernate.add(candidate)
                    it.remove()
                    remainingLive--
                }
            }
        }
        if (toHibernate.isNotEmpty()) {
            toHibernate.forEach { it.hibernate() }
            reapIdleRenderers()
        }
    }

    /**
     * Schedules a single timer for the earliest background tab that will cross
     * [CohraPreferences.tabHibernationTimeout]. Runs zero timers when no background tabs are live.
     */
    fun scheduleIdleHibernationSweep() {
        mainHandler.removeCallbacks(idleSweepRunnable)
        val timeoutMs = CohraPreferences.tabHibernationTimeout.value.durationMs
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
     * [CohraPreferences.tabHibernationTimeout], then reaps unused renderer processes.
     */
    fun hibernateIdleTabs() {
        val timeoutMs = CohraPreferences.tabHibernationTimeout.value.durationMs
        val keep = activeSession?.get()
        val protected = protectedSessions(keep)
        val now = SystemClock.elapsedRealtime()
        val toHibernate = mutableListOf<CohraTabSession>()

        synchronized(lruBrowsers) {
            val it = lruBrowsers.iterator()
            while (it.hasNext()) {
                val s = it.next().get()
                if (s == null || !s.hasLiveBrowser()) {
                    it.remove()
                } else if (s !in protected && s.lastBackgroundedAtMs > 0L && (now - s.lastBackgroundedAtMs) >= timeoutMs) {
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

    internal fun forEachLiveSession(action: (CohraTabSession) -> Unit) {
        val snapshot = synchronized(liveSessions) { liveSessions.toList() }
        snapshot.forEach { session ->
            if (session.hasLiveBrowser()) {
                action(session)
            }
        }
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
        val protected = protectedSessions(keep)
        val toHibernate = mutableListOf<CohraTabSession>()
        synchronized(lruBrowsers) {
            val it = lruBrowsers.iterator()
            while (it.hasNext()) {
                val s = it.next().get()
                if (s == null || !s.hasLiveBrowser()) {
                    it.remove()
                } else if (s !in protected) {
                    toHibernate.add(s)
                    it.remove()
                }
            }
        }
        toHibernate.forEach { it.hibernate() }
        if (isCritical) {
            clearAllCaches()
            preconnectTimestamps.clear()
        }
        AdBlockFilterManager.trimMemory()
        CohraDarkWebEngine.trimMemory()
        FaviconCache.trimMemory(isCritical)
        ExtensionsManager.trimMemory()
        reapIdleRenderers()
        scheduleIdleHibernationSweep()
    }

    fun reapIdleRenderers() {
        if (!Cefrium.isInitialized()) return
        runCatching { CefriumBrowser.reapUnusedRenderers() }
    }

    fun syncAdBlockExceptions(hosts: Set<String>) {
        if (!Cefrium.isInitialized()) return
        runCatching {
            CefriumProfile.getDefault().setAdBlockExceptions(hosts)
        }
    }

    fun applyGlobalBackgroundAudio(enabled: Boolean) {
        forEachLiveSession { it.applyBackgroundMediaAllowed(enabled) }
    }

    fun applyForceZoomToLiveTabs() {
        forEachLiveSession { it.applyForceZoomIfEnabled() }
    }

    fun applyGlobalAdBlock(enabled: Boolean, context: Context? = null) {
        if (enabled && context != null) {
            ensureAdRulesLoaded(context.applicationContext)
        }
        synchronized(liveSessions) { liveSessions.toList() }.forEach { it.applyAdBlock(enabled) }
    }

    fun applyGlobalDarkMode(enabled: Boolean) {
        synchronized(liveSessions) { liveSessions.toList() }.forEach { it.applyDarkMode(enabled) }
    }

    fun applyGlobalDesktopMode(enabled: Boolean) {
        synchronized(liveSessions) { liveSessions.toList() }.forEach { session ->
            val currentUrl = session.state.value.url
            val resolved = if (desktopSiteKey(currentUrl).isNotEmpty()) {
                CohraPreferences.resolveDesktopModeForUrl(currentUrl)
            } else {
                enabled
            }
            val changed = session.state.value.desktopMode != resolved
            session.applyDesktopMode(resolved, reload = changed && desktopSiteKey(currentUrl).isNotEmpty())
        }
    }

    fun applyGlobalCookieFilter(enabled: Boolean) {
        synchronized(liveSessions) { liveSessions.toList() }.forEach { it.applyCookieFilter(enabled) }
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
            cefriumVersion = runCatching { Cefrium.getVersion() }.getOrDefault("0.24.1"),
            chromiumVersion = runCatching { Cefrium.getChromiumVersion() }.getOrDefault("158.0.8127.18"),
            isInitialized = initialized,
            liveBrowsers = if (initialized) runCatching { CefriumBrowser.liveBrowserCount() }.getOrDefault(0) else 0,
            activeRenderers = if (initialized) runCatching { CefriumBrowser.activeRenderProcessCount() }.getOrDefault(0) else 0,
            zeroFrameRenderers = if (initialized) runCatching { CefriumBrowser.zeroFrameRenderProcessCount() }.getOrDefault(0) else 0,
            totalRenderFrames = if (initialized) runCatching { CefriumBrowser.totalRenderFrameHostCount() }.getOrDefault(0) else 0,
            prefStatus = prefSupportSnapshot(),
            prefStates = _prefStates.value,
        )
    }

    private fun allowCookie(url: String, firstPartyUrl: String): Boolean {
        if (!CohraPreferences.blockThirdPartyCookies.value) return true
        // Empty site-for-cookies indicates a cross-site nested frame (third-party request).
        if (firstPartyUrl.isEmpty()) return false
        if (hasSameHostFastPath(url, firstPartyUrl)) return true
        val reqSite = registrableSite(url)
        val topSite = registrableSite(firstPartyUrl)
        if (reqSite.isEmpty() || topSite.isEmpty()) return true
        return reqSite == topSite
    }

    /** Zero-allocation ASCII case-insensitive host equality check before full eTLD+1 parsing. */
    private fun hasSameHostFastPath(a: String, b: String): Boolean {
        val aScheme = a.indexOf("://")
        val bScheme = b.indexOf("://")
        if (aScheme < 0 || bScheme < 0) return false
        val aStart = aScheme + 3
        val bStart = bScheme + 3
        var aEnd = a.length
        for (i in aStart until a.length) {
            val c = a[i]
            if (c == '/' || c == '?' || c == '#' || c == ':') {
                aEnd = i
                break
            }
        }
        var bEnd = b.length
        for (i in bStart until b.length) {
            val c = b[i]
            if (c == '/' || c == '?' || c == '#' || c == ':') {
                bEnd = i
                break
            }
        }
        val aLen = aEnd - aStart
        if (aLen <= 0 || aLen != (bEnd - bStart)) return false
        for (i in 0 until aLen) {
            if (!a[aStart + i].equals(b[bStart + i], ignoreCase = true)) return false
        }
        return true
    }

    /** Fast allocation-light eTLD+1 approximation for third-party cookie gating on network thread. */
    private fun registrableSite(rawUrl: String): String {
        val schemeEnd = rawUrl.indexOf("://")
        if (schemeEnd < 0) return ""
        val hostStart = schemeEnd + 3
        var hostEnd = rawUrl.length
        for (i in hostStart until rawUrl.length) {
            val c = rawUrl[i]
            if (c == '/' || c == '?' || c == '#' || c == ':') {
                hostEnd = i
                break
            }
        }
        if (hostEnd <= hostStart) return ""
        val host = rawUrl.substring(hostStart, hostEnd).lowercase()
        if (host == "localhost" || host.first().isDigit() || host.indexOf(':') >= 0) return host
        val lastDot = host.lastIndexOf('.')
        if (lastDot <= 0) return host
        val secondLastDot = host.lastIndexOf('.', lastDot - 1)
        if (secondLastDot < 0) return host
        val sld = host.substring(secondLastDot + 1, lastDot)
        val tld = host.substring(lastDot + 1)
        if (tld.length == 2 && sld in COMMON_SECOND_LEVEL_TLDS) {
            val thirdLastDot = host.lastIndexOf('.', secondLastDot - 1)
            return if (thirdLastDot >= 0) host.substring(thirdLastDot + 1) else host
        }
        return host.substring(secondLastDot + 1)
    }

    private val COMMON_SECOND_LEVEL_TLDS = setOf(
        "co", "com", "org", "net", "edu", "gov", "ac", "or", "ne", "go",
    )
}
