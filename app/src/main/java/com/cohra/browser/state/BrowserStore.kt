package com.cohra.browser.state

import android.content.Context
import android.content.SharedPreferences
import com.cohra.browser.engine.DownloadEvent
import com.cohra.browser.engine.CohraEngine
import com.cohra.browser.engine.CohraPreferences
import com.cohra.browser.engine.desktopSiteKey
import com.cohra.browser.engine.encodeQueryParam
import com.cohra.browser.engine.extractCleanHost
import com.cohra.browser.engine.fetchLiveSuggestions
import com.cohra.browser.engine.isLikelyUrl
import com.cohra.browser.engine.normalizeNavigableUrl
import com.cohra.browser.ui.theme.ThemePreference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private val DefaultPins = listOf(
    PinSite("pin_wiki", "Wikipedia", "wikipedia", "en.wikipedia.org", "https://en.wikipedia.org"),
    PinSite("pin_gh", "GitHub", "github", "github.com", "https://github.com"),
    PinSite("pin_hn", "HN", "hn", "news.ycombinator.com", "https://news.ycombinator.com"),
    PinSite("pin_lin", "Linear", "linear", "linear.app", "https://linear.app"),
    PinSite("pin_mdn", "MDN", "mdn", "developer.mozilla.org", "https://developer.mozilla.org"),
    PinSite("pin_rd", "Reddit", "reddit", "reddit.com", "https://www.reddit.com"),
    PinSite("pin_yt", "YouTube", "youtube", "youtube.com", "https://www.youtube.com"),
)

private val DefaultSpeedDialFolders = listOf(
    SpeedDialFolder(
        id = "folder_home",
        name = "Home",
        sites = DefaultPins,
        widgets = listOf(
            HomeWidget(
                id = "w_default_shield",
                type = HomeWidgetType.AD_BLOCK_STATS,
                size = HomeWidgetSize.SQUARE,
            ),
        ),
        itemOrder = listOf("w_default_shield") + DefaultPins.map { "s_${it.id}" },
    ),
    SpeedDialFolder(
        id = "folder_shopping",
        name = "Shopping",
        sites = listOf(
            PinSite("shop_amz", "Amazon", "amazon", "amazon.com", "https://www.amazon.com"),
            PinSite("shop_flp", "Flipkart", "flipkart", "flipkart.com", "https://www.flipkart.com"),
            PinSite("shop_bb", "Best Buy", "bestbuy", "bestbuy.com", "https://www.bestbuy.com"),
            PinSite("shop_uq", "Uniqlo", "uniqlo", "uniqlo.com", "https://www.uniqlo.com"),
            PinSite("shop_ikea", "IKEA", "ikea", "ikea.com", "https://www.ikea.com"),
        ),
    ),
    SpeedDialFolder(
        id = "folder_dev",
        name = "Dev",
        sites = listOf(
            PinSite("dev_so", "Stack", "so", "stackoverflow.com", "https://stackoverflow.com"),
            PinSite("dev_kt", "Kotlin", "kotlin", "kotlinlang.org", "https://kotlinlang.org"),
            PinSite("dev_and", "Android", "android", "developer.android.com", "https://developer.android.com"),
            PinSite("dev_fig", "Figma", "figma", "figma.com", "https://www.figma.com"),
            PinSite("dev_cp", "CodePen", "codepen", "codepen.io", "https://codepen.io"),
        ),
    ),
)

private val DefaultSiteShortcuts = listOf(
    SiteSearchChip("w", "Wikipedia", "en.wikipedia.org", "https://en.wikipedia.org/w/index.php?search="),
    SiteSearchChip("gh", "GitHub", "github.com", "https://github.com/search?q="),
    SiteSearchChip("r", "Reddit", "reddit.com", "https://www.reddit.com/search/?q="),
    SiteSearchChip("yt", "YouTube", "youtube.com", "https://www.youtube.com/results?search_query="),
)

/**
 * Lean, toast-free StateFlow store persisted locally via SharedPreferences + org.json.
 * Immediately frees browser RAM when tabs close, supports customizable Speed Dial sites/colors,
 * and defers background auto-archive checks off the startup critical path.
 */
class BrowserStore(
    context: Context,
    private val onDestroyWebViews: (List<String>) -> Unit = {},
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    private val prefs: SharedPreferences = context.getSharedPreferences("cohra_browse_state_v1", Context.MODE_PRIVATE)

    private val _state: MutableStateFlow<BrowserState>
    val state: StateFlow<BrowserState>

    private var suggestionJob: Job? = null
    private var persistJob: Job? = null

    init {
        val loaded = loadPersistedState()
        _state = MutableStateFlow(loaded)
        state = _state.asStateFlow()
        scope.launch {
            autoArchiveExpiredTabs()
        }
    }

    private fun autoArchiveExpiredTabs() {
        val current = _state.value
        val windowMs = when (current.settings.autoArchive) {
            AutoArchivePolicy.HOURS_24 -> 24L * 60 * 60 * 1000
            AutoArchivePolicy.DAYS_7 -> 7L * 24 * 60 * 60 * 1000
            AutoArchivePolicy.NEVER -> return
        }
        val now = System.currentTimeMillis()
        val expired = current.tabs.filter {
            !it.isNewTab && !it.isPinned && it.id != current.activeTabId && (now - it.lastActiveTimestampMs) > windowMs
        }
        if (expired.isEmpty()) return
        val expiredIds = expired.map { it.id }.toSet()
        _state.update {
            it.copy(
                tabs = it.tabs.filterNot { t -> t.id in expiredIds },
                archivedTabs = (expired + it.archivedTabs).distinctBy { t -> t.id }.take(30),
            )
        }
        onDestroyWebViews(expiredIds.toList())
        persist()
    }

    fun openSearch(
        prefillCurrentUrl: Boolean = false,
        clipboardText: String? = null,
        clipboardHint: ClipboardHint? = null,
    ) {
        val current = _state.value
        val prefill = if (prefillCurrentUrl && !current.activeTab.isNewTab) current.activeTab.url else ""
        val clipSuggestion = parseClipboard(clipboardText, current.settings.searchEngine)
        _state.update {
            it.copy(
                isSearchOpen = true,
                searchQuery = prefill,
                activeSiteChip = null,
                clipboardHint = clipboardHint,
                clipboardSuggestion = clipSuggestion,
                isIslandCollapsed = false,
                activePanel = OverlayPanel.NONE,
                findState = FindState(),
                editingPinId = null,
            )
        }
        refreshSuggestions(prefill, null, immediate = true)
        CohraEngine.preconnect("https://${current.settings.searchEngine.domain}")
    }

    fun navigateClipboardText(raw: String?) {
        val cleaned = raw?.trim().orEmpty()
        if (cleaned.isEmpty()) return
        val engine = _state.value.settings.searchEngine
        val target = if (isLikelyUrl(cleaned)) {
            normalizeNavigableUrl(cleaned)
        } else {
            "${engine.queryUrlPrefix}${encodeQueryParam(cleaned)}"
        }
        navigateActiveTab(target, null)
    }

    fun closeSearch() {
        suggestionJob?.cancel()
        _state.update { it.copy(isSearchOpen = false, editingPinId = null) }
    }

    fun clearActiveSiteChip() {
        _state.update { it.copy(activeSiteChip = null) }
        refreshSuggestions(_state.value.searchQuery, null, immediate = true)
    }

    fun onSearchQueryChanged(raw: String) {
        val current = _state.value
        var chip = current.activeSiteChip
        var text = raw

        if (chip == null && raw.endsWith("  ")) {
            val token = raw.trim().lowercase()
            val matched = current.siteSearchShortcuts.firstOrNull {
                it.keyword.lowercase() == token || it.displayName.lowercase() == token
            } ?: current.activeFolder.sites.firstOrNull {
                it.keyword.lowercase() == token || it.name.lowercase() == token
            }?.let { pin ->
                SiteSearchChip(pin.keyword, pin.name, pin.domain, "https://${pin.domain}/search?q=")
            }
            if (matched != null && token.isNotEmpty()) {
                chip = matched
                text = ""
            }
        }

        _state.update { it.copy(searchQuery = text, activeSiteChip = chip) }
        val trimmed = text.trim()
        if (chip == null && isLikelyUrl(trimmed)) {
            CohraEngine.preconnect(normalizeNavigableUrl(trimmed))
        }
        refreshSuggestions(text, chip, immediate = false)
    }

    fun cycleSearchEngine() {
        val engines = SearchEngine.entries
        val current = _state.value.settings.searchEngine
        val next = engines[(engines.indexOf(current) + 1) % engines.size]
        _state.update { it.copy(settings = it.settings.copy(searchEngine = next)) }
        persist()
        refreshSuggestions(_state.value.searchQuery, _state.value.activeSiteChip, immediate = false)
    }

    private fun refreshSuggestions(query: String, chip: SiteSearchChip?, immediate: Boolean) {
        suggestionJob?.cancel()
        suggestionJob = scope.launch {
            val trimmed = query.trim()
            val current = _state.value
            val engine = current.settings.searchEngine

            if (trimmed.isEmpty() && chip == null) {
                _state.update { it.copy(suggestions = emptyList()) }
                return@launch
            }

            val localMatches = if (chip == null) {
                buildLocalSuggestions(trimmed, current.bookmarks, current.history, limit = 2)
            } else emptyList()

            val primaryRow = if (chip == null && trimmed.isNotEmpty()) {
                val isUrl = isLikelyUrl(trimmed)
                listOf(
                    SearchSuggestion(
                        id = "primary_${trimmed.hashCode()}",
                        title = trimmed,
                        subtitle = if (isUrl) extractCleanHost(trimmed) else null,
                        targetUrl = if (isUrl) normalizeNavigableUrl(trimmed) else "${engine.queryUrlPrefix}${encodeQueryParam(trimmed)}",
                        domainForFavicon = if (isUrl) extractCleanHost(trimmed) else null,
                    ),
                )
            } else if (chip != null && trimmed.isNotEmpty()) {
                listOf(
                    SearchSuggestion(
                        id = "chip_primary_${trimmed.hashCode()}",
                        title = trimmed,
                        subtitle = chip.domain,
                        targetUrl = "${chip.searchUrlPrefix}${encodeQueryParam(trimmed)}",
                        domainForFavicon = chip.domain,
                    ),
                )
            } else emptyList()

            val mergedInitial = (primaryRow + localMatches).distinctBy { s -> s.targetUrl }
            _state.update { it.copy(suggestions = mergedInitial) }
            // Speculatively preconnect the top matching destination (or top 2 in Extended mode).
            val preloadMode = CohraPreferences.preloadPagesMode.value
            if (preloadMode != com.cohra.browser.engine.PreloadPagesMode.OFF) {
                val limit = if (preloadMode == com.cohra.browser.engine.PreloadPagesMode.EXTENDED) 2 else 1
                mergedInitial
                    .filter { it.targetUrl.startsWith("http://") || it.targetUrl.startsWith("https://") }
                    .take(limit)
                    .forEach { CohraEngine.preconnect(it.targetUrl) }
            }

            if (!current.settings.searchSuggestionsEnabled || trimmed.length < 2) return@launch
            if (!immediate) delay(200L)

            val queryForApi = if (chip != null) "${chip.domain} $trimmed" else trimmed
            val liveStrings = fetchLiveSuggestions(queryForApi, engine.provider)
            val liveItems = liveStrings
                .filterNot { it.equals(trimmed, ignoreCase = true) }
                .take(4)
                .mapIndexed { idx, phrase ->
                    val cleanPhrase = if (chip != null) phrase.removePrefix("${chip.domain} ").trim() else phrase
                    SearchSuggestion(
                        id = "live_${engine.name}_${idx}_${cleanPhrase.hashCode()}",
                        title = cleanPhrase,
                        subtitle = if (chip != null) chip.domain else null,
                        targetUrl = if (chip != null) {
                            "${chip.searchUrlPrefix}${encodeQueryParam(cleanPhrase)}"
                        } else {
                            "${engine.queryUrlPrefix}${encodeQueryParam(cleanPhrase)}"
                        },
                        domainForFavicon = chip?.domain,
                    )
                }

            val combined = (primaryRow + liveItems + localMatches)
                .distinctBy { it.title.lowercase() }
                .take(5)
            _state.update { it.copy(suggestions = combined) }
        }
    }

    private fun buildLocalSuggestions(
        query: String,
        bookmarks: List<BookmarkEntry>,
        history: List<HistoryEntry>,
        limit: Int,
    ): List<SearchSuggestion> {
        val lower = query.lowercase()
        val combined = mutableListOf<SearchSuggestion>()
        bookmarks.filter {
            lower.isEmpty() || it.title.lowercase().contains(lower) || it.domain.lowercase().contains(lower)
        }.forEach { b ->
            combined += SearchSuggestion("bm_${b.id}", b.title, b.domain, b.url, b.domain, isLocalMatch = true)
        }
        history.filter { h ->
            combined.none { it.targetUrl == h.url } &&
                (lower.isEmpty() || h.title.lowercase().contains(lower) || h.domain.lowercase().contains(lower))
        }.forEach { h ->
            combined += SearchSuggestion("hist_${h.id}", h.title, h.domain, h.url, h.domain, isLocalMatch = true)
        }
        return combined.take(limit)
    }

    private fun parseClipboard(raw: String?, engine: SearchEngine): ClipboardSuggestion? {
        val cleaned = raw?.trim().orEmpty()
        if (cleaned.isEmpty() || cleaned.length > 180 || cleaned.contains('\n')) return null
        val isUrl = isLikelyUrl(cleaned)
        return if (isUrl) {
            val norm = normalizeNavigableUrl(cleaned)
            val host = extractCleanHost(norm)
            ClipboardSuggestion(cleaned, "Paste & go · $host", norm, isUrl = true)
        } else {
            val short = if (cleaned.length > 28) cleaned.take(28) + "…" else cleaned
            ClipboardSuggestion(cleaned, "Paste & search · \"$short\"", "${engine.queryUrlPrefix}${encodeQueryParam(cleaned)}", isUrl = false)
        }
    }

    fun submitSearch() {
        val current = _state.value
        val chip = current.activeSiteChip
        val raw = current.searchQuery.trim()
        if (raw.isEmpty() && chip == null) {
            closeSearch()
            return
        }
        val engine = current.settings.searchEngine
        val url = when {
            chip != null -> "${chip.searchUrlPrefix}${encodeQueryParam(raw.ifEmpty { chip.displayName })}"
            isLikelyUrl(raw) -> normalizeNavigableUrl(raw)
            else -> "${engine.queryUrlPrefix}${encodeQueryParam(raw)}"
        }
        navigateActiveTab(url, titleHint = raw.ifEmpty { chip?.displayName })
    }

    fun navigateActiveTab(url: String, titleHint: String? = null) {
        val normalized = normalizeNavigableUrl(url)
        val domain = extractCleanHost(normalized)
        val active = _state.value.activeTab
        val domainChanged = !domain.equals(active.domain, ignoreCase = true)
        val updated = active.copy(
            title = titleHint?.takeIf { it.isNotBlank() } ?: domain,
            url = normalized,
            domain = domain,
            isLoading = true,
            loadProgress = 0.08f,
            isDesktopMode = CohraPreferences.resolveDesktopModeForUrl(normalized),
            isSecure = normalized.startsWith("https://"),
            lastActiveTimestampMs = System.currentTimeMillis(),
            error = null,
            navVersion = active.navVersion + 1,
            themeColor = if (domainChanged) null else active.themeColor,
        )
        _state.update { state ->
            state.copy(
                tabs = state.tabs.map { if (it.id == updated.id) updated else it },
                isSearchOpen = false,
                activeSiteChip = null,
                isIslandCollapsed = false,
                activePanel = OverlayPanel.NONE,
                findState = FindState(),
                linkPeek = null,
                editingPinId = null,
            )
        }
        if (!active.isPrivate) {
            recordHistory(updated.title, updated.url, updated.domain)
        }
        persist()
    }

    fun onWebViewStateChanged(
        tabId: String,
        title: String? = null,
        url: String? = null,
        progress: Float? = null,
        isLoading: Boolean? = null,
        canGoBack: Boolean? = null,
        canGoForward: Boolean? = null,
        error: TabError? = null,
    ) {
        var shouldRecordHistory: Pair<String, String>? = null
        var anyChanged = false
        _state.update { state ->
            val current = state.tabs.firstOrNull { it.id == tabId } ?: return@update state
            val isNavigableUrl = url != null && (
                url.startsWith("http://") ||
                    url.startsWith("https://") ||
                    url.startsWith("chrome-extension://") ||
                    url.startsWith("cohra://")
                )
            val nextUrl = if (isNavigableUrl) url else current.url
            val nextDomain = extractCleanHost(nextUrl).ifBlank { current.domain }
            val nextTitle = title?.takeIf { it.isNotBlank() } ?: current.title
            val nextProgress = progress ?: current.loadProgress
            val nextLoading = isLoading ?: current.isLoading
            val nextBack = canGoBack ?: current.canGoBack
            val nextFwd = canGoForward ?: current.canGoForward
            val nextSecure = nextUrl.startsWith("https://") || nextUrl.startsWith("chrome-extension://")
            val urlChanged = isNavigableUrl && url != current.url
            val nextDesktop = if (urlChanged && desktopSiteKey(nextUrl).isNotEmpty()) {
                CohraPreferences.resolveDesktopModeForUrl(nextUrl)
            } else {
                current.isDesktopMode
            }

            if (!urlChanged &&
                nextTitle == current.title &&
                nextDomain == current.domain &&
                nextProgress == current.loadProgress &&
                nextLoading == current.isLoading &&
                nextBack == current.canGoBack &&
                nextFwd == current.canGoForward &&
                nextDesktop == current.isDesktopMode &&
                nextSecure == current.isSecure &&
                error == current.error
            ) {
                return@update state
            }
            anyChanged = true
            if (urlChanged && nextUrl.startsWith("http")) {
                shouldRecordHistory = nextTitle to nextUrl
            }
            state.copy(
                tabs = state.tabs.map { tab ->
                    if (tab.id != tabId) tab
                    else tab.copy(
                        title = nextTitle,
                        url = nextUrl,
                        domain = nextDomain,
                        loadProgress = nextProgress,
                        isLoading = nextLoading,
                        canGoBack = nextBack,
                        canGoForward = nextFwd,
                        isDesktopMode = nextDesktop,
                        isSecure = nextSecure,
                        error = error,
                        lastActiveTimestampMs = if (tab.id == state.activeTabId) {
                            System.currentTimeMillis()
                        } else {
                            tab.lastActiveTimestampMs
                        },
                    )
                },
            )
        }
        if (anyChanged) {
            shouldRecordHistory?.let { (t, u) ->
                val isPriv = _state.value.tabs.firstOrNull { it.id == tabId }?.isPrivate == true
                if (!isPriv) {
                    recordHistory(t, u, extractCleanHost(u))
                }
                persist()
            }
        }
    }

    fun clearTabErrorAndReload(tabId: String) {
        _state.update { state ->
            state.copy(
                tabs = state.tabs.map {
                    if (it.id == tabId) it.copy(error = null, isLoading = true, loadProgress = 0.08f, reloadNonce = it.reloadNonce + 1)
                    else it
                },
            )
        }
    }

    fun updateTabThemeColor(tabId: String, colorArgb: Int?) {
        _state.update { state ->
            val current = state.tabs.firstOrNull { it.id == tabId } ?: return@update state
            if (current.themeColor == colorArgb) return@update state
            state.copy(
                tabs = state.tabs.map { if (it.id == tabId) it.copy(themeColor = colorArgb) else it },
            )
        }
    }

    fun reloadActiveTab() {
        val active = _state.value.activeTab
        if (active.isNewTab) return
        _state.update { state ->
            state.copy(
                activePanel = OverlayPanel.NONE,
                tabs = state.tabs.map {
                    if (it.id == active.id) it.copy(error = null, isLoading = true, loadProgress = 0.1f, reloadNonce = it.reloadNonce + 1)
                    else it
                },
            )
        }
    }

    private fun recordHistory(title: String, url: String, domain: String) {
        if (!url.startsWith("http")) return
        val entry = HistoryEntry(
            title = title.ifBlank { domain },
            url = url,
            domain = domain,
            visitedTimestampMs = System.currentTimeMillis(),
        )
        _state.update { state ->
            state.copy(history = (listOf(entry) + state.history.filterNot { it.url == url }).take(60))
        }
    }

    fun setIslandCollapsed(collapsed: Boolean) {
        _state.update { current ->
            if (current.isIslandCollapsed == collapsed || current.activeTab.isNewTab) current
            else current.copy(isIslandCollapsed = collapsed)
        }
    }

    fun openSwitcher() {
        _state.update {
            it.copy(
                isSwitcherOpen = true,
                isSearchOpen = false,
                activePanel = OverlayPanel.NONE,
                isIslandCollapsed = false,
            )
        }
    }

    fun closeSwitcher() {
        _state.update { it.copy(isSwitcherOpen = false) }
    }

    fun selectTab(tabId: String) {
        _state.update { state ->
            val target = state.tabs.firstOrNull { it.id == tabId } ?: return@update state
            state.copy(
                activeTabId = tabId,
                isSwitcherOpen = false,
                isIslandCollapsed = false,
                isSearchOpen = false,
                findState = FindState(),
                tabs = state.tabs.map { if (it.id == tabId) target.copy(lastActiveTimestampMs = System.currentTimeMillis()) else it },
            )
        }
        persist()
    }

    fun stepAdjacentTab(delta: Int) {
        val current = _state.value
        val idx = current.tabs.indexOfFirst { it.id == current.activeTabId }.coerceAtLeast(0)
        val next = (idx + delta).coerceIn(0, current.tabs.lastIndex)
        if (next != idx) {
            val nextId = current.tabs[next].id
            val now = System.currentTimeMillis()
            _state.update { state ->
                state.copy(
                    activeTabId = nextId,
                    isIslandCollapsed = false,
                    findState = FindState(),
                    tabs = state.tabs.map { if (it.id == nextId) it.copy(lastActiveTimestampMs = now) else it },
                )
            }
            persist()
        }
    }

    fun openNewTab(
        focusSearch: Boolean = false,
        url: String? = null,
        switchToIt: Boolean = true,
        isPrivate: Boolean = false,
        clipboardText: String? = null,
        clipboardHint: ClipboardHint? = null,
        parentTabId: String? = null,
        forceWebTab: Boolean = false,
    ): String {
        val rawUrl = url?.trim().orEmpty()
        val isBlankPlaceholder = rawUrl.isEmpty() || rawUrl.equals("about:blank", ignoreCase = true)
        val tab = when {
            !isBlankPlaceholder -> {
                val norm = normalizeNavigableUrl(rawUrl)
                val domain = extractCleanHost(norm)
                TabState(
                    title = domain,
                    url = norm,
                    domain = domain,
                    isLoading = true,
                    loadProgress = 0.08f,
                    isDesktopMode = CohraPreferences.resolveDesktopModeForUrl(norm),
                    isSecure = norm.startsWith("https://"),
                    navVersion = 1,
                    isPrivate = isPrivate,
                    parentTabId = parentTabId,
                )
            }
            forceWebTab -> {
                // Adopted OAuth / window.open("") popup: must stay a real web tab (never Speed Dial)
                // so the live Chromium popup renders immediately while waiting for location redirects.
                TabState(
                    title = "Loading...",
                    url = "about:blank",
                    domain = "",
                    isLoading = true,
                    loadProgress = 0.08f,
                    isSecure = true,
                    navVersion = 1,
                    isPrivate = isPrivate,
                    parentTabId = parentTabId,
                )
            }
            else -> {
                TabState(
                    title = if (isPrivate) "Private Tab" else "New Tab",
                    url = NEW_TAB_URL,
                    domain = "",
                    isLoading = false,
                    loadProgress = 1f,
                    isPrivate = isPrivate,
                    parentTabId = parentTabId,
                )
            }
        }
        val willOpenSearch = switchToIt && focusSearch && isBlankPlaceholder && !forceWebTab
        val clipSuggestion = if (willOpenSearch) parseClipboard(clipboardText, _state.value.settings.searchEngine) else null
        _state.update { state ->
            // Insert child popup/new-tab right next to its parent tab (matches Chrome/Brave tab order).
            val nextTabs = if (parentTabId != null) {
                val parentIdx = state.tabs.indexOfFirst { it.id == parentTabId }
                if (parentIdx >= 0) {
                    state.tabs.toMutableList().apply { add(parentIdx + 1, tab) }
                } else {
                    state.tabs + tab
                }
            } else {
                state.tabs + tab
            }
            state.copy(
                tabs = nextTabs,
                activeTabId = if (switchToIt) tab.id else state.activeTabId,
                isSwitcherOpen = if (switchToIt) false else state.isSwitcherOpen,
                isSearchOpen = willOpenSearch,
                searchQuery = "",
                activeSiteChip = null,
                clipboardHint = if (willOpenSearch) clipboardHint else state.clipboardHint,
                clipboardSuggestion = if (willOpenSearch) clipSuggestion else state.clipboardSuggestion,
                suggestions = if (willOpenSearch) emptyList() else state.suggestions,
                isIslandCollapsed = false,
                activePanel = OverlayPanel.NONE,
                findState = FindState(),
                editingPinId = null,
            )
        }
        if (!isBlankPlaceholder && !isPrivate) {
            recordHistory(tab.title, tab.url, tab.domain)
        }
        persist()
        return tab.id
    }

    fun openNewPrivateTab(focusSearch: Boolean = false) {
        openNewTab(focusSearch = focusSearch, url = null, switchToIt = true, isPrivate = true)
    }

    fun openHome() {
        val hp = _state.value.settings.homepageUrl.trim()
        if (hp.isBlank() || hp.equals(NEW_TAB_URL, ignoreCase = true)) {
            val active = _state.value.activeTab
            if (active.isNewTab) return
            // Release the previous page's native browser session so tapping a new Home shortcut
            // never flashes the previous site's last painted frame before navigation paints.
            onDestroyWebViews(listOf(active.id))
            val updated = active.copy(
                title = if (active.isPrivate) "Private Tab" else "New Tab",
                url = NEW_TAB_URL,
                domain = "",
                isLoading = false,
                loadProgress = 1f,
                canGoBack = false,
                canGoForward = false,
                error = null,
                navVersion = active.navVersion + 1,
                themeColor = null,
                parentTabId = null,
            )
            _state.update { state ->
                state.copy(
                    tabs = state.tabs.map { if (it.id == updated.id) updated else it },
                    isSearchOpen = false,
                    activePanel = OverlayPanel.NONE,
                    findState = FindState(),
                )
            }
            persist()
        } else {
            navigateActiveTab(hp, titleHint = null)
        }
    }

    /** Immediately closes the tab and frees its browser RAM - zero toast/undo clutter. */
    fun closeTab(tabId: String) {
        val current = _state.value
        val closing = current.tabs.firstOrNull { it.id == tabId } ?: return
        val remaining = current.tabs.filterNot { it.id == tabId }

        if (remaining.isEmpty()) {
            val fresh = TabState(title = "New Tab", url = NEW_TAB_URL, domain = "")
            _state.update {
                it.copy(
                    tabs = listOf(fresh),
                    activeTabId = fresh.id,
                    isSwitcherOpen = false,
                    isSearchOpen = false,
                    searchQuery = "",
                    activeSiteChip = null,
                    isIslandCollapsed = false,
                    activePanel = OverlayPanel.NONE,
                    findState = FindState(),
                    linkPeek = null,
                )
            }
        } else {
            // Preserve lineage: reparent any children of the closing tab to its grandparent.
            val reparented = remaining.map { tab ->
                if (tab.parentTabId == tabId) tab.copy(parentTabId = closing.parentTabId) else tab
            }
            val idx = current.tabs.indexOfFirst { it.id == tabId }.coerceAtLeast(0)
            // Real-world browser return order:
            // 1. Live opener/parent tab (if closing a child/link-opened tab)
            // 2. Most recently active remaining tab (MRU)
            // 3. Adjacent tab fallback
            val nextActive = if (current.activeTabId == tabId) {
                val parentAlive = closing.parentTabId?.takeIf { pid -> reparented.any { it.id == pid } }
                val mruTab = reparented.maxByOrNull { it.lastActiveTimestampMs }
                    ?.takeIf { it.lastActiveTimestampMs > 0L }?.id
                parentAlive ?: mruTab ?: reparented[idx.coerceAtMost(reparented.lastIndex)].id
            } else {
                current.activeTabId
            }
            val now = System.currentTimeMillis()
            val finalTabs = reparented.map {
                if (it.id == nextActive) it.copy(lastActiveTimestampMs = now) else it
            }
            _state.update {
                it.copy(
                    tabs = finalTabs,
                    activeTabId = nextActive,
                    findState = if (current.activeTabId == tabId) FindState() else it.findState,
                    linkPeek = if (current.activeTabId == tabId) null else it.linkPeek,
                )
            }
        }
        onDestroyWebViews(listOf(tabId))
        persist()
    }

    fun closeAllTabs() {
        val oldIds = _state.value.tabs.map { it.id }
        val fresh = TabState(title = "New Tab", url = NEW_TAB_URL, domain = "")
        _state.update {
            it.copy(
                tabs = listOf(fresh),
                activeTabId = fresh.id,
                isSwitcherOpen = false,
                isSearchOpen = false,
                searchQuery = "",
                activeSiteChip = null,
                isIslandCollapsed = false,
                activePanel = OverlayPanel.NONE,
                findState = FindState(),
                linkPeek = null,
            )
        }
        onDestroyWebViews(oldIds)
        persist()
    }

    fun togglePinTab(tabId: String) {
        _state.update { state ->
            val toggled = state.tabs.map {
                if (it.id == tabId) it.copy(isPinned = !it.isPinned) else it
            }
            val sorted = toggled.filter { it.isPinned } + toggled.filterNot { it.isPinned }
            state.copy(tabs = sorted)
        }
        persist()
    }

    fun duplicateTab(tabId: String) {
        val current = _state.value
        val sourceIdx = current.tabs.indexOfFirst { it.id == tabId }
        if (sourceIdx == -1) return
        val source = current.tabs[sourceIdx]
        val clone = source.copy(
            id = UUID.randomUUID().toString(),
            isPinned = false,
            lastActiveTimestampMs = System.currentTimeMillis(),
            navVersion = if (source.isNewTab) 0 else 1,
            reloadNonce = 0,
            error = null,
            parentTabId = source.id,
        )
        val nextTabs = current.tabs.toMutableList().apply { add(sourceIdx + 1, clone) }
        _state.update {
            it.copy(
                tabs = nextTabs,
                activeTabId = clone.id,
                isSwitcherOpen = false,
                isIslandCollapsed = false,
                findState = FindState(),
            )
        }
        persist()
    }

    fun closeOtherTabs(keepTabId: String) {
        val current = _state.value
        val kept = current.tabs.filter { it.id == keepTabId || it.isPinned }
        val removedIds = current.tabs.filterNot { it.id == keepTabId || it.isPinned }.map { it.id }
        if (removedIds.isEmpty()) return
        onDestroyWebViews(removedIds)
        val nextActive = if (kept.any { it.id == current.activeTabId }) current.activeTabId else keepTabId
        _state.update {
            it.copy(
                tabs = kept,
                activeTabId = nextActive,
                isSwitcherOpen = false,
                isIslandCollapsed = false,
            )
        }
        persist()
    }

    // Speed Dial folders & customizable square tiles
    fun setActiveFolderIndex(index: Int) {
        val count = _state.value.speedDialFolders.size
        if (count == 0) return
        val clamped = index.coerceIn(0, count - 1)
        if (_state.value.activeFolderIndex == clamped) return
        _state.update { it.copy(activeFolderIndex = clamped, editingPinId = null) }
        persist()
    }

    fun stepSpeedDialFolder(delta: Int) {
        val current = _state.value
        val count = current.speedDialFolders.size
        if (count <= 1) return
        val next = (current.activeFolderIndex + delta).coerceIn(0, count - 1)
        if (next != current.activeFolderIndex) {
            _state.update { it.copy(activeFolderIndex = next, editingPinId = null) }
            persist()
        }
    }

    fun addSiteToActiveFolder(name: String, rawUrl: String, customColorArgb: Int? = null) {
        val norm = normalizeNavigableUrl(rawUrl)
        val domain = extractCleanHost(norm)
        if (domain.isBlank()) return
        val current = _state.value
        val folder = current.activeFolder
        val cleanName = name.trim().ifBlank { domain.substringBefore(".").replaceFirstChar { it.uppercase() } }
        val keyword = cleanName.lowercase().filter { it.isLetterOrDigit() }.ifBlank { domain.substringBefore(".") }
        val pin = PinSite(name = cleanName, keyword = keyword, domain = domain, url = norm, customColorArgb = customColorArgb)
        _state.update { state ->
            val updatedFolders = state.speedDialFolders.map { f ->
                if (f.id == folder.id) f.copy(sites = f.sites + pin) else f
            }
            val updatedPins = if (folder.id == "folder_home") state.pins + pin else state.pins
            state.copy(
                speedDialFolders = updatedFolders,
                pins = updatedPins,
                activePanel = OverlayPanel.NONE,
                editingPinId = null,
            )
        }
        persist()
    }

    fun updateSiteInFolder(
        folderId: String,
        pinId: String,
        newName: String,
        rawUrl: String,
        customColorArgb: Int?,
    ) {
        val norm = normalizeNavigableUrl(rawUrl)
        val domain = extractCleanHost(norm)
        if (domain.isBlank()) return
        val cleanName = newName.trim().ifBlank { domain.substringBefore(".").replaceFirstChar { it.uppercase() } }
        val keyword = cleanName.lowercase().filter { it.isLetterOrDigit() }.ifBlank { domain.substringBefore(".") }
        _state.update { state ->
            val updatedFolders = state.speedDialFolders.map { f ->
                if (f.id != folderId) f
                else f.copy(
                    sites = f.sites.map { p ->
                        if (p.id == pinId) p.copy(
                            name = cleanName,
                            keyword = keyword,
                            domain = domain,
                            url = norm,
                            customColorArgb = customColorArgb,
                        ) else p
                    },
                )
            }
            val homeSites = updatedFolders.firstOrNull { it.id == "folder_home" }?.sites ?: state.pins
            state.copy(
                speedDialFolders = updatedFolders,
                pins = if (folderId == "folder_home") homeSites else state.pins,
                activePanel = OverlayPanel.NONE,
                editingPinId = null,
            )
        }
        persist()
    }

    fun removeSiteFromFolder(folderId: String, pinId: String) {
        _state.update { state ->
            val updatedFolders = state.speedDialFolders.map { f ->
                if (f.id == folderId) f.copy(sites = f.sites.filterNot { it.id == pinId }) else f
            }
            val updatedPins = if (folderId == "folder_home") state.pins.filterNot { it.id == pinId } else state.pins
            state.copy(
                speedDialFolders = updatedFolders,
                pins = updatedPins,
                editingPinId = null,
                activePanel = if (state.activePanel == OverlayPanel.EDIT_PIN) OverlayPanel.NONE else state.activePanel,
            )
        }
        persist()
    }

    fun reorderSitesInFolder(folderId: String, fromIndex: Int, toIndex: Int) {
        if (fromIndex == toIndex) return
        _state.update { state ->
            val updatedFolders = state.speedDialFolders.map { f ->
                if (f.id != folderId) f
                else {
                    val mutable = f.sites.toMutableList()
                    if (fromIndex !in mutable.indices || toIndex !in mutable.indices) f
                    else {
                        val moved = mutable.removeAt(fromIndex)
                        mutable.add(toIndex, moved)
                        f.copy(sites = mutable)
                    }
                }
            }
            val homeSites = updatedFolders.firstOrNull { it.id == "folder_home" }?.sites ?: state.pins
            state.copy(
                speedDialFolders = updatedFolders,
                pins = if (folderId == "folder_home") homeSites else state.pins,
            )
        }
        persist()
    }

    fun addWidgetToFolder(folderId: String, type: HomeWidgetType, size: HomeWidgetSize) {
        val newWidget = HomeWidget(type = type, size = size)
        _state.update { state ->
            val updatedFolders = state.speedDialFolders.map { f ->
                if (f.id != folderId) f
                else {
                    val existingKeys = f.orderedEntries().map { it.stableKey }
                    val newKey = "w_${newWidget.id}"
                    f.copy(
                        widgets = listOf(newWidget) + f.widgets,
                        itemOrder = listOf(newKey) + existingKeys,
                    )
                }
            }
            state.copy(speedDialFolders = updatedFolders)
        }
        persist()
    }

    fun removeWidgetFromFolder(folderId: String, widgetId: String) {
        val removeKey = "w_$widgetId"
        _state.update { state ->
            val updatedFolders = state.speedDialFolders.map { f ->
                if (f.id != folderId) f
                else f.copy(
                    widgets = f.widgets.filterNot { it.id == widgetId },
                    itemOrder = f.itemOrder.filterNot { it == removeKey },
                )
            }
            state.copy(speedDialFolders = updatedFolders)
        }
        persist()
    }

    fun resizeWidgetInFolder(folderId: String, widgetId: String, newSize: HomeWidgetSize) {
        _state.update { state ->
            val updatedFolders = state.speedDialFolders.map { f ->
                if (f.id != folderId) f
                else f.copy(
                    widgets = f.widgets.map { w ->
                        if (w.id == widgetId) w.copy(size = newSize) else w
                    },
                )
            }
            state.copy(speedDialFolders = updatedFolders)
        }
        persist()
    }

    fun reorderEntriesInFolder(folderId: String, fromKey: String, toKey: String) {
        if (fromKey == toKey) return
        _state.update { state ->
            val updatedFolders = state.speedDialFolders.map { f ->
                if (f.id != folderId) f
                else {
                    val entries = f.orderedEntries().map { it.stableKey }.toMutableList()
                    val fromIdx = entries.indexOf(fromKey)
                    val toIdx = entries.indexOf(toKey)
                    if (fromIdx < 0 || toIdx < 0) f
                    else {
                        val moved = entries.removeAt(fromIdx)
                        entries.add(toIdx, moved)
                        val siteMap = f.sites.associateBy { "s_${it.id}" }
                        val reorderedSites = entries.mapNotNull { siteMap[it] }
                        f.copy(
                            sites = if (reorderedSites.size == f.sites.size) reorderedSites else f.sites,
                            itemOrder = entries,
                        )
                    }
                }
            }
            val homeSites = updatedFolders.firstOrNull { it.id == "folder_home" }?.sites ?: state.pins
            state.copy(
                speedDialFolders = updatedFolders,
                pins = if (folderId == "folder_home") homeSites else state.pins,
            )
        }
        persist()
    }

    /** Moves either a shortcut (`s_<id>`) or widget (`w_<id>`) to another Speed Dial folder. */
    fun moveEntryToFolder(
        fromFolderId: String,
        entryKey: String,
        toFolderId: String,
        switchPage: Boolean = true,
    ) {
        if (fromFolderId == toFolderId) return
        _state.update { state ->
            val fromFolder = state.speedDialFolders.firstOrNull { it.id == fromFolderId } ?: return@update state
            val toIdx = state.speedDialFolders.indexOfFirst { it.id == toFolderId }
            if (toIdx == -1) return@update state

            val siteToMove = if (entryKey.startsWith("s_")) {
                fromFolder.sites.firstOrNull { "s_${it.id}" == entryKey }
            } else {
                null
            }
            val widgetToMove = if (entryKey.startsWith("w_")) {
                fromFolder.widgets.firstOrNull { "w_${it.id}" == entryKey }
            } else {
                null
            }
            if (siteToMove == null && widgetToMove == null) return@update state

            val updatedFolders = state.speedDialFolders.map { f ->
                when (f.id) {
                    fromFolderId -> {
                        val remainingOrder = f.orderedEntries()
                            .map { it.stableKey }
                            .filterNot { it == entryKey }
                        f.copy(
                            sites = if (siteToMove != null) f.sites.filterNot { it.id == siteToMove.id } else f.sites,
                            widgets = if (widgetToMove != null) f.widgets.filterNot { it.id == widgetToMove.id } else f.widgets,
                            itemOrder = remainingOrder,
                        )
                    }
                    toFolderId -> {
                        val nextOrder = f.orderedEntries().map { it.stableKey }.toMutableList().apply {
                            removeAll { it == entryKey }
                            add(entryKey)
                        }
                        f.copy(
                            sites = if (siteToMove != null) f.sites + siteToMove else f.sites,
                            widgets = if (widgetToMove != null) f.widgets + widgetToMove else f.widgets,
                            itemOrder = nextOrder,
                        )
                    }
                    else -> f
                }
            }
            val homeSites = updatedFolders.firstOrNull { it.id == "folder_home" }?.sites ?: state.pins
            state.copy(
                speedDialFolders = updatedFolders,
                pins = homeSites,
                activeFolderIndex = if (switchPage) toIdx else state.activeFolderIndex,
            )
        }
        persist()
    }

    fun openEditPin(pinId: String) {
        _state.update { it.copy(editingPinId = pinId, activePanel = OverlayPanel.EDIT_PIN) }
    }

    fun addSpeedDialFolder(rawName: String) {
        val cleanName = rawName.trim()
        if (cleanName.isEmpty()) return
        val folder = SpeedDialFolder(
            id = "folder_${UUID.randomUUID().toString().take(8)}",
            name = cleanName,
            sites = emptyList(),
        )
        _state.update { state ->
            val updated = state.speedDialFolders + folder
            state.copy(
                speedDialFolders = updated,
                activeFolderIndex = updated.lastIndex,
                editingPinId = null,
            )
        }
        persist()
    }

    fun renameSpeedDialFolder(folderId: String, rawName: String) {
        val cleanName = rawName.trim()
        if (cleanName.isEmpty()) return
        _state.update { state ->
            state.copy(
                speedDialFolders = state.speedDialFolders.map { f ->
                    if (f.id == folderId) f.copy(name = cleanName) else f
                },
            )
        }
        persist()
    }

    fun deleteSpeedDialFolder(folderId: String) {
        _state.update { state ->
            if (state.speedDialFolders.size <= 1) return@update state
            val removeIdx = state.speedDialFolders.indexOfFirst { it.id == folderId }
            if (removeIdx == -1) return@update state
            val updated = state.speedDialFolders.filterNot { it.id == folderId }
            val nextIdx = when {
                state.activeFolderIndex > removeIdx -> state.activeFolderIndex - 1
                state.activeFolderIndex >= updated.size -> updated.lastIndex
                else -> state.activeFolderIndex
            }.coerceIn(0, updated.lastIndex)
            state.copy(
                speedDialFolders = updated,
                activeFolderIndex = nextIdx,
                pins = updated.firstOrNull { it.id == "folder_home" }?.sites ?: updated.first().sites,
                editingPinId = null,
            )
        }
        persist()
    }

    fun moveSpeedDialFolder(fromIndex: Int, toIndex: Int) {
        if (fromIndex == toIndex) return
        _state.update { state ->
            val mutable = state.speedDialFolders.toMutableList()
            if (fromIndex !in mutable.indices || toIndex !in mutable.indices) return@update state
            val activeId = mutable.getOrNull(state.activeFolderIndex)?.id
            val moved = mutable.removeAt(fromIndex)
            mutable.add(toIndex, moved)
            val nextActiveIdx = activeId?.let { id -> mutable.indexOfFirst { it.id == id } }
                ?.takeIf { it >= 0 }
                ?: state.activeFolderIndex.coerceIn(0, mutable.lastIndex)
            state.copy(
                speedDialFolders = mutable,
                activeFolderIndex = nextActiveIdx,
            )
        }
        persist()
    }

    fun moveSiteToFolder(fromFolderId: String, pinId: String, toFolderId: String) {
        if (fromFolderId == toFolderId) return
        _state.update { state ->
            val fromFolder = state.speedDialFolders.firstOrNull { it.id == fromFolderId } ?: return@update state
            val pin = fromFolder.sites.firstOrNull { it.id == pinId } ?: return@update state
            val toIdx = state.speedDialFolders.indexOfFirst { it.id == toFolderId }
            if (toIdx == -1) return@update state
            val updated = state.speedDialFolders.map { f ->
                when (f.id) {
                    fromFolderId -> f.copy(sites = f.sites.filterNot { it.id == pinId })
                    toFolderId -> f.copy(sites = f.sites + pin)
                    else -> f
                }
            }
            val homeSites = updated.firstOrNull { it.id == "folder_home" }?.sites ?: state.pins
            state.copy(
                speedDialFolders = updated,
                pins = homeSites,
                activeFolderIndex = toIdx,
                editingPinId = null,
                activePanel = if (state.activePanel == OverlayPanel.EDIT_PIN) OverlayPanel.NONE else state.activePanel,
            )
        }
        persist()
    }

    fun startEditingPin(pinId: String?) {
        _state.update { it.copy(editingPinId = pinId) }
    }

    fun openPanel(panel: OverlayPanel) {
        _state.update { it.copy(activePanel = panel) }
    }

    fun closePanel() {
        _state.update { it.copy(activePanel = OverlayPanel.NONE, editingPinId = null) }
    }

    fun toggleDesktopMode(reload: Boolean = true) {
        val active = _state.value.activeTab
        setActiveTabDesktopMode(!active.isDesktopMode, reload = reload)
    }

    fun setActiveTabDesktopMode(desktop: Boolean, reload: Boolean = true) {
        val active = _state.value.activeTab
        _state.update { state ->
            state.copy(
                activePanel = OverlayPanel.NONE,
                tabs = state.tabs.map {
                    if (it.id == active.id) {
                        it.copy(
                            isDesktopMode = desktop,
                            reloadNonce = if (reload) it.reloadNonce + 1 else it.reloadNonce,
                        )
                    } else {
                        it
                    }
                },
            )
        }
        persist()
    }

    fun setTabDesktopMode(tabId: String, desktop: Boolean) {
        var changed = false
        _state.update { state ->
            val current = state.tabs.firstOrNull { it.id == tabId } ?: return@update state
            if (current.isDesktopMode == desktop) return@update state
            changed = true
            state.copy(
                tabs = state.tabs.map {
                    if (it.id == tabId) it.copy(isDesktopMode = desktop) else it
                },
            )
        }
        if (changed) persist()
    }

    fun syncDesktopModesWithPreferences() {
        var changed = false
        _state.update { state ->
            val nextTabs = state.tabs.map { tab ->
                val resolved = if (desktopSiteKey(tab.url).isNotEmpty()) {
                    CohraPreferences.resolveDesktopModeForUrl(tab.url)
                } else {
                    CohraPreferences.desktopSiteDefault.value
                }
                if (tab.isDesktopMode != resolved) {
                    changed = true
                    tab.copy(isDesktopMode = resolved)
                } else {
                    tab
                }
            }
            if (changed) state.copy(tabs = nextTabs) else state
        }
        if (changed) persist()
    }

    fun toggleBookmarkActive() {
        val active = _state.value.activeTab
        if (active.isNewTab) return
        val exists = _state.value.bookmarks.any { it.url == active.url }
        _state.update { state ->
            state.copy(
                bookmarks = if (exists) state.bookmarks.filterNot { it.url == active.url }
                else listOf(BookmarkEntry(title = active.title, url = active.url, domain = active.domain)) + state.bookmarks,
            )
        }
        persist()
    }

    fun addBookmark(title: String, rawUrl: String, folderId: String? = null) {
        val norm = normalizeNavigableUrl(rawUrl)
        val domain = extractCleanHost(norm)
        if (domain.isBlank()) return
        val cleanTitle = title.trim().ifBlank { domain }
        val validFolder = folderId?.takeIf { id -> _state.value.bookmarkFolders.any { it.id == id } }
        val entry = BookmarkEntry(title = cleanTitle, url = norm, domain = domain, folderId = validFolder)
        _state.update { state ->
            state.copy(bookmarks = listOf(entry) + state.bookmarks.filterNot { it.url == norm })
        }
        persist()
    }

    fun removeBookmark(id: String) {
        _state.update { it.copy(bookmarks = it.bookmarks.filterNot { b -> b.id == id }) }
        persist()
    }

    fun updateBookmark(id: String, title: String, rawUrl: String, folderId: String? = null) {
        val norm = normalizeNavigableUrl(rawUrl)
        val domain = extractCleanHost(norm)
        if (domain.isBlank()) return
        val cleanTitle = title.trim().ifBlank { domain }
        val validFolder = folderId?.takeIf { fid -> _state.value.bookmarkFolders.any { it.id == fid } }
        _state.update { state ->
            state.copy(
                bookmarks = state.bookmarks.map { b ->
                    if (b.id == id) b.copy(title = cleanTitle, url = norm, domain = domain, folderId = validFolder) else b
                },
            )
        }
        persist()
    }

    fun addBookmarkFolder(rawName: String): String? {
        val cleanName = rawName.trim()
        if (cleanName.isEmpty()) return null
        val folder = BookmarkFolder(
            id = "bmf_${UUID.randomUUID().toString().take(8)}",
            name = cleanName,
        )
        _state.update { state ->
            state.copy(bookmarkFolders = state.bookmarkFolders + folder)
        }
        persist()
        return folder.id
    }

    fun renameBookmarkFolder(folderId: String, rawName: String) {
        val cleanName = rawName.trim()
        if (cleanName.isEmpty()) return
        _state.update { state ->
            state.copy(
                bookmarkFolders = state.bookmarkFolders.map { f ->
                    if (f.id == folderId) f.copy(name = cleanName) else f
                },
            )
        }
        persist()
    }

    fun deleteBookmarkFolder(folderId: String) {
        _state.update { state ->
            state.copy(
                bookmarkFolders = state.bookmarkFolders.filterNot { it.id == folderId },
                bookmarks = state.bookmarks.map { b ->
                    if (b.folderId == folderId) b.copy(folderId = null) else b
                },
            )
        }
        persist()
    }

    fun moveBookmarkFolder(fromIndex: Int, toIndex: Int) {
        if (fromIndex == toIndex) return
        _state.update { state ->
            val mutable = state.bookmarkFolders.toMutableList()
            if (fromIndex !in mutable.indices || toIndex !in mutable.indices) return@update state
            val moved = mutable.removeAt(fromIndex)
            mutable.add(toIndex, moved)
            state.copy(bookmarkFolders = mutable)
        }
        persist()
    }

    fun moveBookmarkToFolder(id: String, folderId: String?) {
        val validFolder = folderId?.takeIf { fid -> _state.value.bookmarkFolders.any { it.id == fid } }
        _state.update { state ->
            state.copy(
                bookmarks = state.bookmarks.map { b ->
                    if (b.id == id) b.copy(folderId = validFolder) else b
                },
            )
        }
        persist()
    }

    fun deleteHistory(id: String) {
        _state.update { it.copy(history = it.history.filterNot { h -> h.id == id }) }
        persist()
    }

    fun clearHistory() {
        _state.update { it.copy(history = emptyList()) }
        persist()
    }

    /** Clears history entries visited within [durationMs] of now, or all history when null. */
    fun clearHistorySince(durationMs: Long?) {
        if (durationMs == null) {
            clearHistory()
            return
        }
        val cutoff = System.currentTimeMillis() - durationMs
        _state.update { state ->
            state.copy(history = state.history.filter { it.visitedTimestampMs < cutoff })
        }
        persist()
    }

    fun applyDownloadEvent(event: DownloadEvent) {
        fun formatBytes(bytes: Long): String = when {
            bytes <= 0L -> "-"
            bytes < 1024L * 1024L -> "${(bytes / 1024L).coerceAtLeast(1L)} KB"
            else -> String.format("%.1f MB", bytes / (1024f * 1024f))
        }
        when (event) {
            is DownloadEvent.Started -> {
                val id = "dl_${event.id}"
                val url = event.url.orEmpty()
                val domain = extractCleanHost(url)
                val sizeStr = if (event.totalBytes > 0L) formatBytes(event.totalBytes) else "Downloading"
                _state.update { state ->
                    val entry = DownloadEntry(
                        id = id,
                        fileName = event.fileName,
                        url = url,
                        sourceDomain = domain,
                        sizeLabel = sizeStr,
                        statusLabel = "0%",
                    )
                    state.copy(downloads = listOf(entry) + state.downloads.filterNot { it.id == id })
                }
                persist()
            }
            is DownloadEvent.Progress -> {
                val id = "dl_${event.id}"
                val sizeStr = if (event.totalBytes > 0L) {
                    "${formatBytes(event.receivedBytes)} / ${formatBytes(event.totalBytes)}"
                } else {
                    formatBytes(event.receivedBytes)
                }
                _state.update { state ->
                    val exists = state.downloads.any { it.id == id }
                    val updated = if (exists) {
                        state.downloads.map { d ->
                            if (d.id == id) d.copy(sizeLabel = sizeStr, statusLabel = "${event.percentComplete}%") else d
                        }
                    } else {
                        val url = event.url.orEmpty()
                        listOf(
                            DownloadEntry(
                                id = id,
                                fileName = event.fileName,
                                url = url,
                                sourceDomain = extractCleanHost(url),
                                sizeLabel = sizeStr,
                                statusLabel = "${event.percentComplete}%",
                            ),
                        ) + state.downloads
                    }
                    state.copy(downloads = updated)
                }
            }
            is DownloadEvent.Completed -> {
                val id = "dl_${event.id}"
                val sizeStr = if (event.totalBytes > 0L) formatBytes(event.totalBytes) else "Saved"
                _state.update { state ->
                    val exists = state.downloads.any { it.id == id }
                    val updated = if (exists) {
                        state.downloads.map { d ->
                            if (d.id == id) d.copy(fileName = event.fileName, sizeLabel = sizeStr, statusLabel = "Completed") else d
                        }
                    } else {
                        val url = event.url.orEmpty()
                        listOf(
                            DownloadEntry(
                                id = id,
                                fileName = event.fileName,
                                url = url,
                                sourceDomain = extractCleanHost(url),
                                sizeLabel = sizeStr,
                                statusLabel = "Completed",
                            ),
                        ) + state.downloads
                    }
                    state.copy(downloads = updated)
                }
                persist()
            }
            is DownloadEvent.Canceled -> {
                val id = "dl_${event.id}"
                _state.update { state ->
                    state.copy(
                        downloads = state.downloads.map { d ->
                            if (d.id == id) d.copy(statusLabel = "Canceled") else d
                        },
                    )
                }
                persist()
            }
            is DownloadEvent.Failed -> {
                val id = "dl_${event.id}"
                _state.update { state ->
                    state.copy(
                        downloads = state.downloads.map { d ->
                            if (d.id == id) d.copy(statusLabel = "Failed · ${event.reason}") else d
                        },
                    )
                }
                persist()
            }
        }
    }

    fun logDownload(fileName: String, url: String, contentLengthBytes: Long) {
        val domain = extractCleanHost(url)
        val sizeStr = when {
            contentLengthBytes <= 0L -> "Downloading"
            contentLengthBytes < 1024 * 1024 -> "${(contentLengthBytes / 1024).coerceAtLeast(1)} KB"
            else -> String.format("%.1f MB", contentLengthBytes / (1024f * 1024f))
        }
        _state.update { state ->
            state.copy(
                downloads = listOf(
                    DownloadEntry(fileName = fileName, url = url, sourceDomain = domain, sizeLabel = sizeStr, statusLabel = "Queued"),
                ) + state.downloads,
            )
        }
        persist()
    }

    fun deleteDownload(id: String) {
        _state.update { it.copy(downloads = it.downloads.filterNot { d -> d.id == id }) }
        persist()
    }

    fun clearDownloads() {
        _state.update { it.copy(downloads = emptyList()) }
        persist()
    }

    fun restoreArchived(tabId: String) {
        val target = _state.value.archivedTabs.firstOrNull { it.id == tabId } ?: return
        _state.update { state ->
            state.copy(
                archivedTabs = state.archivedTabs.filterNot { it.id == tabId },
                tabs = state.tabs + target.copy(lastActiveTimestampMs = System.currentTimeMillis()),
                activeTabId = target.id,
                activePanel = OverlayPanel.NONE,
                isSwitcherOpen = false,
            )
        }
        persist()
    }

    fun clearArchive() {
        val ids = _state.value.archivedTabs.map { it.id }
        _state.update { it.copy(archivedTabs = emptyList()) }
        onDestroyWebViews(ids)
        persist()
    }

    fun openFindInPage() {
        _state.update {
            it.copy(
                activePanel = OverlayPanel.NONE,
                isIslandCollapsed = false,
                findState = FindState(active = true),
            )
        }
    }

    fun updateFindQuery(query: String) {
        _state.update { it.copy(findState = it.findState.copy(query = query)) }
    }

    fun updateFindResult(total: Int, activeOrdinal: Int) {
        _state.update { it.copy(findState = it.findState.copy(totalMatches = total, currentIndex = activeOrdinal)) }
    }

    fun closeFindInPage() {
        _state.update { it.copy(findState = FindState()) }
    }

    fun openLinkPeek(url: String) {
        val norm = normalizeNavigableUrl(url)
        val domain = extractCleanHost(norm)
        _state.update { it.copy(linkPeek = LinkPeekState(url = norm, domain = domain, title = domain)) }
    }

    fun closeLinkPeek() {
        _state.update { it.copy(linkPeek = null) }
    }

    fun clearBrowsingData(clearHistory: Boolean) {
        if (clearHistory) {
            _state.update { it.copy(history = emptyList()) }
            persist()
        }
    }

    fun setSearchEngine(engine: SearchEngine) {
        _state.update { it.copy(settings = it.settings.copy(searchEngine = engine)) }
        persist()
    }

    fun setAutoArchive(policy: AutoArchivePolicy) {
        _state.update { it.copy(settings = it.settings.copy(autoArchive = policy)) }
        persist()
    }

    fun setThemePreference(pref: ThemePreference) {
        _state.update { it.copy(settings = it.settings.copy(themePreference = pref)) }
        persist()
    }

    fun setSearchSuggestionsEnabled(enabled: Boolean) {
        _state.update { it.copy(settings = it.settings.copy(searchSuggestionsEnabled = enabled)) }
        persist()
        if (!enabled) {
            suggestionJob?.cancel()
            _state.update { it.copy(suggestions = emptyList()) }
        }
    }

    fun setBlockAdsAndTrackers(enabled: Boolean) {
        _state.update { it.copy(settings = it.settings.copy(blockAdsAndTrackers = enabled)) }
        persist()
    }

    fun setStripTrackingLinks(enabled: Boolean) {
        _state.update { it.copy(settings = it.settings.copy(stripTrackingLinks = enabled)) }
        persist()
    }

    fun setBlockThirdPartyCookies(enabled: Boolean) {
        _state.update { it.copy(settings = it.settings.copy(blockThirdPartyCookies = enabled)) }
        persist()
    }

    fun setHomepageUrl(url: String) {
        val trimmed = url.trim()
        val normalized = if (trimmed.isEmpty() || trimmed.equals(NEW_TAB_URL, ignoreCase = true)) {
            ""
        } else {
            normalizeNavigableUrl(trimmed)
        }
        _state.update { it.copy(settings = it.settings.copy(homepageUrl = normalized)) }
        persist()
    }

    fun setTabBarStyle(style: TabBarStyle) {
        _state.update { it.copy(settings = it.settings.copy(tabBarStyle = style)) }
        persist()
    }

    fun setHomepageWallpaper(wallpaper: HomepageWallpaper) {
        _state.update { it.copy(settings = it.settings.copy(homepageWallpaper = wallpaper)) }
        persist()
    }

    fun setHomepageWallpaperPhoto(path: String) {
        val cleaned = path.trim()
        _state.update {
            it.copy(
                settings = it.settings.copy(
                    homepageWallpaperPhotoPath = cleaned,
                    homepageWallpaper = if (cleaned.isNotEmpty()) {
                        HomepageWallpaper.PHOTO
                    } else if (it.settings.homepageWallpaper == HomepageWallpaper.PHOTO) {
                        HomepageWallpaper.NONE
                    } else {
                        it.settings.homepageWallpaper
                    },
                ),
            )
        }
        persist()
    }

    fun setSpeedDialLayout(layout: SpeedDialLayout) {
        _state.update { it.copy(settings = it.settings.copy(speedDialLayout = layout)) }
        persist()
    }

    fun setSpeedDialColumns(columns: Int) {
        val safe = columns.coerceIn(3, 5)
        _state.update { it.copy(settings = it.settings.copy(speedDialColumns = safe)) }
        persist()
    }

    fun setShowSpeedDialTitles(show: Boolean) {
        _state.update { it.copy(settings = it.settings.copy(showSpeedDialTitles = show)) }
        persist()
    }

    fun setWidgetGradientsEnabled(enabled: Boolean) {
        _state.update { it.copy(settings = it.settings.copy(widgetGradientsEnabled = enabled)) }
        persist()
    }

    // ---------------- Debounced Off-Main-Thread Local Persistence ----------------
    private fun persist() {
        val snapshot = _state.value
        persistJob?.cancel()
        persistJob = scope.launch(Dispatchers.IO) {
            delay(120L)
            persistSnapshotNow(snapshot)
        }
    }

    fun flushPersist() {
        val pending = persistJob
        if (pending != null && pending.isActive) {
            pending.cancel()
            val snapshot = _state.value
            scope.launch(Dispatchers.IO) {
                persistSnapshotNow(snapshot)
            }
        }
    }

    private fun persistSnapshotNow(s: BrowserState) {
        runCatching {
            val root = JSONObject()
            root.put("activeTabId", s.activeTabId)

            val tabsArr = JSONArray()
            s.tabs.forEach { t ->
                tabsArr.put(
                    JSONObject()
                        .put("id", t.id)
                        .put("title", t.title)
                        .put("url", t.url)
                        .put("domain", t.domain)
                        .put("isDesktop", t.isDesktopMode)
                        .put("isPrivate", t.isPrivate)
                        .put("isPinned", t.isPinned)
                        .put("ts", t.lastActiveTimestampMs),
                )
            }
            root.put("tabs", tabsArr)

            val archArr = JSONArray()
            s.archivedTabs.take(100).forEach { t ->
                archArr.put(
                    JSONObject()
                        .put("id", t.id)
                        .put("title", t.title)
                        .put("url", t.url)
                        .put("domain", t.domain)
                        .put("ts", t.lastActiveTimestampMs),
                )
            }
            root.put("archived", archArr)

            val foldersArr = JSONArray()
            s.speedDialFolders.forEach { f ->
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
                foldersArr.put(
                    JSONObject()
                        .put("id", f.id)
                        .put("name", f.name)
                        .put("sites", sitesArr)
                        .put("widgets", widgetsArr)
                        .put("itemOrder", orderArr),
                )
            }
            root.put("speedDialFolders", foldersArr)
            root.put("activeFolderIndex", s.activeFolderIndex)

            val bmFoldersArr = JSONArray()
            s.bookmarkFolders.forEach { f ->
                bmFoldersArr.put(JSONObject().put("id", f.id).put("name", f.name))
            }
            root.put("bookmarkFolders", bmFoldersArr)

            val bmArr = JSONArray()
            s.bookmarks.forEach { b ->
                val obj = JSONObject()
                    .put("id", b.id)
                    .put("title", b.title)
                    .put("url", b.url)
                    .put("domain", b.domain)
                if (b.folderId != null) obj.put("folderId", b.folderId)
                bmArr.put(obj)
            }
            root.put("bookmarks", bmArr)

            val hArr = JSONArray()
            s.history.take(500).forEach { h ->
                hArr.put(JSONObject().put("id", h.id).put("title", h.title).put("url", h.url).put("domain", h.domain).put("ts", h.visitedTimestampMs))
            }
            root.put("history", hArr)

            val dlArr = JSONArray()
            s.downloads.take(200).forEach { d ->
                dlArr.put(
                    JSONObject()
                        .put("id", d.id)
                        .put("fileName", d.fileName)
                        .put("url", d.url)
                        .put("domain", d.sourceDomain)
                        .put("size", d.sizeLabel)
                        .put("status", d.statusLabel)
                        .put("ts", d.timestampMs),
                )
            }
            root.put("downloads", dlArr)

            root.put(
                "settings",
                JSONObject()
                    .put("engine", s.settings.searchEngine.name)
                    .put("archive", s.settings.autoArchive.name)
                    .put("theme", s.settings.themePreference.name)
                    .put("suggestions", s.settings.searchSuggestionsEnabled)
                    .put("blockAds", s.settings.blockAdsAndTrackers)
                    .put("stripLinks", s.settings.stripTrackingLinks)
                    .put("block3pCookies", s.settings.blockThirdPartyCookies)
                    .put("homepageUrl", s.settings.homepageUrl)
                    .put("tabBarStyle", s.settings.tabBarStyle.name)
                    .put("homepageWallpaper", s.settings.homepageWallpaper.name)
                    .put("homepageWallpaperPhoto", s.settings.homepageWallpaperPhotoPath)
                    .put("speedDialLayout", s.settings.speedDialLayout.name)
                    .put("speedDialColumns", s.settings.speedDialColumns)
                    .put("showSpeedDialTitles", s.settings.showSpeedDialTitles)
                    .put("widgetGradientsEnabled", s.settings.widgetGradientsEnabled),
            )
            prefs.edit().putString("payload", root.toString()).apply()
        }
    }

    private fun loadPersistedState(): BrowserState {
        val raw = prefs.getString("payload", null) ?: return freshFirstLaunchState()
        return runCatching {
            val root = JSONObject(raw)
            val tabs = parseTabs(root.optJSONArray("tabs")).distinctBy { it.id }.ifEmpty {
                listOf(TabState(title = "New Tab", url = NEW_TAB_URL, domain = ""))
            }
            val savedActive = root.optString("activeTabId")
            val activeId = if (tabs.any { it.id == savedActive }) savedActive else tabs.first().id
            val archived = parseTabs(root.optJSONArray("archived")).distinctBy { it.id }
            val folders = parseSpeedDialFolders(root.optJSONArray("speedDialFolders")).ifEmpty { DefaultSpeedDialFolders }
            val savedFolderIdx = root.optInt("activeFolderIndex", 0).coerceIn(0, (folders.size - 1).coerceAtLeast(0))
            val pins = folders.firstOrNull { it.id == "folder_home" }?.sites ?: DefaultPins
            val settingsObj = root.optJSONObject("settings")
            val settings = BrowserSettings(
                searchEngine = enumOrDefault(settingsObj?.optString("engine"), SearchEngine.GOOGLE),
                autoArchive = enumOrDefault(settingsObj?.optString("archive"), AutoArchivePolicy.HOURS_24),
                themePreference = enumOrDefault(settingsObj?.optString("theme"), ThemePreference.SYSTEM),
                searchSuggestionsEnabled = settingsObj?.optBoolean("suggestions", true) ?: true,
                blockAdsAndTrackers = settingsObj?.optBoolean("blockAds", true) ?: true,
                stripTrackingLinks = settingsObj?.optBoolean("stripLinks", true) ?: true,
                blockThirdPartyCookies = settingsObj?.optBoolean("block3pCookies", true) ?: true,
                homepageUrl = settingsObj?.optString("homepageUrl", "") ?: "",
                tabBarStyle = enumOrDefault(settingsObj?.optString("tabBarStyle"), TabBarStyle.ICON_AND_TITLE),
                homepageWallpaper = enumOrDefault(settingsObj?.optString("homepageWallpaper"), HomepageWallpaper.SHIMMER),
                homepageWallpaperPhotoPath = settingsObj?.optString("homepageWallpaperPhoto", "") ?: "",
                speedDialLayout = enumOrDefault(settingsObj?.optString("speedDialLayout"), SpeedDialLayout.GRID),
                speedDialColumns = (settingsObj?.optInt("speedDialColumns", 4) ?: 4).coerceIn(3, 5),
                showSpeedDialTitles = settingsObj?.optBoolean("showSpeedDialTitles", true) ?: true,
                widgetGradientsEnabled = settingsObj?.optBoolean("widgetGradientsEnabled", true) ?: true,
            )
            BrowserState(
                tabs = tabs,
                activeTabId = activeId,
                archivedTabs = archived,
                pins = pins,
                siteSearchShortcuts = DefaultSiteShortcuts,
                bookmarks = parseBookmarks(root.optJSONArray("bookmarks")).distinctBy { it.id },
                bookmarkFolders = parseBookmarkFolders(root.optJSONArray("bookmarkFolders")).distinctBy { it.id },
                history = parseHistory(root.optJSONArray("history")).distinctBy { it.id },
                downloads = parseDownloads(root.optJSONArray("downloads")).distinctBy { it.id },
                settings = settings,
                isSearchOpen = false,
                speedDialFolders = folders,
                activeFolderIndex = savedFolderIdx,
            )
        }.getOrDefault(freshFirstLaunchState())
    }

    private fun freshFirstLaunchState(): BrowserState {
        val now = System.currentTimeMillis()
        val homeTab = TabState(
            id = "tab_home",
            title = "New Tab",
            url = NEW_TAB_URL,
            domain = "",
            lastActiveTimestampMs = now,
        )
        val seedBookmarks = listOf(
            BookmarkEntry("bm_gh", "GitHub", "https://github.com", "github.com"),
            BookmarkEntry("bm_lin", "Linear", "https://linear.app", "linear.app"),
            BookmarkEntry("bm_mdn", "MDN", "https://developer.mozilla.org", "developer.mozilla.org"),
            BookmarkEntry("bm_wiki", "Wikipedia", "https://en.wikipedia.org", "en.wikipedia.org"),
        )
        return BrowserState(
            tabs = listOf(homeTab),
            activeTabId = homeTab.id,
            pins = DefaultPins,
            siteSearchShortcuts = DefaultSiteShortcuts,
            bookmarks = seedBookmarks,
            history = emptyList(),
            downloads = emptyList(),
            isSearchOpen = false,
            speedDialFolders = DefaultSpeedDialFolders,
            activeFolderIndex = 0,
        )
    }

    private fun parseSpeedDialFolders(arr: JSONArray?): List<SpeedDialFolder> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id").ifBlank { UUID.randomUUID().toString() }
                val name = o.optString("name").ifBlank { "Folder" }
                val sites = parsePins(o.optJSONArray("sites")).distinctBy { it.id }
                val widgets = parseWidgets(o.optJSONArray("widgets")).distinctBy { it.id }
                val orderArr = o.optJSONArray("itemOrder")
                val itemOrder = buildList {
                    if (orderArr != null) {
                        for (j in 0 until orderArr.length()) {
                            val k = orderArr.optString(j)
                            if (k.isNotBlank()) add(k)
                        }
                    }
                }
                add(SpeedDialFolder(id = id, name = name, sites = sites, widgets = widgets, itemOrder = itemOrder))
            }
        }
    }

    private fun parseWidgets(arr: JSONArray?): List<HomeWidget> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id").ifBlank { UUID.randomUUID().toString() }
                val type = enumOrDefault(o.optString("type"), HomeWidgetType.CLOCK)
                val size = enumOrDefault(o.optString("size"), HomeWidgetSize.SQUARE)
                add(HomeWidget(id = id, type = type, size = size))
            }
        }
    }

    private fun parseTabs(arr: JSONArray?): List<TabState> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val url = o.optString("url").ifBlank { NEW_TAB_URL }
                add(
                    TabState(
                        id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                        title = o.optString("title").ifBlank { "New Tab" },
                        url = url,
                        domain = o.optString("domain").ifBlank { extractCleanHost(url) },
                        isDesktopMode = if (desktopSiteKey(url).isNotEmpty()) {
                            CohraPreferences.resolveDesktopModeForUrl(url)
                        } else {
                            o.optBoolean("isDesktop", false)
                        },
                        isSecure = url.startsWith("https://"),
                        lastActiveTimestampMs = o.optLong("ts", System.currentTimeMillis()),
                        isPrivate = o.optBoolean("isPrivate", false),
                        isPinned = o.optBoolean("isPinned", false),
                    ),
                )
            }
        }
    }

    private fun parsePins(arr: JSONArray?): List<PinSite> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val colorVal = if (o.has("color") && !o.isNull("color")) o.optInt("color") else null
                add(
                    PinSite(
                        id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                        name = o.optString("name"),
                        keyword = o.optString("keyword"),
                        domain = o.optString("domain"),
                        url = o.optString("url"),
                        customColorArgb = colorVal,
                    ),
                )
            }
        }
    }

    private fun parseBookmarkFolders(arr: JSONArray?): List<BookmarkFolder> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id").ifBlank { UUID.randomUUID().toString() }
                val name = o.optString("name").ifBlank { "Folder" }
                add(BookmarkFolder(id = id, name = name))
            }
        }
    }

    private fun parseBookmarks(arr: JSONArray?): List<BookmarkEntry> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id").ifBlank { UUID.randomUUID().toString() }
                val fid = o.optString("folderId").takeIf { it.isNotBlank() && it != "null" }
                add(BookmarkEntry(id, o.optString("title"), o.optString("url"), o.optString("domain"), fid))
            }
        }
    }

    private fun parseHistory(arr: JSONArray?): List<HistoryEntry> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id").ifBlank { UUID.randomUUID().toString() }
                add(HistoryEntry(id, o.optString("title"), o.optString("url"), o.optString("domain"), o.optLong("ts", System.currentTimeMillis())))
            }
        }
    }

    private fun parseDownloads(arr: JSONArray?): List<DownloadEntry> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id").ifBlank { UUID.randomUUID().toString() }
                add(DownloadEntry(id, o.optString("fileName"), o.optString("url"), o.optString("domain"), o.optString("size"), o.optString("status"), o.optLong("ts", System.currentTimeMillis())))
            }
        }
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(name: String?, default: T): T =
        runCatching { if (name.isNullOrBlank()) default else enumValueOf<T>(name) }.getOrDefault(default)

    fun exportBackupSnapshot(): BrowserState = _state.value

    fun restoreRollbackSnapshot(snapshot: BrowserState) {
        _state.value = snapshot
        persist()
    }

    fun applyBackupSnapshot(
        speedDialFolders: List<SpeedDialFolder>,
        bookmarkFolders: List<BookmarkFolder>,
        bookmarks: List<BookmarkEntry>,
        settings: BrowserSettings,
        replaceExisting: Boolean,
    ) {
        _state.update { cur ->
            val nextSdFolders = if (replaceExisting) {
                speedDialFolders.ifEmpty { cur.speedDialFolders }
            } else {
                val byName = cur.speedDialFolders.associateBy { it.name.lowercase() }.toMutableMap()
                speedDialFolders.forEach { incoming ->
                    val key = incoming.name.lowercase()
                    val existing = byName[key]
                    if (existing == null) {
                        byName[key] = incoming
                    } else {
                        val existingUrls = existing.sites.map { it.url.trimEnd('/').lowercase() }.toSet()
                        val newSites = incoming.sites.filterNot { it.url.trimEnd('/').lowercase() in existingUrls }
                        byName[key] = existing.copy(sites = existing.sites + newSites)
                    }
                }
                byName.values.toList()
            }

            val nextBmFolders = if (replaceExisting) {
                bookmarkFolders
            } else {
                val seenIds = cur.bookmarkFolders.map { it.id }.toSet()
                cur.bookmarkFolders + bookmarkFolders.filterNot { it.id in seenIds }
            }

            val nextBookmarks = if (replaceExisting) {
                bookmarks
            } else {
                val seenUrls = cur.bookmarks.map { it.url.trimEnd('/').lowercase() }.toSet()
                cur.bookmarks + bookmarks.filterNot { it.url.trimEnd('/').lowercase() in seenUrls }
            }

            val nextSettings = settings.copy(
                homepageWallpaperPhotoPath = cur.settings.homepageWallpaperPhotoPath,
            )

            cur.copy(
                speedDialFolders = nextSdFolders,
                pins = nextSdFolders.flatMap { it.sites },
                activeFolderIndex = cur.activeFolderIndex.coerceIn(0, (nextSdFolders.lastIndex).coerceAtLeast(0)),
                bookmarkFolders = nextBmFolders,
                bookmarks = nextBookmarks,
                settings = nextSettings,
            )
        }
        persist()
    }
}
