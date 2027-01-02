package com.cohra.browser.state

import androidx.compose.runtime.Immutable
import com.cohra.browser.engine.EngineSuggestionProvider
import com.cohra.browser.ui.theme.ThemePreference
import java.util.UUID

const val NEW_TAB_URL = "cohra://newtab"

enum class SearchEngine(
    val label: String,
    val domain: String,
    val queryUrlPrefix: String,
    val provider: EngineSuggestionProvider,
) {
    GOOGLE("Google", "google.com", "https://www.google.com/search?q=", EngineSuggestionProvider.GOOGLE),
    BRAVE("Brave", "search.brave.com", "https://search.brave.com/search?q=", EngineSuggestionProvider.BRAVE),
    DUCKDUCKGO("DuckDuckGo", "duckduckgo.com", "https://duckduckgo.com/?q=", EngineSuggestionProvider.DUCKDUCKGO),
}

enum class AutoArchivePolicy(val label: String) {
    HOURS_24("24 hours"),
    DAYS_7("7 days"),
    NEVER("Never"),
}

enum class TabBarStyle(val label: String) {
    ICON_ONLY("Icon only"),
    ICON_AND_TITLE("Icon + name"),
}

enum class HomepageWallpaper(val label: String) {
    NONE("Solid"),
    SHIMMER("Shimmer"),
    PHOTO("Photo"),
}

enum class SpeedDialLayout(val label: String) {
    GRID("Grid"),
    LIST("List"),
}

enum class HomeWidgetType(val label: String) {
    AD_BLOCK_STATS("Ad shield"),
    CLOCK("Clock"),
    CALENDAR("Calendar"),
}

enum class HomeWidgetSize(val label: String, val spanCols: Int, val spanRows: Int) {
    COMPACT("1x2", 2, 1),
    SQUARE("2x2", 2, 2),
    WIDE("2x4", 4, 2),
}

@Immutable
data class HomeWidget(
    val id: String = UUID.randomUUID().toString(),
    val type: HomeWidgetType,
    val size: HomeWidgetSize,
)

@Immutable
sealed interface HomeGridEntry {
    val stableKey: String
    val spanCols: Int
    val spanRows: Int

    data class Widget(val widget: HomeWidget) : HomeGridEntry {
        override val stableKey: String get() = "w_${widget.id}"
        override val spanCols: Int get() = widget.size.spanCols
        override val spanRows: Int get() = widget.size.spanRows
    }

    data class Site(val site: PinSite) : HomeGridEntry {
        override val stableKey: String get() = "s_${site.id}"
        override val spanCols: Int get() = 1
        override val spanRows: Int get() = 1
    }
}

enum class OverlayPanel {
    NONE,
    BOOKMARKS,
    HISTORY,
    DOWNLOADS,
    ARCHIVE,
    ADD_PIN,
    EDIT_PIN,
    MANAGE_FOLDERS,
}

@Immutable
data class TabError(
    val url: String,
    val domain: String,
    val reason: String,
)

@Immutable
data class TabState(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val url: String,
    val domain: String,
    val loadProgress: Float = 1f,
    val isLoading: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isDesktopMode: Boolean = false,
    val isSecure: Boolean = true,
    val lastActiveTimestampMs: Long = System.currentTimeMillis(),
    val error: TabError? = null,
    val reloadNonce: Int = 0,
    val navVersion: Int = 0,
    val isPrivate: Boolean = false,
    val isPinned: Boolean = false,
    val themeColor: Int? = null,
    val parentTabId: String? = null,
) {
    val isNewTab: Boolean get() = url == NEW_TAB_URL || url == "cohra://newtab" || url.isBlank()
}

@Immutable
data class PinSite(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val keyword: String,
    val domain: String,
    val url: String,
    val customColorArgb: Int? = null,
)

@Immutable
data class SpeedDialFolder(
    val id: String,
    val name: String,
    val sites: List<PinSite> = emptyList(),
    val widgets: List<HomeWidget> = emptyList(),
    val itemOrder: List<String> = emptyList(),
) {
    /** Unified ordered list of widgets and shortcuts for the 4-column Speed Dial grid. */
    fun orderedEntries(): List<HomeGridEntry> {
        val widgetByKey = widgets.associateBy { "w_${it.id}" }
        val siteByKey = sites.associateBy { "s_${it.id}" }
        val seen = HashSet<String>(widgets.size + sites.size)
        val out = ArrayList<HomeGridEntry>(widgets.size + sites.size)

        itemOrder.forEach { key ->
            if (!seen.add(key)) return@forEach
            widgetByKey[key]?.let { out.add(HomeGridEntry.Widget(it)); return@forEach }
            siteByKey[key]?.let { out.add(HomeGridEntry.Site(it)) }
        }
        widgets.forEach { w ->
            val key = "w_${w.id}"
            if (seen.add(key)) out.add(HomeGridEntry.Widget(w))
        }
        sites.forEach { s ->
            val key = "s_${s.id}"
            if (seen.add(key)) out.add(HomeGridEntry.Site(s))
        }
        return out
    }
}

@Immutable
data class SiteSearchChip(
    val keyword: String,
    val displayName: String,
    val domain: String,
    val searchUrlPrefix: String,
)

@Immutable
data class SearchSuggestion(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val targetUrl: String,
    val domainForFavicon: String? = null,
    val isLocalMatch: Boolean = false,
)

@Immutable
data class ClipboardHint(
    val timestamp: Long,
    val isLikelyUrl: Boolean,
    val hasPlainText: Boolean,
)

@Immutable
data class ClipboardSuggestion(
    val rawText: String,
    val displayLabel: String,
    val targetUrl: String,
    val isUrl: Boolean,
)

@Immutable
data class BookmarkFolder(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
)

@Immutable
data class BookmarkEntry(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val url: String,
    val domain: String,
    val folderId: String? = null,
)

@Immutable
data class HistoryEntry(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val url: String,
    val domain: String,
    val visitedTimestampMs: Long = System.currentTimeMillis(),
)

@Immutable
data class DownloadEntry(
    val id: String = UUID.randomUUID().toString(),
    val fileName: String,
    val url: String,
    val sourceDomain: String,
    val sizeLabel: String,
    val statusLabel: String,
    val timestampMs: Long = System.currentTimeMillis(),
)

@Immutable
data class LinkPeekState(
    val url: String,
    val domain: String,
    val title: String,
)

@Immutable
data class FindState(
    val active: Boolean = false,
    val query: String = "",
    val currentIndex: Int = 0,
    val totalMatches: Int = 0,
)

@Immutable
data class BrowserSettings(
    val searchEngine: SearchEngine = SearchEngine.GOOGLE,
    val autoArchive: AutoArchivePolicy = AutoArchivePolicy.HOURS_24,
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    val searchSuggestionsEnabled: Boolean = true,
    val blockAdsAndTrackers: Boolean = true,
    val stripTrackingLinks: Boolean = true,
    val blockThirdPartyCookies: Boolean = true,
    val homepageUrl: String = "",
    val tabBarStyle: TabBarStyle = TabBarStyle.ICON_AND_TITLE,
    val homepageWallpaper: HomepageWallpaper = HomepageWallpaper.SHIMMER,
    val homepageWallpaperPhotoPath: String = "",
    val speedDialLayout: SpeedDialLayout = SpeedDialLayout.GRID,
    val speedDialColumns: Int = 4,
    val showSpeedDialTitles: Boolean = true,
    val widgetGradientsEnabled: Boolean = true,
)

@Immutable
data class BrowserState(
    val tabs: List<TabState>,
    val activeTabId: String,
    val archivedTabs: List<TabState> = emptyList(),
    val pins: List<PinSite> = emptyList(),
    val siteSearchShortcuts: List<SiteSearchChip> = emptyList(),
    val bookmarks: List<BookmarkEntry> = emptyList(),
    val bookmarkFolders: List<BookmarkFolder> = emptyList(),
    val history: List<HistoryEntry> = emptyList(),
    val downloads: List<DownloadEntry> = emptyList(),
    val settings: BrowserSettings = BrowserSettings(),
    val isSearchOpen: Boolean = false,
    val searchQuery: String = "",
    val activeSiteChip: SiteSearchChip? = null,
    val clipboardHint: ClipboardHint? = null,
    val clipboardSuggestion: ClipboardSuggestion? = null,
    val suggestions: List<SearchSuggestion> = emptyList(),
    val isSwitcherOpen: Boolean = false,
    val isIslandCollapsed: Boolean = false,
    val activePanel: OverlayPanel = OverlayPanel.NONE,
    val findState: FindState = FindState(),
    val linkPeek: LinkPeekState? = null,
    val editingPinId: String? = null,
    val speedDialFolders: List<SpeedDialFolder> = emptyList(),
    val activeFolderIndex: Int = 0,
) {
    val activeTab: TabState
        get() = tabs.firstOrNull { it.id == activeTabId }
            ?: tabs.firstOrNull()
            ?: TabState(title = "New Tab", url = NEW_TAB_URL, domain = "")

    val activeFolder: SpeedDialFolder
        get() = speedDialFolders.getOrNull(activeFolderIndex.coerceIn(0, (speedDialFolders.size - 1).coerceAtLeast(0)))
            ?: SpeedDialFolder(id = "folder_home", name = "Home", sites = pins)

    val editingPin: PinSite?
        get() = editingPinId?.let { id -> activeFolder.sites.firstOrNull { it.id == id } }
}
