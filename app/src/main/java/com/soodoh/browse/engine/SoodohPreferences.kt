package com.soodoh.browse.engine

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Device-local engine preferences for Soodoh Browser.
 * Dark mode for websites inherits the system `prefers-color-scheme` when unset (`null`).
 */
object SoodohPreferences {
    private const val PREFS_NAME = "soodoh_browser_prefs"
    private const val KEY_AD_BLOCK = "ad_block_enabled"
    private const val KEY_DARK_MODE_WEB = "dark_mode_websites"
    private const val KEY_DESKTOP_DEFAULT = "desktop_site_default"

    @Volatile
    private var prefs: SharedPreferences? = null

    private val _adBlockEnabled = MutableStateFlow(true)
    val adBlockEnabled: StateFlow<Boolean> = _adBlockEnabled.asStateFlow()

    /** `null` means inherit system night mode (`prefers-color-scheme`). */
    private val _darkModeWebsites = MutableStateFlow<Boolean?>(null)
    val darkModeWebsites: StateFlow<Boolean?> = _darkModeWebsites.asStateFlow()

    private val _desktopSiteDefault = MutableStateFlow(false)
    val desktopSiteDefault: StateFlow<Boolean> = _desktopSiteDefault.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs = sp
            _adBlockEnabled.value = sp.getBoolean(KEY_AD_BLOCK, true)
            _darkModeWebsites.value = if (sp.contains(KEY_DARK_MODE_WEB)) {
                sp.getBoolean(KEY_DARK_MODE_WEB, false)
            } else {
                null
            }
            _desktopSiteDefault.value = sp.getBoolean(KEY_DESKTOP_DEFAULT, false)
        }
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
        prefs?.edit()?.putBoolean(KEY_AD_BLOCK, enabled)?.apply()
        _adBlockEnabled.value = enabled
        SoodohEngine.applyGlobalAdBlock(enabled)
    }

    fun setDarkModeWebsites(context: Context, enabled: Boolean?) {
        init(context)
        prefs?.edit()?.apply {
            if (enabled == null) remove(KEY_DARK_MODE_WEB) else putBoolean(KEY_DARK_MODE_WEB, enabled)
        }?.apply()
        _darkModeWebsites.value = enabled
        SoodohEngine.applyGlobalDarkMode(enabled ?: isSystemDark(context))
    }

    fun setDesktopSiteDefault(context: Context, enabled: Boolean) {
        init(context)
        prefs?.edit()?.putBoolean(KEY_DESKTOP_DEFAULT, enabled)?.apply()
        _desktopSiteDefault.value = enabled
        SoodohEngine.applyGlobalDesktopMode(enabled)
    }
}
