package com.soodoh.browse.ui.components.soodoh

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.soodoh.browse.engine.FaviconCache
import com.soodoh.browse.state.PinSite
import com.soodoh.browse.state.SpeedDialFolder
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

private val TILE_BOX_SIZE = 56.dp
private val TILE_FAVICON_SIZE = 36.dp
private val TILE_CORNER_RADIUS = 14.dp
private val TILE_FAVICON_CORNER = 9.dp
private const val SPEED_DIAL_HOLD_DELAY_MS = 220L

/**
 * Refined 4-column Speed Dial homepage with compact square wells and large crisp favicons:
 *  - Preloads cached favicons from disk asynchronously so shortcuts appear instantly on restart.
 *  - Hold still pops an anchored [SoodohDropdownMenu] (matching `TopTabBar`) while your thumb
 *    is still down, with a click-suppression window so holding can never accidentally open the site.
 *  - Hold and drag past `14.dp` lifts the tile and smoothly reorders shortcuts.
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
    onReorderSites: (folderId: String, fromIndex: Int, toIndex: Int) -> Unit,
    onAddSiteClick: () -> Unit,
    onCancelEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Soodoh.colors
    val haptics = LocalHapticFeedback.current
    val safeFolders = remember(folders) {
        folders.ifEmpty { listOf(SpeedDialFolder("folder_home", "Home", emptyList())) }
    }
    val initialPage = activeFolderIndex.coerceIn(0, safeFolders.lastIndex)
    val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { safeFolders.size })
    var openMenuPinId by remember { mutableStateOf<String?>(null) }
    var suppressClicksUntilMs by remember { mutableLongStateOf(0L) }

    // Warm RAM LRU from persistent disk favicon cache off the main thread for instant cold start.
    LaunchedEffect(safeFolders) {
        val allDomains = safeFolders.flatMap { f -> f.sites.map { it.domain } }
        FaviconCache.warmUpDomains(allDomains)
    }

    LaunchedEffect(activeFolderIndex, safeFolders.size) {
        val target = activeFolderIndex.coerceIn(0, safeFolders.lastIndex)
        if (pagerState.currentPage != target) {
            openMenuPinId = null
            pagerState.animateScrollToPage(target)
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect { page ->
                openMenuPinId = null
                onFolderIndexChanged(page)
            }
    }

    LaunchedEffect(safeFolders) {
        val id = openMenuPinId
        if (id != null && safeFolders.none { f -> f.sites.any { it.id == id } }) {
            openMenuPinId = null
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgSubtle)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    if (openMenuPinId != null) {
                        openMenuPinId = null
                        suppressClicksUntilMs = SystemClock.elapsedRealtime() + 260L
                    }
                    if (editingPinId != null) onCancelEdit()
                },
            )
            .testTag("speed_dial_homepage"),
        contentAlignment = Alignment.TopCenter,
    ) {
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 0,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 520.dp)
                .testTag("speed_dial_pager"),
        ) { pageIdx ->
            val folder = safeFolders[pageIdx]
            val gridState = rememberLazyGridState()
            val currentSites by rememberUpdatedState(folder.sites)
            val scope = rememberCoroutineScope()
            val dragSlopPx = with(LocalDensity.current) { 14.dp.toPx() }
            var draggingKey by remember(folder.id) { mutableStateOf<String?>(null) }
            var dragOffsetX by remember(folder.id) { mutableFloatStateOf(0f) }
            var dragOffsetY by remember(folder.id) { mutableFloatStateOf(0f) }

            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(4),
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(folder.id, dragSlopPx) {
                        val touchSlop = viewConfiguration.touchSlop
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (openMenuPinId != null) return@awaitEachGesture
                            val startPos = down.position
                            val hit = gridState.layoutInfo.visibleItemsInfo.firstOrNull { info ->
                                startPos.x >= info.offset.x &&
                                    startPos.x <= info.offset.x + info.size.width &&
                                    startPos.y >= info.offset.y &&
                                    startPos.y <= info.offset.y + info.size.height
                            } ?: return@awaitEachGesture
                            val keyStr = hit.key as? String ?: return@awaitEachGesture
                            if (keyStr.endsWith("_add")) return@awaitEachGesture
                            val hitPinId = currentSites.getOrNull(hit.index)?.id ?: return@awaitEachGesture

                            var holdTriggered = false
                            var movedBeforeHold = false
                            var draggingLocal = false
                            var localDx = 0f
                            var localDy = 0f

                            val holdJob: Job = scope.launch {
                                delay(SPEED_DIAL_HOLD_DELAY_MS)
                                if (!movedBeforeHold && !draggingLocal) {
                                    holdTriggered = true
                                    suppressClicksUntilMs = SystemClock.elapsedRealtime() + 650L
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    openMenuPinId = hitPinId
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
                                        if (holdTriggered) {
                                            suppressClicksUntilMs = SystemClock.elapsedRealtime() + 450L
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
                                        if (abs(totalDx) > dragSlopPx || abs(totalDy) > dragSlopPx) {
                                            // Transition smoothly from dropdown hold to drag-reorder
                                            openMenuPinId = null
                                            draggingLocal = true
                                            draggingKey = keyStr
                                            localDx = totalDx
                                            localDy = totalDy
                                            dragOffsetX = localDx
                                            dragOffsetY = localDy
                                            suppressClicksUntilMs = SystemClock.elapsedRealtime() + 600L
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            change.consume()
                                        } else {
                                            change.consume()
                                        }
                                    } else {
                                        val delta = change.positionChange()
                                        change.consume()
                                        suppressClicksUntilMs = SystemClock.elapsedRealtime() + 450L
                                        localDx += delta.x
                                        localDy += delta.y
                                        dragOffsetX = localDx
                                        dragOffsetY = localDy

                                        val fromItem = gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == keyStr }
                                            ?: continue
                                        val centerX = fromItem.offset.x + fromItem.size.width / 2f + localDx
                                        val centerY = fromItem.offset.y + fromItem.size.height / 2f + localDy

                                        val targetItem = gridState.layoutInfo.visibleItemsInfo.firstOrNull { candidate ->
                                            val cKey = candidate.key as? String
                                            cKey != null &&
                                                cKey != keyStr &&
                                                !cKey.endsWith("_add") &&
                                                centerX >= candidate.offset.x &&
                                                centerX <= candidate.offset.x + candidate.size.width &&
                                                centerY >= candidate.offset.y &&
                                                centerY <= candidate.offset.y + candidate.size.height
                                        }

                                        if (targetItem != null) {
                                            val fromIdx = fromItem.index
                                            val toIdx = targetItem.index
                                            if (fromIdx in currentSites.indices && toIdx in currentSites.indices) {
                                                localDx -= (targetItem.offset.x - fromItem.offset.x)
                                                localDy -= (targetItem.offset.y - fromItem.offset.y)
                                                dragOffsetX = localDx
                                                dragOffsetY = localDy
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onReorderSites(folder.id, fromIdx, toIdx)
                                            }
                                        }
                                    }
                                }
                            } finally {
                                holdJob.cancel()
                                if (draggingLocal) {
                                    draggingKey = null
                                    dragOffsetX = 0f
                                    dragOffsetY = 0f
                                }
                            }
                        }
                    },
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    top = 24.dp,
                    bottom = 136.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(
                    items = folder.sites,
                    key = { _, site -> "${folder.id}_${site.id}" },
                ) { _, site ->
                    val itemKey = "${folder.id}_${site.id}"
                    val isDragging = draggingKey == itemKey
                    val liftScale by animateFloatAsState(
                        targetValue = if (isDragging) 1.09f else 1f,
                        animationSpec = SoodohMotion.snappySpring(),
                        label = "tile_lift_scale",
                    )

                    SpeedDialSquareTile(
                        site = site,
                        isDragging = isDragging,
                        menuExpanded = openMenuPinId == site.id,
                        onClick = {
                            val now = SystemClock.elapsedRealtime()
                            if (openMenuPinId == null && draggingKey == null && now >= suppressClicksUntilMs) {
                                onSiteClick(site)
                            }
                        },
                        onDismissMenu = {
                            openMenuPinId = null
                            suppressClicksUntilMs = SystemClock.elapsedRealtime() + 260L
                        },
                        onOpenNewTab = {
                            openMenuPinId = null
                            suppressClicksUntilMs = SystemClock.elapsedRealtime() + 260L
                            onOpenInNewTab(site)
                        },
                        onOpenBackground = {
                            openMenuPinId = null
                            suppressClicksUntilMs = SystemClock.elapsedRealtime() + 260L
                            onOpenInBackground(site)
                        },
                        onCopyLink = {
                            openMenuPinId = null
                            suppressClicksUntilMs = SystemClock.elapsedRealtime() + 260L
                            onCopySiteLink(site)
                        },
                        onEdit = {
                            openMenuPinId = null
                            suppressClicksUntilMs = SystemClock.elapsedRealtime() + 260L
                            onEditSite(site.id)
                        },
                        onRemove = {
                            openMenuPinId = null
                            suppressClicksUntilMs = SystemClock.elapsedRealtime() + 260L
                            onRemoveSite(folder.id, site.id)
                        },
                        modifier = Modifier
                            .zIndex(if (isDragging) 10f else 0f)
                            .then(
                                if (isDragging) Modifier else Modifier.animateItem(
                                    placementSpec = SoodohMotion.snappySpring(),
                                ),
                            )
                            .graphicsLayer {
                                scaleX = liftScale
                                scaleY = liftScale
                                if (isDragging) {
                                    translationX = dragOffsetX
                                    translationY = dragOffsetY
                                }
                            },
                    )
                }

            }
        }

        // Minimal floating [ + Add ] pill docked cleanly right above the bottom bar.
        AddSpeedDialPill(
            onClick = {
                if (openMenuPinId == null && SystemClock.elapsedRealtime() >= suppressClicksUntilMs) {
                    onAddSiteClick()
                }
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 72.dp),
        )
    }
}

@Composable
private fun SpeedDialSquareTile(
    site: PinSite,
    isDragging: Boolean,
    menuExpanded: Boolean,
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
    val tileShape = remember { RoundedCornerShape(TILE_CORNER_RADIUS) }

    val tileSurface = remember(site.domain, site.customColorArgb, colors.isLight, colors.bgCard) {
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
        lerp(
            colors.bgCard,
            baseAccent,
            if (site.customColorArgb != null) {
                if (colors.isLight) 0.16f else 0.26f
            } else {
                if (colors.isLight) 0.06f else 0.12f
            },
        )
    }

    val tileBorderColor = remember(
        isDragging,
        menuExpanded,
        site.customColorArgb,
        colors.brand500,
        colors.borderDefault,
        colors.borderDarker,
        colors.isLight,
    ) {
        when {
            isDragging -> colors.brand500
            menuExpanded -> colors.borderDarker
            site.customColorArgb != null -> Color(site.customColorArgb).copy(alpha = if (colors.isLight) 0.30f else 0.38f)
            else -> colors.borderDefault
        }
    }

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .soodohPress(interaction, targetScale = 0.94f)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    onClick = onClick,
                )
                .testTag("speed_dial_tile_${site.keyword}"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(TILE_BOX_SIZE)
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
                    size = TILE_FAVICON_SIZE,
                    cornerRadius = TILE_FAVICON_CORNER,
                )
            }

            BasicText(
                text = site.name,
                style = SoodohType.Caption.copy(
                    color = colors.textSubtle,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // Anchored popup DropdownMenu matching TopTabBar's exact style & bloom
        SoodohDropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = onDismissMenu,
        ) {
            SoodohDropdownHeader(
                title = site.name,
                subtitle = site.domain.removePrefix("www.").ifBlank { null },
            )
            SoodohDropdownDivider()
            SoodohDropdownItem(
                icon = PixelIcons.Plus,
                label = "Open in new tab",
                onClick = onOpenNewTab,
            )
            SoodohDropdownItem(
                icon = PixelIcons.Tabs,
                label = "Open in background",
                onClick = onOpenBackground,
            )
            SoodohDropdownItem(
                icon = PixelIcons.Copy,
                label = "Copy link",
                onClick = onCopyLink,
            )
            SoodohDropdownItem(
                icon = PixelIcons.Edit,
                label = "Edit shortcut",
                onClick = onEdit,
            )
            SoodohDropdownDivider()
            SoodohDropdownItem(
                icon = PixelIcons.Trash,
                label = "Remove",
                destructive = true,
                onClick = onRemove,
            )
        }
    }
}

@Composable
private fun AddSpeedDialPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Soodoh.colors
    val interaction = remember { MutableInteractionSource() }

    Row(
        modifier = modifier
            .height(34.dp)
            .soodohPress(interaction, targetScale = 0.94f)
            .shadow(
                elevation = 3.dp,
                shape = CircleShape,
                ambientColor = colors.shadowAmbient,
                spotColor = colors.shadowSpot,
            )
            .clip(CircleShape)
            .background(colors.bgCard)
            .border(SoodohMetrics.Hairline, colors.borderDefault, CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp)
            .testTag("speed_dial_add_tile"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SoodohIcon(
            imageVector = PixelIcons.Plus,
            contentDescription = null,
            tint = colors.textSubtle,
            modifier = Modifier.size(12.dp),
        )
        BasicText(
            text = "Add",
            style = SoodohType.Label.copy(
                color = colors.textDefault,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
        )
    }
}
