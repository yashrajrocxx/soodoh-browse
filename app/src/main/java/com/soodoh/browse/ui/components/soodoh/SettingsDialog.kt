package com.soodoh.browse.ui.components.soodoh

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.soodoh.browse.BuildConfig
import com.soodoh.browse.engine.BackupExtensionMeta
import com.soodoh.browse.engine.BackupPreview
import com.soodoh.browse.engine.ExtensionsManager
import com.soodoh.browse.engine.PreloadPagesMode
import com.soodoh.browse.engine.RestoreMode
import com.soodoh.browse.engine.SafeBrowsingMode
import com.soodoh.browse.engine.SoodohBackupManager
import com.soodoh.browse.engine.SoodohEngine
import com.soodoh.browse.engine.TabHibernationTimeout
import com.soodoh.browse.state.AutoArchivePolicy
import com.soodoh.browse.state.BrowserSettings
import com.soodoh.browse.state.BrowserStore
import com.soodoh.browse.state.HomepageWallpaper
import com.soodoh.browse.state.SearchEngine
import com.soodoh.browse.state.SpeedDialLayout
import com.soodoh.browse.state.TabBarStyle
import com.soodoh.browse.ui.components.SoodohIcon
import com.soodoh.browse.ui.icons.PixelIcons
import com.soodoh.browse.ui.motion.SoodohMotion
import com.soodoh.browse.ui.theme.Soodoh
import com.soodoh.browse.ui.theme.SoodohMetrics
import com.soodoh.browse.ui.theme.SoodohType
import com.soodoh.browse.ui.theme.ThemePreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private enum class SettingsPage(val title: String) {
    HOME("Settings"),
    APPEARANCE("Appearance"),
    SEARCH("Search & homepage"),
    PRIVACY("Privacy & shield"),
    TABS("Tabs & performance"),
    STORAGE("Data & storage"),
}

/**
 * Minimal, nested Soodoh Settings screen:
 *  - Clean single-screen category hub with live current-value previews
 *  - Smooth directional slide transitions into focused nested sub-pages
 *  - Hardware/gesture Back pops nested sub-pages before dismissing Settings
 */
@Composable
fun SettingsDialog(
    visible: Boolean,
    store: BrowserStore,
    settings: BrowserSettings,
    archivedCount: Int,
    hibernationTimeout: TabHibernationTimeout,
    preloadPagesMode: PreloadPagesMode = PreloadPagesMode.EXTENDED,
    safeBrowsingMode: SafeBrowsingMode = SafeBrowsingMode.STANDARD,
    safeBrowsingSupported: Boolean? = null,
    desktopSiteDefault: Boolean,
    desktopOverrideCount: Int = 0,
    isDarkTheme: Boolean = false,
    onDismiss: () -> Unit,
    onThemeChange: (ThemePreference) -> Unit,
    onTabBarStyleChange: (TabBarStyle) -> Unit,
    onWallpaperChange: (HomepageWallpaper) -> Unit,
    onPickWallpaperPhoto: () -> Unit,
    onRemoveWallpaperPhoto: () -> Unit,
    onSpeedDialLayoutChange: (SpeedDialLayout) -> Unit = {},
    onSpeedDialColumnsChange: (Int) -> Unit = {},
    onShowSpeedDialTitlesChange: (Boolean) -> Unit = {},
    onWidgetGradientsChange: (Boolean) -> Unit = {},
    onOpenExtensions: () -> Unit = {},
    onSearchEngineChange: (SearchEngine) -> Unit,
    onAutoArchiveChange: (AutoArchivePolicy) -> Unit,
    onHibernationTimeoutChange: (TabHibernationTimeout) -> Unit,
    onPreloadPagesModeChange: (PreloadPagesMode) -> Unit = {},
    onSafeBrowsingModeChange: (SafeBrowsingMode) -> Unit = {},
    onDesktopSiteDefaultChange: (Boolean) -> Unit,
    onClearDesktopOverrides: () -> Unit = {},
    onSearchSuggestionsChange: (Boolean) -> Unit,
    onHomepageChange: (String) -> Unit,
    onBlockAdsChange: (Boolean) -> Unit,
    onStripTrackingChange: (Boolean) -> Unit,
    onBlockCookiesChange: (Boolean) -> Unit,
    onOpenFilterLists: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenArchive: () -> Unit,
    onClearData: () -> Unit,
) {
    val colors = Soodoh.colors
    var activePage by remember { mutableStateOf(SettingsPage.HOME) }
    var homepageDraft by remember(settings.homepageUrl) { mutableStateOf(settings.homepageUrl) }
    var homepageSaved by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var clearedInline by remember { mutableStateOf(false) }

    LaunchedEffect(visible) {
        if (!visible) {
            activePage = SettingsPage.HOME
            confirmClear = false
            homepageSaved = false
            clearedInline = false
        }
    }
    LaunchedEffect(activePage) {
        if (activePage != SettingsPage.STORAGE) {
            confirmClear = false
            clearedInline = false
        }
    }
    LaunchedEffect(homepageSaved) {
        if (homepageSaved) {
            delay(1400L)
            homepageSaved = false
        }
    }
    LaunchedEffect(clearedInline) {
        if (clearedInline) {
            delay(1500L)
            clearedInline = false
        }
    }

    BackHandler(enabled = visible && activePage != SettingsPage.HOME) {
        activePage = SettingsPage.HOME
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(170, easing = SoodohMotion.SheetEasing)) +
            slideInVertically(SoodohMotion.smoothSpring()) { it / 12 },
        exit = fadeOut(tween(130, easing = SoodohMotion.SheetEasing)) +
            slideOutVertically(SoodohMotion.sheetEase(160)) { it / 16 },
        modifier = Modifier.fillMaxSize(),
    ) {
        val diag = remember(visible) { SoodohEngine.diagnostics() }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.bgSubtle)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .testTag("settings_dialog"),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Calm open header — adapts title and Back action to nested sub-pages
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TactileIconButton(
                    icon = PixelIcons.ArrowLeft,
                    contentDescription = if (activePage == SettingsPage.HOME) "Back" else "Back to Settings",
                    variant = TactileButtonVariant.Soft,
                    onClick = {
                        if (activePage == SettingsPage.HOME) onDismiss() else activePage = SettingsPage.HOME
                    },
                    iconSize = 15.dp,
                    visualSize = 36.dp,
                )
                AnimatedContent(
                    targetState = activePage.title,
                    transitionSpec = {
                        fadeIn(tween(140, easing = SoodohMotion.SheetEasing)) togetherWith
                            fadeOut(tween(100, easing = SoodohMotion.SheetEasing))
                    },
                    modifier = Modifier.weight(1f),
                    label = "settings_header_title",
                ) { titleText ->
                    BasicText(
                        text = titleText,
                        style = SoodohType.Heading.copy(color = colors.textDefault),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (activePage == SettingsPage.HOME) {
                    SoodohLogo(markSize = 24.dp, showWordmark = false)
                }
            }

            AnimatedContent(
                targetState = activePage,
                transitionSpec = {
                    val goingDeeper = targetState != SettingsPage.HOME
                    val enterOffset: (Int) -> Int = if (goingDeeper) { { it / 6 } } else { { -it / 6 } }
                    val exitOffset: (Int) -> Int = if (goingDeeper) { { -it / 10 } } else { { it / 10 } }
                    (fadeIn(tween(170, easing = SoodohMotion.SheetEasing)) +
                        slideInHorizontally(tween(210, easing = SoodohMotion.SheetEasing), enterOffset)) togetherWith
                        (fadeOut(tween(120, easing = SoodohMotion.SheetEasing)) +
                            slideOutHorizontally(tween(150, easing = SoodohMotion.SheetEasing), exitOffset))
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .widthIn(max = 640.dp),
                label = "settings_nested_page",
            ) { page ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    when (page) {
                        SettingsPage.HOME -> {
                            val appearanceSummary = "${settings.themePreference.label} · ${settings.homepageWallpaper.label}"
                            val searchSummary = if (settings.homepageUrl.isBlank()) {
                                "${settings.searchEngine.label} · Speed Dial"
                            } else {
                                "${settings.searchEngine.label} · Custom home"
                            }
                            val shieldSummary = if (settings.blockAdsAndTrackers) {
                                "Shield on · ${safeBrowsingMode.label}"
                            } else {
                                "Shield off · ${safeBrowsingMode.label}"
                            }
                            val hibShort = when (hibernationTimeout) {
                                TabHibernationTimeout.FIVE_MINUTES -> "5m"
                                TabHibernationTimeout.TEN_MINUTES -> "10m"
                                TabHibernationTimeout.TWENTY_MINUTES -> "20m"
                                TabHibernationTimeout.ONE_DAY -> "1d"
                                TabHibernationTimeout.SEVEN_DAYS -> "7d"
                            }
                            val tabsSummary = "${preloadPagesMode.label} · $hibShort sleep"

                            SettingsSection("Personalize") {
                                GroupedSettingsCard {
                                    SettingsNavRow(
                                        icon = PixelIcons.Grid,
                                        title = "Appearance",
                                        subtitle = appearanceSummary,
                                        onClick = { activePage = SettingsPage.APPEARANCE },
                                        testTag = "settings_nav_appearance",
                                    )
                                    SettingsRowDivider()
                                    SettingsNavRow(
                                        icon = PixelIcons.Search,
                                        title = "Search & homepage",
                                        subtitle = searchSummary,
                                        onClick = { activePage = SettingsPage.SEARCH },
                                        testTag = "settings_nav_search",
                                    )
                                    SettingsRowDivider()
                                    SettingsNavRow(
                                        icon = PixelIcons.Plus,
                                        title = "Extensions",
                                        subtitle = "Manifest V3 .zip or .crx add-ons",
                                        onClick = onOpenExtensions,
                                        testTag = "settings_nav_extensions",
                                    )
                                }
                            }

                            SettingsSection("Browsing & shield") {
                                GroupedSettingsCard {
                                    SettingsNavRow(
                                        icon = PixelIcons.Shield,
                                        title = "Privacy & shield",
                                        subtitle = shieldSummary,
                                        onClick = { activePage = SettingsPage.PRIVACY },
                                        testTag = "settings_nav_privacy",
                                    )
                                    SettingsRowDivider()
                                    SettingsNavRow(
                                        icon = PixelIcons.Tabs,
                                        title = "Tabs & performance",
                                        subtitle = tabsSummary,
                                        trailingValue = if (archivedCount > 0) "$archivedCount" else null,
                                        onClick = { activePage = SettingsPage.TABS },
                                        testTag = "settings_nav_tabs",
                                    )
                                }
                            }

                            SettingsSection("System") {
                                GroupedSettingsCard {
                                    SettingsNavRow(
                                        icon = PixelIcons.Trash,
                                        title = "Data & storage",
                                        subtitle = "Backup, restore & browsing data",
                                        onClick = { activePage = SettingsPage.STORAGE },
                                        testTag = "settings_nav_storage",
                                    )
                                    SettingsRowDivider()
                                    SettingsNavRow(
                                        icon = PixelIcons.Zap,
                                        title = "About Soodoh",
                                        subtitle = "Chromium ${diag.chromiumVersion.substringBefore('.')} · Cefrium",
                                        trailingValue = "v${BuildConfig.VERSION_NAME}",
                                        onClick = onOpenAbout,
                                        testTag = "settings_nav_about",
                                    )
                                }
                            }
                        }

                        SettingsPage.APPEARANCE -> {
                            SettingsSection("Display") {
                                GroupedSettingsCard {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(18.dp),
                                    ) {
                                        ControlBlock(label = "Theme") {
                                            SlidingSegmentedControl(
                                                options = ThemePreference.entries.map { it.label },
                                                selectedIndex = ThemePreference.entries.indexOf(settings.themePreference),
                                                tagPrefix = "settings_theme",
                                                onSelect = { onThemeChange(ThemePreference.entries[it]) },
                                            )
                                        }
                                        ControlBlock(label = "Top tab bar") {
                                            SlidingSegmentedControl(
                                                options = TabBarStyle.entries.map { it.label },
                                                selectedIndex = TabBarStyle.entries.indexOf(settings.tabBarStyle),
                                                tagPrefix = "settings_tab_bar",
                                                onSelect = { onTabBarStyleChange(TabBarStyle.entries[it]) },
                                            )
                                        }
                                    }
                                }
                            }

                            SettingsSection("Homepage") {
                                GroupedSettingsCard {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(18.dp),
                                    ) {
                                        ControlBlock(label = "Background") {
                                            WallpaperPickerRow(
                                                selected = settings.homepageWallpaper,
                                                photoPath = settings.homepageWallpaperPhotoPath,
                                                isDark = isDarkTheme,
                                                onSelect = { choice ->
                                                    if (choice == HomepageWallpaper.PHOTO) {
                                                        onPickWallpaperPhoto()
                                                    } else {
                                                        onWallpaperChange(choice)
                                                    }
                                                },
                                                onRemovePhoto = onRemoveWallpaperPhoto,
                                            )
                                        }
                                        ControlBlock(label = "Speed Dial layout") {
                                            SlidingSegmentedControl(
                                                options = SpeedDialLayout.entries.map { it.label },
                                                selectedIndex = SpeedDialLayout.entries.indexOf(settings.speedDialLayout),
                                                tagPrefix = "settings_sd_layout",
                                                onSelect = { onSpeedDialLayoutChange(SpeedDialLayout.entries[it]) },
                                            )
                                        }
                                        if (settings.speedDialLayout == SpeedDialLayout.GRID) {
                                            ControlBlock(label = "Grid columns") {
                                                val cols = listOf(3, 4, 5)
                                                SlidingSegmentedControl(
                                                    options = cols.map { "$it cols" },
                                                    selectedIndex = cols.indexOf(settings.speedDialColumns).coerceAtLeast(0),
                                                    tagPrefix = "settings_sd_cols",
                                                    onSelect = { onSpeedDialColumnsChange(cols[it]) },
                                                )
                                            }
                                        }
                                    }
                                    if (settings.speedDialLayout == SpeedDialLayout.GRID) {
                                        SettingsFullDivider()
                                        SettingsToggleRow(
                                            icon = PixelIcons.Grid,
                                            title = "Show shortcut titles",
                                            subtitle = "Display site names below Speed Dial icons",
                                            checked = settings.showSpeedDialTitles,
                                            onToggle = { onShowSpeedDialTitlesChange(!settings.showSpeedDialTitles) },
                                        )
                                    }
                                    SettingsFullDivider()
                                    SettingsToggleRow(
                                        icon = PixelIcons.Zap,
                                        title = "Widget gradients",
                                        subtitle = "Warm accent glow behind Home widgets",
                                        checked = settings.widgetGradientsEnabled,
                                        onToggle = { onWidgetGradientsChange(!settings.widgetGradientsEnabled) },
                                    )
                                }
                            }
                        }

                        SettingsPage.SEARCH -> {
                            SettingsSection("Search") {
                                GroupedSettingsCard {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(14.dp),
                                    ) {
                                        ControlBlock(label = "Default engine") {
                                            SlidingSegmentedControl(
                                                options = SearchEngine.entries.map { it.label },
                                                selectedIndex = SearchEngine.entries.indexOf(settings.searchEngine),
                                                tagPrefix = "settings_engine",
                                                onSelect = { onSearchEngineChange(SearchEngine.entries[it]) },
                                            )
                                        }
                                    }
                                    SettingsFullDivider()
                                    SettingsToggleRow(
                                        icon = PixelIcons.Search,
                                        title = "Live search suggestions",
                                        subtitle = "Autocomplete from your selected engine",
                                        checked = settings.searchSuggestionsEnabled,
                                        onToggle = { onSearchSuggestionsChange(!settings.searchSuggestionsEnabled) },
                                    )
                                }
                            }

                            SettingsSection("Start page") {
                                GroupedSettingsCard {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        ControlBlock(label = "Custom homepage URL") {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                SoodohInputField(
                                                    value = homepageDraft,
                                                    placeholder = "Speed Dial (default)",
                                                    onValueChange = { homepageDraft = it },
                                                    modifier = Modifier.weight(1f),
                                                    onImeAction = {
                                                        onHomepageChange(homepageDraft.trim())
                                                        homepageSaved = true
                                                    },
                                                )
                                                TactileLabelButton(
                                                    label = if (homepageSaved) "Saved" else "Save",
                                                    leadingIcon = if (homepageSaved) PixelIcons.Check else null,
                                                    variant = TactileButtonVariant.Primary,
                                                    size = TactileButtonSize.Compact,
                                                    onClick = {
                                                        onHomepageChange(homepageDraft.trim())
                                                        homepageSaved = true
                                                    },
                                                )
                                            }
                                        }
                                        BasicText(
                                            text = "Leave empty to open Speed Dial on new tabs",
                                            style = SoodohType.Caption.copy(color = colors.textMuted),
                                        )
                                    }
                                }
                            }
                        }

                        SettingsPage.PRIVACY -> {
                            SettingsSection("Shields") {
                                GroupedSettingsCard {
                                    SettingsToggleRow(
                                        icon = PixelIcons.Shield,
                                        title = "Block ads & trackers",
                                        subtitle = "adblock-rust · network & cosmetic shields",
                                        checked = settings.blockAdsAndTrackers,
                                        onToggle = { onBlockAdsChange(!settings.blockAdsAndTrackers) },
                                    )
                                    SettingsRowDivider()
                                    SettingsNavRow(
                                        icon = PixelIcons.Tabs,
                                        title = "Filter lists & rules",
                                        subtitle = "EasyList, uBlock, AdGuard Mobile, custom URLs",
                                        onClick = onOpenFilterLists,
                                        testTag = "settings_nav_filter_lists",
                                    )
                                }
                            }

                            SettingsSection("Tracking & cookies") {
                                GroupedSettingsCard {
                                    SettingsToggleRow(
                                        icon = PixelIcons.Globe,
                                        title = "Strip tracking links",
                                        subtitle = "Remove utm_*, fbclid, gclid when copying or sharing",
                                        checked = settings.stripTrackingLinks,
                                        onToggle = { onStripTrackingChange(!settings.stripTrackingLinks) },
                                    )
                                    SettingsRowDivider()
                                    SettingsToggleRow(
                                        icon = PixelIcons.Lock,
                                        title = "Block third-party cookies",
                                        subtitle = "Prevent cross-site cookie tracking across tabs",
                                        checked = settings.blockThirdPartyCookies,
                                        onToggle = { onBlockCookiesChange(!settings.blockThirdPartyCookies) },
                                    )
                                }
                            }

                            SettingsSection("Protection") {
                                GroupedSettingsCard {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        ControlBlock(label = "Safe Browsing") {
                                            SlidingSegmentedControl(
                                                options = SafeBrowsingMode.entries.map { it.label },
                                                selectedIndex = SafeBrowsingMode.entries.indexOf(safeBrowsingMode),
                                                tagPrefix = "settings_safebrowsing",
                                                onSelect = { onSafeBrowsingModeChange(SafeBrowsingMode.entries[it]) },
                                            )
                                        }
                                        BasicText(
                                            text = when {
                                                safeBrowsingSupported == false ->
                                                    "Requested preference isn't active in this Cefrium runtime build"
                                                safeBrowsingMode == SafeBrowsingMode.OFF ->
                                                    "No malware or phishing URL checks"
                                                safeBrowsingMode == SafeBrowsingMode.ENHANCED ->
                                                    "Faster proactive real-time threat protection"
                                                else ->
                                                    "Standard protection against dangerous sites and downloads"
                                            },
                                            style = SoodohType.Caption.copy(color = colors.textMuted),
                                        )
                                    }
                                }
                            }
                        }

                        SettingsPage.TABS -> {
                            SettingsSection("Speed & memory") {
                                GroupedSettingsCard {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(16.dp),
                                    ) {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            ControlBlock(label = "Preload pages") {
                                                SlidingSegmentedControl(
                                                    options = PreloadPagesMode.entries.map { it.label },
                                                    selectedIndex = PreloadPagesMode.entries.indexOf(preloadPagesMode),
                                                    tagPrefix = "settings_preload",
                                                    onSelect = { onPreloadPagesModeChange(PreloadPagesMode.entries[it]) },
                                                )
                                            }
                                            BasicText(
                                                text = when (preloadPagesMode) {
                                                    PreloadPagesMode.OFF ->
                                                        "Only load pages after you open them"
                                                    PreloadPagesMode.STANDARD ->
                                                        "Preconnect & prefetch likely pages (respects Data Saver)"
                                                    PreloadPagesMode.EXTENDED ->
                                                        "Aggressive preconnect, prefetch & Prerender2 for instant loads"
                                                },
                                                style = SoodohType.Caption.copy(color = colors.textMuted),
                                            )
                                        }
                                        ControlBlock(label = "Tab hibernation timeout") {
                                            SlidingSegmentedControl(
                                                options = TabHibernationTimeout.entries.map {
                                                    when (it) {
                                                        TabHibernationTimeout.FIVE_MINUTES -> "5m"
                                                        TabHibernationTimeout.TEN_MINUTES -> "10m"
                                                        TabHibernationTimeout.TWENTY_MINUTES -> "20m"
                                                        TabHibernationTimeout.ONE_DAY -> "1d"
                                                        TabHibernationTimeout.SEVEN_DAYS -> "7d"
                                                    }
                                                },
                                                selectedIndex = TabHibernationTimeout.entries.indexOf(hibernationTimeout),
                                                tagPrefix = "settings_hibernation",
                                                onSelect = { onHibernationTimeoutChange(TabHibernationTimeout.entries[it]) },
                                            )
                                        }
                                    }
                                }
                            }

                            SettingsSection("Tabs") {
                                GroupedSettingsCard {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        ControlBlock(label = "Auto-archive inactive tabs") {
                                            SlidingSegmentedControl(
                                                options = AutoArchivePolicy.entries.map { it.label },
                                                selectedIndex = AutoArchivePolicy.entries.indexOf(settings.autoArchive),
                                                tagPrefix = "settings_archive",
                                                onSelect = { onAutoArchiveChange(AutoArchivePolicy.entries[it]) },
                                            )
                                        }
                                    }
                                    SettingsFullDivider()
                                    SettingsNavRow(
                                        icon = PixelIcons.History,
                                        title = "Archived tabs",
                                        subtitle = if (archivedCount == 0) "No archived tabs" else "$archivedCount saved in archive",
                                        trailingValue = "$archivedCount",
                                        onClick = onOpenArchive,
                                        testTag = "settings_nav_archived",
                                    )
                                }
                            }

                            SettingsSection("Page layout") {
                                GroupedSettingsCard {
                                    SettingsToggleRow(
                                        icon = PixelIcons.Monitor,
                                        title = "Desktop site by default",
                                        subtitle = if (desktopSiteDefault) {
                                            "Sites use desktop layout unless set to mobile"
                                        } else {
                                            "Sites use mobile layout unless set to desktop"
                                        },
                                        checked = desktopSiteDefault,
                                        onToggle = { onDesktopSiteDefaultChange(!desktopSiteDefault) },
                                    )
                                    if (desktopOverrideCount > 0) {
                                        SettingsRowDivider()
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 52.dp)
                                                .clickable(onClick = onClearDesktopOverrides)
                                                .padding(horizontal = 16.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            SettingsIconWell(PixelIcons.Reload)
                                            Column(modifier = Modifier.weight(1f)) {
                                                BasicText(
                                                    text = "Reset site desktop preferences",
                                                    style = SoodohType.Body.copy(
                                                        color = colors.textDefault,
                                                        fontWeight = FontWeight.Medium,
                                                    ),
                                                )
                                                BasicText(
                                                    text = if (desktopOverrideCount == 1) "1 saved site override" else "$desktopOverrideCount saved site overrides",
                                                    style = SoodohType.Caption.copy(color = colors.textMuted),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        SettingsPage.STORAGE -> {
                            SettingsSection("Encrypted backup") {
                                EncryptedBackupSection(store = store)
                            }

                            SettingsSection("Browsing data") {
                                GroupedSettingsCard {
                                    AnimatedContent(
                                        targetState = when {
                                            clearedInline -> 2
                                            confirmClear -> 1
                                            else -> 0
                                        },
                                        transitionSpec = {
                                            fadeIn(SoodohMotion.snappySpring()) togetherWith fadeOut(SoodohMotion.snappySpring())
                                        },
                                        label = "clear_data_state",
                                    ) { mode ->
                                        when (mode) {
                                            1 -> Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(16.dp),
                                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                            ) {
                                                BasicText(
                                                    text = "Remove history, cookies, site cache, and cached favicons?",
                                                    style = SoodohType.Caption.copy(color = colors.textSubtle),
                                                )
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    TactileLabelButton(
                                                        label = "Cancel",
                                                        variant = TactileButtonVariant.Soft,
                                                        size = TactileButtonSize.Compact,
                                                        onClick = { confirmClear = false },
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                    TactileLabelButton(
                                                        label = "Clear all",
                                                        leadingIcon = PixelIcons.Trash,
                                                        variant = TactileButtonVariant.Danger,
                                                        size = TactileButtonSize.Compact,
                                                        onClick = {
                                                            onClearData()
                                                            confirmClear = false
                                                            clearedInline = true
                                                        },
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                }
                                            }
                                            2 -> Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 58.dp)
                                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            ) {
                                                SettingsIconWell(PixelIcons.Check)
                                                Column(modifier = Modifier.weight(1f)) {
                                                    BasicText(
                                                        text = "Browsing data cleared",
                                                        style = SoodohType.Body.copy(
                                                            color = colors.textDefault,
                                                            fontWeight = FontWeight.Medium,
                                                        ),
                                                    )
                                                    BasicText(
                                                        text = "History, cookies, cache, and favicons removed",
                                                        style = SoodohType.Caption.copy(color = colors.textMuted),
                                                    )
                                                }
                                            }
                                            else -> Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 58.dp)
                                                    .clickable { confirmClear = true }
                                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            ) {
                                                SettingsIconWell(PixelIcons.Trash)
                                                Column(modifier = Modifier.weight(1f)) {
                                                    BasicText(
                                                        text = "Clear browsing data",
                                                        style = SoodohType.Body.copy(
                                                            color = colors.danger,
                                                            fontWeight = FontWeight.Medium,
                                                        ),
                                                    )
                                                    BasicText(
                                                        text = "History, cookies, cache, and favicons",
                                                        style = SoodohType.Caption.copy(color = colors.textMuted),
                                                    )
                                                }
                                                SoodohIcon(
                                                    imageVector = PixelIcons.ChevronRight,
                                                    contentDescription = null,
                                                    tint = colors.textMuted,
                                                    modifier = Modifier.size(14.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(20.dp))
                }
            }
        }
    }
}

@Composable
private fun EncryptedBackupSection(store: BrowserStore) {
    val colors = Soodoh.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var mode by remember { mutableStateOf("idle") }
    var passphrase by remember { mutableStateOf("") }
    var pendingRestoreUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var preview by remember { mutableStateOf<BackupPreview?>(null) }
    var restoreMode by remember { mutableStateOf(RestoreMode.MERGE) }
    var busy by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var missingExtsToInstall by remember { mutableStateOf<List<BackupExtensionMeta>>(emptyList()) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val passChars = passphrase.toCharArray()
        passphrase = ""
        busy = true
        errorMsg = null
        statusMsg = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                SoodohBackupManager.exportToUri(context, store, uri, passChars)
            }
            busy = false
            result.onSuccess { bytes ->
                mode = "idle"
                val kb = (bytes / 1024).coerceAtLeast(1)
                statusMsg = "Encrypted backup saved ($kb KB)"
            }.onFailure { err ->
                errorMsg = err.message ?: "Export failed."
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        pendingRestoreUri = uri
        passphrase = ""
        errorMsg = null
        statusMsg = null
        preview = null
        mode = "restore_pass"
    }

    GroupedSettingsCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BasicText(
                text = "Local-only AES-256-GCM .soodohbackup of Speed Dial, bookmarks, settings, custom adblock lists, Shields allowlist, and extension metadata. Passphrases are never stored.",
                style = SoodohType.Caption.copy(color = colors.textMuted),
            )

            when (mode) {
                "idle" -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TactileLabelButton(
                            label = "Export backup",
                            variant = TactileButtonVariant.Soft,
                            size = TactileButtonSize.Compact,
                            onClick = {
                                passphrase = ""
                                errorMsg = null
                                statusMsg = null
                                mode = "export_pass"
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_backup_export"),
                        )
                        TactileLabelButton(
                            label = "Restore",
                            variant = TactileButtonVariant.Soft,
                            size = TactileButtonSize.Compact,
                            onClick = {
                                errorMsg = null
                                statusMsg = null
                                importLauncher.launch(arrayOf("*/*"))
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_backup_restore"),
                        )
                    }
                }

                "export_pass" -> {
                    val inputShape = remember { RoundedCornerShape(10.dp) }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(inputShape)
                            .background(colors.bgInput)
                            .border(SoodohMetrics.Hairline, colors.borderDefault, inputShape)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        if (passphrase.isEmpty()) {
                            BasicText(
                                text = "Choose a backup passphrase (min 4 chars)",
                                style = SoodohType.Body.copy(color = colors.textHint),
                            )
                        }
                        BasicTextField(
                            value = passphrase,
                            onValueChange = { passphrase = it },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            textStyle = SoodohType.Body.copy(color = colors.textDefault),
                            cursorBrush = SolidColor(colors.brand500),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TactileLabelButton(
                            label = "Cancel",
                            variant = TactileButtonVariant.Soft,
                            size = TactileButtonSize.Compact,
                            onClick = {
                                passphrase = ""
                                mode = "idle"
                            },
                            modifier = Modifier.weight(1f),
                        )
                        TactileLabelButton(
                            label = if (busy) "Encrypting…" else "Save file",
                            variant = TactileButtonVariant.Accent,
                            size = TactileButtonSize.Compact,
                            onClick = {
                                if (passphrase.length < 4) {
                                    errorMsg = "Use at least 4 characters."
                                } else {
                                    errorMsg = null
                                    exportLauncher.launch(SoodohBackupManager.defaultBackupFileName())
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                "restore_pass" -> {
                    val inputShape = remember { RoundedCornerShape(10.dp) }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(inputShape)
                            .background(colors.bgInput)
                            .border(SoodohMetrics.Hairline, colors.borderDefault, inputShape)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        if (passphrase.isEmpty()) {
                            BasicText(
                                text = "Enter backup passphrase to decrypt",
                                style = SoodohType.Body.copy(color = colors.textHint),
                            )
                        }
                        BasicTextField(
                            value = passphrase,
                            onValueChange = { passphrase = it },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            textStyle = SoodohType.Body.copy(color = colors.textDefault),
                            cursorBrush = SolidColor(colors.brand500),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TactileLabelButton(
                            label = "Cancel",
                            variant = TactileButtonVariant.Soft,
                            size = TactileButtonSize.Compact,
                            onClick = {
                                passphrase = ""
                                pendingRestoreUri = null
                                mode = "idle"
                            },
                            modifier = Modifier.weight(1f),
                        )
                        TactileLabelButton(
                            label = if (busy) "Decrypting…" else "Inspect",
                            variant = TactileButtonVariant.Accent,
                            size = TactileButtonSize.Compact,
                            onClick = {
                                val uri = pendingRestoreUri ?: return@TactileLabelButton
                                val passChars = passphrase.toCharArray()
                                passphrase = ""
                                busy = true
                                errorMsg = null
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) {
                                        SoodohBackupManager.inspectFromUri(context, uri, passChars)
                                    }
                                    busy = false
                                    res.onSuccess { p ->
                                        preview = p
                                        mode = "restore_preview"
                                    }.onFailure { err ->
                                        errorMsg = err.message ?: "Could not decrypt backup."
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                "restore_preview" -> {
                    val p = preview
                    if (p != null) {
                        BasicText(
                            text = "Verified backup (v${p.payload.appVersion}): ${p.speedDialCount} shortcuts across ${p.folderCount} folders · ${p.bookmarkCount} bookmarks · ${p.customFilterCount} custom filters · ${p.shieldAllowlistCount} Shields exceptions · ${p.extensionCount} extensions.",
                            style = SoodohType.Caption.copy(color = colors.textDefault),
                        )
                        SlidingSegmentedControl(
                            options = listOf("Merge", "Replace"),
                            selectedIndex = if (restoreMode == RestoreMode.MERGE) 0 else 1,
                            tagPrefix = "backup_restore_mode",
                            onSelect = { idx ->
                                restoreMode = if (idx == 0) RestoreMode.MERGE else RestoreMode.REPLACE
                            },
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TactileLabelButton(
                                label = "Cancel",
                                variant = TactileButtonVariant.Soft,
                                size = TactileButtonSize.Compact,
                                onClick = {
                                    preview = null
                                    pendingRestoreUri = null
                                    mode = "idle"
                                },
                                modifier = Modifier.weight(1f),
                            )
                            TactileLabelButton(
                                label = if (busy) "Restoring…" else "Apply restore",
                                variant = TactileButtonVariant.Accent,
                                size = TactileButtonSize.Compact,
                                onClick = {
                                    busy = true
                                    errorMsg = null
                                    scope.launch {
                                        val res = withContext(Dispatchers.IO) {
                                            SoodohBackupManager.applyBackup(context, store, p.payload, restoreMode)
                                        }
                                        busy = false
                                        res.onSuccess { summary ->
                                            preview = null
                                            pendingRestoreUri = null
                                            mode = "idle"
                                            missingExtsToInstall = summary.missingCwsExtensions
                                            statusMsg = "Restored ${summary.speedDialCount} shortcuts & ${summary.bookmarkCount} bookmarks."
                                        }.onFailure { err ->
                                            errorMsg = err.message ?: "Restore failed (rolled back)."
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            if (statusMsg != null) {
                BasicText(
                    text = statusMsg!!,
                    style = SoodohType.Caption.copy(color = colors.brand500, fontWeight = FontWeight.Medium),
                )
            }
            if (errorMsg != null) {
                BasicText(
                    text = errorMsg!!,
                    style = SoodohType.Caption.copy(color = colors.danger, fontWeight = FontWeight.Medium),
                )
            }
            if (missingExtsToInstall.isNotEmpty()) {
                TactileLabelButton(
                    label = "Reinstall ${missingExtsToInstall.size} saved extension(s)",
                    variant = TactileButtonVariant.Soft,
                    size = TactileButtonSize.Compact,
                    onClick = {
                        val toInstall = missingExtsToInstall
                        missingExtsToInstall = emptyList()
                        toInstall.forEach { ext ->
                            val cwsId = ext.sourceCwsId ?: return@forEach
                            ExtensionsManager.installFromChromeWebStore(context, cwsId)
                        }
                        statusMsg = "Downloading ${toInstall.size} extension(s) from Chrome Web Store…"
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun SettingsNavRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    trailingValue: String? = null,
    onClick: () -> Unit,
    testTag: String? = null,
) {
    val colors = Soodoh.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clickable(onClick = onClick)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingsIconWell(icon)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            BasicText(
                text = title,
                style = SoodohType.Body.copy(
                    color = colors.textDefault,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                text = subtitle,
                style = SoodohType.Caption.copy(color = colors.textMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!trailingValue.isNullOrBlank()) {
            BasicText(
                text = trailingValue,
                style = SoodohType.Tabular.copy(color = colors.textMuted),
                maxLines = 1,
            )
        }
        SoodohIcon(
            imageVector = PixelIcons.ChevronRight,
            contentDescription = null,
            tint = colors.textMuted,
            modifier = Modifier.size(14.dp),
        )
    }
}

@Composable
private fun WallpaperPickerRow(
    selected: HomepageWallpaper,
    photoPath: String,
    isDark: Boolean,
    onSelect: (HomepageWallpaper) -> Unit,
    onRemovePhoto: () -> Unit,
) {
    val colors = Soodoh.colors
    val haptics = LocalHapticFeedback.current
    val previewShape = remember { RoundedCornerShape(12.dp) }
    val photoBitmap = rememberLoadedWallpaper(photoPath, maxDimensionPx = 400)

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HomepageWallpaper.entries.forEach { option ->
            val active = option == selected
            val borderColor by animateColorAsState(
                targetValue = if (active) colors.textDefault else colors.borderDefault.copy(alpha = 0.7f),
                animationSpec = tween(140),
                label = "wp_border_${option.name}",
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(option)
                        },
                    )
                    .testTag("settings_wallpaper_${option.name.lowercase()}"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(58.dp)
                        .clip(previewShape)
                        .background(colors.bgSubtle)
                        .border(
                            width = if (active) 2.dp else SoodohMetrics.HairlineThin,
                            color = borderColor,
                            shape = previewShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    when (option) {
                        HomepageWallpaper.NONE -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(if (isDark) Color(0xFF111318) else Color(0xFFF6F6F7)),
                            )
                        }
                        HomepageWallpaper.SHIMMER -> {
                            ShimmerWallpaperPreview(
                                isDark = isDark,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        HomepageWallpaper.PHOTO -> {
                            if (photoBitmap != null) {
                                Image(
                                    bitmap = photoBitmap,
                                    contentDescription = "Selected wallpaper photo. Tap to replace.",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                SoodohIcon(
                                    imageVector = PixelIcons.Plus,
                                    contentDescription = "Choose photo",
                                    tint = colors.textMuted,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }

                    // Compact top-right delete badge when a custom photo is saved
                    if (option == HomepageWallpaper.PHOTO && photoPath.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                                .size(19.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.68f))
                                .clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onRemovePhoto()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            SoodohIcon(
                                imageVector = PixelIcons.Close,
                                contentDescription = "Remove photo",
                                tint = Color.White,
                                modifier = Modifier.size(10.dp),
                            )
                        }
                    }

                    if (active) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(4.dp)
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(colors.textDefault),
                            contentAlignment = Alignment.Center,
                        ) {
                            SoodohIcon(
                                imageVector = PixelIcons.Check,
                                contentDescription = null,
                                tint = colors.textInverted,
                                modifier = Modifier.size(10.dp),
                            )
                        }
                    }
                }
                BasicText(
                    text = option.label,
                    style = SoodohType.Caption.copy(
                        color = if (active) colors.textDefault else colors.textMuted,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun SettingsSection(
    label: String,
    trailing: String? = null,
    content: @Composable () -> Unit,
) {
    val colors = Soodoh.colors
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            BasicText(
                text = label,
                style = SoodohType.Label.copy(
                    color = colors.textSubtle,
                    fontWeight = FontWeight.SemiBold,
                ),
            )
            if (!trailing.isNullOrBlank()) {
                BasicText(
                    text = trailing,
                    style = SoodohType.Caption.copy(color = colors.textMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        content()
    }
}

@Composable
private fun ControlBlock(
    label: String,
    content: @Composable () -> Unit,
) {
    val colors = Soodoh.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicText(
            text = label,
            style = SoodohType.Caption.copy(
                color = colors.textMuted,
                fontWeight = FontWeight.Medium,
            ),
        )
        content()
    }
}

@Composable
private fun GroupedSettingsCard(content: @Composable () -> Unit) {
    val colors = Soodoh.colors
    val shape = remember { RoundedCornerShape(16.dp) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.bgCard)
            .border(SoodohMetrics.HairlineThin, colors.borderDefault.copy(alpha = 0.65f), shape),
    ) {
        content()
    }
}

@Composable
private fun SettingsRowDivider() {
    val colors = Soodoh.colors
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = 60.dp, end = 16.dp)
            .height(SoodohMetrics.HairlineThin)
            .background(colors.borderDefault.copy(alpha = 0.45f)),
    )
}

@Composable
private fun SettingsFullDivider() {
    val colors = Soodoh.colors
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(SoodohMetrics.HairlineThin)
            .background(colors.borderDefault.copy(alpha = 0.45f)),
    )
}

@Composable
private fun SettingsIconWell(icon: ImageVector) {
    val colors = Soodoh.colors
    val shape = remember { RoundedCornerShape(8.dp) }
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(shape)
            .background(colors.bgInputSoft)
            .border(SoodohMetrics.HairlineThin, colors.borderDefault, shape),
        contentAlignment = Alignment.Center,
    ) {
        SoodohIcon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.textSubtle,
            modifier = Modifier.size(14.dp),
        )
    }
}

/**
 * Fluid sliding-thumb segmented control styled with soodoh-ui tokens.
 */
@Composable
private fun SlidingSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    tagPrefix: String,
    onSelect: (Int) -> Unit,
) {
    if (options.isEmpty()) return
    val colors = Soodoh.colors
    val haptics = LocalHapticFeedback.current
    val safeIndex = selectedIndex.coerceIn(0, options.lastIndex)
    val trackShape = remember { RoundedCornerShape(10.dp) }
    val thumbShape = remember { RoundedCornerShape(7.dp) }
    val animatedIndexState = animateFloatAsState(
        targetValue = safeIndex.toFloat(),
        animationSpec = SoodohMotion.snappySpring(),
        label = "seg_thumb_$tagPrefix",
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(trackShape)
            .background(colors.bgInputSoft)
            .border(SoodohMetrics.HairlineThin, colors.borderDefault, trackShape)
            .padding(3.dp),
    ) {
        val segmentWidth = maxWidth / options.size
        val segmentWidthPx = with(LocalDensity.current) { segmentWidth.toPx() }

        // Sliding elevated thumb (layout-phase offset read, zero recompositions)
        Box(
            modifier = Modifier
                .offset { IntOffset((animatedIndexState.value * segmentWidthPx).roundToInt(), 0) }
                .width(segmentWidth)
                .fillMaxHeight()
                .shadow(
                    elevation = 2.dp,
                    shape = thumbShape,
                    ambientColor = colors.shadowAmbient,
                    spotColor = colors.shadowSpot,
                )
                .clip(thumbShape)
                .background(colors.bgCard)
                .border(SoodohMetrics.HairlineThin, colors.borderDefault, thumbShape),
        )

        Row(modifier = Modifier.fillMaxSize()) {
            options.forEachIndexed { idx, label ->
                val selected = idx == safeIndex
                val textColor by animateColorAsState(
                    targetValue = if (selected) colors.textDefault else colors.textMuted,
                    animationSpec = tween(140),
                    label = "seg_lbl_$idx",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(thumbShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                if (!selected) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelect(idx)
                                }
                            },
                        )
                        .testTag("${tagPrefix}_${label.lowercase().replace(" ", "_")}"),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = label,
                        style = SoodohType.Caption.copy(
                            color = textColor,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    val colors = Soodoh.colors
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val travelPx = with(density) { 16.dp.toPx() }
    val progressState = animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = SoodohMotion.snappySpring(),
        label = "dialog_switch",
    )
    val trackColor by animateColorAsState(
        targetValue = if (checked) colors.switchOn else colors.basicGrayAlpha8,
        animationSpec = SoodohMotion.snappySpring(),
        label = "dialog_switch_bg",
    )
    val thumbColor = if (checked) colors.textInverted else colors.onBrand

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(
                role = Role.Switch,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggle()
                },
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingsIconWell(icon)
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = title,
                style = SoodohType.Body.copy(
                    color = colors.textDefault,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                BasicText(
                    text = subtitle,
                    style = SoodohType.Caption.copy(color = colors.textMuted),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Box(
            modifier = Modifier
                .width(40.dp)
                .height(24.dp)
                .clip(CircleShape)
                .background(trackColor)
                .padding(3.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .graphicsLayer { translationX = travelPx * progressState.value }
                    .shadow(1.5.dp, CircleShape)
                    .clip(CircleShape)
                    .background(thumbColor),
            )
        }
    }
}
