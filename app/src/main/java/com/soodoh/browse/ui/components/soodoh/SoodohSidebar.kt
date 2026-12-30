package com.soodoh.browse.ui.components.soodoh

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.soodoh.browse.state.TabState
import com.soodoh.browse.ui.components.SiteFavicon
import com.soodoh.browse.ui.components.SoodohIcon
import com.soodoh.browse.ui.icons.PixelIcons
import com.soodoh.browse.ui.theme.Soodoh
import com.soodoh.browse.ui.theme.SoodohMetrics
import com.soodoh.browse.ui.theme.SoodohRadii
import com.soodoh.browse.ui.theme.SoodohType

/**
 * Permanent left sidebar for tablet/desktop breakpoints (>= 768.dp),
 * styled with soodoh-ui --bg-sidebar tokens, nav rows, and quick open tabs list.
 */
@Composable
fun SoodohSidebar(
    tabs: List<TabState>,
    activeTabId: String,
    isSwitcherOpen: Boolean,
    isDarkTheme: Boolean,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewTab: () -> Unit,
    onOpenTabs: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleTheme: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Soodoh.colors

    Row(modifier = modifier.fillMaxHeight()) {
        Column(
            modifier = Modifier
                .width(SoodohMetrics.SidebarWidth)
                .fillMaxHeight()
                .background(colors.bgSidebar)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 10.dp, vertical = 12.dp)
                .testTag("soodoh_sidebar"),
        ) {
            // Brand header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SoodohLogo(markSize = 20.dp, showWordmark = true, modifier = Modifier.weight(1f))
                TactileIconButton(
                    icon = PixelIcons.Plus,
                    contentDescription = "New tab",
                    onClick = onNewTab,
                    iconSize = 15.dp,
                    visualSize = 28.dp,
                )
            }

            Spacer(Modifier.height(12.dp))

            // Primary nav rows
            SidebarNavRow(PixelIcons.Tabs, "Tabs", "${tabs.size}", isSwitcherOpen, onOpenTabs)
            SidebarNavRow(PixelIcons.Bookmark, "Bookmarks", null, false, onOpenBookmarks)
            SidebarNavRow(PixelIcons.History, "History", null, false, onOpenHistory)
            SidebarNavRow(PixelIcons.Download, "Downloads", null, false, onOpenDownloads)
            SidebarNavRow(PixelIcons.Settings, "Settings", null, false, onOpenSettings)

            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp)
                    .height(SoodohMetrics.HairlineThin)
                    .background(colors.borderDefault),
            )
            Spacer(Modifier.height(10.dp))

            BasicText(
                text = "Open tabs",
                style = SoodohType.Subtitle.copy(
                    color = colors.textMuted,
                    fontWeight = FontWeight.Medium,
                ),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(tabs, key = { it.id }, contentType = { "sidebar_tab" }) { tab ->
                    SidebarTabItem(
                        tab = tab,
                        isActive = tab.id == activeTabId,
                        onClick = { onSelectTab(tab.id) },
                        onClose = { onCloseTab(tab.id) },
                    )
                }
            }

            // Compact theme toggle footer
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp)
                    .height(SoodohMetrics.HairlineThin)
                    .background(colors.borderDefault),
            )
            SidebarNavRow(
                icon = if (isDarkTheme) PixelIcons.Sun else PixelIcons.Moon,
                label = if (isDarkTheme) "Light mode" else "Dark mode",
                trailing = null,
                active = false,
                onClick = onToggleTheme,
            )
        }

        // Crisp hairline divider separating sidebar and viewport
        Box(
            modifier = Modifier
                .width(SoodohMetrics.HairlineThin)
                .fillMaxHeight()
                .background(colors.borderDefault),
        )
    }
}

@Composable
private fun SidebarNavRow(
    icon: ImageVector,
    label: String,
    trailing: String?,
    active: Boolean,
    onClick: () -> Unit,
) {
    val colors = Soodoh.colors
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = remember { RoundedCornerShape(SoodohRadii.Button) }
    val bg = when {
        active -> colors.stateSoft
        hovered -> colors.stateGhostHover
        else -> Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(shape)
            .background(bg)
            .hoverable(interactionSource = interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SoodohIcon(
            imageVector = icon,
            contentDescription = null,
            tint = if (active) colors.textDefault else colors.textSubtle,
            modifier = Modifier.size(16.dp),
        )
        BasicText(
            text = label,
            style = SoodohType.Label.copy(
                color = if (active) colors.textDefault else colors.textSubtle,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            BasicText(
                text = trailing,
                style = SoodohType.Caption.copy(color = colors.textMuted),
            )
        }
    }
}

@Composable
private fun SidebarTabItem(
    tab: TabState,
    isActive: Boolean,
    onClick: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = Soodoh.colors
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = remember { RoundedCornerShape(SoodohRadii.Button) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(shape)
            .background(
                when {
                    isActive -> colors.bgCard
                    hovered -> colors.stateGhostHover
                    else -> Color.Transparent
                },
            )
            .hoverable(interactionSource = interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
    ) {
        if (isActive) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(3.dp)
                    .height(22.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.brand500),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .padding(start = 10.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when {
                tab.isPrivate -> SoodohIcon(
                    imageVector = PixelIcons.Shield,
                    contentDescription = null,
                    tint = colors.textSubtle,
                    modifier = Modifier.size(14.dp),
                )
                tab.isNewTab -> SoodohIcon(
                    imageVector = PixelIcons.Home,
                    contentDescription = null,
                    tint = colors.textMuted,
                    modifier = Modifier.size(14.dp),
                )
                else -> SiteFavicon(
                    domainOrUrl = tab.domain,
                    fallbackLabel = tab.title.firstOrNull()?.uppercase(),
                    size = 15.dp,
                    cornerRadius = 4.dp,
                )
            }
            BasicText(
                text = tab.title.ifBlank { if (tab.isNewTab) "New Tab" else tab.domain },
                style = SoodohType.Subtitle.copy(
                    color = if (isActive) colors.textDefault else colors.textSubtle,
                    fontWeight = if (isActive) FontWeight.Medium else FontWeight.Normal,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TactileIconButton(
                icon = PixelIcons.Close,
                contentDescription = "Close tab",
                onClick = onClose,
                iconSize = 11.dp,
                visualSize = 22.dp,
                modifier = Modifier.alpha(if (hovered) 1f else 0f),
            )
        }
    }
}
