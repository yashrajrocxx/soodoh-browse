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
    private const val KEY_TAB_HIBERNATION_TIMEOUT = "tab_hibernation_timeout"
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

    private val _tabHibernationTimeout = MutableStateFlow(TabHibernationTimeout.TEN_MINUTES)
    val tabHibernationTimeout: StateFlow<TabHibernationTimeout> = _tabHibernationTimeout.asStateFlow()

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
            _tabHibernationTimeout.value =
                TabHibernationTimeout.fromKey(sp.getString(KEY_TAB_HIBERNATION_TIMEOUT, null))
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
        if (disabled.isEmpty() || hostOrUrl.isBlank()) return false
        val host = extractCleanHost(hostOrUrl).lowercase()
        if (host.isEmpty()) return false
        return disabled.any { host == it || host.endsWith(".$it") }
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
}
