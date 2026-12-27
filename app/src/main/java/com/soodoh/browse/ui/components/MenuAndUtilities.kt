package com.soodoh.browse.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soodoh.browse.engine.DownloadStatus
import com.soodoh.browse.engine.ManagedDownload
import com.soodoh.browse.engine.PeekPreviewView
import com.soodoh.browse.engine.SoodohDownloadManager
import com.soodoh.browse.engine.extractCleanHost
import com.soodoh.browse.engine.formatDownloadBytes
import com.soodoh.browse.engine.formatDownloadEta
import com.soodoh.browse.engine.formatDownloadSpeed
import com.soodoh.browse.state.BookmarkEntry
import com.soodoh.browse.state.BookmarkFolder
import com.soodoh.browse.state.DownloadEntry
import com.soodoh.browse.state.FindState
import com.soodoh.browse.state.HistoryEntry
import com.soodoh.browse.state.LinkPeekState
import com.soodoh.browse.state.OverlayPanel
import com.soodoh.browse.state.PinSite
import com.soodoh.browse.state.SpeedDialFolder
import com.soodoh.browse.state.TabState
import com.soodoh.browse.ui.components.soodoh.CollectionSheetHeader
import com.soodoh.browse.ui.components.soodoh.FolderCreateRow
import com.soodoh.browse.ui.components.soodoh.FolderRowModel
import com.soodoh.browse.ui.components.soodoh.QuickAddCurrentPageRow
import com.soodoh.browse.ui.components.soodoh.ReorderableFolderList
import com.soodoh.browse.ui.components.soodoh.RowActionIconButton
import com.soodoh.browse.ui.components.soodoh.SoodohBottomSheet
import com.soodoh.browse.ui.components.soodoh.SoodohDropdownDivider
import com.soodoh.browse.ui.components.soodoh.SoodohDropdownHeader
import com.soodoh.browse.ui.components.soodoh.SoodohDropdownItem
import com.soodoh.browse.ui.components.soodoh.SoodohDropdownMenu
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
import java.util.Calendar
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
    bookmarkFolders: List<BookmarkFolder>,
    history: List<HistoryEntry>,
    downloads: List<DownloadEntry>,
    archivedTabs: List<TabState>,
    editingPin: PinSite?,
    speedDialFolders: List<SpeedDialFolder>,
    activeFolderIndex: Int,
    activeFolderId: String,
    activeFolderName: String,
    currentPageTitle: String = "",
    currentPageUrl: String = "",
    onDismiss: () -> Unit,
    onOpenUrl: (String, String?) -> Unit,
    onAddBookmark: (title: String, url: String, folderId: String?) -> Unit,
    onUpdateBookmark: (id: String, title: String, url: String, folderId: String?) -> Unit,
    onRemoveBookmark: (String) -> Unit,
    onAddBookmarkFolder: (String) -> Unit,
    onRenameBookmarkFolder: (folderId: String, newName: String) -> Unit,
    onDeleteBookmarkFolder: (folderId: String) -> Unit,
    onMoveBookmarkFolder: (fromIndex: Int, toIndex: Int) -> Unit,
    onDeleteHistory: (String) -> Unit,
    onClearHistory: (durationMs: Long?) -> Unit,
    onDeleteDownload: (String) -> Unit,
    onClearDownloads: () -> Unit,
    onRestoreArchived: (String) -> Unit,
    onClearArchive: () -> Unit,
    onAddPin: (name: String, url: String, customColorArgb: Int?) -> Unit,
    onUpdatePin: (folderId: String, pinId: String, name: String, url: String, customColorArgb: Int?) -> Unit,
    onRemovePin: (folderId: String, pinId: String) -> Unit,
    onMovePinToFolder: (fromFolderId: String, pinId: String, toFolderId: String) -> Unit,
    onAddFolder: (String) -> Unit,
    onRenameFolder: (folderId: String, newName: String) -> Unit,
    onDeleteFolder: (folderId: String) -> Unit,
    onMoveFolder: (fromIndex: Int, toIndex: Int) -> Unit,
    onSelectFolderIndex: (Int) -> Unit,
    onOpenAddPin: () -> Unit,
    onOpenEditPin: (pinId: String) -> Unit,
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
                folders = bookmarkFolders,
                currentPageTitle = currentPageTitle,
                currentPageUrl = currentPageUrl,
                isVisible = panel == OverlayPanel.BOOKMARKS,
                onOpenUrl = onOpenUrl,
                onAddBookmark = onAddBookmark,
                onUpdateBookmark = onUpdateBookmark,
                onRemoveBookmark = onRemoveBookmark,
                onAddFolder = onAddBookmarkFolder,
                onRenameFolder = onRenameBookmarkFolder,
                onDeleteFolder = onDeleteBookmarkFolder,
                onMoveFolder = onMoveBookmarkFolder,
                onAddToSpeedDial = { title, url -> onAddPin(title, url, null) },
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
                folders = speedDialFolders,
                activeFolderId = activeFolderId,
                primaryLabel = "Add",
                onSave = { name, url, color -> onAddPin(name, url, color) },
                onMoveToFolder = null,
                onDelete = null,
                onDismiss = onDismiss,
            )
            OverlayPanel.EDIT_PIN -> {
                val pin = renderedPin
                if (pin != null) {
                    PinCustomizerPanel(
                        title = "Customize shortcut",
                        initialPin = pin,
                        folders = speedDialFolders,
                        activeFolderId = activeFolderId,
                        primaryLabel = "Save",
                        onSave = { name, url, color -> onUpdatePin(activeFolderId, pin.id, name, url, color) },
                        onMoveToFolder = { toFolderId -> onMovePinToFolder(activeFolderId, pin.id, toFolderId) },
                        onDelete = { onRemovePin(activeFolderId, pin.id) },
                        onDismiss = onDismiss,
                    )
                }
            }
            OverlayPanel.MANAGE_FOLDERS -> SpeedDialsPanel(
                folders = speedDialFolders,
                activeFolderIndex = activeFolderIndex,
                currentPageTitle = currentPageTitle,
                currentPageUrl = currentPageUrl,
                isVisible = panel == OverlayPanel.MANAGE_FOLDERS,
                onSelectFolderIndex = onSelectFolderIndex,
                onAddFolder = onAddFolder,
                onRenameFolder = onRenameFolder,
                onDeleteFolder = onDeleteFolder,
                onMoveFolder = onMoveFolder,
                onQuickAddCurrentToFolder = { folderIdx ->
                    onSelectFolderIndex(folderIdx)
                    if (currentPageUrl.startsWith("http")) {
                        onAddPin(currentPageTitle, currentPageUrl, null)
                    }
                },
                onOpenAddPin = { folderIdx ->
                    onSelectFolderIndex(folderIdx)
                    onOpenAddPin()
                },
                onOpenEditPin = { folderIdx, pinId ->
                    onSelectFolderIndex(folderIdx)
                    onOpenEditPin(pinId)
                },
                onRemovePin = onRemovePin,
                onDismiss = onDismiss,
            )
            OverlayPanel.NONE -> Unit
        }
    }
}

@Composable
private fun BookmarksPanel(
    bookmarks: List<BookmarkEntry>,
    folders: List<BookmarkFolder>,
    currentPageTitle: String,
    currentPageUrl: String,
    isVisible: Boolean,
    onOpenUrl: (String, String?) -> Unit,
    onAddBookmark: (title: String, url: String, folderId: String?) -> Unit,
    onUpdateBookmark: (id: String, title: String, url: String, folderId: String?) -> Unit,
    onRemoveBookmark: (String) -> Unit,
    onAddFolder: (String) -> Unit,
    onRenameFolder: (folderId: String, newName: String) -> Unit,
    onDeleteFolder: (folderId: String) -> Unit,
    onMoveFolder: (fromIndex: Int, toIndex: Int) -> Unit,
    onAddToSpeedDial: (title: String, url: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = Soodoh.colors
    var openFolderId by remember { mutableStateOf<String?>(null) }
    var filter by remember { mutableStateOf("") }
    var showAddBookmarkForm by remember { mutableStateOf(false) }
    var showAddFolderForm by remember { mutableStateOf(false) }
    var editingBookmarkId by remember { mutableStateOf<String?>(null) }
    var formTitle by remember { mutableStateOf("") }
    var formUrl by remember { mutableStateOf("") }
    var formFolderId by remember { mutableStateOf<String?>(null) }

    // Ensure openFolderId stays valid if a folder is deleted
    LaunchedEffect(folders) {
        if (openFolderId != null && folders.none { it.id == openFolderId }) {
            openFolderId = null
        }
    }

    val openFolder = remember(folders, openFolderId) {
        openFolderId?.let { id -> folders.firstOrNull { it.id == id } }
    }

    // System back gesture pops from inside folder back to root folders view first.
    BackHandler(enabled = isVisible && (openFolder != null || showAddBookmarkForm || showAddFolderForm)) {
        when {
            showAddBookmarkForm -> {
                showAddBookmarkForm = false
                editingBookmarkId = null
            }
            showAddFolderForm -> showAddFolderForm = false
            openFolder != null -> {
                openFolderId = null
                filter = ""
            }
        }
    }

    val folderModels = remember(folders, bookmarks) {
        folders.map { f ->
            FolderRowModel(
                id = f.id,
                name = f.name,
                itemCount = bookmarks.count { it.folderId == f.id },
                itemLabelSingular = "bookmark",
                itemLabelPlural = "bookmarks",
            )
        }
    }
    val visibleBookmarks = remember(bookmarks, openFolder, filter) {
        val q = filter.trim().lowercase()
        when {
            q.isNotEmpty() -> bookmarks.filter {
                it.title.lowercase().contains(q) || it.domain.lowercase().contains(q)
            }
            openFolder != null -> bookmarks.filter { it.folderId == openFolder.id }
            else -> bookmarks.filter { it.folderId == null }
        }
    }
    val canQuickAddHere = currentPageUrl.startsWith("http") &&
        bookmarks.none { it.url == currentPageUrl && (openFolder == null || it.folderId == openFolder.id) }

    fun openAddForm(targetFolderId: String?) {
        showAddFolderForm = false
        editingBookmarkId = null
        formTitle = ""
        formUrl = ""
        formFolderId = targetFolderId
        showAddBookmarkForm = true
    }

    fun submitBookmarkForm() {
        if (formUrl.isBlank()) return
        val editId = editingBookmarkId
        if (editId != null) {
            onUpdateBookmark(editId, formTitle, formUrl, formFolderId)
        } else {
            onAddBookmark(formTitle, formUrl, formFolderId)
        }
        editingBookmarkId = null
        formTitle = ""
        formUrl = ""
        showAddBookmarkForm = false
    }

    AnimatedContent(
        targetState = openFolder?.id,
        transitionSpec = {
            val forward = targetState != null && initialState == null
            val dir = if (forward) 1 else -1
            (fadeIn(tween(150)) + slideInHorizontally(SoodohMotion.snappySpring()) { w -> dir * (w / 4) })
                .togetherWith(
                    fadeOut(tween(110)) + slideOutHorizontally(tween(140)) { w -> -dir * (w / 4) },
                )
        },
        label = "bookmarks_folder_nav",
    ) { activeId ->
        val currentFolder = activeId?.let { id -> folders.firstOrNull { it.id == id } }
        var showAddMenu by remember { mutableStateOf(false) }
        val anyFormOpen = showAddBookmarkForm || showAddFolderForm
        Column(modifier = Modifier.fillMaxWidth()) {
            CollectionSheetHeader(
                title = currentFolder?.name ?: "Bookmarks",
                count = if (currentFolder != null) visibleBookmarks.size else bookmarks.size,
                onBack = if (currentFolder != null) {
                    {
                        showAddBookmarkForm = false
                        showAddFolderForm = false
                        editingBookmarkId = null
                        filter = ""
                        openFolderId = null
                    }
                } else null,
                actionLabel = if (anyFormOpen) "Cancel" else null,
                actionIcon = if (anyFormOpen) null else PixelIcons.Plus,
                actionContentDescription = if (currentFolder != null) "Add bookmark" else "Add bookmark or folder",
                onAction = {
                    when {
                        anyFormOpen -> {
                            showAddBookmarkForm = false
                            showAddFolderForm = false
                            editingBookmarkId = null
                        }
                        currentFolder != null -> openAddForm(currentFolder.id)
                        else -> showAddMenu = true
                    }
                },
                actionMenu = if (currentFolder == null && !anyFormOpen) {
                    {
                        SoodohDropdownMenu(
                            expanded = showAddMenu,
                            onDismissRequest = { showAddMenu = false },
                        ) {
                            SoodohDropdownItem(
                                icon = PixelIcons.Bookmark,
                                label = "Add bookmark",
                                onClick = {
                                    showAddMenu = false
                                    openAddForm(null)
                                },
                            )
                            SoodohDropdownItem(
                                icon = PixelIcons.FolderPlus,
                                label = "New folder",
                                onClick = {
                                    showAddMenu = false
                                    showAddBookmarkForm = false
                                    showAddFolderForm = true
                                },
                            )
                        }
                    }
                } else null,
                onDismiss = onDismiss,
            )

            // Quick 1-tap bookmark current webpage (directly in root OR inside active folder)
            if (canQuickAddHere && !showAddBookmarkForm) {
                val host = extractCleanHost(currentPageUrl).ifBlank { "current page" }
                QuickAddCurrentPageRow(
                    icon = PixelIcons.Bookmark,
                    label = if (currentFolder != null) "Bookmark $host here" else "Bookmark $host",
                    onClick = { onAddBookmark(currentPageTitle, currentPageUrl, currentFolder?.id) },
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }

            // Inline add/edit bookmark form
            AnimatedVisibility(
                visible = showAddBookmarkForm,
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
                        value = formUrl,
                        placeholder = "https://example.com",
                        onValueChange = { formUrl = it },
                        imeAction = ImeAction.Next,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SoodohInputField(
                            value = formTitle,
                            placeholder = "Title (optional)",
                            onValueChange = { formTitle = it },
                            modifier = Modifier.weight(1f),
                            onImeAction = { submitBookmarkForm() },
                        )
                        TactileLabelButton(
                            label = if (editingBookmarkId != null) "Update" else "Save",
                            variant = TactileButtonVariant.Primary,
                            size = TactileButtonSize.Default,
                            enabled = formUrl.isNotBlank(),
                            onClick = { submitBookmarkForm() },
                        )
                    }
                    if (folders.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            item(key = "bmf_root_chip") {
                                val selected = formFolderId == null
                                FolderChoiceChip(
                                    label = "Root",
                                    selected = selected,
                                    onClick = { formFolderId = null },
                                )
                            }
                            items(folders, key = { "bmf_chip_${it.id}" }) { f ->
                                FolderChoiceChip(
                                    label = f.name,
                                    selected = formFolderId == f.id,
                                    onClick = { formFolderId = f.id },
                                )
                            }
                        }
                    }
                }
            }

            // Root level: Folders (drag-and-drop reorder, inline rename/delete) + Add folder bar
            if (currentFolder == null && filter.isBlank()) {
                AnimatedVisibility(
                    visible = showAddFolderForm,
                    enter = SoodohMotion.ExpandEnter,
                    exit = SoodohMotion.ExpandExit,
                ) {
                    FolderCreateRow(
                        placeholder = "New folder name",
                        onCreate = { name ->
                            onAddFolder(name)
                            showAddFolderForm = false
                        },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }

                if (folderModels.isNotEmpty()) {
                    BasicText(
                        text = "Folders",
                        style = SoodohType.Caption.copy(
                            color = colors.textMuted,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                        ),
                        modifier = Modifier.padding(start = 10.dp, top = 6.dp, bottom = 4.dp),
                    )
                    ReorderableFolderList(
                        folders = folderModels,
                        canDeleteLast = true,
                        onOpenFolder = { model ->
                            showAddBookmarkForm = false
                            showAddFolderForm = false
                            openFolderId = model.id
                        },
                        onRenameFolder = onRenameFolder,
                        onDeleteFolder = onDeleteFolder,
                        onMoveFolder = onMoveFolder,
                        maxHeight = 200.dp,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }

            // Search bar when there are bookmarks to filter
            if (bookmarks.size > 2) {
                SoodohInputField(
                    value = filter,
                    placeholder = if (currentFolder != null) "Filter in ${currentFolder.name}" else "Search bookmarks",
                    onValueChange = { filter = it },
                    imeAction = ImeAction.Search,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }

            // Bookmarks section header at root when both folders & direct root bookmarks exist
            if (currentFolder == null && folderModels.isNotEmpty() && visibleBookmarks.isNotEmpty() && filter.isBlank()) {
                BasicText(
                    text = "Bookmarks",
                    style = SoodohType.Caption.copy(
                        color = colors.textMuted,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                    ),
                    modifier = Modifier.padding(start = 10.dp, top = 8.dp, bottom = 2.dp),
                )
            }

            if (visibleBookmarks.isEmpty()) {
                if (currentFolder != null || folderModels.isEmpty() || filter.isNotBlank()) {
                    EmptyStateBlock(
                        icon = PixelIcons.Bookmark,
                        message = when {
                            filter.isNotBlank() -> "No matching bookmarks"
                            currentFolder != null -> "No bookmarks in ${currentFolder.name} yet"
                            else -> "No saved bookmarks yet"
                        },
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = if (currentFolder == null && folderModels.isNotEmpty()) 220.dp else 360.dp)
                        .padding(horizontal = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items(visibleBookmarks, key = { it.id }) { bm ->
                        UtilityListRow(
                            title = bm.title,
                            subtitle = bm.domain,
                            domain = bm.domain,
                            onClick = { onOpenUrl(bm.url, bm.title) },
                            secondaryIcon = PixelIcons.Edit,
                            secondaryDescription = "Edit bookmark",
                            onSecondaryClick = {
                                editingBookmarkId = bm.id
                                formTitle = bm.title
                                formUrl = bm.url
                                formFolderId = bm.folderId
                                showAddFolderForm = false
                                showAddBookmarkForm = true
                            },
                            extraIcon = PixelIcons.Plus,
                            extraDescription = "Add to speed dial",
                            onExtraClick = { onAddToSpeedDial(bm.title, bm.url) },
                            trailingIcon = PixelIcons.Trash,
                            trailingDescription = "Delete bookmark",
                            onTrailingClick = { onRemoveBookmark(bm.id) },
                            modifier = Modifier.animateItem(
                                fadeInSpec = SoodohMotion.snappySpring(),
                                fadeOutSpec = tween(140),
                                placementSpec = SoodohMotion.snappySpring(),
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = Soodoh.colors
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) colors.textDefault else colors.bgInputSoft)
            .border(
                SoodohMetrics.HairlineThin,
                if (selected) colors.textDefault else colors.borderDefault,
                CircleShape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        BasicText(
            text = label,
            style = SoodohType.Caption.copy(
                color = if (selected) colors.textInverted else colors.textSubtle,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
        )
    }
}

@Composable
private fun HistoryPanel(
    history: List<HistoryEntry>,
    onOpenUrl: (String, String?) -> Unit,
    onDeleteHistory: (String) -> Unit,
    onClearHistory: (durationMs: Long?) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = Soodoh.colors
    var filter by remember { mutableStateOf("") }
    var showClearMenu by remember { mutableStateOf(false) }

    val filtered = remember(history, filter) {
        val q = filter.trim().lowercase()
        if (q.isEmpty()) history
        else history.filter { it.title.lowercase().contains(q) || it.domain.lowercase().contains(q) }
    }
    val grouped = remember(filtered) {
        val todayStart = startOfDayMs(0)
        val yesterdayStart = startOfDayMs(-1)
        buildList {
            val today = filtered.filter { it.visitedTimestampMs >= todayStart }
            val yesterday = filtered.filter { it.visitedTimestampMs in yesterdayStart until todayStart }
            val earlier = filtered.filter { it.visitedTimestampMs < yesterdayStart }
            if (today.isNotEmpty()) add("Today" to today)
            if (yesterday.isNotEmpty()) add("Yesterday" to yesterday)
            if (earlier.isNotEmpty()) add("Earlier" to earlier)
        }
    }

    // Header with anchored time-range clear menu aligned directly under the Clear button
    CollectionSheetHeader(
        title = "History",
        count = history.size,
        actionLabel = if (history.isNotEmpty()) "Clear" else null,
        isDestructiveAction = true,
        onAction = { showClearMenu = true },
        actionMenu = {
            SoodohDropdownMenu(
                expanded = showClearMenu,
                onDismissRequest = { showClearMenu = false },
            ) {
                SoodohDropdownHeader(title = "Clear history")
                SoodohDropdownDivider()
                SoodohDropdownItem(
                    icon = PixelIcons.History,
                    label = "Last 1 hour",
                    onClick = {
                        showClearMenu = false
                        onClearHistory(60L * 60L * 1000L)
                    },
                )
                SoodohDropdownItem(
                    icon = PixelIcons.History,
                    label = "Last 24 hours",
                    onClick = {
                        showClearMenu = false
                        onClearHistory(24L * 60L * 60L * 1000L)
                    },
                )
                SoodohDropdownItem(
                    icon = PixelIcons.History,
                    label = "Last 2 days",
                    onClick = {
                        showClearMenu = false
                        onClearHistory(2L * 24L * 60L * 60L * 1000L)
                    },
                )
                SoodohDropdownItem(
                    icon = PixelIcons.History,
                    label = "Last 7 days",
                    onClick = {
                        showClearMenu = false
                        onClearHistory(7L * 24L * 60L * 60L * 1000L)
                    },
                )
                SoodohDropdownDivider()
                SoodohDropdownItem(
                    icon = PixelIcons.Trash,
                    label = "All time",
                    destructive = true,
                    onClick = {
                        showClearMenu = false
                        onClearHistory(null)
                    },
                )
            }
        },
        onDismiss = onDismiss,
    )
    if (history.size > 3) {
        SoodohInputField(
            value = filter,
            placeholder = "Search history",
            onValueChange = { filter = it },
            imeAction = ImeAction.Search,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
        )
    }
    if (filtered.isEmpty()) {
        EmptyStateBlock(
            icon = PixelIcons.History,
            message = if (history.isEmpty()) "Your browsing history is empty" else "No matching history",
        )
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 380.dp)
                .padding(horizontal = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            grouped.forEach { (sectionLabel, entries) ->
                item(key = "hdr_$sectionLabel") {
                    BasicText(
                        text = sectionLabel,
                        style = SoodohType.Caption.copy(
                            color = colors.textMuted,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                        ),
                        modifier = Modifier.padding(start = 10.dp, top = 8.dp, bottom = 2.dp),
                    )
                }
                items(entries, key = { it.id }) { h ->
                    UtilityListRow(
                        title = h.title,
                        subtitle = "${h.domain} · ${formatRelative(h.visitedTimestampMs)}",
                        domain = h.domain,
                        onClick = { onOpenUrl(h.url, h.title) },
                        trailingIcon = PixelIcons.Close,
                        trailingDescription = "Remove history item",
                        onTrailingClick = {
                            showClearMenu = false
                            onDeleteHistory(h.id)
                        },
                        modifier = Modifier.animateItem(
                            fadeInSpec = SoodohMotion.snappySpring(),
                            fadeOutSpec = tween(140),
                            placementSpec = SoodohMotion.snappySpring(),
                        ),
                    )
                }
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
    val colors = Soodoh.colors
    val context = LocalContext.current
    val managed by SoodohDownloadManager.downloads.collectAsStateWithLifecycle()
    val defaultThreads by SoodohDownloadManager.defaultThreads.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }

    val activeManaged = remember(managed) { managed.count { it.isActive } }
    val finishedCount = remember(managed, downloads) { managed.count { !it.isActive && it.status != DownloadStatus.PAUSED } + downloads.size }
    val totalCount = managed.size + downloads.size

    PanelHeader(
        title = "Downloads",
        count = totalCount,
        actionLabel = if (finishedCount > 0) {
            when {
                confirmClear -> "Confirm"
                activeManaged > 0 -> "Clear done"
                else -> "Clear"
            }
        } else null,
        isDestructiveAction = true,
        isStrongDestructive = confirmClear,
        onAction = {
            if (confirmClear) {
                confirmClear = false
                SoodohDownloadManager.clearFinished()
                onClearDownloads()
            } else {
                confirmClear = true
            }
        },
        onDismiss = onDismiss,
    )

    // Connection / thread count selector bar
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BasicText(
                text = "Parallel connections",
                style = SoodohType.Caption.copy(color = colors.textMuted, fontWeight = FontWeight.Medium),
            )
            if (activeManaged > 0) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.brand500.copy(alpha = 0.14f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    BasicText(
                        text = "$activeManaged active",
                        style = SoodohType.Caption.copy(
                            color = colors.brand500,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            SoodohDownloadManager.ALLOWED_THREAD_COUNTS.forEach { count ->
                val active = count == defaultThreads
                val chipShape = remember { RoundedCornerShape(7.dp) }
                Box(
                    modifier = Modifier
                        .clip(chipShape)
                        .background(if (active) colors.textDefault else colors.bgInputSoft)
                        .border(SoodohMetrics.HairlineThin, if (active) colors.textDefault else colors.borderDefault, chipShape)
                        .clickable { SoodohDownloadManager.setDefaultThreads(count) }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    BasicText(
                        text = "${count}x",
                        style = SoodohType.Tabular.copy(
                            color = if (active) colors.textInverted else colors.textSubtle,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                    )
                }
            }
        }
    }

    if (totalCount == 0) {
        EmptyStateBlock(icon = PixelIcons.Download, message = "Files you download appear here")
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp)
                .padding(horizontal = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(managed, key = { "m_${it.id}" }) { item ->
                ManagedDownloadCard(
                    item = item,
                    onPause = { SoodohDownloadManager.pause(item.id) },
                    onResume = { SoodohDownloadManager.resume(item.id) },
                    onRetry = { SoodohDownloadManager.retry(item.id) },
                    onCancel = { SoodohDownloadManager.cancel(item.id) },
                    onOpen = {
                        if (!SoodohDownloadManager.openFile(context, item) && item.url.startsWith("http")) {
                            onOpenUrl(item.url, item.fileName)
                        }
                    },
                    onShare = { SoodohDownloadManager.shareFile(context, item) },
                    onRemove = {
                        confirmClear = false
                        SoodohDownloadManager.remove(item.id)
                    },
                    modifier = Modifier.animateItem(
                        fadeInSpec = SoodohMotion.snappySpring(),
                        fadeOutSpec = tween(140),
                        placementSpec = SoodohMotion.snappySpring(),
                    ),
                )
            }
            items(downloads, key = { "l_${it.id}" }) { d ->
                UtilityListRow(
                    title = d.fileName,
                    subtitle = "${d.sourceDomain} · ${d.sizeLabel} · ${d.statusLabel}",
                    domain = d.sourceDomain,
                    onClick = {
                        if (d.url.startsWith("http")) onOpenUrl(d.url, d.fileName) else onDismiss()
                    },
                    trailingIcon = PixelIcons.Trash,
                    trailingDescription = "Remove download entry",
                    onTrailingClick = {
                        confirmClear = false
                        onDeleteDownload(d.id)
                    },
                    modifier = Modifier.animateItem(
                        fadeInSpec = SoodohMotion.snappySpring(),
                        fadeOutSpec = tween(140),
                        placementSpec = SoodohMotion.snappySpring(),
                    ),
                )
            }
        }
    }
}

@Composable
private fun ManagedDownloadCard(
    item: ManagedDownload,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Soodoh.colors
    val shape = remember { RoundedCornerShape(12.dp) }
    val animProgress by animateFloatAsState(
        targetValue = if (item.status == DownloadStatus.COMPLETED) 1f else item.progress,
        animationSpec = SoodohMotion.snappySpring(),
        label = "dl_progress_${item.id}",
    )

    val statusText = when (item.status) {
        DownloadStatus.CONNECTING -> "Connecting..."
        DownloadStatus.DOWNLOADING -> {
            val speed = formatDownloadSpeed(item.speedBytesPerSec)
            val eta = formatDownloadEta(item.etaSeconds)
            if (eta.isNotEmpty()) "$speed · $eta" else speed
        }
        DownloadStatus.MERGING -> "Saving file..."
        DownloadStatus.PAUSED -> "Paused"
        DownloadStatus.COMPLETED -> "Completed"
        DownloadStatus.FAILED -> item.errorMessage.ifBlank { "Failed" }
        DownloadStatus.CANCELED -> "Canceled"
    }

    val sizeLine = if (item.totalBytes > 0L) {
        "${formatDownloadBytes(item.downloadedBytes)} / ${formatDownloadBytes(item.totalBytes)}"
    } else if (item.downloadedBytes > 0L) {
        formatDownloadBytes(item.downloadedBytes)
    } else {
        item.sourceDomain
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.bgCard)
            .border(
                width = SoodohMetrics.HairlineThin,
                color = if (item.status == DownloadStatus.FAILED) colors.danger.copy(alpha = 0.5f) else colors.borderDefault,
                shape = shape,
            )
            .clickable(enabled = item.status == DownloadStatus.COMPLETED, onClick = onOpen)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(colors.bgInputSoft),
                contentAlignment = Alignment.Center,
            ) {
                SoodohIcon(
                    imageVector = if (item.status == DownloadStatus.COMPLETED) PixelIcons.Check else PixelIcons.Download,
                    contentDescription = null,
                    tint = when (item.status) {
                        DownloadStatus.FAILED -> colors.danger
                        DownloadStatus.COMPLETED -> colors.brand500
                        else -> colors.textDefault
                    },
                    modifier = Modifier.size(16.dp),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                BasicText(
                    text = item.fileName,
                    style = SoodohType.Label.copy(
                        color = colors.textDefault,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                BasicText(
                    text = "$sizeLine · $statusText",
                    style = SoodohType.Caption.copy(
                        color = if (item.status == DownloadStatus.FAILED) colors.danger else colors.textMuted,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (item.isActive || item.status == DownloadStatus.PAUSED) {
                val connShape = remember { RoundedCornerShape(6.dp) }
                Box(
                    modifier = Modifier
                        .clip(connShape)
                        .background(colors.bgInputSoft)
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                ) {
                    BasicText(
                        text = if (item.isActive) "${item.activeThreads.coerceAtLeast(1)}/${item.maxThreads}c" else "${item.maxThreads}c",
                        style = SoodohType.Tabular.copy(
                            color = colors.textSubtle,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                    )
                }
            }
        }

        if (item.isActive || item.status == DownloadStatus.PAUSED) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(colors.basicGrayAlpha8),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(animProgress.coerceIn(0.02f, 1f))
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(if (item.status == DownloadStatus.PAUSED) colors.textMuted else colors.brand500),
                    )
                }
                BasicText(
                    text = "${(item.progress * 100).toInt()}%",
                    style = SoodohType.Tabular.copy(
                        color = colors.textSubtle,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (item.status) {
                DownloadStatus.CONNECTING, DownloadStatus.DOWNLOADING -> {
                    TactileLabelButton(
                        label = "Pause",
                        variant = TactileButtonVariant.Soft,
                        size = TactileButtonSize.Compact,
                        fillWidth = true,
                        onClick = onPause,
                        modifier = Modifier.weight(1f),
                    )
                    TactileLabelButton(
                        label = "Cancel",
                        variant = TactileButtonVariant.DangerSoft,
                        size = TactileButtonSize.Compact,
                        fillWidth = true,
                        onClick = onCancel,
                        modifier = Modifier.weight(1f),
                    )
                }
                DownloadStatus.PAUSED -> {
                    TactileLabelButton(
                        label = "Resume",
                        variant = TactileButtonVariant.Primary,
                        size = TactileButtonSize.Compact,
                        fillWidth = true,
                        onClick = onResume,
                        modifier = Modifier.weight(1f),
                    )
                    TactileLabelButton(
                        label = "Cancel",
                        variant = TactileButtonVariant.DangerSoft,
                        size = TactileButtonSize.Compact,
                        fillWidth = true,
                        onClick = onCancel,
                        modifier = Modifier.weight(1f),
                    )
                }
                DownloadStatus.COMPLETED -> {
                    TactileLabelButton(
                        label = "Open",
                        leadingIcon = PixelIcons.ExternalLink,
                        variant = TactileButtonVariant.Primary,
                        size = TactileButtonSize.Compact,
                        fillWidth = true,
                        onClick = onOpen,
                        modifier = Modifier.weight(1f),
                    )
                    TactileIconButton(
                        icon = PixelIcons.Share,
                        contentDescription = "Share file",
                        variant = TactileButtonVariant.Soft,
                        onClick = onShare,
                        iconSize = 14.dp,
                        visualSize = 32.dp,
                    )
                    TactileIconButton(
                        icon = PixelIcons.Trash,
                        contentDescription = "Remove entry",
                        variant = TactileButtonVariant.Soft,
                        onClick = onRemove,
                        iconSize = 14.dp,
                        visualSize = 32.dp,
                    )
                }
                DownloadStatus.FAILED, DownloadStatus.CANCELED -> {
                    TactileLabelButton(
                        label = "Retry",
                        leadingIcon = PixelIcons.Reload,
                        variant = TactileButtonVariant.Primary,
                        size = TactileButtonSize.Compact,
                        fillWidth = true,
                        onClick = onRetry,
                        modifier = Modifier.weight(1f),
                    )
                    TactileIconButton(
                        icon = PixelIcons.Trash,
                        contentDescription = "Remove entry",
                        variant = TactileButtonVariant.Soft,
                        onClick = onRemove,
                        iconSize = 14.dp,
                        visualSize = 32.dp,
                    )
                }
                DownloadStatus.MERGING -> {
                    BasicText(
                        text = "Merging downloaded chunks...",
                        style = SoodohType.Caption.copy(color = colors.textMuted),
                    )
                }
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
    var confirmClear by remember { mutableStateOf(false) }

    PanelHeader(
        title = "Archived tabs",
        count = archivedTabs.size,
        actionLabel = if (archivedTabs.isNotEmpty()) {
            if (confirmClear) "Confirm" else "Clear"
        } else null,
        isDestructiveAction = true,
        isStrongDestructive = confirmClear,
        onAction = {
            if (confirmClear) {
                confirmClear = false
                onClearArchive()
            } else {
                confirmClear = true
            }
        },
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
                    modifier = Modifier.animateItem(
                        fadeInSpec = SoodohMotion.snappySpring(),
                        fadeOutSpec = tween(140),
                        placementSpec = SoodohMotion.snappySpring(),
                    ),
                )
            }
        }
    }
}

@Composable
private fun SpeedDialsPanel(
    folders: List<SpeedDialFolder>,
    activeFolderIndex: Int,
    currentPageTitle: String,
    currentPageUrl: String,
    isVisible: Boolean,
    onSelectFolderIndex: (Int) -> Unit,
    onAddFolder: (String) -> Unit,
    onRenameFolder: (folderId: String, newName: String) -> Unit,
    onDeleteFolder: (folderId: String) -> Unit,
    onMoveFolder: (fromIndex: Int, toIndex: Int) -> Unit,
    onQuickAddCurrentToFolder: (folderIdx: Int) -> Unit,
    onOpenAddPin: (folderIdx: Int) -> Unit,
    onOpenEditPin: (folderIdx: Int, pinId: String) -> Unit,
    onRemovePin: (folderId: String, pinId: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var openFolderId by remember { mutableStateOf<String?>(null) }
    val safeActiveIdx = activeFolderIndex.coerceIn(0, (folders.size - 1).coerceAtLeast(0))

    LaunchedEffect(folders) {
        if (openFolderId != null && folders.none { it.id == openFolderId }) {
            openFolderId = null
        }
    }

    val openFolder = remember(folders, openFolderId) {
        openFolderId?.let { id -> folders.firstOrNull { it.id == id } }
    }

    BackHandler(enabled = isVisible && openFolder != null) {
        openFolderId = null
    }

    val folderModels = remember(folders, safeActiveIdx) {
        folders.mapIndexed { idx, f ->
            FolderRowModel(
                id = f.id,
                name = f.name,
                itemCount = f.sites.size,
                itemLabelSingular = "site",
                itemLabelPlural = "sites",
                isActive = idx == safeActiveIdx,
            )
        }
    }

    AnimatedContent(
        targetState = openFolder?.id,
        transitionSpec = {
            val forward = targetState != null && initialState == null
            val dir = if (forward) 1 else -1
            (fadeIn(tween(150)) + slideInHorizontally(SoodohMotion.snappySpring()) { w -> dir * (w / 4) })
                .togetherWith(
                    fadeOut(tween(110)) + slideOutHorizontally(tween(140)) { w -> -dir * (w / 4) },
                )
        },
        label = "speeddials_folder_nav",
    ) { activeId ->
        val folderIdx = activeId?.let { id -> folders.indexOfFirst { it.id == id } } ?: -1
        val currentFolder = folders.getOrNull(folderIdx)

        Column(modifier = Modifier.fillMaxWidth()) {
            if (currentFolder == null) {
                var showFolderPickerForAdd by remember { mutableStateOf(false) }
                var showNewFolderForm by remember { mutableStateOf(false) }
                val host = extractCleanHost(currentPageUrl)
                val canQuickAddOnSite = currentPageUrl.startsWith("http") &&
                    folders.any { f -> f.sites.none { it.url == currentPageUrl } }

                CollectionSheetHeader(
                    title = "Speeddials",
                    count = folders.size,
                    actionLabel = if (showNewFolderForm) "Cancel" else null,
                    actionIcon = if (showNewFolderForm) null else PixelIcons.Plus,
                    actionContentDescription = "New folder",
                    onAction = { showNewFolderForm = !showNewFolderForm },
                    onDismiss = onDismiss,
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (canQuickAddOnSite) {
                        QuickAddCurrentPageRow(
                            icon = PixelIcons.Plus,
                            label = "Add ${host.ifBlank { "this site" }} to Speeddials",
                            onClick = { showFolderPickerForAdd = !showFolderPickerForAdd },
                        )
                        AnimatedVisibility(
                            visible = showFolderPickerForAdd,
                            enter = SoodohMotion.ExpandEnter,
                            exit = SoodohMotion.ExpandExit,
                        ) {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 2.dp),
                            ) {
                                itemsIndexed(folders, key = { _, f -> "sd_qa_${f.id}" }) { idx, f ->
                                    val alreadyIn = f.sites.any { it.url == currentPageUrl }
                                    FolderChoiceChip(
                                        label = if (alreadyIn) "${f.name} (saved)" else f.name,
                                        selected = idx == safeActiveIdx && !alreadyIn,
                                        onClick = {
                                            if (!alreadyIn) {
                                                showFolderPickerForAdd = false
                                                onQuickAddCurrentToFolder(idx)
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                    AnimatedVisibility(
                        visible = showNewFolderForm,
                        enter = SoodohMotion.ExpandEnter,
                        exit = SoodohMotion.ExpandExit,
                    ) {
                        FolderCreateRow(
                            placeholder = "New folder name",
                            onCreate = { name ->
                                onAddFolder(name)
                                showNewFolderForm = false
                            },
                        )
                    }
                    ReorderableFolderList(
                        folders = folderModels,
                        canDeleteLast = false,
                        onOpenFolder = { model ->
                            val idx = folders.indexOfFirst { it.id == model.id }
                            if (idx >= 0) onSelectFolderIndex(idx)
                            openFolderId = model.id
                        },
                        onRenameFolder = onRenameFolder,
                        onDeleteFolder = onDeleteFolder,
                        onMoveFolder = onMoveFolder,
                        maxHeight = 320.dp,
                    )
                }
            } else {
                CollectionSheetHeader(
                    title = currentFolder.name,
                    count = currentFolder.sites.size,
                    onBack = { openFolderId = null },
                    actionLabel = null,
                    actionIcon = PixelIcons.Plus,
                    actionContentDescription = "Add shortcut",
                    onAction = { onOpenAddPin(folderIdx) },
                    onDismiss = onDismiss,
                )

                val host = extractCleanHost(currentPageUrl)
                val canQuickAddCurrent = currentPageUrl.startsWith("http") &&
                    currentFolder.sites.none { it.url == currentPageUrl }
                if (canQuickAddCurrent) {
                    QuickAddCurrentPageRow(
                        icon = PixelIcons.Plus,
                        label = "Add ${host.ifBlank { "current page" }} to ${currentFolder.name}",
                        onClick = { onQuickAddCurrentToFolder(folderIdx) },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }

                if (currentFolder.sites.isEmpty()) {
                    EmptyStateBlock(
                        icon = PixelIcons.Folder,
                        message = "No shortcuts in ${currentFolder.name} yet",
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 340.dp)
                            .padding(horizontal = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        items(currentFolder.sites, key = { it.id }) { pin ->
                            UtilityListRow(
                                title = pin.name,
                                subtitle = pin.domain,
                                domain = pin.domain,
                                onClick = { onOpenEditPin(folderIdx, pin.id) },
                                secondaryIcon = PixelIcons.Edit,
                                secondaryDescription = "Customize shortcut",
                                onSecondaryClick = { onOpenEditPin(folderIdx, pin.id) },
                                trailingIcon = PixelIcons.Trash,
                                trailingDescription = "Delete shortcut",
                                onTrailingClick = { onRemovePin(currentFolder.id, pin.id) },
                                modifier = Modifier.animateItem(
                                    fadeInSpec = SoodohMotion.snappySpring(),
                                    fadeOutSpec = tween(140),
                                    placementSpec = SoodohMotion.snappySpring(),
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PinCustomizerPanel(
    title: String,
    initialPin: PinSite?,
    folders: List<SpeedDialFolder>,
    activeFolderId: String,
    primaryLabel: String,
    onSave: (name: String, url: String, customColorArgb: Int?) -> Unit,
    onMoveToFolder: ((String) -> Unit)?,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val colors = Soodoh.colors
    var name by remember(initialPin?.id) { mutableStateOf(initialPin?.name ?: "") }
    var url by remember(initialPin?.id) { mutableStateOf(initialPin?.url ?: "") }
    var selectedColor by remember(initialPin?.id) { mutableStateOf(initialPin?.customColorArgb) }

    val previewDomain = remember(url) { extractCleanHost(url).ifBlank { initialPin?.domain ?: "example.com" } }
    val previewShape = remember { RoundedCornerShape(14.dp) }
    val targetPreviewSurface = remember(selectedColor, colors.bgCard, colors.bgInputSoft, colors.isLight) {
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
    val previewSurface by animateColorAsState(
        targetValue = targetPreviewSurface,
        animationSpec = SoodohMotion.snappySpring(),
        label = "pin_preview_bg",
    )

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
        // Live preview matching Speed Dial proportions (56dp well, 36dp favicon)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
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
                    size = 36.dp,
                    cornerRadius = 9.dp,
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

        // Move to folder strip (when editing an existing shortcut with multiple folders)
        if (onMoveToFolder != null && folders.size > 1) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                BasicText(
                    text = "Folder",
                    style = SoodohType.Label.copy(color = colors.textSubtle),
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(folders, key = { "mv_${it.id}" }) { f ->
                        val isCurrent = f.id == activeFolderId
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (isCurrent) colors.textDefault else colors.bgInputSoft)
                                .border(
                                    SoodohMetrics.HairlineThin,
                                    if (isCurrent) colors.textDefault else colors.borderDefault,
                                    CircleShape,
                                )
                                .clickable(enabled = !isCurrent) { onMoveToFolder(f.id) }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            BasicText(
                                text = f.name,
                                style = SoodohType.Caption.copy(
                                    color = if (isCurrent) colors.textInverted else colors.textSubtle,
                                    fontWeight = FontWeight.Medium,
                                ),
                                maxLines = 1,
                            )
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
                    fillWidth = true,
                    onClick = onDelete,
                    modifier = Modifier.weight(0.9f),
                )
            }
            TactileLabelButton(
                label = primaryLabel,
                variant = TactileButtonVariant.Primary,
                fillWidth = true,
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
    isStrongDestructive: Boolean = false,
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
            AnimatedContent(
                targetState = actionLabel to isStrongDestructive,
                transitionSpec = { fadeIn(tween(110)) togetherWith fadeOut(tween(90)) },
                label = "panel_hdr_action",
            ) { (lbl, strong) ->
                TactileLabelButton(
                    label = lbl,
                    variant = when {
                        strong -> TactileButtonVariant.Danger
                        isDestructiveAction -> TactileButtonVariant.DangerSoft
                        else -> TactileButtonVariant.Soft
                    },
                    size = TactileButtonSize.Compact,
                    onClick = onAction,
                )
            }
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
private fun CompactRowIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    val colors = Soodoh.colors
    val shape = remember { RoundedCornerShape(8.dp) }
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(shape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        SoodohIcon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) colors.textSubtle else colors.textMuted.copy(alpha = 0.35f),
            modifier = Modifier.size(14.dp),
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
    secondaryIcon: ImageVector? = null,
    secondaryDescription: String? = null,
    onSecondaryClick: (() -> Unit)? = null,
    extraIcon: ImageVector? = null,
    extraDescription: String? = null,
    onExtraClick: (() -> Unit)? = null,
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
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (extraIcon != null && onExtraClick != null) {
                CompactRowIconButton(
                    icon = extraIcon,
                    contentDescription = extraDescription ?: "Add",
                    onClick = onExtraClick,
                )
            }
            if (secondaryIcon != null && onSecondaryClick != null) {
                CompactRowIconButton(
                    icon = secondaryIcon,
                    contentDescription = secondaryDescription ?: "Edit",
                    onClick = onSecondaryClick,
                )
            }
            if (trailingIcon != null && onTrailingClick != null) {
                CompactRowIconButton(
                    icon = trailingIcon,
                    contentDescription = trailingDescription ?: "Action",
                    onClick = onTrailingClick,
                )
            }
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

private fun startOfDayMs(dayOffset: Int): Long {
    val cal = Calendar.getInstance()
    cal.set(Calendar.HOUR_OF_DAY, 0)
    cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
    cal.add(Calendar.DAY_OF_YEAR, dayOffset)
    return cal.timeInMillis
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
