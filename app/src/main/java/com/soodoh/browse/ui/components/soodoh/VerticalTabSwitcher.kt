package com.soodoh.browse.ui.components.soodoh

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
 * Vertical stack of tab cards styled with soodoh-ui tokens:
 *  - Active tab card displays the 3.dp --brand-500 (#FA500F) left indicator bar
 *  - Favicon, title, domain, optional Private badge, and close × TactileButton
 *  - Header with + New tab, + Private tab, and Done controls
 */
@Composable
fun VerticalTabSwitcher(
    tabs: List<TabState>,
    activeTabId: String,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewTab: () -> Unit,
    onNewPrivateTab: () -> Unit,
    onCloseAll: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Soodoh.colors

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgSubtle)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("vertical_tab_switcher"),
    ) {
        // Header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp)
                .align(Alignment.CenterHorizontally)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                BasicText(
                    text = "Tabs",
                    style = SoodohType.Heading.copy(color = colors.textDefault),
                )
                BasicText(
                    text = if (tabs.size == 1) "1 open tab" else "${tabs.size} open tabs",
                    style = SoodohType.Caption.copy(color = colors.textMuted),
                )
            }
            if (tabs.size > 1) {
                TactileLabelButton(
                    label = "Clear",
                    variant = TactileButtonVariant.DangerSoft,
                    size = TactileButtonSize.Compact,
                    onClick = onCloseAll,
                    modifier = Modifier.testTag("switcher_clear_all"),
                )
            }
            TactileLabelButton(
                label = "Done",
                variant = TactileButtonVariant.Primary,
                size = TactileButtonSize.Compact,
                onClick = onDismiss,
                modifier = Modifier.testTag("switcher_done"),
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(SoodohMetrics.HairlineThin)
                .background(colors.borderDefault),
        )

        // Vertical stack of tab cards
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 680.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(tabs, key = { it.id }) { tab ->
                TabCardRow(
                    tab = tab,
                    isActive = tab.id == activeTabId,
                    onClick = { onSelectTab(tab.id) },
                    onClose = { onCloseTab(tab.id) },
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(SoodohMetrics.HairlineThin)
                .background(colors.borderDefault),
        )

        // Bottom actions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp)
                .align(Alignment.CenterHorizontally)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TactileLabelButton(
                label = "New tab",
                leadingIcon = PixelIcons.Plus,
                variant = TactileButtonVariant.Primary,
                size = TactileButtonSize.Large,
                onClick = onNewTab,
                modifier = Modifier
                    .weight(1f)
                    .testTag("switcher_new_tab"),
            )
            TactileLabelButton(
                label = "Private tab",
                leadingIcon = PixelIcons.Shield,
                variant = TactileButtonVariant.Soft,
                size = TactileButtonSize.Large,
                onClick = onNewPrivateTab,
                modifier = Modifier
                    .weight(1f)
                    .testTag("switcher_new_private_tab"),
            )
        }
    }
}

@Composable
private fun TabCardRow(
    tab: TabState,
    isActive: Boolean,
    onClick: () -> Unit,
    onClose: () -> Unit,
) {
    val colors = Soodoh.colors
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val cardShape = remember { RoundedCornerShape(SoodohRadii.Card) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(62.dp)
            .clip(cardShape)
            .background(if (isActive) colors.bgCard else if (hovered) colors.stateGhostHover else colors.bgCard)
            .border(
                width = if (isActive) SoodohMetrics.Hairline else SoodohMetrics.HairlineThin,
                color = if (isActive) colors.borderDarker else colors.borderDefault,
                shape = cardShape,
            )
            .hoverable(interactionSource = interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .testTag("tab_card_${tab.id}"),
    ) {
        // Strict #FA500F accent reserved for active tab indicator
        if (isActive) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(3.dp)
                    .fillMaxHeight()
                    .background(colors.brand500),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(SoodohRadii.Favicon + 2.dp))
                    .background(colors.bgInputSoft),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    tab.isPrivate -> SoodohIcon(
                        imageVector = PixelIcons.Shield,
                        contentDescription = "Private tab",
                        tint = colors.textSubtle,
                        modifier = Modifier.size(16.dp),
                    )
                    tab.isNewTab -> SoodohIcon(
                        imageVector = PixelIcons.Home,
                        contentDescription = "New tab",
                        tint = colors.textSubtle,
                        modifier = Modifier.size(16.dp),
                    )
                    else -> SiteFavicon(
                        domainOrUrl = tab.domain,
                        fallbackLabel = tab.title.firstOrNull()?.uppercase(),
                        size = 18.dp,
                        cornerRadius = SoodohRadii.Favicon,
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    BasicText(
                        text = tab.title.ifBlank { if (tab.isNewTab) "New Tab" else tab.domain },
                        style = SoodohType.Body.copy(
                            color = colors.textDefault,
                            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (tab.isPrivate) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(colors.bgInputSoft)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            BasicText(
                                text = "Private",
                                style = SoodohType.Caption.copy(color = colors.textSubtle),
                            )
                        }
                    }
                }
                BasicText(
                    text = if (tab.isNewTab) "soodoh://newtab" else tab.domain.ifBlank { tab.url },
                    style = SoodohType.Caption.copy(color = colors.textMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Secondary row action subtly visible on touch and crisp on hover/active
            val closeAlpha = if (hovered || isActive) 1f else 0.65f
            TactileIconButton(
                icon = PixelIcons.Close,
                contentDescription = "Close tab",
                onClick = onClose,
                iconSize = 14.dp,
                visualSize = 28.dp,
                modifier = Modifier.alpha(closeAlpha),
            )
        }
    }
}
