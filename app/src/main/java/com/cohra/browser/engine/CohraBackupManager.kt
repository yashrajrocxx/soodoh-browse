package com.cohra.browser.engine

import android.content.Context
import android.net.Uri
import com.cohra.browser.BuildConfig
import com.cohra.browser.state.AutoArchivePolicy
import com.cohra.browser.state.BookmarkEntry
import com.cohra.browser.state.BookmarkFolder
import com.cohra.browser.state.BrowserSettings
import com.cohra.browser.state.BrowserStore
import com.cohra.browser.state.HomepageWallpaper
import com.cohra.browser.state.HomeWidget
import com.cohra.browser.state.HomeWidgetSize
import com.cohra.browser.state.HomeWidgetType
import com.cohra.browser.state.PinSite
import com.cohra.browser.state.SearchEngine
import com.cohra.browser.state.SpeedDialFolder
import com.cohra.browser.state.SpeedDialLayout
import com.cohra.browser.state.TabBarStyle
import com.cohra.browser.ui.theme.ThemePreference
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

enum class RestoreMode { MERGE, REPLACE }

data class BackupExtensionMeta(
    val id: String,
    val name: String,
    val sourceCwsId: String?,
    val pinned: Boolean,
    val enabled: Boolean,
)

data class BackupCustomFilter(
    val title: String,
    val url: String,
)

data class BackupPayload(
    val schemaVersion: Int,
    val exportedAtMs: Long,
    val appVersion: String,
    val speedDialFolders: List<SpeedDialFolder>,
    val bookmarkFolders: List<BookmarkFolder>,
    val bookmarks: List<BookmarkEntry>,
    val settings: BrowserSettings,
    val shieldDisabledHosts: Set<String>,
    val desktopSiteDefault: Boolean,
    val desktopEnabledHosts: Set<String>,
    val desktopDisabledHosts: Set<String>,
    val adBlockEnabled: Boolean,
    val blockThirdPartyCookies: Boolean,
    val tabHibernationTimeoutKey: String,
    val preloadPagesModeKey: String,
    val safeBrowsingModeKey: String,
    val darkWebpagesEnabled: Boolean = true,
    val darkWebpagesSiteOverrides: Map<String, Int> = emptyMap(),
    val backgroundAudioEnabled: Boolean = true,
    val lockPrivateTabsEnabled: Boolean = false,
    val sitePermissions: Map<String, Map<SitePermissionType, PermissionDecision>> = emptyMap(),
    val forceEnableZoom: Boolean = false,
    val siteZoomOverrides: Map<String, Int> = emptyMap(),
    val readerThemeKey: String = ReaderTheme.DARK.key,
    val readerTypefaceKey: String = ReaderTypeface.SANS.key,
    val readerTextSizePercent: Int = 100,
    val httpsOnlyEnabled: Boolean = false,
    val secureDnsPresetKey: String = SecureDnsPreset.SYSTEM.key,
    val secureDnsCustomUrl: String = "",
    val customFilters: List<BackupCustomFilter>,
    val customRules: String,
    val extensions: List<BackupExtensionMeta>,
)

data class BackupPreview(
    val payload: BackupPayload,
    val speedDialCount: Int,
    val folderCount: Int,
    val bookmarkCount: Int,
    val customFilterCount: Int,
    val hasCustomRules: Boolean,
    val shieldAllowlistCount: Int,
    val extensionCount: Int,
    val missingCwsExtensions: List<BackupExtensionMeta>,
)

data class RestoreSummary(
    val speedDialCount: Int,
    val bookmarkCount: Int,
    val customFilterCount: Int,
    val missingCwsExtensions: List<BackupExtensionMeta>,
)

/**
 * Local-only encrypted `.cohrabackup` export & restore manager.
 *
 * Format:
 *   [4B magic "SDBK"][2B version = 1][16B random salt][12B random GCM IV][AES-256-GCM ciphertext]
 *   Key: PBKDF2WithHmacSHA256(passphrase, salt, 210_000 iterations, 256-bit AES)
 *   Plaintext: GZIP-compressed UTF-8 JSON.
 *
 * Passphrases are never persisted to disk.
 */
object CohraBackupManager {
    private val MAGIC = byteArrayOf('S'.code.toByte(), 'D'.code.toByte(), 'B'.code.toByte(), 'K'.code.toByte())
    private const val FORMAT_VERSION: Short = 1
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val GCM_TAG_BITS = 128
    private const val PBKDF2_ITERATIONS = 210_000
    private const val MAX_BACKUP_BYTES = 16 * 1024 * 1024

    fun defaultBackupFileName(): String {
        val ts = java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(java.util.Date())
        return "cohra-$ts.cohrabackup"
    }

    fun exportToUri(
        context: Context,
        store: BrowserStore,
        uri: Uri,
        passphrase: CharArray,
    ): Result<Int> {
        if (passphrase.size < 4) {
            return Result.failure(IllegalArgumentException("Use a passphrase of at least 4 characters."))
        }
        return runCatching {
            val json = buildExportJson(store).toString().toByteArray(Charsets.UTF_8)
            val compressed = gzip(json)
            val encrypted = encryptEnvelope(compressed, passphrase)
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(encrypted)
                out.flush()
            } ?: error("Could not open destination file for writing.")
            encrypted.size
        }.also {
            passphrase.fill('\u0000')
        }
    }

    fun inspectFromUri(
        context: Context,
        uri: Uri,
        passphrase: CharArray,
    ): Result<BackupPreview> {
        if (passphrase.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter your backup passphrase."))
        }
        return runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.use { input ->
                val buf = ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                var total = 0
                while (true) {
                    val n = input.read(chunk)
                    if (n <= 0) break
                    total += n
                    if (total > MAX_BACKUP_BYTES) error("Backup file exceeds maximum supported size.")
                    buf.write(chunk, 0, n)
                }
                buf.toByteArray()
            } ?: error("Could not read selected backup file.")

            val compressed = decryptEnvelope(raw, passphrase)
            val jsonStr = gunzip(compressed).toString(Charsets.UTF_8)
            val payload = parsePayload(JSONObject(jsonStr))

            val installedCwsIds = ExtensionsManager.extensions.value
                .mapNotNull { it.sourceCwsId?.lowercase() }
                .toSet()
            val missingCws = payload.extensions.filter { ext ->
                !ext.sourceCwsId.isNullOrBlank() && ext.sourceCwsId.lowercase() !in installedCwsIds
            }

            BackupPreview(
                payload = payload,
                speedDialCount = payload.speedDialFolders.sumOf { it.sites.size },
                folderCount = payload.speedDialFolders.size,
                bookmarkCount = payload.bookmarks.size,
                customFilterCount = payload.customFilters.size,
                hasCustomRules = payload.customRules.isNotBlank(),
                shieldAllowlistCount = payload.shieldDisabledHosts.size,
                extensionCount = payload.extensions.size,
                missingCwsExtensions = missingCws,
            )
        }.also {
            passphrase.fill('\u0000')
        }
    }

    fun applyBackup(
        context: Context,
        store: BrowserStore,
        payload: BackupPayload,
        mode: RestoreMode,
    ): Result<RestoreSummary> {
        val appCtx = context.applicationContext
        // Capture rollback copy in memory before mutating anything.
        val prevStoreSnapshot = store.exportBackupSnapshot()
        val prevShieldHosts = CohraPreferences.shieldDisabledHosts.value
        val prevCustomRules = AdBlockFilterManager.customRules.value

        return runCatching {
            store.applyBackupSnapshot(
                speedDialFolders = payload.speedDialFolders,
                bookmarkFolders = payload.bookmarkFolders,
                bookmarks = payload.bookmarks,
                settings = payload.settings,
                replaceExisting = (mode == RestoreMode.REPLACE),
            )

            CohraPreferences.applyBackupPrefs(
                context = appCtx,
                adBlockEnabled = payload.adBlockEnabled,
                blockThirdPartyCookies = payload.blockThirdPartyCookies,
                desktopSiteDefault = payload.desktopSiteDefault,
                desktopEnabledHosts = payload.desktopEnabledHosts,
                desktopDisabledHosts = payload.desktopDisabledHosts,
                shieldDisabledHosts = payload.shieldDisabledHosts,
                tabHibernationTimeoutKey = payload.tabHibernationTimeoutKey,
                preloadPagesModeKey = payload.preloadPagesModeKey,
                safeBrowsingModeKey = payload.safeBrowsingModeKey,
                darkWebpagesEnabled = payload.darkWebpagesEnabled,
                darkWebpagesSiteOverrides = payload.darkWebpagesSiteOverrides,
                backgroundAudioEnabled = payload.backgroundAudioEnabled,
                lockPrivateTabsEnabled = payload.lockPrivateTabsEnabled,
                sitePermissions = payload.sitePermissions,
                forceEnableZoom = payload.forceEnableZoom,
                siteZoomOverrides = payload.siteZoomOverrides,
                readerThemeKey = payload.readerThemeKey,
                readerTypefaceKey = payload.readerTypefaceKey,
                readerTextSizePercent = payload.readerTextSizePercent,
                httpsOnlyEnabled = payload.httpsOnlyEnabled,
                secureDnsPresetKey = payload.secureDnsPresetKey,
                secureDnsCustomUrl = payload.secureDnsCustomUrl,
                replaceExisting = (mode == RestoreMode.REPLACE),
            )

            payload.customFilters.forEach { cf ->
                AdBlockFilterManager.addCustomList(cf.title, cf.url)
            }
            if (mode == RestoreMode.REPLACE) {
                AdBlockFilterManager.setCustomRules(payload.customRules)
            } else if (payload.customRules.isNotBlank()) {
                val merged = buildString {
                    val existing = AdBlockFilterManager.customRules.value.trim()
                    if (existing.isNotEmpty()) {
                        append(existing)
                        append('\n')
                    }
                    append(payload.customRules.trim())
                }
                AdBlockFilterManager.setCustomRules(merged)
            }

            val installedCwsIds = ExtensionsManager.extensions.value
                .mapNotNull { it.sourceCwsId?.lowercase() }
                .toSet()
            val missingCws = payload.extensions.filter { ext ->
                !ext.sourceCwsId.isNullOrBlank() && ext.sourceCwsId.lowercase() !in installedCwsIds
            }

            RestoreSummary(
                speedDialCount = payload.speedDialFolders.sumOf { it.sites.size },
                bookmarkCount = payload.bookmarks.size,
                customFilterCount = payload.customFilters.size,
                missingCwsExtensions = missingCws,
            )
        }.onFailure {
            // Roll back on failure so partial state is never committed.
            runCatching {
                store.restoreRollbackSnapshot(prevStoreSnapshot)
                CohraPreferences.restoreShieldHosts(appCtx, prevShieldHosts)
                AdBlockFilterManager.setCustomRules(prevCustomRules)
            }
        }
    }

    private fun buildExportJson(store: BrowserStore): JSONObject {
        val state = store.state.value
        val root = JSONObject()
        root.put("schemaVersion", 1)
        root.put("exportedAtMs", System.currentTimeMillis())
        root.put("appVersion", BuildConfig.VERSION_NAME)

        val sdArr = JSONArray()
        state.speedDialFolders.forEach { f ->
            val sitesArr = JSONArray()
            f.sites.forEach { p ->
                val o = JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("keyword", p.keyword)
                    .put("domain", p.domain)
                    .put("url", p.url)
                if (p.customColorArgb != null) o.put("color", p.customColorArgb)
                sitesArr.put(o)
            }
            val widgetsArr = JSONArray()
            f.widgets.forEach { w ->
                widgetsArr.put(
                    JSONObject()
                        .put("id", w.id)
                        .put("type", w.type.name)
                        .put("size", w.size.name),
                )
            }
            val orderArr = JSONArray()
            f.itemOrder.forEach { orderArr.put(it) }
            sdArr.put(
                JSONObject()
                    .put("id", f.id)
                    .put("name", f.name)
                    .put("sites", sitesArr)
                    .put("widgets", widgetsArr)
                    .put("itemOrder", orderArr),
            )
        }
        root.put("speedDialFolders", sdArr)

        val bmFoldersArr = JSONArray()
        state.bookmarkFolders.forEach { bf ->
            bmFoldersArr.put(JSONObject().put("id", bf.id).put("name", bf.name))
        }
        root.put("bookmarkFolders", bmFoldersArr)

        val bmArr = JSONArray()
        state.bookmarks.forEach { b ->
            val o = JSONObject()
                .put("id", b.id)
                .put("title", b.title)
                .put("url", b.url)
                .put("domain", b.domain)
            if (b.folderId != null) o.put("folderId", b.folderId)
            bmArr.put(o)
        }
        root.put("bookmarks", bmArr)

        val s = state.settings
        root.put(
            "settings",
            JSONObject()
                .put("searchEngine", s.searchEngine.name)
                .put("autoArchive", s.autoArchive.name)
                .put("themePreference", s.themePreference.name)
                .put("searchSuggestionsEnabled", s.searchSuggestionsEnabled)
                .put("blockAdsAndTrackers", s.blockAdsAndTrackers)
                .put("stripTrackingLinks", s.stripTrackingLinks)
                .put("blockThirdPartyCookies", s.blockThirdPartyCookies)
                .put("homepageUrl", s.homepageUrl)
                .put("tabBarStyle", s.tabBarStyle.name)
                .put("homepageWallpaper", s.homepageWallpaper.name)
                .put("speedDialLayout", s.speedDialLayout.name)
                .put("speedDialColumns", s.speedDialColumns)
                .put("showSpeedDialTitles", s.showSpeedDialTitles)
                .put("widgetGradientsEnabled", s.widgetGradientsEnabled),
        )

        root.put(
            "enginePrefs",
            JSONObject()
                .put("adBlockEnabled", CohraPreferences.adBlockEnabled.value)
                .put("blockThirdPartyCookies", CohraPreferences.blockThirdPartyCookies.value)
                .put("desktopSiteDefault", CohraPreferences.desktopSiteDefault.value)
                .put("tabHibernationTimeout", CohraPreferences.tabHibernationTimeout.value.key)
                .put("preloadPagesMode", CohraPreferences.preloadPagesMode.value.key)
                .put("safeBrowsingMode", CohraPreferences.safeBrowsingMode.value.key)
                .put("shieldDisabledHosts", JSONArray(CohraPreferences.shieldDisabledHosts.value.toList()))
                .put("desktopEnabledHosts", JSONArray(CohraPreferences.desktopEnabledHosts.value.toList()))
                .put("desktopDisabledHosts", JSONArray(CohraPreferences.desktopDisabledHosts.value.toList()))
                .put("darkWebpagesEnabled", CohraPreferences.darkWebpagesEnabled.value)
                .put("backgroundAudioEnabled", CohraPreferences.backgroundAudioEnabled.value)
                .put("lockPrivateTabsEnabled", CohraPreferences.lockPrivateTabsEnabled.value)
                .put("sitePermissions", JSONObject(CohraSitePermissions.exportPersistentJson()))
                .put("forceEnableZoom", CohraPreferences.forceEnableZoom.value)
                .put(
                    "siteZoomOverrides",
                    JSONObject().apply {
                        CohraZoomManager.persistedSnapshot().forEach { (host, pct) ->
                            put(host, pct)
                        }
                    },
                )
                .put("readerTheme", CohraPreferences.readerTheme.value.key)
                .put("readerTypeface", CohraPreferences.readerTypeface.value.key)
                .put("readerTextSizePercent", CohraPreferences.readerTextSizePercent.value)
                .put("httpsOnlyEnabled", CohraPreferences.httpsOnlyEnabled.value)
                .put("secureDnsPreset", CohraPreferences.secureDnsPreset.value.key)
                .put("secureDnsCustomUrl", CohraPreferences.secureDnsCustomUrl.value)
                .put(
                    "darkWebpagesSiteOverrides",
                    JSONObject().apply {
                        CohraPreferences.darkWebpagesSiteOverrides.value.forEach { (host, code) ->
                            if (code == SiteDarkMode.FORCE_DARK.code || code == SiteDarkMode.FORCE_LIGHT.code) {
                                put(host, code)
                            }
                        }
                    },
                ),
        )

        val customFiltersArr = JSONArray()
        AdBlockFilterManager.lists.value.filter { !it.isBuiltIn }.forEach { fl ->
            customFiltersArr.put(JSONObject().put("title", fl.title).put("url", fl.url))
        }
        root.put(
            "adblock",
            JSONObject()
                .put("customFilters", customFiltersArr)
                .put("customRules", AdBlockFilterManager.customRules.value),
        )

        val extArr = JSONArray()
        ExtensionsManager.extensions.value.forEach { ext ->
            val o = JSONObject()
                .put("id", ext.id)
                .put("name", ext.name)
                .put("pinned", ext.pinned)
                .put("enabled", ext.enabled)
            if (!ext.sourceCwsId.isNullOrBlank()) o.put("sourceCwsId", ext.sourceCwsId)
            extArr.put(o)
        }
        root.put("extensions", extArr)

        return root
    }

    private fun parsePayload(root: JSONObject): BackupPayload {
        val schemaVersion = root.optInt("schemaVersion", 0)
        if (schemaVersion != 1) error("Unsupported backup schema version ($schemaVersion).")

        val folders = mutableListOf<SpeedDialFolder>()
        val sdArr = root.optJSONArray("speedDialFolders") ?: JSONArray()
        for (i in 0 until sdArr.length()) {
            val fo = sdArr.optJSONObject(i) ?: continue
            val sites = mutableListOf<PinSite>()
            val sa = fo.optJSONArray("sites") ?: JSONArray()
            for (j in 0 until sa.length()) {
                val so = sa.optJSONObject(j) ?: continue
                sites += PinSite(
                    id = so.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                    name = so.optString("name", "Site"),
                    keyword = so.optString("keyword", ""),
                    domain = so.optString("domain", ""),
                    url = so.optString("url", ""),
                    customColorArgb = if (so.has("color")) so.optInt("color") else null,
                )
            }
            val widgets = mutableListOf<HomeWidget>()
            val wa = fo.optJSONArray("widgets") ?: JSONArray()
            for (j in 0 until wa.length()) {
                val wo = wa.optJSONObject(j) ?: continue
                val type = runCatching { HomeWidgetType.valueOf(wo.optString("type")) }.getOrNull() ?: continue
                val size = runCatching { HomeWidgetSize.valueOf(wo.optString("size")) }.getOrDefault(HomeWidgetSize.COMPACT)
                widgets += HomeWidget(
                    id = wo.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                    type = type,
                    size = size,
                )
            }
            val order = mutableListOf<String>()
            val oa = fo.optJSONArray("itemOrder") ?: JSONArray()
            for (j in 0 until oa.length()) {
                val k = oa.optString(j)
                if (k.isNotBlank()) order += k
            }
            folders += SpeedDialFolder(
                id = fo.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                name = fo.optString("name", "Home"),
                sites = sites,
                widgets = widgets,
                itemOrder = order,
            )
        }

        val bmFolders = mutableListOf<BookmarkFolder>()
        val bfa = root.optJSONArray("bookmarkFolders") ?: JSONArray()
        for (i in 0 until bfa.length()) {
            val o = bfa.optJSONObject(i) ?: continue
            bmFolders += BookmarkFolder(
                id = o.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                name = o.optString("name", "Folder"),
            )
        }

        val bookmarks = mutableListOf<BookmarkEntry>()
        val ba = root.optJSONArray("bookmarks") ?: JSONArray()
        for (i in 0 until ba.length()) {
            val o = ba.optJSONObject(i) ?: continue
            val url = o.optString("url", "")
            if (url.isBlank()) continue
            bookmarks += BookmarkEntry(
                id = o.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                title = o.optString("title", url),
                url = url,
                domain = o.optString("domain", extractCleanHost(url)),
                folderId = o.optString("folderId").takeIf { it.isNotBlank() },
            )
        }

        val so = root.optJSONObject("settings") ?: JSONObject()
        val settings = BrowserSettings(
            searchEngine = runCatching { SearchEngine.valueOf(so.optString("searchEngine")) }.getOrDefault(SearchEngine.GOOGLE),
            autoArchive = runCatching { AutoArchivePolicy.valueOf(so.optString("autoArchive")) }.getOrDefault(AutoArchivePolicy.HOURS_24),
            themePreference = runCatching { ThemePreference.valueOf(so.optString("themePreference")) }.getOrDefault(ThemePreference.SYSTEM),
            searchSuggestionsEnabled = so.optBoolean("searchSuggestionsEnabled", true),
            blockAdsAndTrackers = so.optBoolean("blockAdsAndTrackers", true),
            stripTrackingLinks = so.optBoolean("stripTrackingLinks", true),
            blockThirdPartyCookies = so.optBoolean("blockThirdPartyCookies", true),
            homepageUrl = so.optString("homepageUrl", ""),
            tabBarStyle = runCatching { TabBarStyle.valueOf(so.optString("tabBarStyle")) }.getOrDefault(TabBarStyle.ICON_AND_TITLE),
            homepageWallpaper = runCatching { HomepageWallpaper.valueOf(so.optString("homepageWallpaper")) }.getOrDefault(HomepageWallpaper.SHIMMER),
            speedDialLayout = runCatching { SpeedDialLayout.valueOf(so.optString("speedDialLayout")) }.getOrDefault(SpeedDialLayout.GRID),
            speedDialColumns = so.optInt("speedDialColumns", 4).coerceIn(3, 5),
            showSpeedDialTitles = so.optBoolean("showSpeedDialTitles", true),
            widgetGradientsEnabled = so.optBoolean("widgetGradientsEnabled", true),
        )

        val ep = root.optJSONObject("enginePrefs") ?: JSONObject()
        fun readSet(arr: JSONArray?): Set<String> {
            if (arr == null) return emptySet()
            return buildSet {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i).trim().lowercase()
                    if (v.isNotEmpty()) add(v)
                }
            }
        }

        val ab = root.optJSONObject("adblock") ?: JSONObject()
        val customFilters = mutableListOf<BackupCustomFilter>()
        val cfa = ab.optJSONArray("customFilters") ?: JSONArray()
        for (i in 0 until cfa.length()) {
            val o = cfa.optJSONObject(i) ?: continue
            val u = o.optString("url", "").trim()
            if (u.startsWith("http://") || u.startsWith("https://")) {
                customFilters += BackupCustomFilter(
                    title = o.optString("title", extractCleanHost(u)),
                    url = u,
                )
            }
        }

        val exts = mutableListOf<BackupExtensionMeta>()
        val ea = root.optJSONArray("extensions") ?: JSONArray()
        for (i in 0 until ea.length()) {
            val o = ea.optJSONObject(i) ?: continue
            exts += BackupExtensionMeta(
                id = o.optString("id", ""),
                name = o.optString("name", "Extension"),
                sourceCwsId = o.optString("sourceCwsId").takeIf { it.isNotBlank() },
                pinned = o.optBoolean("pinned", false),
                enabled = o.optBoolean("enabled", true),
            )
        }

        return BackupPayload(
            schemaVersion = schemaVersion,
            exportedAtMs = root.optLong("exportedAtMs", 0L),
            appVersion = root.optString("appVersion", "unknown"),
            speedDialFolders = folders,
            bookmarkFolders = bmFolders,
            bookmarks = bookmarks,
            settings = settings,
            shieldDisabledHosts = readSet(ep.optJSONArray("shieldDisabledHosts")),
            desktopSiteDefault = ep.optBoolean("desktopSiteDefault", false),
            desktopEnabledHosts = readSet(ep.optJSONArray("desktopEnabledHosts")),
            desktopDisabledHosts = readSet(ep.optJSONArray("desktopDisabledHosts")),
            adBlockEnabled = ep.optBoolean("adBlockEnabled", true),
            blockThirdPartyCookies = ep.optBoolean("blockThirdPartyCookies", true),
            tabHibernationTimeoutKey = ep.optString("tabHibernationTimeout", TabHibernationTimeout.TEN_MINUTES.key),
            preloadPagesModeKey = ep.optString("preloadPagesMode", PreloadPagesMode.EXTENDED.key),
            safeBrowsingModeKey = ep.optString("safeBrowsingMode", SafeBrowsingMode.STANDARD.key),
            darkWebpagesEnabled = ep.optBoolean("darkWebpagesEnabled", true),
            backgroundAudioEnabled = ep.optBoolean("backgroundAudioEnabled", true),
            lockPrivateTabsEnabled = ep.optBoolean("lockPrivateTabsEnabled", false),
            sitePermissions = ep.optJSONObject("sitePermissions")?.let {
                SitePermissionStore.decodeFromJson(it.toString())
            }.orEmpty(),
            forceEnableZoom = ep.optBoolean("forceEnableZoom", false),
            siteZoomOverrides = ep.optJSONObject("siteZoomOverrides")?.let { o ->
                buildMap {
                    val keys = o.keys()
                    while (keys.hasNext()) {
                        val rawKey = keys.next()
                        val host = SiteZoomStore.normalizeHost(rawKey)
                        val pct = SiteZoomStore.snapToStep(o.optInt(rawKey, SiteZoomStore.DEFAULT_PERCENT))
                        if (host.isNotEmpty() && pct != SiteZoomStore.DEFAULT_PERCENT) {
                            put(host, pct)
                        }
                    }
                }
            }.orEmpty(),
            readerThemeKey = ep.optString("readerTheme", ReaderTheme.DARK.key),
            readerTypefaceKey = ep.optString("readerTypeface", ReaderTypeface.SANS.key),
            readerTextSizePercent = ep.optInt("readerTextSizePercent", 100).coerceIn(85, 140),
            httpsOnlyEnabled = ep.optBoolean("httpsOnlyEnabled", false),
            secureDnsPresetKey = ep.optString("secureDnsPreset", SecureDnsPreset.SYSTEM.key),
            secureDnsCustomUrl = ep.optString("secureDnsCustomUrl", ""),
            darkWebpagesSiteOverrides = ep.optJSONObject("darkWebpagesSiteOverrides")?.let { o ->
                buildMap {
                    val keys = o.keys()
                    while (keys.hasNext()) {
                        val rawKey = keys.next()
                        val host = CohraDarkWebEngine.normalizeHost(rawKey)
                        val code = o.optInt(rawKey, 0)
                        if (host.isNotEmpty() && (code == SiteDarkMode.FORCE_DARK.code || code == SiteDarkMode.FORCE_LIGHT.code)) {
                            put(host, code)
                        }
                    }
                }
            }.orEmpty(),
            customFilters = customFilters,
            customRules = ab.optString("customRules", ""),
            extensions = exts,
        )
    }

    private fun deriveKey(passphrase: CharArray, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(passphrase, salt, PBKDF2_ITERATIONS, 256)
        return try {
            val skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            val keyBytes = skf.generateSecret(spec).encoded
            SecretKeySpec(keyBytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    private fun encryptEnvelope(plaintext: ByteArray, passphrase: CharArray): ByteArray {
        val rng = SecureRandom()
        val salt = ByteArray(SALT_LEN).also(rng::nextBytes)
        val iv = ByteArray(IV_LEN).also(rng::nextBytes)
        val header = ByteBuffer.allocate(MAGIC.size + 2)
            .put(MAGIC)
            .putShort(FORMAT_VERSION)
            .array()

        val key = deriveKey(passphrase, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(header)
        val ciphertext = cipher.doFinal(plaintext)

        val out = ByteArrayOutputStream(header.size + salt.size + iv.size + ciphertext.size)
        out.write(header)
        out.write(salt)
        out.write(iv)
        out.write(ciphertext)
        return out.toByteArray()
    }

    private fun decryptEnvelope(envelope: ByteArray, passphrase: CharArray): ByteArray {
        val minSize = MAGIC.size + 2 + SALT_LEN + IV_LEN + 16
        if (envelope.size < minSize) error("Invalid or truncated backup file.")
        for (i in MAGIC.indices) {
            if (envelope[i] != MAGIC[i]) error("Not a valid Cohra backup file.")
        }
        val version = ByteBuffer.wrap(envelope, MAGIC.size, 2).short
        if (version != FORMAT_VERSION) error("Unsupported backup format version ($version).")

        val header = envelope.copyOfRange(0, MAGIC.size + 2)
        val saltStart = header.size
        val ivStart = saltStart + SALT_LEN
        val ctStart = ivStart + IV_LEN
        val salt = envelope.copyOfRange(saltStart, ivStart)
        val iv = envelope.copyOfRange(ivStart, ctStart)
        val ciphertext = envelope.copyOfRange(ctStart, envelope.size)

        val key = deriveKey(passphrase, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(header)
        return try {
            cipher.doFinal(ciphertext)
        } catch (_: AEADBadTagException) {
            error("Wrong passphrase or corrupted backup file.")
        }
    }

    private fun gzip(data: ByteArray): ByteArray {
        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { it.write(data) }
        return bos.toByteArray()
    }

    private fun gunzip(data: ByteArray): ByteArray {
        return GZIPInputStream(ByteArrayInputStream(data)).use { it.readBytes() }
    }
}
