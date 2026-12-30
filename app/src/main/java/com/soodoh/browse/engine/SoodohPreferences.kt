package com.soodoh.browse.engine

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class TabHibernationTimeout(
    val key: String,
    val label: String,
    val durationMs: Long,
) {
    FIVE_MINUTES("5m", "5 minutes", 5L * 60L * 1000L),
    TEN_MINUTES("10m", "10 minutes", 10L * 60L * 1000L),
    TWENTY_MINUTES("20m", "20 minutes", 20L * 60L * 1000L),
    ONE_DAY("1d", "1 day", 24L * 60L * 60L * 1000L),
    SEVEN_DAYS("7d", "7 days", 7L * 24L * 60L * 60L * 1000L);

    companion object {
        fun fromKey(key: String?): TabHibernationTimeout =
            entries.firstOrNull { it.key == key } ?: TEN_MINUTES
    }
}

enum class PreloadPagesMode(
    val key: String,
    val label: String,
    /** Chromium `PreloadPagesState`: 0=NO_PRELOADING, 1=STANDARD_PRELOADING, 2=EXTENDED_PRELOADING. */
    val preloadPagesState: Int,
    /** Chromium `net.network_prediction_options`: 0=ALWAYS, 1=WIFI_ONLY, 2=NEVER. */
    val networkPredictionOption: Int,
) {
    OFF("off", "Off", 0, 2),
    STANDARD("standard", "Standard", 1, 1),
    EXTENDED("extended", "Extended", 2, 0);

    companion object {
        fun fromKey(key: String?): PreloadPagesMode =
            entries.firstOrNull { it.key == key } ?: EXTENDED
    }
}

enum class SafeBrowsingMode(
    val key: String,
    val label: String,
    /** Chromium `SafeBrowsingState`: 0=NO_SAFE_BROWSING, 1=STANDARD_PROTECTION, 2=ENHANCED_PROTECTION. */
    val safeBrowsingState: Int,
) {
    OFF("off", "Off", 0),
    STANDARD("standard", "Standard", 1),
    ENHANCED("enhanced", "Enhanced", 2);

    companion object {
        fun fromKey(key: String?): SafeBrowsingMode =
            entries.firstOrNull { it.key == key } ?: STANDARD
    }
}

/**
 * Device-local engine preferences for Soodoh Browser.
 * Dark mode for websites inherits the system `prefers-color-scheme` when unset (`null`).
 */
object SoodohPreferences {
    private const val PREFS_NAME = "soodoh_browser_prefs"
    private const val KEY_AD_BLOCK = "ad_block_enabled"
    private const val KEY_BLOCK_3P_COOKIES = "block_third_party_cookies"
    private const val KEY_DARK_MODE_WEB = "dark_mode_websites"
    private const val KEY_DESKTOP_DEFAULT = "desktop_site_default"
    private const val KEY_DESKTOP_ENABLED_HOSTS = "desktop_enabled_hosts"
    private const val KEY_DESKTOP_DISABLED_HOSTS = "desktop_disabled_hosts"
    private const val KEY_TAB_HIBERNATION_TIMEOUT = "tab_hibernation_timeout"
    private const val KEY_PRELOAD_PAGES_MODE = "preload_pages_mode"
    private const val KEY_SAFE_BROWSING_MODE = "safe_browsing_mode"
    private const val KEY_SHIELD_DISABLED_HOSTS = "shield_disabled_hosts"
    private const val KEY_PINNED_EXTENSIONS = "pinned_extension_ids"

    @Volatile
    private var prefs: SharedPreferences? = null

    private val _adBlockEnabled = MutableStateFlow(true)
    val adBlockEnabled: StateFlow<Boolean> = _adBlockEnabled.asStateFlow()

    private val _blockThirdPartyCookies = MutableStateFlow(true)
    val blockThirdPartyCookies: StateFlow<Boolean> = _blockThirdPartyCookies.asStateFlow()

    /** `null` means inherit system night mode (`prefers-color-scheme`). */
    private val _darkModeWebsites = MutableStateFlow<Boolean?>(null)
    val darkModeWebsites: StateFlow<Boolean?> = _darkModeWebsites.asStateFlow()

    private val _desktopSiteDefault = MutableStateFlow(false)
    val desktopSiteDefault: StateFlow<Boolean> = _desktopSiteDefault.asStateFlow()

    private val _desktopEnabledHosts = MutableStateFlow<Set<String>>(emptySet())
    val desktopEnabledHosts: StateFlow<Set<String>> = _desktopEnabledHosts.asStateFlow()

    private val _desktopDisabledHosts = MutableStateFlow<Set<String>>(emptySet())
    val desktopDisabledHosts: StateFlow<Set<String>> = _desktopDisabledHosts.asStateFlow()

    private val _tabHibernationTimeout = MutableStateFlow(TabHibernationTimeout.TEN_MINUTES)
    val tabHibernationTimeout: StateFlow<TabHibernationTimeout> = _tabHibernationTimeout.asStateFlow()

    private val _preloadPagesMode = MutableStateFlow(PreloadPagesMode.EXTENDED)
    val preloadPagesMode: StateFlow<PreloadPagesMode> = _preloadPagesMode.asStateFlow()

    private val _safeBrowsingMode = MutableStateFlow(SafeBrowsingMode.STANDARD)
    val safeBrowsingMode: StateFlow<SafeBrowsingMode> = _safeBrowsingMode.asStateFlow()

    private val _shieldDisabledHosts = MutableStateFlow<Set<String>>(emptySet())
    val shieldDisabledHosts: StateFlow<Set<String>> = _shieldDisabledHosts.asStateFlow()

    private val _pinnedExtensionIds = MutableStateFlow<Set<String>>(emptySet())
    val pinnedExtensionIds: StateFlow<Set<String>> = _pinnedExtensionIds.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs = sp
            _adBlockEnabled.value = sp.getBoolean(KEY_AD_BLOCK, true)
            _blockThirdPartyCookies.value = sp.getBoolean(KEY_BLOCK_3P_COOKIES, true)
            _darkModeWebsites.value = if (sp.contains(KEY_DARK_MODE_WEB)) {
                sp.getBoolean(KEY_DARK_MODE_WEB, false)
            } else {
                null
            }
            _desktopSiteDefault.value = sp.getBoolean(KEY_DESKTOP_DEFAULT, false)
            _desktopEnabledHosts.value = sp.getStringSet(KEY_DESKTOP_ENABLED_HOSTS, emptySet())
                ?.map(::desktopSiteKey)
                ?.filter { it.isNotBlank() }
                ?.toSet()
                .orEmpty()
            _desktopDisabledHosts.value = sp.getStringSet(KEY_DESKTOP_DISABLED_HOSTS, emptySet())
                ?.map(::desktopSiteKey)
                ?.filter { it.isNotBlank() }
                ?.toSet()
                .orEmpty()
            _tabHibernationTimeout.value =
                TabHibernationTimeout.fromKey(sp.getString(KEY_TAB_HIBERNATION_TIMEOUT, null))
            _preloadPagesMode.value =
                PreloadPagesMode.fromKey(sp.getString(KEY_PRELOAD_PAGES_MODE, null))
            _safeBrowsingMode.value =
                SafeBrowsingMode.fromKey(sp.getString(KEY_SAFE_BROWSING_MODE, null))
            _shieldDisabledHosts.value = sp.getStringSet(KEY_SHIELD_DISABLED_HOSTS, emptySet())
                ?.map { it.lowercase() }
                ?.filter { it.isNotBlank() }
                ?.toSet()
                .orEmpty()
            _pinnedExtensionIds.value = sp.getStringSet(KEY_PINNED_EXTENSIONS, emptySet())
                ?.filter { it.isNotBlank() }
                ?.toSet()
                .orEmpty()
        }
    }

    fun isExtensionPinned(id: String): Boolean = id in _pinnedExtensionIds.value

    fun toggleExtensionPinned(context: Context, id: String): Boolean {
        init(context)
        if (id.isBlank()) return false
        val current = _pinnedExtensionIds.value
        val nowPinned = id !in current
        val next = if (nowPinned) current + id else current - id
        _pinnedExtensionIds.value = next
        prefs?.edit()?.putStringSet(KEY_PINNED_EXTENSIONS, next)?.apply()
        return nowPinned
    }

    fun unpinExtension(context: Context, id: String) {
        init(context)
        val current = _pinnedExtensionIds.value
        if (id !in current) return
        val next = current - id
        _pinnedExtensionIds.value = next
        prefs?.edit()?.putStringSet(KEY_PINNED_EXTENSIONS, next)?.apply()
    }

    fun isShieldDisabledForHost(hostOrUrl: String): Boolean {
        val disabled = _shieldDisabledHosts.value
        if (disabled.isEmpty() || hostOrUrl.isEmpty()) return false
        return matchesHostSetFast(hostOrUrl, disabled)
    }

    /**
     * Zero-`Uri.parse`, allocation-light host check used on Chromium's network thread.
     * Matches exact normalized host (ignoring leading `www.`/`m.`) and parent domains.
     */
    private fun matchesHostSetFast(raw: String, hosts: Set<String>): Boolean {
        val len = raw.length
        if (len == 0) return false
        val schemeIdx = raw.indexOf("://")
        var start = if (schemeIdx >= 0) schemeIdx + 3 else 0
        var end = len
        for (i in start until len) {
            val c = raw[i]
            if (c == '/' || c == '?' || c == '#' || c == ':') {
                end = i
                break
            }
        }
        if (end <= start) return false
        // Strip leading www. or m. without allocating when possible.
        if (end - start > 4 &&
            raw.regionMatches(start, "www.", 0, 4, ignoreCase = true)
        ) {
            start += 4
        } else if (end - start > 2 &&
            raw.regionMatches(start, "m.", 0, 2, ignoreCase = true)
        ) {
            start += 2
        }
        val hostLen = end - start
        if (hostLen <= 0) return false
        for (entry in hosts) {
            val eLen = entry.length
            if (eLen == 0 || eLen > hostLen) continue
            if (eLen == hostLen) {
                if (raw.regionMatches(start, entry, 0, eLen, ignoreCase = true)) return true
            } else if (raw[end - eLen - 1] == '.' &&
                raw.regionMatches(end - eLen, entry, 0, eLen, ignoreCase = true)
            ) {
                return true
            }
        }
        return false
    }

    fun toggleShieldForHost(context: Context, hostOrUrl: String): Boolean {
        init(context)
        val host = extractCleanHost(hostOrUrl).lowercase()
        if (host.isEmpty()) return false
        val current = _shieldDisabledHosts.value
        val nowDisabled = host !in current
        val next = if (nowDisabled) current + host else current - host
        _shieldDisabledHosts.value = next
        prefs?.edit()?.putStringSet(KEY_SHIELD_DISABLED_HOSTS, next)?.apply()
        SoodohEngine.syncAdBlockExceptions(next)
        return nowDisabled
    }

    fun isSystemDark(context: Context): Boolean =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    fun effectiveDarkMode(context: Context): Boolean {
        init(context)
        return _darkModeWebsites.value ?: isSystemDark(context)
    }

    fun setAdBlockEnabled(context: Context, enabled: Boolean) {
        init(context)
        if (_adBlockEnabled.value == enabled) return
        prefs?.edit()?.putBoolean(KEY_AD_BLOCK, enabled)?.apply()
        _adBlockEnabled.value = enabled
        SoodohEngine.applyGlobalAdBlock(enabled, context.applicationContext)
    }

    fun setBlockThirdPartyCookies(context: Context, enabled: Boolean) {
        init(context)
        if (_blockThirdPartyCookies.value == enabled) return
        prefs?.edit()?.putBoolean(KEY_BLOCK_3P_COOKIES, enabled)?.apply()
        _blockThirdPartyCookies.value = enabled
        SoodohEngine.applyGlobalCookieFilter(enabled)
    }

    fun setPreloadPagesMode(context: Context, mode: PreloadPagesMode) {
        init(context)
        if (_preloadPagesMode.value == mode) return
        prefs?.edit()?.putString(KEY_PRELOAD_PAGES_MODE, mode.key)?.apply()
        _preloadPagesMode.value = mode
        SoodohEngine.applyPreloadingPrefs()
    }

    fun setSafeBrowsingMode(context: Context, mode: SafeBrowsingMode) {
        init(context)
        if (_safeBrowsingMode.value == mode) return
        prefs?.edit()?.putString(KEY_SAFE_BROWSING_MODE, mode.key)?.apply()
        _safeBrowsingMode.value = mode
        SoodohEngine.applySafeBrowsingPrefs()
    }

    fun setDarkModeWebsites(context: Context, enabled: Boolean?) {
        init(context)
        if (_darkModeWebsites.value == enabled) return
        prefs?.edit()?.apply {
            if (enabled == null) remove(KEY_DARK_MODE_WEB) else putBoolean(KEY_DARK_MODE_WEB, enabled)
        }?.apply()
        _darkModeWebsites.value = enabled
        SoodohEngine.applyGlobalDarkMode(enabled ?: isSystemDark(context))
    }

    /**
     * Resolves whether [urlOrHost] should use Desktop mode, checking per-site overrides
     * first and falling back to [desktopSiteDefault] (mobile-first `false` by default).
     */
    fun resolveDesktopModeForUrl(urlOrHost: String): Boolean {
        val key = desktopSiteKey(urlOrHost)
        if (key.isEmpty()) return _desktopSiteDefault.value
        return when {
            key in _desktopEnabledHosts.value -> true
            key in _desktopDisabledHosts.value -> false
            else -> _desktopSiteDefault.value
        }
    }

    /** True if the user saved an explicit desktop/mobile choice for [urlOrHost]. */
    fun hasDesktopSiteOverride(urlOrHost: String): Boolean {
        val key = desktopSiteKey(urlOrHost)
        if (key.isEmpty()) return false
        return key in _desktopEnabledHosts.value || key in _desktopDisabledHosts.value
    }

    /**
     * Persists the user's desktop/mobile choice for [urlOrHost].
     * When the choice matches [desktopSiteDefault], the per-site override is cleared so
     * future changes to the global default apply naturally (matching Chromium Android).
     */
    fun setDesktopModeForSite(context: Context, urlOrHost: String, desktop: Boolean) {
        init(context)
        val key = desktopSiteKey(urlOrHost)
        if (key.isEmpty()) return
        val defaultDesktop = _desktopSiteDefault.value
        val curEnabled = _desktopEnabledHosts.value
        val curDisabled = _desktopDisabledHosts.value
        val nextEnabled = when {
            desktop == defaultDesktop -> curEnabled - key
            desktop -> curEnabled + key
            else -> curEnabled - key
        }
        val nextDisabled = when {
            desktop == defaultDesktop -> curDisabled - key
            !desktop -> curDisabled + key
            else -> curDisabled - key
        }
        if (nextEnabled == curEnabled && nextDisabled == curDisabled) return
        _desktopEnabledHosts.value = nextEnabled
        _desktopDisabledHosts.value = nextDisabled
        prefs?.edit()
            ?.putStringSet(KEY_DESKTOP_ENABLED_HOSTS, nextEnabled)
            ?.putStringSet(KEY_DESKTOP_DISABLED_HOSTS, nextDisabled)
            ?.apply()
    }

    fun clearDesktopSiteOverrides(context: Context) {
        init(context)
        if (_desktopEnabledHosts.value.isEmpty() && _desktopDisabledHosts.value.isEmpty()) return
        _desktopEnabledHosts.value = emptySet()
        _desktopDisabledHosts.value = emptySet()
        prefs?.edit()
            ?.remove(KEY_DESKTOP_ENABLED_HOSTS)
            ?.remove(KEY_DESKTOP_DISABLED_HOSTS)
            ?.apply()
        SoodohEngine.applyGlobalDesktopMode(_desktopSiteDefault.value)
    }

    fun setDesktopSiteDefault(context: Context, enabled: Boolean) {
        init(context)
        if (_desktopSiteDefault.value == enabled) return
        prefs?.edit()?.putBoolean(KEY_DESKTOP_DEFAULT, enabled)?.apply()
        _desktopSiteDefault.value = enabled
        SoodohEngine.applyGlobalDesktopMode(enabled)
    }

    fun setTabHibernationTimeout(context: Context, timeout: TabHibernationTimeout) {
        init(context)
        if (_tabHibernationTimeout.value == timeout) return
        prefs?.edit()?.putString(KEY_TAB_HIBERNATION_TIMEOUT, timeout.key)?.apply()
        _tabHibernationTimeout.value = timeout
        SoodohEngine.scheduleIdleHibernationSweep()
    }

    fun restoreShieldHosts(context: Context, hosts: Set<String>) {
        init(context)
        val clean = hosts.map { it.lowercase() }.filter { it.isNotBlank() }.toSet()
        _shieldDisabledHosts.value = clean
        prefs?.edit()?.putStringSet(KEY_SHIELD_DISABLED_HOSTS, clean)?.apply()
        SoodohEngine.syncAdBlockExceptions(clean)
    }

    fun applyBackupPrefs(
        context: Context,
        adBlockEnabled: Boolean,
        blockThirdPartyCookies: Boolean,
        desktopSiteDefault: Boolean,
        desktopEnabledHosts: Set<String>,
        desktopDisabledHosts: Set<String>,
        shieldDisabledHosts: Set<String>,
        tabHibernationTimeoutKey: String,
        preloadPagesModeKey: String,
        safeBrowsingModeKey: String,
        replaceExisting: Boolean,
    ) {
        init(context)
        val mergedShields = if (replaceExisting) shieldDisabledHosts else (_shieldDisabledHosts.value + shieldDisabledHosts)
        val mergedDeskOn = if (replaceExisting) desktopEnabledHosts else (_desktopEnabledHosts.value + desktopEnabledHosts)
        val mergedDeskOff = if (replaceExisting) desktopDisabledHosts else (_desktopDisabledHosts.value + desktopDisabledHosts)

        _adBlockEnabled.value = adBlockEnabled
        _blockThirdPartyCookies.value = blockThirdPartyCookies
        _desktopSiteDefault.value = desktopSiteDefault
        _desktopEnabledHosts.value = mergedDeskOn
        _desktopDisabledHosts.value = mergedDeskOff
        _shieldDisabledHosts.value = mergedShields
        val hib = TabHibernationTimeout.fromKey(tabHibernationTimeoutKey)
        val preload = PreloadPagesMode.fromKey(preloadPagesModeKey)
        val sb = SafeBrowsingMode.fromKey(safeBrowsingModeKey)
        _tabHibernationTimeout.value = hib
        _preloadPagesMode.value = preload
        _safeBrowsingMode.value = sb

        prefs?.edit()
            ?.putBoolean(KEY_AD_BLOCK, adBlockEnabled)
            ?.putBoolean(KEY_BLOCK_3P_COOKIES, blockThirdPartyCookies)
            ?.putBoolean(KEY_DESKTOP_DEFAULT, desktopSiteDefault)
            ?.putStringSet(KEY_DESKTOP_ENABLED_HOSTS, mergedDeskOn)
            ?.putStringSet(KEY_DESKTOP_DISABLED_HOSTS, mergedDeskOff)
            ?.putStringSet(KEY_SHIELD_DISABLED_HOSTS, mergedShields)
            ?.putString(KEY_TAB_HIBERNATION_TIMEOUT, hib.key)
            ?.putString(KEY_PRELOAD_PAGES_MODE, preload.key)
            ?.putString(KEY_SAFE_BROWSING_MODE, sb.key)
            ?.apply()

        SoodohEngine.syncAdBlockExceptions(mergedShields)
        SoodohEngine.applyPreloadingPrefs()
        SoodohEngine.applySafeBrowsingPrefs()
    }
}
