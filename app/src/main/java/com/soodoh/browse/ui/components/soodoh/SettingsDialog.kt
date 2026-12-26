package com.soodoh.browse.ui.components.soodoh

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.soodoh.browse.BuildConfig
import com.soodoh.browse.engine.SoodohEngine
import com.soodoh.browse.engine.TabHibernationTimeout
import com.soodoh.browse.state.AutoArchivePolicy
import com.soodoh.browse.state.BrowserSettings
import com.soodoh.browse.state.SearchEngine
import com.soodoh.browse.state.TabBarStyle
import com.soodoh.browse.ui.components.SoodohIcon
import com.soodoh.browse.ui.icons.PixelIcons
import com.soodoh.browse.ui.motion.SoodohMotion
import com.soodoh.browse.ui.theme.Soodoh
import com.soodoh.browse.ui.theme.SoodohMetrics
import com.soodoh.browse.ui.theme.SoodohRadii
import com.soodoh.browse.ui.theme.SoodohType
import com.soodoh.browse.ui.theme.ThemePreference
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Full-screen editorial Soodoh Settings screen:
 *  - Calm grouped card layout with crisp icon-leading rows
 *  - Smooth sliding-thumb segmented controls for Theme, Tab Bar, Search Engine,
 *    Tab Hibernation, and Auto-Archive
 *  - Live Cefrium engine diagnostics card & clean Privacy/Shield section
 */
@Composable
fun SettingsDialog(
    visible: Boolean,
    settings: BrowserSettings,
    archivedCount: Int,
    hibernationTimeout: TabHibernationTimeout,
    desktopSiteDefault: Boolean,
    onDismiss: () -> Unit,
    onThemeChange: (ThemePreference) -> Unit,
    onSearchEngineChange: (SearchEngine) -> Unit,
    onTabBarStyleChange: (TabBarStyle) -> Unit,
    onAutoArchiveChange: (AutoArchivePolicy) -> Unit,
    onHibernationTimeoutChange: (TabHibernationTimeout) -> Unit,
    onDesktopSiteDefaultChange: (Boolean) -> Unit,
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
    var homepageDraft by remember(settings.homepageUrl) { mutableStateOf(settings.homepageUrl) }
    var homepageSaved by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var clearedInline by remember { mutableStateOf(false) }

    LaunchedEffect(visible) {
        if (!visible) {
            confirmClear = false
            homepageSaved = false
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

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(170, easing = SoodohMotion.SheetEasing)) +
            slideInVertically(SoodohMotion.smoothSpring()) { it / 12 },
        exit = fadeOut(tween(130, easing = SoodohMotion.SheetEasing)) +
            slideOutVertically(SoodohMotion.sheetEase(160)) { it / 16 },
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.bgSubtle)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .testTag("settings_dialog"),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Sticky top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TactileIconButton(
                    icon = PixelIcons.ArrowLeft,
                    contentDescription = "Back",
                    variant = TactileButtonVariant.Soft,
                    onClick = onDismiss,
                    iconSize = 15.dp,
                    visualSize = 34.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    BasicText(
                        text = "Settings",
                        style = SoodohType.Heading.copy(color = colors.textDefault),
                    )
                }
                SoodohLogo(markSize = 24.dp, showWordmark = false)
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(SoodohMetrics.HairlineThin)
                    .background(colors.borderDefault),
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                // APPEARANCE
                SettingsSection("Appearance") {
                    GroupedSettingsCard {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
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

                // SEARCH & HOMEPAGE
                SettingsSection("Search & homepage") {
                    GroupedSettingsCard {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            ControlBlock(label = "Search engine") {
                                SlidingSegmentedControl(
                                    options = SearchEngine.entries.map { it.label },
                                    selectedIndex = SearchEngine.entries.indexOf(settings.searchEngine),
                                    tagPrefix = "settings_engine",
                                    onSelect = { onSearchEngineChange(SearchEngine.entries[it]) },
                                )
                            }
                            ControlBlock(label = "Homepage") {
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
                        }
                        SettingsDivider()
                        SettingsToggleRow(
                            icon = PixelIcons.Search,
                            title = "Live search suggestions",
                            subtitle = "Autocomplete from your selected engine",
                            checked = settings.searchSuggestionsEnabled,
                            onToggle = { onSearchSuggestionsChange(!settings.searchSuggestionsEnabled) },
                        )
                    }
                }

                // PRIVACY & SHIELD
                SettingsSection("Privacy & shield") {
                    GroupedSettingsCard {
                        SettingsToggleRow(
                            icon = PixelIcons.Shield,
                            title = "Block ads & trackers",
                            subtitle = "adblock-rust · network & cosmetic shields",
                            checked = settings.blockAdsAndTrackers,
                            onToggle = { onBlockAdsChange(!settings.blockAdsAndTrackers) },
                        )
                        SettingsDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 54.dp)
                                .clickable(onClick = onOpenFilterLists)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            SettingsIconWell(PixelIcons.Tabs)
                            Column(modifier = Modifier.weight(1f)) {
                                BasicText(
                                    text = "Filter lists & rules",
                                    style = SoodohType.Body.copy(
                                        color = colors.textDefault,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                )
                                BasicText(
                                    text = "EasyList, uBlock, AdGuard Mobile, custom URLs",
                                    style = SoodohType.Caption.copy(color = colors.textMuted),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            SoodohIcon(
                                imageVector = PixelIcons.ChevronRight,
                                contentDescription = null,
                                tint = colors.textMuted,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        SettingsDivider()
                        SettingsToggleRow(
                            icon = PixelIcons.Globe,
                            title = "Strip tracking links",
                            subtitle = "Remove utm_*, fbclid, gclid when copying or sharing",
                            checked = settings.stripTrackingLinks,
                            onToggle = { onStripTrackingChange(!settings.stripTrackingLinks) },
                        )
                        SettingsDivider()
                        SettingsToggleRow(
                            icon = PixelIcons.Lock,
                            title = "Block third-party cookies",
                            subtitle = "Prevent cross-site cookie tracking across tabs",
                            checked = settings.blockThirdPartyCookies,
                            onToggle = { onBlockCookiesChange(!settings.blockThirdPartyCookies) },
                        )
                    }
                }

                // TABS & PERFORMANCE
                SettingsSection("Tabs & performance") {
                    GroupedSettingsCard {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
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
                            ControlBlock(label = "Auto-archive inactive tabs") {
                                SlidingSegmentedControl(
                                    options = AutoArchivePolicy.entries.map { it.label },
                                    selectedIndex = AutoArchivePolicy.entries.indexOf(settings.autoArchive),
                                    tagPrefix = "settings_archive",
                                    onSelect = { onAutoArchiveChange(AutoArchivePolicy.entries[it]) },
                                )
                            }
                        }
                        SettingsDivider()
                        SettingsToggleRow(
                            icon = PixelIcons.Monitor,
                            title = "Desktop site by default",
                            subtitle = "Request desktop layout for newly opened tabs",
                            checked = desktopSiteDefault,
                            onToggle = { onDesktopSiteDefaultChange(!desktopSiteDefault) },
                        )
                        SettingsDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 54.dp)
                                .clickable(onClick = onOpenArchive)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            SettingsIconWell(PixelIcons.History)
                            Column(modifier = Modifier.weight(1f)) {
                                BasicText(
                                    text = "Archived tabs",
                                    style = SoodohType.Body.copy(
                                        color = colors.textDefault,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                )
                                BasicText(
                                    text = if (archivedCount == 0) "No archived tabs" else "$archivedCount saved in archive",
                                    style = SoodohType.Caption.copy(color = colors.textMuted),
                                )
                            }
                            BasicText(
                                text = "$archivedCount",
                                style = SoodohType.Tabular.copy(color = colors.textMuted),
                            )
                            SoodohIcon(
                                imageVector = PixelIcons.ChevronRight,
                                contentDescription = null,
                                tint = colors.textMuted,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }

                // STORAGE & DATA
                SettingsSection("Storage") {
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
                            1 -> Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                TactileLabelButton(
                                    label = "Cancel",
                                    variant = TactileButtonVariant.Soft,
                                    onClick = { confirmClear = false },
                                    modifier = Modifier.weight(1f),
                                )
                                TactileLabelButton(
                                    label = "Clear everything",
                                    leadingIcon = PixelIcons.Trash,
                                    variant = TactileButtonVariant.Danger,
                                    onClick = {
                                        onClearData()
                                        confirmClear = false
                                        clearedInline = true
                                    },
                                    modifier = Modifier.weight(1.3f),
                                )
                            }
                            2 -> TactileLabelButton(
                                label = "History, cookies, cache & favicons cleared",
                                leadingIcon = PixelIcons.Check,
                                variant = TactileButtonVariant.Soft,
                                enabled = false,
                                onClick = {},
                                modifier = Modifier.fillMaxWidth(),
                            )
                            else -> TactileLabelButton(
                                label = "Clear browsing data",
                                leadingIcon = PixelIcons.Trash,
                                variant = TactileButtonVariant.DangerSoft,
                                onClick = { confirmClear = true },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                // ABOUT & ENGINE CARD
                val diag = remember(visible) { SoodohEngine.diagnostics() }
                SettingsSection("About") {
                    GroupedSettingsCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenAbout)
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            SettingsIconWell(PixelIcons.Zap)
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                BasicText(
                                    text = "soodoh-browse v${BuildConfig.VERSION_NAME}",
                                    style = SoodohType.Body.copy(
                                        color = colors.textDefault,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                )
                                BasicText(
                                    text = "Chromium ${diag.chromiumVersion.substringBefore('.')} · Cefrium ${diag.cefriumVersion} · arm64-v8a",
                                    style = SoodohType.Caption.copy(color = colors.textMuted),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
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

                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun SettingsSection(
    label: String,
    content: @Composable () -> Unit,
) {
    val colors = Soodoh.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicText(
            text = label,
            style = SoodohType.Label.copy(
                color = colors.textSubtle,
                fontWeight = FontWeight.SemiBold,
            ),
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        content()
    }
}

@Composable
private fun ControlBlock(
    label: String,
    content: @Composable () -> Unit,
) {
    val colors = Soodoh.colors
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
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
    val shape = remember { RoundedCornerShape(14.dp) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.bgCard)
            .border(SoodohMetrics.HairlineThin, colors.borderDefault, shape),
    ) {
        content()
    }
}

@Composable
private fun SettingsDivider() {
    val colors = Soodoh.colors
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = 52.dp)
            .height(SoodohMetrics.HairlineThin)
            .background(colors.borderDefault),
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
    val animatedIndex by animateFloatAsState(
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

        // Sliding elevated thumb
        Box(
            modifier = Modifier
                .offset { IntOffset((animatedIndex * segmentWidthPx).roundToInt(), 0) }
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
    val progress by animateFloatAsState(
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
                    .graphicsLayer { translationX = travelPx * progress }
                    .shadow(1.5.dp, CircleShape)
                    .clip(CircleShape)
                    .background(thumbColor),
            )
        }
    }
}
