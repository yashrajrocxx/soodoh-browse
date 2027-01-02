package com.cohra.browser.ui.components.cohra

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.zIndex
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.cohra.browser.engine.FaviconCache
import com.cohra.browser.engine.CohraEngine
import com.cohra.browser.state.HomeGridEntry
import com.cohra.browser.state.HomeWidgetSize
import com.cohra.browser.state.HomepageWallpaper
import com.cohra.browser.state.PinSite
import com.cohra.browser.state.SpeedDialFolder
import com.cohra.browser.state.SpeedDialLayout
import com.cohra.browser.ui.components.SiteFavicon
import com.cohra.browser.ui.components.CohraIcon
import com.cohra.browser.ui.icons.PixelIcons
import com.cohra.browser.ui.motion.CohraMotion
import com.cohra.browser.ui.motion.cohraPress
import com.cohra.browser.ui.theme.Cohra
import com.cohra.browser.ui.theme.CohraMetrics
import com.cohra.browser.ui.theme.CohraType
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

private val GRID_PAD_X = 24.dp
private val GRID_PAD_TOP = 24.dp
private val GRID_PAD_BOTTOM = 104.dp
private val GRID_ROW_GAP = 16.dp
private val LABEL_HEIGHT = 22.dp

private data class PackedCell(
    val entry: HomeGridEntry,
    val col: Int,
    val row: Int,
    val colSpan: Int,
    val rowSpan: Int,
)

private data class PackedLayout(
    val items: List<PackedCell>,
    val totalRows: Int,
)

/**
 * True 2D N-column occupancy packer (invisible grid):
 * Places every widget and shortcut in the earliest free rectangle so shortcuts pack cleanly
 * beside AND directly underneath square widgets with zero dead space.
 */
private fun packHomeGrid(entries: List<HomeGridEntry>, cols: Int): PackedLayout {
    val safeCols = cols.coerceIn(3, 5)
    val occupied = ArrayList<BooleanArray>()
    fun ensureRow(r: Int) {
        while (occupied.size <= r) occupied.add(BooleanArray(safeCols))
    }
    fun fits(col: Int, row: Int, w: Int, h: Int): Boolean {
        if (col + w > safeCols) return false
        for (dr in 0 until h) {
            ensureRow(row + dr)
            val rowArr = occupied[row + dr]
            for (dc in 0 until w) {
                if (rowArr[col + dc]) return false
            }
        }
        return true
    }
    fun mark(col: Int, row: Int, w: Int, h: Int) {
        for (dr in 0 until h) {
            val rowArr = occupied[row + dr]
            for (dc in 0 until w) {
                rowArr[col + dc] = true
            }
        }
    }

    val packed = ArrayList<PackedCell>(entries.size)
    var maxRow = 0
    for (entry in entries) {
        val rawW = entry.spanCols
        val w = when {
            entry is HomeGridEntry.Widget && entry.widget.size == HomeWidgetSize.WIDE -> safeCols
            else -> rawW.coerceIn(1, safeCols)
        }
        val h = entry.spanRows.coerceAtLeast(1)
        var r = 0
        var placed = false
        while (!placed) {
            for (c in 0..(safeCols - w)) {
                if (fits(c, r, w, h)) {
                    mark(c, r, w, h)
                    packed.add(PackedCell(entry, c, r, w, h))
                    maxRow = max(maxRow, r + h)
                    placed = true
                    break
                }
            }
            if (!placed) r++
        }
    }
    return PackedLayout(packed, maxRow)
}

/**
 * Refined Speed Dial homepage supporting:
 *  - Pixel-aligned invisible 3, 4, or 5 column packing grid where widget outer edges match
 *    shortcut icon well outer edges on left, right, top, and bottom.
 *  - Compact horizontal List layout mode.
 *  - Optional shortcut titles toggle.
 *  - Unified hold sensitivity (`HOLD_GESTURE_DELAY_MS`) matching TopTabBar, keeping widget
 *    dropdowns solidly open after thumb lift with live multi-step edge resize bars.
 */
@Composable
fun SpeedDialHomepage(
    folders: List<SpeedDialFolder>,
    activeFolderIndex: Int,
    editingPinId: String?,
    onFolderIndexChanged: (Int) -> Unit,
    onSiteClick: (PinSite) -> Unit,
    onOpenInNewTab: (PinSite) -> Unit,
    onOpenInBackground: (PinSite) -> Unit,
    onCopySiteLink: (PinSite) -> Unit,
    onEditSite: (String) -> Unit,
    onRemoveSite: (folderId: String, pinId: String) -> Unit,
    onRemoveWidget: (folderId: String, widgetId: String) -> Unit = { _, _ -> },
    onResizeWidget: (folderId: String, widgetId: String, newSize: HomeWidgetSize) -> Unit = { _, _, _ -> },
    onReorderEntries: (folderId: String, fromKey: String, toKey: String) -> Unit = { _, _, _ -> },
    onMoveEntryToFolder: (fromFolderId: String, entryKey: String, toFolderId: String) -> Unit = { _, _, _ -> },
    onAddSiteClick: () -> Unit,
    onCancelEdit: () -> Unit,
    homepageWallpaper: HomepageWallpaper = HomepageWallpaper.NONE,
    wallpaperPhotoPath: String = "",
    isDarkTheme: Boolean = false,
    gridLayout: SpeedDialLayout = SpeedDialLayout.GRID,
    gridColumns: Int = 4,
    showTitles: Boolean = true,
    isWallpaperActive: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val safeFolders = remember(folders) {
        folders.ifEmpty { listOf(SpeedDialFolder("folder_home", "Home", emptyList())) }
    }
    val initialPage = activeFolderIndex.coerceIn(0, safeFolders.lastIndex)
    val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { safeFolders.size })
    var openMenuEntryKey by remember { mutableStateOf<String?>(null) }
    var resizingWidgetId by remember { mutableStateOf<String?>(null) }
    var isAnyDragging by remember { mutableStateOf(false) }
    var edgeHoverSide by remember { mutableStateOf<Int>(0) } // -1 left, +1 right, 0 none
    var edgeHoverLabel by remember { mutableStateOf("") }
    var menuOpenedAtMs by remember { mutableLongStateOf(0L) }
    var menuFingerStillDown by remember { mutableStateOf(false) }
    var menuReleasedAtMs by remember { mutableLongStateOf(0L) }
    var suppressClicksUntilMs by remember { mutableLongStateOf(0L) }
    val latestFolders by rememberUpdatedState(safeFolders)
    val latestPagerPage by rememberUpdatedState(pagerState.currentPage)
    val latestOnMoveEntry by rememberUpdatedState(onMoveEntryToFolder)
    val latestOnReorder by rememberUpdatedState(onReorderEntries)

    LaunchedEffect(safeFolders) {
        val allDomains = safeFolders.flatMap { f -> f.sites.map { it.domain } }
        FaviconCache.warmUpDomains(allDomains)
    }

    LaunchedEffect(activeFolderIndex, safeFolders.size) {
        val target = activeFolderIndex.coerceIn(0, safeFolders.lastIndex)
        if (pagerState.currentPage != target) {
            openMenuEntryKey = null
            resizingWidgetId = null
            pagerState.animateScrollToPage(target)
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect { page ->
                openMenuEntryKey = null
                resizingWidgetId = null
                onFolderIndexChanged(page)
            }
    }

    LaunchedEffect(safeFolders) {
        val key = openMenuEntryKey
        if (key != null && safeFolders.none { f -> f.orderedEntries().any { it.stableKey == key } }) {
            openMenuEntryKey = null
        }
        val rid = resizingWidgetId
        if (rid != null && safeFolders.none { f -> f.widgets.any { it.id == rid } }) {
            resizingWidgetId = null
        }
    }

    BackHandler(enabled = openMenuEntryKey != null || resizingWidgetId != null) {
        openMenuEntryKey = null
        resizingWidgetId = null
    }

    val hasWallpaper = homepageWallpaper != HomepageWallpaper.NONE
    val isPhotoWallpaper = homepageWallpaper == HomepageWallpaper.PHOTO
    val safeCols = gridColumns.coerceIn(3, 5)

    CompositionLocalProvider(
        LocalHomeVisible provides isWallpaperActive,
        LocalOverscrollFactory provides null,
    ) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    val now = SystemClock.elapsedRealtime()
                    // Ignore synthetic clicks bubbled up from lifting a long-press on a widget/tile.
                    if (menuFingerStillDown || now < suppressClicksUntilMs) return@clickable
                    val hadMenu = openMenuEntryKey != null && now - menuReleasedAtMs > 280L
                    val hadResize = resizingWidgetId != null
                    if (hadMenu || hadResize) {
                        openMenuEntryKey = null
                        resizingWidgetId = null
                        suppressClicksUntilMs = now + 220L
                    }
                    if (editingPinId != null) onCancelEdit()
                },
            )
            .testTag("speed_dial_homepage"),
        contentAlignment = Alignment.TopCenter,
    ) {
        HomepageWallpaperBackdrop(
            wallpaper = homepageWallpaper,
            photoPath = wallpaperPhotoPath,
            isDark = isDarkTheme,
            isActive = isWallpaperActive,
            modifier = Modifier.fillMaxSize(),
        )

        val homeHorizontalSafe = WindowInsets.displayCutout
            .only(WindowInsetsSides.Horizontal)
            .union(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))

        HorizontalPager(
            state = pagerState,
            userScrollEnabled = resizingWidgetId == null && !isAnyDragging,
            // Keep adjacent page alive during drag so cross-page drags continue seamlessly without cancelling.
            beyondViewportPageCount = if (isAnyDragging) 1 else 0,
            modifier = Modifier
                .fillMaxHeight()
                .windowInsetsPadding(homeHorizontalSafe)
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .testTag("speed_dial_pager"),
        ) { pageIdx ->
            val folder = safeFolders[pageIdx]
            val prevFolder = safeFolders.getOrNull(pageIdx - 1)
            val nextFolder = safeFolders.getOrNull(pageIdx + 1)
            val entries = remember(folder.id, folder.sites, folder.widgets, folder.itemOrder) {
                folder.orderedEntries()
            }
            if (gridLayout == SpeedDialLayout.LIST) {
                CompactListHomepage(
                    folder = folder,
                    entries = entries,
                    allFolders = latestFolders,
                    currentFolderIndex = latestPagerPage,
                    hasWallpaper = hasWallpaper,
                    isDarkTheme = isDarkTheme,
                    openMenuEntryKey = openMenuEntryKey,
                    resizingWidgetId = resizingWidgetId,
                    menuOpenedAtMs = menuOpenedAtMs,
                    isAnyDragging = isAnyDragging,
                    onOpenMenu = { key ->
                        menuOpenedAtMs = SystemClock.elapsedRealtime()
                        openMenuEntryKey = key
                    },
                    onDismissMenu = {
                        if (SystemClock.elapsedRealtime() - menuOpenedAtMs > 400L) {
                            openMenuEntryKey = null
                        }
                    },
                    onForceDismissMenu = {
                        openMenuEntryKey = null
                        menuFingerStillDown = false
                        suppressClicksUntilMs = SystemClock.elapsedRealtime() + 400L
                    },
                    onDraggingChanged = { dragging ->
                        isAnyDragging = dragging
                        if (!dragging) {
                            edgeHoverSide = 0
                            edgeHoverLabel = ""
                        }
                    },
                    onEdgeHover = { side, label ->
                        edgeHoverSide = side
                        edgeHoverLabel = label
                    },
                    onReorderEntries = { liveFolderId, fromKey, toKey ->
                        latestOnReorder(liveFolderId, fromKey, toKey)
                    },
                    onMoveEntryToFolder = { fromFolderId, entryKey, targetFolderId ->
                        latestOnMoveEntry(fromFolderId, entryKey, targetFolderId)
                    },
                    onStartResize = { wid -> resizingWidgetId = wid },
                    onExitResize = { resizingWidgetId = null },
                    onResizeWidget = { wid, sz -> onResizeWidget(folder.id, wid, sz) },
                    onDeleteWidget = { wid ->
                        openMenuEntryKey = null
                        if (resizingWidgetId == wid) resizingWidgetId = null
                        onRemoveWidget(folder.id, wid)
                    },
                    onSiteClick = { site ->
                        if (resizingWidgetId != null) resizingWidgetId = null
                        else if (openMenuEntryKey == null && !isAnyDragging) onSiteClick(site)
                    },
                    onOpenInNewTab = { openMenuEntryKey = null; onOpenInNewTab(it) },
                    onOpenInBackground = { openMenuEntryKey = null; onOpenInBackground(it) },
                    onCopySiteLink = { openMenuEntryKey = null; onCopySiteLink(it) },
                    onEditSite = { openMenuEntryKey = null; onEditSite(it) },
                    onRemoveSite = { openMenuEntryKey = null; onRemoveSite(folder.id, it) },
                )
            } else {
                val layout = remember(entries, safeCols) { packHomeGrid(entries, safeCols) }
                val scrollState = rememberScrollState()
                val scope = rememberCoroutineScope()
                val density = LocalDensity.current
                val holdToDragSlopPx = with(density) { 24.dp.toPx() }
                val edgeZonePx = with(density) { 34.dp.toPx() }
                val padXPx = with(density) { GRID_PAD_X.toPx() }
                val padTopPx = with(density) { GRID_PAD_TOP.toPx() }
                val rowGapPx = with(density) { GRID_ROW_GAP.toPx() }

                var draggingKey by remember(folder.id) { mutableStateOf<String?>(null) }
                var dragFingerOffsetX by remember(folder.id) { mutableFloatStateOf(0f) }
                var dragFingerOffsetY by remember(folder.id) { mutableFloatStateOf(0f) }
                var dragAnchorX by remember(folder.id) { mutableFloatStateOf(0f) }
                var dragAnchorY by remember(folder.id) { mutableFloatStateOf(0f) }

                BoxWithConstraints(
                    modifier = Modifier.fillMaxSize(),
                ) {
                    val totalWidthPx = with(density) { maxWidth.toPx() }
                    val usableWidthPx = (totalWidthPx - padXPx * 2f).coerceAtLeast(1f)
                    val targetTileDp = when (safeCols) {
                        3 -> 76.dp
                        5 -> 52.dp
                        else -> 64.dp
                    }
                    val minGapPx = with(density) { 10.dp.toPx() }
                    val maxAllowedTilePx = (usableWidthPx - minGapPx * (safeCols - 1)) / safeCols
                    val tileSizePx = with(density) { targetTileDp.toPx() }.coerceAtMost(maxAllowedTilePx).coerceAtLeast(36f)
                    // Exact gap so leftmost & rightmost shortcut icon wells align pixel-identically with widgets!
                    val colGapPx = if (safeCols > 1) {
                        ((usableWidthPx - tileSizePx * safeCols) / (safeCols - 1)).coerceAtLeast(minGapPx)
                    } else 0f
                    val colWidthPx = tileSizePx
                    val tileSizeDp = with(density) { tileSizePx.toDp() }
                    val labelHeightPx = if (showTitles) with(density) { LABEL_HEIGHT.toPx() } else 0f
                    val rowHeightPx = tileSizePx + labelHeightPx
                    val rowHeightDp = with(density) { rowHeightPx.toDp() }

                    val stepXPx = colWidthPx + colGapPx
                    val stepYPx = rowHeightPx + rowGapPx
                    val contentHeightDp = GRID_PAD_TOP +
                        (rowHeightDp * max(layout.totalRows, 1)) +
                        (GRID_ROW_GAP * max(layout.totalRows - 1, 0)) +
                        GRID_PAD_BOTTOM

                    val currentLayout by rememberUpdatedState(layout)
                    val currentResizingId by rememberUpdatedState(resizingWidgetId)
                    val currentOpenMenuKey by rememberUpdatedState(openMenuEntryKey)

                    fun itemLeftPx(col: Int): Float = padXPx + col * stepXPx
                    fun itemTopPx(row: Int): Float = padTopPx + row * stepYPx
                    fun itemWidthPx(colSpan: Int): Float = colSpan * colWidthPx + (colSpan - 1) * colGapPx
                    fun itemHeightPx(rowSpan: Int): Float = rowSpan * rowHeightPx + (rowSpan - 1) * rowGapPx

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState, enabled = draggingKey == null),
                    ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(contentHeightDp)
                            .pointerInput(folder.id, colWidthPx, colGapPx, rowHeightPx, holdToDragSlopPx) {
                                val touchSlop = viewConfiguration.touchSlop
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                    // Never steal touches from active resize bars or an open dropdown menu.
                                    if (currentResizingId != null || currentOpenMenuKey != null) return@awaitEachGesture
                                    val startPos = down.position
                                    val hit = currentLayout.items.firstOrNull { cell ->
                                        val lx = itemLeftPx(cell.col)
                                        val ty = itemTopPx(cell.row)
                                        val w = itemWidthPx(cell.colSpan)
                                        val h = itemHeightPx(cell.rowSpan)
                                        startPos.x >= lx && startPos.x <= lx + w &&
                                            startPos.y >= ty && startPos.y <= ty + h
                                    } ?: return@awaitEachGesture
                                    val keyStr = hit.entry.stableKey
                                    (hit.entry as? HomeGridEntry.Site)?.let {
                                        CohraEngine.preconnect(it.site.url)
                                    }

                                    var holdTriggered = false
                                    var movedBeforeHold = false
                                    var draggingLocal = false
                                    var edgeTimerJob: Job? = null
                                    var activeEdgeSide = 0
                                    var liveOwnerFolderId = folder.id
                                    val swapCooldowns = HashMap<String, Long>()

                                    val holdJob: Job = scope.launch {
                                        delay(CohraMotion.HOLD_GESTURE_DELAY_MS)
                                        if (!movedBeforeHold && !draggingLocal) {
                                            holdTriggered = true
                                            menuFingerStillDown = true
                                            menuOpenedAtMs = SystemClock.elapsedRealtime()
                                            suppressClicksUntilMs = menuOpenedAtMs + 500L
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            if (hit.entry is HomeGridEntry.Widget) {
                                                resizingWidgetId = hit.entry.widget.id
                                            }
                                            openMenuEntryKey = keyStr
                                        }
                                    }

                                    try {
                                        while (true) {
                                            val event = awaitPointerEvent(PointerEventPass.Initial)
                                            val change = event.changes.firstOrNull { it.id == down.id }
                                                ?: event.changes.firstOrNull()
                                                ?: break

                                            if (!change.pressed) {
                                                holdJob.cancel()
                                                edgeTimerJob?.cancel()
                                                if (holdTriggered && !draggingLocal) {
                                                    menuFingerStillDown = false
                                                    menuReleasedAtMs = SystemClock.elapsedRealtime()
                                                    suppressClicksUntilMs = menuReleasedAtMs + 380L
                                                }
                                                break
                                            }

                                            val totalDx = change.position.x - startPos.x
                                            val totalDy = change.position.y - startPos.y

                                            if (!holdTriggered) {
                                                if (abs(totalDx) > touchSlop || abs(totalDy) > touchSlop) {
                                                    movedBeforeHold = true
                                                    holdJob.cancel()
                                                    break
                                                }
                                            } else if (!draggingLocal) {
                                                // Swallow post-hold drift so verticalScroll never shifts before drag starts.
                                                if (abs(totalDx) > touchSlop || abs(totalDy) > touchSlop) {
                                                    change.consume()
                                                }
                                                // Deliberate slide (> 24.dp) immediately closes dropdown and enters smooth drag-reorder.
                                                if (abs(totalDx) > holdToDragSlopPx || abs(totalDy) > holdToDragSlopPx) {
                                                    menuFingerStillDown = false
                                                    openMenuEntryKey = null
                                                    resizingWidgetId = null
                                                    draggingLocal = true
                                                    isAnyDragging = true
                                                    draggingKey = keyStr
                                                    dragAnchorX = itemLeftPx(hit.col)
                                                    dragAnchorY = itemTopPx(hit.row)
                                                    dragFingerOffsetX = totalDx
                                                    dragFingerOffsetY = totalDy
                                                    suppressClicksUntilMs = SystemClock.elapsedRealtime() + 500L
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    change.consume()
                                                }
                                            } else {
                                                val delta = change.positionChange()
                                                change.consume()
                                                suppressClicksUntilMs = SystemClock.elapsedRealtime() + 400L
                                                dragFingerOffsetX += delta.x
                                                dragFingerOffsetY += delta.y

                                                // Cross-page edge detection: flips folder while keeping drag alive so user drops precisely.
                                                val curFolders = latestFolders
                                                val curIdx = curFolders.indexOfFirst { it.id == liveOwnerFolderId }.coerceAtLeast(0)
                                                val livePrev = curFolders.getOrNull(curIdx - 1)
                                                val liveNext = curFolders.getOrNull(curIdx + 1)
                                                val fingerX = change.position.x
                                                val desiredEdge = when {
                                                    fingerX <= edgeZonePx && livePrev != null -> -1
                                                    fingerX >= totalWidthPx - edgeZonePx && liveNext != null -> 1
                                                    else -> 0
                                                }
                                                if (desiredEdge != activeEdgeSide) {
                                                    edgeTimerJob?.cancel()
                                                    activeEdgeSide = desiredEdge
                                                    edgeHoverSide = desiredEdge
                                                    edgeHoverLabel = when (desiredEdge) {
                                                        -1 -> livePrev?.name.orEmpty()
                                                        1 -> liveNext?.name.orEmpty()
                                                        else -> ""
                                                    }
                                                    if (desiredEdge != 0) {
                                                        val targetFolder = if (desiredEdge < 0) livePrev else liveNext
                                                        if (targetFolder != null) {
                                                            edgeTimerJob = scope.launch {
                                                                delay(420L)
                                                                val fromId = liveOwnerFolderId
                                                                liveOwnerFolderId = targetFolder.id
                                                                activeEdgeSide = 0
                                                                edgeHoverSide = 0
                                                                edgeHoverLabel = ""
                                                                swapCooldowns.clear()
                                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                latestOnMoveEntry(fromId, keyStr, targetFolder.id)
                                                            }
                                                        }
                                                    }
                                                }

                                                // Reorder live inside whichever folder currently owns the dragged item.
                                                if (liveOwnerFolderId == folder.id) {
                                                    val draggedCell = currentLayout.items.firstOrNull { it.entry.stableKey == keyStr }
                                                        ?: continue
                                                    val centerX = dragAnchorX + dragFingerOffsetX + itemWidthPx(draggedCell.colSpan) / 2f
                                                    val centerY = dragAnchorY + dragFingerOffsetY + itemHeightPx(draggedCell.rowSpan) / 2f

                                                    val nowMs = SystemClock.elapsedRealtime()
                                                    val target = currentLayout.items
                                                        .filter { it.entry.stableKey != keyStr }
                                                        .filter { candidate ->
                                                            val cd = swapCooldowns[candidate.entry.stableKey] ?: 0L
                                                            nowMs - cd > 170L
                                                        }
                                                        .mapNotNull { candidate ->
                                                            val cx = itemLeftPx(candidate.col) + itemWidthPx(candidate.colSpan) / 2f
                                                            val cy = itemTopPx(candidate.row) + itemHeightPx(candidate.rowSpan) / 2f
                                                            val dx = centerX - cx
                                                            val dy = centerY - cy
                                                            val halfW = itemWidthPx(candidate.colSpan) * 0.58f
                                                            val halfH = itemHeightPx(candidate.rowSpan) * 0.58f
                                                            if (abs(dx) <= halfW && abs(dy) <= halfH) {
                                                                candidate to (dx * dx + dy * dy)
                                                            } else {
                                                                null
                                                            }
                                                        }
                                                        .minByOrNull { it.second }
                                                        ?.first

                                                    if (target != null) {
                                                        swapCooldowns[target.entry.stableKey] = nowMs
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        latestOnReorder(folder.id, keyStr, target.entry.stableKey)
                                                    }
                                                }
                                            }
                                        }
                                    } finally {
                                        holdJob.cancel()
                                        edgeTimerJob?.cancel()
                                        if (menuFingerStillDown) {
                                            menuFingerStillDown = false
                                            menuReleasedAtMs = SystemClock.elapsedRealtime()
                                        }
                                        if (draggingLocal) {
                                            draggingKey = null
                                            dragFingerOffsetX = 0f
                                            dragFingerOffsetY = 0f
                                            isAnyDragging = false
                                            edgeHoverSide = 0
                                            edgeHoverLabel = ""
                                        }
                                    }
                                }
                            },
                    ) {
                        layout.items.forEach { cell ->
                            key(cell.entry.stableKey) {
                                val itemKey = cell.entry.stableKey
                                val isDragging = draggingKey == itemKey
                                val targetOffset = IntOffset(
                                    x = itemLeftPx(cell.col).roundToInt(),
                                    y = itemTopPx(cell.row).roundToInt(),
                                )
                                val animatedOffsetState = animateIntOffsetAsState(
                                    targetValue = targetOffset,
                                    animationSpec = spring(
                                        dampingRatio = 0.86f,
                                        stiffness = Spring.StiffnessMediumLow,
                                    ),
                                    label = "grid_pos_$itemKey",
                                )
                                val liftScaleState = animateFloatAsState(
                                    targetValue = if (isDragging) 1.05f else 1f,
                                    animationSpec = CohraMotion.snappySpring(),
                                    label = "grid_scale_$itemKey",
                                )
                                val widthDp by animateDpAsState(
                                    targetValue = with(density) { itemWidthPx(cell.colSpan).toDp() },
                                    animationSpec = spring(dampingRatio = 0.84f, stiffness = 360f),
                                    label = "grid_w_$itemKey",
                                )
                                val heightDp by animateDpAsState(
                                    targetValue = with(density) { itemHeightPx(cell.rowSpan).toDp() },
                                    animationSpec = spring(dampingRatio = 0.84f, stiffness = 360f),
                                    label = "grid_h_$itemKey",
                                )

                                Box(
                                    modifier = Modifier
                                        .offset {
                                            if (isDragging) {
                                                IntOffset(
                                                    x = (dragAnchorX + dragFingerOffsetX).roundToInt(),
                                                    y = (dragAnchorY + dragFingerOffsetY).roundToInt(),
                                                )
                                            } else {
                                                animatedOffsetState.value
                                            }
                                        }
                                        .width(widthDp)
                                        .height(heightDp)
                                        .zIndex(if (isDragging) 20f else if (openMenuEntryKey == itemKey) 15f else 0f)
                                        .graphicsLayer {
                                            val s = liftScaleState.value
                                            scaleX = s
                                            scaleY = s
                                        },
                                ) {
                                    when (val entry = cell.entry) {
                                        is HomeGridEntry.Widget -> {
                                            val isResizingThis = resizingWidgetId == entry.widget.id
                                            HomeWidgetCard(
                                                widget = entry.widget,
                                                hasWallpaper = hasWallpaper,
                                                isDragging = isDragging,
                                                menuExpanded = openMenuEntryKey == itemKey,
                                                resizing = isResizingThis,
                                                onDismissMenu = {
                                                    val now = SystemClock.elapsedRealtime()
                                                    if (!menuFingerStillDown && now - menuReleasedAtMs > 280L) {
                                                        openMenuEntryKey = null
                                                        resizingWidgetId = null
                                                        suppressClicksUntilMs = now + 220L
                                                    }
                                                },
                                                onResizeCommit = { newSize ->
                                                    openMenuEntryKey = null
                                                    onResizeWidget(folder.id, entry.widget.id, newSize)
                                                },
                                                onExitResize = {
                                                    resizingWidgetId = null
                                                },
                                                onDelete = {
                                                    openMenuEntryKey = null
                                                    if (resizingWidgetId == entry.widget.id) resizingWidgetId = null
                                                    onRemoveWidget(folder.id, entry.widget.id)
                                                },
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                        is HomeGridEntry.Site -> {
                                            val site = entry.site
                                            SpeedDialSquareTile(
                                                site = site,
                                                tileWellSize = tileSizeDp,
                                                showTitle = showTitles,
                                                isDragging = isDragging,
                                                menuExpanded = openMenuEntryKey == itemKey,
                                                hasWallpaper = hasWallpaper,
                                                isPhotoWallpaper = isPhotoWallpaper,
                                                isDarkTheme = isDarkTheme,
                                                onClick = {
                                                    val now = SystemClock.elapsedRealtime()
                                                    if (resizingWidgetId != null) {
                                                        resizingWidgetId = null
                                                        return@SpeedDialSquareTile
                                                    }
                                                    if (openMenuEntryKey == null && draggingKey == null && now >= suppressClicksUntilMs) {
                                                        onSiteClick(site)
                                                    }
                                                },
                                                onDismissMenu = {
                                                    val now = SystemClock.elapsedRealtime()
                                                    if (!menuFingerStillDown && now - menuReleasedAtMs > 280L) {
                                                        openMenuEntryKey = null
                                                        suppressClicksUntilMs = now + 220L
                                                    }
                                                },
                                                onOpenNewTab = { openMenuEntryKey = null; onOpenInNewTab(site) },
                                                onOpenBackground = { openMenuEntryKey = null; onOpenInBackground(site) },
                                                onCopyLink = { openMenuEntryKey = null; onCopySiteLink(site) },
                                                onEdit = { openMenuEntryKey = null; onEditSite(site.id) },
                                                onRemove = { openMenuEntryKey = null; onRemoveSite(folder.id, site.id) },
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    }
                }
            }
        }
        // Edge folder drop target indicator pills shown while dragging to the left/right screen edge
        val edgeColors = Cohra.colors
        AnimatedVisibility(
            visible = edgeHoverSide != 0 && edgeHoverLabel.isNotBlank(),
            enter = fadeIn(com.cohra.browser.ui.motion.MotionTokens.fadeInSpec(140)) +
                scaleIn(com.cohra.browser.ui.motion.MotionTokens.sheetOpenSpring(), initialScale = 0.9f, transformOrigin = TransformOrigin.Center),
            exit = fadeOut(com.cohra.browser.ui.motion.MotionTokens.fadeOutSpec(120)) +
                scaleOut(com.cohra.browser.ui.motion.MotionTokens.sheetDismissSpring(), targetScale = 0.92f, transformOrigin = TransformOrigin.Center),
            modifier = Modifier
                .align(if (edgeHoverSide < 0) Alignment.CenterStart else Alignment.CenterEnd)
                .padding(horizontal = 10.dp)
                .zIndex(20f),
        ) {
            Row(
                modifier = Modifier
                    .shadow(12.dp, RoundedCornerShape(14.dp), ambientColor = edgeColors.shadowAmbient, spotColor = edgeColors.shadowSpot)
                    .clip(RoundedCornerShape(14.dp))
                    .background(edgeColors.brand500)
                    .border(CohraMetrics.Hairline, Color.White.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (edgeHoverSide < 0) {
                    CohraIcon(
                        imageVector = PixelIcons.ChevronLeft,
                        contentDescription = null,
                        tint = edgeColors.onBrand,
                        modifier = Modifier.size(13.dp),
                    )
                }
                BasicText(
                    text = edgeHoverLabel,
                    style = CohraType.Caption.copy(
                        color = edgeColors.onBrand,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    maxLines = 1,
                )
                if (edgeHoverSide > 0) {
                    CohraIcon(
                        imageVector = PixelIcons.ChevronRight,
                        contentDescription = null,
                        tint = edgeColors.onBrand,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
    }
    }
}

@Composable
private fun CompactListHomepage(
    folder: SpeedDialFolder,
    entries: List<HomeGridEntry>,
    allFolders: List<SpeedDialFolder>,
    currentFolderIndex: Int,
    hasWallpaper: Boolean,
    isDarkTheme: Boolean,
    openMenuEntryKey: String?,
    resizingWidgetId: String?,
    menuOpenedAtMs: Long,
    isAnyDragging: Boolean,
    onOpenMenu: (String) -> Unit,
    onDismissMenu: () -> Unit,
    onForceDismissMenu: () -> Unit,
    onDraggingChanged: (Boolean) -> Unit,
    onEdgeHover: (Int, String) -> Unit,
    onReorderEntries: (folderId: String, fromKey: String, toKey: String) -> Unit,
    onMoveEntryToFolder: (fromFolderId: String, entryKey: String, targetFolderId: String) -> Unit,
    onStartResize: (String) -> Unit,
    onExitResize: () -> Unit,
    onResizeWidget: (String, HomeWidgetSize) -> Unit,
    onDeleteWidget: (String) -> Unit,
    onSiteClick: (PinSite) -> Unit,
    onOpenInNewTab: (PinSite) -> Unit,
    onOpenInBackground: (PinSite) -> Unit,
    onCopySiteLink: (PinSite) -> Unit,
    onEditSite: (String) -> Unit,
    onRemoveSite: (String) -> Unit,
) {
    val colors = Cohra.colors
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val rowShape = remember { RoundedCornerShape(14.dp) }
    val scrollState = rememberScrollState()
    val padXPx = with(density) { 24.dp.toPx() }
    val padTopPx = with(density) { 20.dp.toPx() }
    val gapPx = with(density) { 10.dp.toPx() }
    val holdToDragSlopPx = with(density) { 22.dp.toPx() }
    val edgeZonePx = with(density) { 34.dp.toPx() }

    var draggingKey by remember(folder.id) { mutableStateOf<String?>(null) }
    var dragAnchorX by remember(folder.id) { mutableFloatStateOf(0f) }
    var dragAnchorY by remember(folder.id) { mutableFloatStateOf(0f) }
    var dragOffsetX by remember(folder.id) { mutableFloatStateOf(0f) }
    var dragOffsetY by remember(folder.id) { mutableFloatStateOf(0f) }
    var listSuppressClicksUntilMs by remember(folder.id) { mutableLongStateOf(0L) }

    val latestEntries by rememberUpdatedState(entries)
    val latestFolders by rememberUpdatedState(allFolders)
    val latestOpenMenuKey by rememberUpdatedState(openMenuEntryKey)
    val latestResizingId by rememberUpdatedState(resizingWidgetId)

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
    ) {
        val totalWidthPx = with(density) { maxWidth.toPx() }
        val usableWidthPx = (totalWidthPx - padXPx * 2f).coerceAtLeast(100f)
        val halfWidthPx = ((usableWidthPx - gapPx) / 2f).coerceAtLeast(80f)
        val compactHeightPx = with(density) { 84.dp.toPx() }
        // Exact mathematical match: 2x2 height == two stacked 1x2 widgets + gapPx (perfect top/bottom alignment).
        val squareHeightPx = compactHeightPx * 2f + gapPx
        val wideHeightPx = with(density) { 144.dp.toPx() }
        val siteRowHeightPx = with(density) { 54.dp.toPx() }

        // Real 2-column 2D occupancy packer so two 1x2 widgets stack cleanly beside a 2x2 widget
        // with pixel-identical outer left/right/top/bottom alignment across every page.
        data class ListRect(val entry: HomeGridEntry, val left: Float, val top: Float, val width: Float, val height: Float)
        val rects = remember(entries, usableWidthPx, halfWidthPx, padXPx, padTopPx, gapPx, compactHeightPx, squareHeightPx, wideHeightPx, siteRowHeightPx) {
            val out = ArrayList<ListRect>(entries.size)
            val widgets = entries.filterIsInstance<HomeGridEntry.Widget>()
            val sites = entries.filterIsInstance<HomeGridEntry.Site>()

            val occupied = ArrayList<BooleanArray>()
            fun ensureRow(r: Int) {
                while (occupied.size <= r) occupied.add(BooleanArray(2))
            }
            fun fits(c: Int, r: Int, w: Int, h: Int): Boolean {
                if (c + w > 2) return false
                for (dr in 0 until h) {
                    ensureRow(r + dr)
                    for (dc in 0 until w) {
                        if (occupied[r + dr][c + dc]) return false
                    }
                }
                return true
            }
            fun mark(c: Int, r: Int, w: Int, h: Int) {
                for (dr in 0 until h) {
                    for (dc in 0 until w) occupied[r + dr][c + dc] = true
                }
            }

            var widgetRows = 0
            for (w in widgets) {
                val spanC = if (w.widget.size == HomeWidgetSize.WIDE) 2 else 1
                val spanR = if (w.widget.size == HomeWidgetSize.COMPACT) 1 else 2
                val pxW = if (spanC == 2) usableWidthPx else halfWidthPx
                val pxH = when (w.widget.size) {
                    HomeWidgetSize.COMPACT -> compactHeightPx
                    HomeWidgetSize.SQUARE -> squareHeightPx
                    HomeWidgetSize.WIDE -> wideHeightPx
                }
                var r = 0
                var placed = false
                while (!placed) {
                    for (c in 0..(2 - spanC)) {
                        if (fits(c, r, spanC, spanR)) {
                            mark(c, r, spanC, spanR)
                            val x = if (c == 0) padXPx else padXPx + halfWidthPx + gapPx
                            val y = padTopPx + r * (compactHeightPx + gapPx)
                            out.add(ListRect(w, x, y, pxW, pxH))
                            widgetRows = max(widgetRows, r + spanR)
                            placed = true
                            break
                        }
                    }
                    if (!placed) r++
                }
            }

            var y = if (widgetRows > 0) {
                // Use the actual maximum widget bottom so a 144.dp WIDE widget leaves crisp, uniform spacing.
                (out.maxOfOrNull { it.top + it.height } ?: padTopPx) + gapPx
            } else {
                padTopPx
            }
            for (s in sites) {
                out.add(ListRect(s, padXPx, y, usableWidthPx, siteRowHeightPx))
                y += siteRowHeightPx + gapPx
            }
            out
        }
        val latestRects by rememberUpdatedState(rects)
        val totalContentHeightDp = with(density) {
            val maxBottom = rects.maxOfOrNull { it.top + it.height } ?: padTopPx
            (maxBottom + 104.dp.toPx()).toDp()
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState, enabled = draggingKey == null && !isAnyDragging),
        ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(totalContentHeightDp)
                .pointerInput(folder.id, totalWidthPx) {
                    val touchSlop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        if (latestResizingId != null || latestOpenMenuKey != null) return@awaitEachGesture
                        val hit = latestRects.firstOrNull { r ->
                            down.position.x in r.left..(r.left + r.width) &&
                                down.position.y in r.top..(r.top + r.height)
                        } ?: return@awaitEachGesture
                        val entry = hit.entry
                        (entry as? HomeGridEntry.Site)?.let {
                            CohraEngine.preconnect(it.site.url)
                        }
                        val keyStr = entry.stableKey
                        val startPos = down.position
                        var holdTriggered = false
                        var movedBeforeHold = false
                        var draggingLocal = false
                        var activeEdgeSide = 0
                        var edgeTimerJob: Job? = null
                        var liveOwnerFolderId = folder.id
                        val swapCooldowns = HashMap<String, Long>()

                        val holdJob = scope.launch {
                            delay(CohraMotion.HOLD_GESTURE_DELAY_MS)
                            if (!movedBeforeHold && !draggingLocal) {
                                holdTriggered = true
                                listSuppressClicksUntilMs = SystemClock.elapsedRealtime() + 500L
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                if (entry is HomeGridEntry.Widget) onStartResize(entry.widget.id)
                                onOpenMenu(keyStr)
                            }
                        }

                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id }
                                    ?: event.changes.firstOrNull()
                                    ?: break
                                if (!change.pressed) {
                                    holdJob.cancel()
                                    edgeTimerJob?.cancel()
                                    if (holdTriggered && !draggingLocal) {
                                        listSuppressClicksUntilMs = SystemClock.elapsedRealtime() + 380L
                                    }
                                    break
                                }
                                val totalDx = change.position.x - startPos.x
                                val totalDy = change.position.y - startPos.y

                                if (!holdTriggered) {
                                    if (abs(totalDx) > touchSlop || abs(totalDy) > touchSlop) {
                                        movedBeforeHold = true
                                        holdJob.cancel()
                                        break
                                    }
                                } else if (!draggingLocal) {
                                    // Consume on Initial pass immediately after hold so verticalScroll NEVER scrolls before drag starts.
                                    if (abs(totalDx) > touchSlop || abs(totalDy) > touchSlop) {
                                        change.consume()
                                    }
                                    if (abs(totalDx) > holdToDragSlopPx || abs(totalDy) > holdToDragSlopPx) {
                                        // Force-close dropdown immediately on drag start (bypassing 400ms open guard).
                                        onForceDismissMenu()
                                        onExitResize()
                                        draggingLocal = true
                                        draggingKey = keyStr
                                        onDraggingChanged(true)
                                        dragAnchorX = hit.left
                                        dragAnchorY = hit.top
                                        dragOffsetX = totalDx
                                        dragOffsetY = totalDy
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        change.consume()
                                    }
                                } else {
                                    val delta = change.positionChange()
                                    // Consume on Initial pass so parent verticalScroll NEVER steals the drag.
                                    change.consume()
                                    dragOffsetX += delta.x
                                    dragOffsetY += delta.y

                                    val curFolders = latestFolders
                                    val curIdx = curFolders.indexOfFirst { it.id == liveOwnerFolderId }.coerceAtLeast(0)
                                    val livePrev = curFolders.getOrNull(curIdx - 1)
                                    val liveNext = curFolders.getOrNull(curIdx + 1)
                                    val fingerX = change.position.x
                                    val desiredEdge = when {
                                        fingerX <= edgeZonePx && livePrev != null -> -1
                                        fingerX >= totalWidthPx - edgeZonePx && liveNext != null -> 1
                                        else -> 0
                                    }
                                    if (desiredEdge != activeEdgeSide) {
                                        edgeTimerJob?.cancel()
                                        activeEdgeSide = desiredEdge
                                        onEdgeHover(
                                            desiredEdge,
                                            when (desiredEdge) {
                                                -1 -> livePrev?.name.orEmpty()
                                                1 -> liveNext?.name.orEmpty()
                                                else -> ""
                                            },
                                        )
                                        if (desiredEdge != 0) {
                                            val targetFolder = if (desiredEdge < 0) livePrev else liveNext
                                            if (targetFolder != null) {
                                                edgeTimerJob = scope.launch {
                                                    delay(420L)
                                                    val fromId = liveOwnerFolderId
                                                    liveOwnerFolderId = targetFolder.id
                                                    activeEdgeSide = 0
                                                    onEdgeHover(0, "")
                                                    swapCooldowns.clear()
                                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    onMoveEntryToFolder(fromId, keyStr, targetFolder.id)
                                                }
                                            }
                                        }
                                    }

                                    if (liveOwnerFolderId == folder.id) {
                                        val curRects = latestRects
                                        val draggedRect = curRects.firstOrNull { it.entry.stableKey == keyStr } ?: continue
                                        val centerX = dragAnchorX + dragOffsetX + draggedRect.width / 2f
                                        val centerY = dragAnchorY + dragOffsetY + draggedRect.height / 2f
                                        val nowMs = SystemClock.elapsedRealtime()
                                        val sameKindTarget = curRects
                                            .filter { it.entry.stableKey != keyStr && it.entry::class == draggedRect.entry::class }
                                            .filter { nowMs - (swapCooldowns[it.entry.stableKey] ?: 0L) > 160L }
                                            .firstOrNull { r ->
                                                centerX in r.left..(r.left + r.width) &&
                                                    centerY in r.top..(r.top + r.height)
                                            }
                                        if (sameKindTarget != null) {
                                            swapCooldowns[sameKindTarget.entry.stableKey] = nowMs
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onReorderEntries(folder.id, keyStr, sameKindTarget.entry.stableKey)
                                        }
                                    }
                                }
                            }
                        } finally {
                            holdJob.cancel()
                            edgeTimerJob?.cancel()
                            if (draggingLocal) {
                                draggingKey = null
                                dragOffsetX = 0f
                                dragOffsetY = 0f
                                onDraggingChanged(false)
                            }
                        }
                    }
                },
        ) {
            rects.forEach { rect ->
                val entry = rect.entry
                key(entry.stableKey) {
                    val itemKey = entry.stableKey
                    val isDragging = draggingKey == itemKey
                    val animatedOffsetState = animateIntOffsetAsState(
                        targetValue = IntOffset(rect.left.roundToInt(), rect.top.roundToInt()),
                        animationSpec = spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow),
                        label = "list_pos_$itemKey",
                    )
                    val itemWidthDp by animateDpAsState(
                        targetValue = with(density) { rect.width.toDp() },
                        animationSpec = spring(dampingRatio = 0.84f, stiffness = 360f),
                        label = "list_w_$itemKey",
                    )
                    val itemHeightDp by animateDpAsState(
                        targetValue = with(density) { rect.height.toDp() },
                        animationSpec = spring(dampingRatio = 0.84f, stiffness = 360f),
                        label = "list_h_$itemKey",
                    )
                    val liftScaleState = animateFloatAsState(
                        targetValue = if (isDragging) 1.035f else 1f,
                        animationSpec = CohraMotion.snappySpring(),
                        label = "list_scale_$itemKey",
                    )

                    Box(
                        modifier = Modifier
                            .offset {
                                if (isDragging) {
                                    IntOffset((dragAnchorX + dragOffsetX).roundToInt(), (dragAnchorY + dragOffsetY).roundToInt())
                                } else {
                                    animatedOffsetState.value
                                }
                            }
                            .width(itemWidthDp)
                            .height(itemHeightDp)
                            .zIndex(if (isDragging) 20f else if (openMenuEntryKey == itemKey) 15f else 0f)
                            .graphicsLayer {
                                val s = liftScaleState.value
                                scaleX = s
                                scaleY = s
                            },
                    ) {
                        when (entry) {
                            is HomeGridEntry.Widget -> {
                                HomeWidgetCard(
                                    widget = entry.widget,
                                    hasWallpaper = hasWallpaper,
                                    isDragging = isDragging,
                                    menuExpanded = openMenuEntryKey == itemKey,
                                    resizing = resizingWidgetId == entry.widget.id,
                                    onDismissMenu = {
                                        if (SystemClock.elapsedRealtime() - menuOpenedAtMs > 400L) {
                                            onDismissMenu()
                                            onExitResize()
                                        }
                                    },
                                    onResizeCommit = { sz ->
                                        onDismissMenu()
                                        onResizeWidget(entry.widget.id, sz)
                                    },
                                    onExitResize = onExitResize,
                                    onDelete = { onDeleteWidget(entry.widget.id) },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            is HomeGridEntry.Site -> {
                                val site = entry.site
                                val interaction = remember { MutableInteractionSource() }
                                val surface = if (hasWallpaper) {
                                    colors.bgCard.copy(alpha = if (isDarkTheme) 0.84f else 0.90f)
                                } else {
                                    colors.bgCard
                                }
                                Box(modifier = Modifier.fillMaxSize()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .cohraPress(interaction, targetScale = 0.98f)
                                            .shadow(
                                                elevation = if (isDragging) 12.dp else 0.dp,
                                                shape = rowShape,
                                                ambientColor = colors.shadowAmbient,
                                                spotColor = colors.shadowSpot,
                                            )
                                            .clip(rowShape)
                                            .background(surface)
                                            .border(
                                                width = if (isDragging) CohraMetrics.Hairline else CohraMetrics.HairlineThin,
                                                color = if (isDragging) colors.brand500 else colors.borderDefault.copy(alpha = 0.7f),
                                                shape = rowShape,
                                            )
                                            .clickable(
                                                interactionSource = interaction,
                                                indication = null,
                                                onClick = {
                                                    val now = SystemClock.elapsedRealtime()
                                                    if (resizingWidgetId != null) {
                                                        onExitResize()
                                                        return@clickable
                                                    }
                                                    if (!isDragging && openMenuEntryKey == null && draggingKey == null && now >= listSuppressClicksUntilMs) {
                                                        onSiteClick(site)
                                                    }
                                                },
                                            )
                                            .padding(horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        SiteFavicon(
                                            domainOrUrl = site.domain,
                                            fallbackLabel = site.name.firstOrNull()?.uppercase(),
                                            size = 28.dp,
                                            cornerRadius = 7.dp,
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            BasicText(
                                                text = site.name,
                                                style = CohraType.Label.copy(
                                                    color = colors.textDefault,
                                                    fontWeight = FontWeight.Medium,
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            BasicText(
                                                text = site.domain.removePrefix("www."),
                                                style = CohraType.Caption.copy(color = colors.textMuted),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        CohraIcon(
                                            imageVector = PixelIcons.MoreVertical,
                                            contentDescription = "Shortcut options",
                                            tint = colors.textMuted,
                                            modifier = Modifier
                                                .size(16.dp)
                                                .clickable { onOpenMenu(itemKey) },
                                        )
                                    }
                                    CohraDropdownMenu(
                                        expanded = openMenuEntryKey == itemKey,
                                        onDismissRequest = onDismissMenu,
                                    ) {
                                        CohraDropdownHeader(title = site.name, subtitle = site.domain.removePrefix("www."))
                                        CohraDropdownDivider()
                                        CohraDropdownItem(icon = PixelIcons.Plus, label = "Open in new tab", onClick = { onOpenInNewTab(site) })
                                        CohraDropdownItem(icon = PixelIcons.Tabs, label = "Open in background", onClick = { onOpenInBackground(site) })
                                        CohraDropdownItem(icon = PixelIcons.Copy, label = "Copy link", onClick = { onCopySiteLink(site) })
                                        CohraDropdownItem(icon = PixelIcons.Edit, label = "Edit shortcut", onClick = { onEditSite(site.id) })
                                        CohraDropdownDivider()
                                        CohraDropdownItem(icon = PixelIcons.Trash, label = "Remove", destructive = true, onClick = { onRemoveSite(site.id) })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun SpeedDialSquareTile(
    site: PinSite,
    tileWellSize: Dp,
    showTitle: Boolean,
    isDragging: Boolean,
    menuExpanded: Boolean,
    hasWallpaper: Boolean,
    isPhotoWallpaper: Boolean,
    isDarkTheme: Boolean,
    onClick: () -> Unit,
    onDismissMenu: () -> Unit,
    onOpenNewTab: () -> Unit,
    onOpenBackground: () -> Unit,
    onCopyLink: () -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Cohra.colors
    val interaction = remember { MutableInteractionSource() }
    val corner = (tileWellSize * 0.24f).coerceIn(11.dp, 18.dp)
    val faviconSize = (tileWellSize * 0.62f).coerceIn(28.dp, 46.dp)
    val tileShape = remember(corner) { RoundedCornerShape(corner) }

    val tileSurface = remember(site.domain, site.customColorArgb, colors.isLight, colors.bgCard, hasWallpaper) {
        val baseAccent = if (site.customColorArgb != null) {
            Color(site.customColorArgb)
        } else {
            val hues = floatArrayOf(14f, 204f, 152f, 260f, 38f, 326f)
            val hueIdx = abs(site.domain.hashCode()) % hues.size
            Color.hsv(
                hue = hues[hueIdx],
                saturation = if (colors.isLight) 0.36f else 0.32f,
                value = if (colors.isLight) 0.94f else 0.62f,
            )
        }
        val blended = lerp(
            colors.bgCard,
            baseAccent,
            if (site.customColorArgb != null) {
                if (colors.isLight) 0.16f else 0.26f
            } else {
                if (colors.isLight) 0.06f else 0.12f
            },
        )
        if (hasWallpaper) blended.copy(alpha = if (colors.isLight) 0.90f else 0.86f) else blended
    }

    val tileBorderColor = remember(
        isDragging,
        menuExpanded,
        site.customColorArgb,
        colors.brand500,
        colors.borderDefault,
        colors.borderDarker,
        colors.isLight,
        hasWallpaper,
    ) {
        when {
            isDragging -> colors.brand500
            menuExpanded -> colors.borderDarker
            site.customColorArgb != null -> Color(site.customColorArgb).copy(alpha = if (colors.isLight) 0.30f else 0.38f)
            hasWallpaper -> if (colors.isLight) Color.Black.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.12f)
            else -> colors.borderDefault
        }
    }

    val labelShadow = remember(isPhotoWallpaper, isDarkTheme) {
        if (isPhotoWallpaper) {
            Shadow(
                color = if (isDarkTheme) Color.Black.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.72f),
                offset = Offset(0f, 1f),
                blurRadius = 4f,
            )
        } else {
            null
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .cohraPress(interaction, targetScale = 0.94f)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    onClick = onClick,
                )
                .testTag("speed_dial_tile_${site.keyword}"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            // Exact width == colWidth so outer edges align pixel-identically with widgets!
            Box(
                modifier = Modifier
                    .size(tileWellSize)
                    .shadow(
                        elevation = if (isDragging) 14.dp else 1.5.dp,
                        shape = tileShape,
                        ambientColor = colors.shadowAmbient,
                        spotColor = colors.shadowSpot,
                    )
                    .clip(tileShape)
                    .background(tileSurface)
                    .border(
                        width = if (isDragging || menuExpanded) CohraMetrics.Hairline else CohraMetrics.HairlineThin,
                        color = tileBorderColor,
                        shape = tileShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                SiteFavicon(
                    domainOrUrl = site.domain,
                    fallbackLabel = site.name.firstOrNull()?.uppercase(),
                    size = faviconSize,
                    cornerRadius = (faviconSize * 0.25f).coerceIn(6.dp, 11.dp),
                )
            }

            if (showTitle) {
                BasicText(
                    text = site.name,
                    style = CohraType.Caption.copy(
                        color = if (hasWallpaper) colors.textDefault else colors.textSubtle,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        shadow = labelShadow,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        CohraDropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = onDismissMenu,
        ) {
            CohraDropdownHeader(
                title = site.name,
                subtitle = site.domain.removePrefix("www.").ifBlank { null },
            )
            CohraDropdownDivider()
            CohraDropdownItem(icon = PixelIcons.Plus, label = "Open in new tab", onClick = onOpenNewTab)
            CohraDropdownItem(icon = PixelIcons.Tabs, label = "Open in background", onClick = onOpenBackground)
            CohraDropdownItem(icon = PixelIcons.Copy, label = "Copy link", onClick = onCopyLink)
            CohraDropdownItem(icon = PixelIcons.Edit, label = "Edit shortcut", onClick = onEdit)
            CohraDropdownDivider()
            CohraDropdownItem(icon = PixelIcons.Trash, label = "Remove", destructive = true, onClick = onRemove)
        }
    }
}
