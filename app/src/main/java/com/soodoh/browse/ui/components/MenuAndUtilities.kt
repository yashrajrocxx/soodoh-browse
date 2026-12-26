package com.soodoh.browse.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.soodoh.browse.engine.PeekPreviewView
import com.soodoh.browse.engine.extractCleanHost
import com.soodoh.browse.state.BookmarkEntry
import com.soodoh.browse.state.DownloadEntry
import com.soodoh.browse.state.FindState
import com.soodoh.browse.state.HistoryEntry
import com.soodoh.browse.state.LinkPeekState
import com.soodoh.browse.state.OverlayPanel
import com.soodoh.browse.state.PinSite
import com.soodoh.browse.state.TabState
import com.soodoh.browse.ui.components.soodoh.SoodohBottomSheet
import com.soodoh.browse.ui.components.soodoh.SoodohInputField
import com.soodoh.browse.ui.components.soodoh.TactileButtonSize
import com.soodoh.browse.ui.components.soodoh.TactileButtonVariant
import com.soodoh.browse.ui.components.soodoh.TactileIconButton
import com.soodoh.browse.ui.components.soodoh.TactileLabelButton
import com.soodoh.browse.ui.icons.PixelIcons
import com.soodoh.browse.ui.motion.SoodohMotion
import com.soodoh.browse.ui.theme.Soodoh
import com.soodoh.browse.ui.theme.SoodohMetrics
import com.soodoh.browse.ui.theme.SoodohRadii
import com.soodoh.browse.ui.theme.SoodohType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val CuratedTileSwatches: List<Color> = listOf(
    Color.hsv(16f, 0.72f, 0.94f),   // Terracotta
    Color.hsv(212f, 0.62f, 0.88f),  // Cobalt
    Color.hsv(152f, 0.56f, 0.74f),  // Sage
    Color.hsv(262f, 0.54f, 0.84f),  // Iris
    Color.hsv(40f, 0.72f, 0.92f),   // Amber
    Color.hsv(334f, 0.58f, 0.86f),  // Rose
)

/**
 * Floating Find-in-Page bar built purely on Soodoh boxy tokens & PixelIcons.
 */
@Composable
fun FloatingFindPill(
    state: FindState,
    onQueryChange: (String) -> Unit,
    onStepPrev: () -> Unit,
    onStepNext: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Soodoh.colors
    val focus = remember { FocusRequester() }
    val shape = remember { RoundedCornerShape(SoodohRadii.Card) }
    LaunchedEffect(Unit) { focus.requestFocus() }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 560.dp)
            .padding(horizontal = 12.dp)
            .height(50.dp)
            .shadow(12.dp, shape, ambientColor = colors.shadowAmbient, spotColor = colors.shadowSpot)
            .clip(shape)
            .background(colors.bgMenu)
            .border(SoodohMetrics.Hairline, colors.borderDefault, shape)
            .padding(start = 12.dp, end = 2.dp)
            .testTag("find_in_page_pill"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SoodohIcon(
            imageVector = PixelIcons.Search,
            contentDescription = null,
            tint = colors.textMuted,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(8.dp))
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (state.query.isEmpty()) {
                BasicText(
                    text = "Find in page",
                    style = SoodohType.Body.copy(color = colors.textHint),
                    maxLines = 1,
                )
            }
            BasicTextField(
                value = state.query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = SoodohType.Body.copy(color = colors.textDefault),
                cursorBrush = SolidColor(colors.brand500),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onStepNext() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus),
            )
        }
        if (state.query.isNotEmpty()) {
            BasicText(
                text = "${state.currentIndex}/${state.totalMatches}",
                style = SoodohType.Tabular.copy(color = colors.textSubtle),
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        TactileIconButton(
            icon = PixelIcons.ArrowLeft,
            contentDescription = "Previous match",
            enabled = state.totalMatches > 0,
            onClick = onStepPrev,
            iconSize = 15.dp,
            visualSize = 30.dp,
        )
        TactileIconButton(
            icon = PixelIcons.ArrowRight,
            contentDescription = "Next match",
            enabled = state.totalMatches > 0,
            onClick = onStepNext,
            iconSize = 15.dp,
            visualSize = 30.dp,
        )
        TactileIconButton(
            icon = PixelIcons.Close,
            contentDescription = "Close find",
            onClick = onClose,
            iconSize = 15.dp,
            visualSize = 30.dp,
        )
    }
}

/**
 * Unified, smoothly animated Soodoh bottom-sheet host for:
 * Bookmarks, History, Downloads, Archived Tabs, and Speed Dial Add/Edit.
 */
@Composable
fun UtilityPanelsHost(
    panel: OverlayPanel,
    bookmarks: List<BookmarkEntry>,
    history: List<HistoryEntry>,
    downloads: List<DownloadEntry>,
    archivedTabs: List<TabState>,
    editingPin: PinSite?,
    activeFolderId: String,
    activeFolderName: String,
    onDismiss: () -> Unit,
    onOpenUrl: (String, String?) -> Unit,
    onAddBookmark: (title: String, url: String) -> Unit,
    onRemoveBookmark: (String) -> Unit,
    onDeleteHistory: (String) -> Unit,
    onClearHistory: () -> Unit,
    onDeleteDownload: (String) -> Unit,
    onClearDownloads: () -> Unit,
    onRestoreArchived: (String) -> Unit,
    onClearArchive: () -> Unit,
    onAddPin: (name: String, url: String, customColorArgb: Int?) -> Unit,
    onUpdatePin: (folderId: String, pinId: String, name: String, url: String, customColorArgb: Int?) -> Unit,
    onRemovePin: (folderId: String, pinId: String) -> Unit,
) {
    // Remember the last active panel during exit animation so content doesn't vanish mid-slide.
    var renderedPanel by remember { mutableStateOf(panel) }
    var renderedPin by remember { mutableStateOf(editingPin) }
    if (panel != OverlayPanel.NONE) {
        renderedPanel = panel
        renderedPin = editingPin
    }

    SoodohBottomSheet(
        visible = panel != OverlayPanel.NONE,
        onDismiss = onDismiss,
        modifier = Modifier.imePadding(),
    ) {
        when (renderedPanel) {
            OverlayPanel.BOOKMARKS -> BookmarksPanel(
                bookmarks = bookmarks,
                onOpenUrl = onOpenUrl,
                onAddBookmark = onAddBookmark,
                onRemoveBookmark = onRemoveBookmark,
                onDismiss = onDismiss,
            )
            OverlayPanel.HISTORY -> HistoryPanel(
                history = history,
                onOpenUrl = onOpenUrl,
                onDeleteHistory = onDeleteHistory,
                onClearHistory = onClearHistory,
                onDismiss = onDismiss,
            )
            OverlayPanel.DOWNLOADS -> DownloadsPanel(
                downloads = downloads,
                onOpenUrl = { url, title -> onOpenUrl(url, title) },
                onDeleteDownload = onDeleteDownload,
                onClearDownloads = onClearDownloads,
                onDismiss = onDismiss,
            )
            OverlayPanel.ARCHIVE -> ArchivePanel(
                archivedTabs = archivedTabs,
                onRestore = onRestoreArchived,
                onClearArchive = onClearArchive,
                onDismiss = onDismiss,
            )
            OverlayPanel.ADD_PIN -> PinCustomizerPanel(
                title = "Add to $activeFolderName",
                initialPin = null,
                primaryLabel = "Add",
                onSave = { name, url, color -> onAddPin(name, url, color) },
                onDelete = null,
                onDismiss = onDismiss,
            )
            OverlayPanel.EDIT_PIN -> {
                val pin = renderedPin
                if (pin != null) {
                    PinCustomizerPanel(
                        title = "Customize shortcut",
                        initialPin = pin,
                        primaryLabel = "Save",
                        onSave = { name, url, color -> onUpdatePin(activeFolderId, pin.id, name, url, color) },
                        onDelete = { onRemovePin(activeFolderId, pin.id) },
                        onDismiss = onDismiss,
                    )
                }
            }
            OverlayPanel.NONE -> Unit
        }
    }
}

@Composable
private fun BookmarksPanel(
    bookmarks: List<BookmarkEntry>,
    onOpenUrl: (String, String?) -> Unit,
    onAddBookmark: (String, String) -> Unit,
    onRemoveBookmark: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var filter by remember { mutableStateOf("") }
    var showAddForm by remember { mutableStateOf(false) }
    var newTitle by remember { mutableStateOf("") }
    var newUrl by remember { mutableStateOf("") }

    val filtered = remember(bookmarks, filter) {
        val q = filter.trim().lowercase()
        if (q.isEmpty()) bookmarks
        else bookmarks.filter { it.title.lowercase().contains(q) || it.domain.lowercase().contains(q) }
    }

    PanelHeader(
        title = "Bookmarks",
        count = bookmarks.size,
        actionLabel = if (showAddForm) "Cancel" else "Add",
        onAction = { showAddForm = !showAddForm },
        onDismiss = onDismiss,
    )

    AnimatedVisibility(
        visible = showAddForm,
        enter = SoodohMotion.ExpandEnter,
        exit = SoodohMotion.ExpandExit,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SoodohInputField(
                value = newUrl,
                placeholder = "https://example.com",
                onValueChange = { newUrl = it },
                imeAction = ImeAction.Next,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SoodohInputField(
                    value = newTitle,
                    placeholder = "Title (optional)",
                    onValueChange = { newTitle = it },
                    modifier = Modifier.weight(1f),
                    onImeAction = {
                        if (newUrl.isNotBlank()) {
                            onAddBookmark(newTitle, newUrl)
                            newTitle = ""
                            newUrl = ""
                            showAddForm = false
                        }
                    },
                )
                TactileLabelButton(
                    label = "Save",
                    variant = TactileButtonVariant.Primary,
                    size = TactileButtonSize.Compact,
                    enabled = newUrl.isNotBlank(),
                    onClick = {
                        onAddBookmark(newTitle, newUrl)
                        newTitle = ""
                        newUrl = ""
                        showAddForm = false
                    },
                )
            }
        }
    }

    if (bookmarks.size > 3) {
        SoodohInputField(
            value = filter,
            placeholder = "Filter bookmarks",
            onValueChange = { filter = it },
            imeAction = ImeAction.Search,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
        )
    }

    if (filtered.isEmpty()) {
        EmptyStateBlock(
            icon = PixelIcons.Bookmark,
            message = if (bookmarks.isEmpty()) "No saved bookmarks yet" else "No matching bookmarks",
        )
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 360.dp)
                .padding(horizontal = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items(filtered, key = { it.id }) { bm ->
                UtilityListRow(
                    title = bm.title,
                    subtitle = bm.domain,
                    domain = bm.domain,
                    onClick = { onOpenUrl(bm.url, bm.title) },
                    trailingIcon = PixelIcons.Trash,
                    trailingDescription = "Delete bookmark",
                    onTrailingClick = { onRemoveBookmark(bm.id) },
                    modifier = Modifier.animateItem(placementSpec = SoodohMotion.snappySpring()),
                )
            }
        }
    }
}

@Composable
private fun HistoryPanel(
    history: List<HistoryEntry>,
    onOpenUrl: (String, String?) -> Unit,
    onDeleteHistory: (String) -> Unit,
    onClearHistory: () -> Unit,
    onDismiss: () -> Unit,
) {
    PanelHeader(
        title = "History",
        count = history.size,
        actionLabel = if (history.isNotEmpty()) "Clear" else null,
        isDestructiveAction = true,
        onAction = onClearHistory,
        onDismiss = onDismiss,
    )
    if (history.isEmpty()) {
        EmptyStateBlock(icon = PixelIcons.History, message = "Your browsing history is empty")
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 380.dp)
                .padding(horizontal = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items(history, key = { it.id }) { h ->
                UtilityListRow(
                    title = h.title,
                    subtitle = "${h.domain} · ${formatRelative(h.visitedTimestampMs)}",
                    domain = h.domain,
                    onClick = { onOpenUrl(h.url, h.title) },
                    trailingIcon = PixelIcons.Close,
                    trailingDescription = "Remove history item",
                    onTrailingClick = { onDeleteHistory(h.id) },
                    modifier = Modifier.animateItem(placementSpec = SoodohMotion.snappySpring()),
                )
            }
        }
    }
}

@Composable
private fun DownloadsPanel(
    downloads: List<DownloadEntry>,
    onOpenUrl: (String, String?) -> Unit,
    onDeleteDownload: (String) -> Unit,
    onClearDownloads: () -> Unit,
    onDismiss: () -> Unit,
) {
    PanelHeader(
        title = "Downloads",
        count = downloads.size,
        actionLabel = if (downloads.isNotEmpty()) "Clear" else null,
        isDestructiveAction = true,
        onAction = onClearDownloads,
        onDismiss = onDismiss,
    )
    if (downloads.isEmpty()) {
        EmptyStateBlock(icon = PixelIcons.Download, message = "Files you download appear here")
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 380.dp)
                .padding(horizontal = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items(downloads, key = { it.id }) { d ->
                UtilityListRow(
                    title = d.fileName,
                    subtitle = "${d.sourceDomain} · ${d.sizeLabel} · ${d.statusLabel}",
                    domain = d.sourceDomain,
                    onClick = {
                        if (d.url.startsWith("http")) onOpenUrl(d.url, d.fileName) else onDismiss()
                    },
                    trailingIcon = PixelIcons.Trash,
                    trailingDescription = "Remove download entry",
                    onTrailingClick = { onDeleteDownload(d.id) },
                    modifier = Modifier.animateItem(placementSpec = SoodohMotion.snappySpring()),
                )
            }
        }
    }
}

@Composable
private fun ArchivePanel(
    archivedTabs: List<TabState>,
    onRestore: (String) -> Unit,
    onClearArchive: () -> Unit,
    onDismiss: () -> Unit,
) {
    PanelHeader(
        title = "Archived tabs",
        count = archivedTabs.size,
        actionLabel = if (archivedTabs.isNotEmpty()) "Clear" else null,
        isDestructiveAction = true,
        onAction = onClearArchive,
        onDismiss = onDismiss,
    )
    if (archivedTabs.isEmpty()) {
        EmptyStateBlock(icon = PixelIcons.Tabs, message = "Inactive tabs auto-archive here")
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 380.dp)
                .padding(horizontal = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items(archivedTabs, key = { it.id }) { t ->
                UtilityListRow(
                    title = t.title,
                    subtitle = "${t.domain} · ${formatRelative(t.lastActiveTimestampMs)}",
                    domain = t.domain,
                    onClick = { onRestore(t.id) },
                    trailingIcon = PixelIcons.ExternalLink,
                    trailingDescription = "Restore tab",
                    onTrailingClick = { onRestore(t.id) },
                    modifier = Modifier.animateItem(placementSpec = SoodohMotion.snappySpring()),
                )
            }
        }
    }
}

@Composable
private fun PinCustomizerPanel(
    title: String,
    initialPin: PinSite?,
    primaryLabel: String,
    onSave: (name: String, url: String, customColorArgb: Int?) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val colors = Soodoh.colors
    var name by remember(initialPin?.id) { mutableStateOf(initialPin?.name ?: "") }
    var url by remember(initialPin?.id) { mutableStateOf(initialPin?.url ?: "") }
    var selectedColor by remember(initialPin?.id) { mutableStateOf(initialPin?.customColorArgb) }

    val previewDomain = remember(url) { extractCleanHost(url).ifBlank { initialPin?.domain ?: "example.com" } }
    val previewShape = remember { RoundedCornerShape(14.dp) }
    val previewSurface = remember(selectedColor, colors.bgCard, colors.bgInputSoft, colors.isLight) {
        if (selectedColor != null) {
            val tint = Color(selectedColor!!)
            val mix = if (colors.isLight) 0.22f else 0.30f
            Color(
                red = colors.bgCard.red * (1f - mix) + tint.red * mix,
                green = colors.bgCard.green * (1f - mix) + tint.green * mix,
                blue = colors.bgCard.blue * (1f - mix) + tint.blue * mix,
            )
        } else {
            colors.bgInputSoft
        }
    }

    PanelHeader(
        title = title,
        count = null,
        actionLabel = null,
        onAction = null,
        onDismiss = onDismiss,
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Live preview + inputs
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(60.dp)
                    .clip(previewShape)
                    .background(previewSurface)
                    .border(
                        SoodohMetrics.Hairline,
                        selectedColor?.let { Color(it).copy(alpha = 0.45f) } ?: colors.borderDefault,
                        previewShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                SiteFavicon(
                    domainOrUrl = previewDomain,
                    fallbackLabel = name.firstOrNull()?.uppercase() ?: previewDomain.firstOrNull()?.uppercase(),
                    size = 26.dp,
                    cornerRadius = 7.dp,
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SoodohInputField(
                    value = name,
                    placeholder = "Shortcut name",
                    onValueChange = { name = it },
                    imeAction = ImeAction.Next,
                    modifier = Modifier.fillMaxWidth(),
                )
                SoodohInputField(
                    value = url,
                    placeholder = "https://example.com",
                    onValueChange = { url = it },
                    imeAction = ImeAction.Done,
                    modifier = Modifier.fillMaxWidth(),
                    onImeAction = {
                        if (url.isNotBlank()) onSave(name, url, selectedColor)
                    },
                )
            }
        }

        // Tile color swatches (Auto + curated HSV swatches)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BasicText(
                text = "Tile color",
                style = SoodohType.Label.copy(color = colors.textSubtle),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val autoSelected = selectedColor == null
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable { selectedColor = null },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(colors.bgInputSoft)
                            .border(
                                width = if (autoSelected) 2.dp else SoodohMetrics.Hairline,
                                color = if (autoSelected) colors.brand500 else colors.borderDarker,
                                shape = CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        BasicText("A", style = SoodohType.Caption.copy(fontWeight = FontWeight.SemiBold, color = colors.textDefault))
                    }
                }

                CuratedTileSwatches.forEach { swatch ->
                    val argb = swatch.toArgb()
                    val isSelected = selectedColor == argb
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable { selectedColor = argb },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(swatch)
                                .border(
                                    width = if (isSelected) 2.dp else SoodohMetrics.HairlineThin,
                                    color = if (isSelected) colors.textDefault else Color.Transparent,
                                    shape = CircleShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isSelected) {
                                SoodohIcon(
                                    imageVector = PixelIcons.Check,
                                    contentDescription = "Selected color",
                                    tint = colors.onBrand,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (onDelete != null) {
                TactileLabelButton(
                    label = "Remove",
                    leadingIcon = PixelIcons.Trash,
                    variant = TactileButtonVariant.DangerSoft,
                    onClick = onDelete,
                    modifier = Modifier.weight(0.9f),
                )
            }
            TactileLabelButton(
                label = primaryLabel,
                variant = TactileButtonVariant.Primary,
                enabled = url.isNotBlank(),
                onClick = { onSave(name, url, selectedColor) },
                modifier = Modifier.weight(1.2f),
            )
        }
    }
}

@Composable
private fun PanelHeader(
    title: String,
    count: Int?,
    actionLabel: String?,
    onAction: (() -> Unit)?,
    onDismiss: () -> Unit,
    isDestructiveAction: Boolean = false,
) {
    val colors = Soodoh.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 2.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BasicText(
                text = title,
                style = SoodohType.Heading.copy(color = colors.textDefault),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (count != null && count > 0) {
                BasicText(
                    text = "$count",
                    style = SoodohType.Tabular.copy(color = colors.textMuted),
                )
            }
        }
        if (actionLabel != null && onAction != null) {
            TactileLabelButton(
                label = actionLabel,
                variant = if (isDestructiveAction) TactileButtonVariant.DangerSoft else TactileButtonVariant.Soft,
                size = TactileButtonSize.Compact,
                onClick = onAction,
            )
        }
        TactileIconButton(
            icon = PixelIcons.Close,
            contentDescription = "Close",
            onClick = onDismiss,
            iconSize = 15.dp,
            visualSize = 30.dp,
        )
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .height(SoodohMetrics.HairlineThin)
            .background(colors.borderDefault),
    )
}

@Composable
private fun EmptyStateBlock(
    icon: ImageVector,
    message: String,
) {
    val colors = Soodoh.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(SoodohRadii.Card))
                .background(colors.bgInputSoft)
                .border(SoodohMetrics.HairlineThin, colors.borderDefault, RoundedCornerShape(SoodohRadii.Card)),
            contentAlignment = Alignment.Center,
        ) {
            SoodohIcon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.textMuted,
                modifier = Modifier.size(20.dp),
            )
        }
        BasicText(
            text = message,
            style = SoodohType.Body.copy(color = colors.textMuted),
        )
    }
}

@Composable
private fun UtilityListRow(
    title: String,
    subtitle: String,
    domain: String,
    onClick: () -> Unit,
    trailingIcon: ImageVector?,
    trailingDescription: String?,
    onTrailingClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = Soodoh.colors
    val rowShape = remember { RoundedCornerShape(SoodohRadii.NavRow) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(rowShape)
            .clickable(onClick = onClick)
            .padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SiteFavicon(domainOrUrl = domain, size = 22.dp, cornerRadius = SoodohRadii.Favicon)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            BasicText(
                text = title,
                style = SoodohType.Title.copy(color = colors.textDefault),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                text = subtitle,
                style = SoodohType.Subtitle.copy(color = colors.textMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailingIcon != null && onTrailingClick != null) {
            TactileIconButton(
                icon = trailingIcon,
                contentDescription = trailingDescription ?: "Action",
                onClick = onTrailingClick,
                iconSize = 15.dp,
                visualSize = 30.dp,
            )
        }
    }
}

/**
 * Clean Soodoh Link Long-Press Peek dialog with isolated live Cefrium preview.
 */
@Composable
fun FloatingLinkPeek(
    peek: LinkPeekState?,
    isPrivate: Boolean = false,
    onDismiss: () -> Unit,
    onOpenNewTab: (LinkPeekState) -> Unit,
    onOpenBackground: (LinkPeekState) -> Unit,
    onCopyCleanLink: (LinkPeekState) -> Unit,
    onShare: (LinkPeekState) -> Unit,
) {
    val p = peek ?: return
    val colors = Soodoh.colors

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.backdropScrim)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                )
                .navigationBarsPadding()
                .padding(14.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            val shape = remember { RoundedCornerShape(SoodohRadii.Modal) }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .heightIn(max = 560.dp)
                    .shadow(18.dp, shape, ambientColor = colors.shadowAmbient, spotColor = colors.shadowSpot)
                    .clip(shape)
                    .background(colors.bgMenu)
                    .border(SoodohMetrics.Hairline, colors.borderDefault, shape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SiteFavicon(domainOrUrl = p.domain, size = 20.dp, cornerRadius = SoodohRadii.Favicon)
                    Spacer(Modifier.width(8.dp))
                    BasicText(
                        text = p.domain,
                        style = SoodohType.Title.copy(color = colors.textDefault),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TactileIconButton(
                        icon = PixelIcons.Close,
                        contentDescription = "Close preview",
                        onClick = onDismiss,
                        iconSize = 15.dp,
                        visualSize = 30.dp,
                    )
                }

                val previewShape = remember { RoundedCornerShape(SoodohRadii.Card) }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(280.dp)
                        .clip(previewShape)
                        .background(colors.bgDefault)
                        .border(SoodohMetrics.Hairline, colors.borderDefault, previewShape),
                ) {
                    PeekPreviewView(
                        url = p.url,
                        isPrivate = isPrivate,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    TactileLabelButton(
                        label = "New tab",
                        leadingIcon = PixelIcons.Plus,
                        variant = TactileButtonVariant.Primary,
                        onClick = { onOpenNewTab(p) },
                        modifier = Modifier.weight(1f),
                    )
                    TactileLabelButton(
                        label = "Background",
                        leadingIcon = PixelIcons.Tabs,
                        variant = TactileButtonVariant.Soft,
                        onClick = { onOpenBackground(p) },
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    TactileLabelButton(
                        label = "Copy link",
                        leadingIcon = PixelIcons.Copy,
                        variant = TactileButtonVariant.Soft,
                        onClick = { onCopyCleanLink(p) },
                        modifier = Modifier.weight(1f),
                    )
                    TactileLabelButton(
                        label = "Share",
                        leadingIcon = PixelIcons.Share,
                        variant = TactileButtonVariant.Soft,
                        onClick = { onShare(p) },
                        modifier = Modifier.weight(0.8f),
                    )
                }
            }
        }
    }
}

private fun formatRelative(ts: Long): String {
    val diffMin = ((System.currentTimeMillis() - ts) / 60_000L).coerceAtLeast(0L)
    return when {
        diffMin < 1L -> "Just now"
        diffMin < 60L -> "${diffMin}m ago"
        diffMin < 1440L -> "${diffMin / 60}h ago"
        else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(ts))
    }
}
