package com.soodoh.browse.ui.components.soodoh

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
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
import com.soodoh.browse.engine.FaviconCache
import com.soodoh.browse.state.HomeGridEntry
import com.soodoh.browse.state.HomeWidgetSize
import com.soodoh.browse.state.HomepageWallpaper
import com.soodoh.browse.state.PinSite
import com.soodoh.browse.state.SpeedDialFolder
import com.soodoh.browse.state.SpeedDialLayout
import com.soodoh.browse.ui.components.SiteFavicon
import com.soodoh.browse.ui.components.SoodohIcon
import com.soodoh.browse.ui.icons.PixelIcons
import com.soodoh.browse.ui.motion.SoodohMotion
import com.soodoh.browse.ui.motion.soodohPress
import com.soodoh.browse.ui.theme.Soodoh
import com.soodoh.browse.ui.theme.SoodohMetrics
import com.soodoh.browse.ui.theme.SoodohType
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
    onAddSiteClick: () -> Unit,
    onCancelEdit: () -> Unit,
    homepageWallpaper: HomepageWallpaper = HomepageWallpaper.NONE,
    wallpaperPhotoPath: String = "",
    isDarkTheme: Boolean = false,
    gridLayout: SpeedDialLayout = SpeedDialLayout.GRID,
    gridColumns: Int = 4,
    showTitles: Boolean = true,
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
    var menuOpenedAtMs by remember { mutableLongStateOf(0L) }
    var menuFingerStillDown by remember { mutableStateOf(false) }
    var menuReleasedAtMs by remember { mutableLongStateOf(0L) }
    var suppressClicksUntilMs by remember { mutableLongStateOf(0L) }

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
        when {
            openMenuEntryKey != null -> openMenuEntryKey = null
            resizingWidgetId != null -> resizingWidgetId = null
        }
    }

    val hasWallpaper = homepageWallpaper != HomepageWallpaper.NONE
    val isPhotoWallpaper = homepageWallpaper == HomepageWallpaper.PHOTO
    val safeCols = gridColumns.coerceIn(3, 5)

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
                    if (openMenuEntryKey != null && now - menuReleasedAtMs > 280L) {
                        openMenuEntryKey = null
                        suppressClicksUntilMs = now + 260L
                    } else if (openMenuEntryKey == null && resizingWidgetId != null) {
                        resizingWidgetId = null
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
            modifier = Modifier.fillMaxSize(),
        )

        HorizontalPager(
            state = pagerState,
            userScrollEnabled = resizingWidgetId == null,
            beyondViewportPageCount = 0,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 540.dp)
                .testTag("speed_dial_pager"),
        ) { pageIdx ->
            val folder = safeFolders[pageIdx]
            val entries = remember(folder.id, folder.sites, folder.widgets, folder.itemOrder) {
                folder.orderedEntries()
            }
            if (gridLayout == SpeedDialLayout.LIST) {
                CompactListHomepage(
                    folder = folder,
                    entries = entries,
                    hasWallpaper = hasWallpaper,
                    isDarkTheme = isDarkTheme,
                    openMenuEntryKey = openMenuEntryKey,
                    resizingWidgetId = resizingWidgetId,
                    menuOpenedAtMs = menuOpenedAtMs,
                    onOpenMenu = { key ->
                        menuOpenedAtMs = SystemClock.elapsedRealtime()
                        openMenuEntryKey = key
                    },
                    onDismissMenu = {
                        if (SystemClock.elapsedRealtime() - menuOpenedAtMs > 400L) {
                            openMenuEntryKey = null
                        }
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
                        else if (openMenuEntryKey == null) onSiteClick(site)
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
                val holdToDragSlopPx = with(density) { 28.dp.toPx() }
                val padXPx = with(density) { GRID_PAD_X.toPx() }
                val padTopPx = with(density) { GRID_PAD_TOP.toPx() }
                val rowGapPx = with(density) { GRID_ROW_GAP.toPx() }

                var draggingKey by remember(folder.id) { mutableStateOf<String?>(null) }
                var dragFingerOffsetX by remember(folder.id) { mutableFloatStateOf(0f) }
                var dragFingerOffsetY by remember(folder.id) { mutableFloatStateOf(0f) }
                var dragAnchorX by remember(folder.id) { mutableFloatStateOf(0f) }
                var dragAnchorY by remember(folder.id) { mutableFloatStateOf(0f) }

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState, enabled = draggingKey == null),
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
                            .fillMaxWidth()
                            .height(contentHeightDp)
                            .pointerInput(folder.id, colWidthPx, colGapPx, rowHeightPx, holdToDragSlopPx) {
                                val touchSlop = viewConfiguration.touchSlop
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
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

                                    var holdTriggered = false
                                    var movedBeforeHold = false
                                    var draggingLocal = false
                                    var lastSwappedKey: String? = null

                                    val holdJob: Job = scope.launch {
                                        delay(SoodohMotion.HOLD_GESTURE_DELAY_MS)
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
                                            val event = awaitPointerEvent()
                                            val change = event.changes.firstOrNull { it.id == down.id }
                                                ?: event.changes.firstOrNull()
                                                ?: break

                                            if (!change.pressed) {
                                                holdJob.cancel()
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
                                                // Deliberate slide (> 28.dp) switches from dropdown into smooth drag-reorder.
                                                if (abs(totalDx) > holdToDragSlopPx || abs(totalDy) > holdToDragSlopPx) {
                                                    menuFingerStillDown = false
                                                    openMenuEntryKey = null
                                                    resizingWidgetId = null
                                                    draggingLocal = true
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

                                                val draggedCell = currentLayout.items.firstOrNull { it.entry.stableKey == keyStr }
                                                    ?: continue
                                                val centerX = dragAnchorX + dragFingerOffsetX + itemWidthPx(draggedCell.colSpan) / 2f
                                                val centerY = dragAnchorY + dragFingerOffsetY + itemHeightPx(draggedCell.rowSpan) / 2f

                                                val draggedCenterX = itemLeftPx(draggedCell.col) + itemWidthPx(draggedCell.colSpan) / 2f
                                                val draggedCenterY = itemTopPx(draggedCell.row) + itemHeightPx(draggedCell.rowSpan) / 2f
                                                val dxSelf = centerX - draggedCenterX
                                                val dySelf = centerY - draggedCenterY
                                                val selfDistSq = dxSelf * dxSelf + dySelf * dySelf

                                                val target = currentLayout.items
                                                    .filter { it.entry.stableKey != keyStr && it.entry.stableKey != lastSwappedKey }
                                                    .mapNotNull { candidate ->
                                                        val cx = itemLeftPx(candidate.col) + itemWidthPx(candidate.colSpan) / 2f
                                                        val cy = itemTopPx(candidate.row) + itemHeightPx(candidate.rowSpan) / 2f
                                                        val dx = centerX - cx
                                                        val dy = centerY - cy
                                                        val distSq = dx * dx + dy * dy
                                                        val halfW = itemWidthPx(candidate.colSpan) * 0.56f
                                                        val halfH = itemHeightPx(candidate.rowSpan) * 0.56f
                                                        if (abs(dx) <= halfW && abs(dy) <= halfH && distSq < selfDistSq * 0.88f) {
                                                            candidate to distSq
                                                        } else {
                                                            null
                                                        }
                                                    }
                                                    .minByOrNull { it.second }
                                                    ?.first

                                                if (target != null) {
                                                    lastSwappedKey = target.entry.stableKey
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onReorderEntries(folder.id, keyStr, target.entry.stableKey)
                                                }
                                            }
                                        }
                                    } finally {
                                        holdJob.cancel()
                                        if (menuFingerStillDown) {
                                            menuFingerStillDown = false
                                            menuReleasedAtMs = SystemClock.elapsedRealtime()
                                        }
                                        if (draggingLocal) {
                                            draggingKey = null
                                            dragFingerOffsetX = 0f
                                            dragFingerOffsetY = 0f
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
                                val animatedOffset by animateIntOffsetAsState(
                                    targetValue = targetOffset,
                                    animationSpec = spring(
                                        dampingRatio = 0.86f,
                                        stiffness = Spring.StiffnessMediumLow,
                                    ),
                                    label = "grid_pos_$itemKey",
                                )
                                val effectiveOffset = if (isDragging) {
                                    IntOffset(
                                        x = (dragAnchorX + dragFingerOffsetX).roundToInt(),
                                        y = (dragAnchorY + dragFingerOffsetY).roundToInt(),
                                    )
                                } else {
                                    animatedOffset
                                }
                                val liftScale by animateFloatAsState(
                                    targetValue = if (isDragging) 1.05f else 1f,
                                    animationSpec = SoodohMotion.snappySpring(),
                                    label = "grid_scale_$itemKey",
                                )
                                val widthDp = with(density) { itemWidthPx(cell.colSpan).toDp() }
                                val heightDp = with(density) { itemHeightPx(cell.rowSpan).toDp() }

                                Box(
                                    modifier = Modifier
                                        .offset { effectiveOffset }
                                        .width(widthDp)
                                        .height(heightDp)
                                        .zIndex(if (isDragging) 20f else if (openMenuEntryKey == itemKey) 15f else 0f)
                                        .graphicsLayer {
                                            scaleX = liftScale
                                            scaleY = liftScale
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
                                                        suppressClicksUntilMs = now + 220L
                                                    }
                                                },
                                                onResizeCommit = { newSize ->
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
}

@Composable
private fun CompactListHomepage(
    folder: SpeedDialFolder,
    entries: List<HomeGridEntry>,
    hasWallpaper: Boolean,
    isDarkTheme: Boolean,
    openMenuEntryKey: String?,
    resizingWidgetId: String?,
    menuOpenedAtMs: Long,
    onOpenMenu: (String) -> Unit,
    onDismissMenu: () -> Unit,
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
    val colors = Soodoh.colors
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val widgets = remember(entries) { entries.filterIsInstance<HomeGridEntry.Widget>() }
    val sites = remember(entries) { entries.filterIsInstance<HomeGridEntry.Site>() }
    val rowShape = remember { RoundedCornerShape(14.dp) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        widgets.forEach { w ->
            val h = if (w.widget.size == HomeWidgetSize.COMPACT) 82.dp else 148.dp
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(h)
                    .pointerInput(w.stableKey) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            var held = false
                            val holdJob = scope.launch {
                                delay(SoodohMotion.HOLD_GESTURE_DELAY_MS)
                                held = true
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onStartResize(w.widget.id)
                                onOpenMenu(w.stableKey)
                            }
                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    if (event.changes.none { it.pressed } || held) break
                                }
                            } finally {
                                holdJob.cancel()
                            }
                        }
                    },
            ) {
                HomeWidgetCard(
                    widget = w.widget,
                    hasWallpaper = hasWallpaper,
                    isDragging = false,
                    menuExpanded = openMenuEntryKey == w.stableKey,
                    resizing = resizingWidgetId == w.widget.id,
                    onDismissMenu = {
                        if (SystemClock.elapsedRealtime() - menuOpenedAtMs > 400L) onDismissMenu()
                    },
                    onResizeCommit = { sz -> onResizeWidget(w.widget.id, sz) },
                    onExitResize = onExitResize,
                    onDelete = { onDeleteWidget(w.widget.id) },
                )
            }
        }

        sites.forEach { s ->
            val site = s.site
            val interaction = remember { MutableInteractionSource() }
            val surface = if (hasWallpaper) {
                colors.bgCard.copy(alpha = if (isDarkTheme) 0.84f else 0.90f)
            } else {
                colors.bgCard
            }
            Box {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .soodohPress(interaction, targetScale = 0.98f)
                        .clip(rowShape)
                        .background(surface)
                        .border(SoodohMetrics.HairlineThin, colors.borderDefault.copy(alpha = 0.7f), rowShape)
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            onClick = { onSiteClick(site) },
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
                            style = SoodohType.Label.copy(
                                color = colors.textDefault,
                                fontWeight = FontWeight.Medium,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        BasicText(
                            text = site.domain.removePrefix("www."),
                            style = SoodohType.Caption.copy(color = colors.textMuted),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    SoodohIcon(
                        imageVector = PixelIcons.MoreVertical,
                        contentDescription = "Shortcut options",
                        tint = colors.textMuted,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable { onOpenMenu(s.stableKey) },
                    )
                }
                if (SystemClock.elapsedRealtime() - menuOpenedAtMs >= 0L) {
                    SoodohDropdownMenu(
                        expanded = openMenuEntryKey == s.stableKey,
                        onDismissRequest = onDismissMenu,
                    ) {
                        SoodohDropdownHeader(title = site.name, subtitle = site.domain.removePrefix("www."))
                        SoodohDropdownDivider()
                        SoodohDropdownItem(icon = PixelIcons.Plus, label = "Open in new tab", onClick = { onOpenInNewTab(site) })
                        SoodohDropdownItem(icon = PixelIcons.Tabs, label = "Open in background", onClick = { onOpenInBackground(site) })
                        SoodohDropdownItem(icon = PixelIcons.Copy, label = "Copy link", onClick = { onCopySiteLink(site) })
                        SoodohDropdownItem(icon = PixelIcons.Edit, label = "Edit shortcut", onClick = { onEditSite(site.id) })
                        SoodohDropdownDivider()
                        SoodohDropdownItem(icon = PixelIcons.Trash, label = "Remove", destructive = true, onClick = { onRemoveSite(site.id) })
                    }
                }
            }
        }
        Spacer(Modifier.height(84.dp))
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
    val colors = Soodoh.colors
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
                .soodohPress(interaction, targetScale = 0.94f)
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
                        width = if (isDragging || menuExpanded) SoodohMetrics.Hairline else SoodohMetrics.HairlineThin,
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
                    style = SoodohType.Caption.copy(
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

        SoodohDropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = onDismissMenu,
        ) {
            SoodohDropdownHeader(
                title = site.name,
                subtitle = site.domain.removePrefix("www.").ifBlank { null },
            )
            SoodohDropdownDivider()
            SoodohDropdownItem(icon = PixelIcons.Plus, label = "Open in new tab", onClick = onOpenNewTab)
            SoodohDropdownItem(icon = PixelIcons.Tabs, label = "Open in background", onClick = onOpenBackground)
            SoodohDropdownItem(icon = PixelIcons.Copy, label = "Copy link", onClick = onCopyLink)
            SoodohDropdownItem(icon = PixelIcons.Edit, label = "Edit shortcut", onClick = onEdit)
            SoodohDropdownDivider()
            SoodohDropdownItem(icon = PixelIcons.Trash, label = "Remove", destructive = true, onClick = onRemove)
        }
    }
}
