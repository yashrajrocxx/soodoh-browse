package com.soodoh.browse.ui.components.soodoh

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.soodoh.browse.ui.components.SoodohIcon
import com.soodoh.browse.ui.icons.PixelIcons
import com.soodoh.browse.ui.motion.SoodohMotion
import com.soodoh.browse.ui.theme.Soodoh
import com.soodoh.browse.ui.theme.SoodohMetrics
import com.soodoh.browse.ui.theme.SoodohType
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

@Immutable
data class FolderRowModel(
    val id: String,
    val name: String,
    val itemCount: Int,
    val itemLabelSingular: String,
    val itemLabelPlural: String,
    val isActive: Boolean = false,
) {
    val countLabel: String
        get() = if (itemCount == 1) "1 $itemLabelSingular" else "$itemCount $itemLabelPlural"
}

/**
 * Shared header for collection sheets (Bookmarks, Speeddials, History, Downloads, Archive).
 * Supports an optional top-left back button when drilled into a folder.
 */
@Composable
fun CollectionSheetHeader(
    title: String,
    count: Int?,
    actionLabel: String?,
    onAction: (() -> Unit)?,
    onDismiss: () -> Unit,
    onBack: (() -> Unit)? = null,
    isDestructiveAction: Boolean = false,
    isStrongDestructive: Boolean = false,
    actionIcon: ImageVector? = null,
    actionContentDescription: String? = null,
    actionMenu: (@Composable () -> Unit)? = null,
) {
    val colors = Soodoh.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = if (onBack != null) 2.dp else 8.dp, end = 2.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            TactileIconButton(
                icon = PixelIcons.ArrowLeft,
                contentDescription = "Back to folders",
                variant = TactileButtonVariant.Ghost,
                onClick = onBack,
                iconSize = 16.dp,
                visualSize = 32.dp,
            )
            Spacer(Modifier.width(2.dp))
        }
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
                modifier = Modifier.weight(1f, fill = false),
            )
            if (count != null && count > 0) {
                BasicText(
                    text = "$count",
                    style = SoodohType.Tabular.copy(color = colors.textMuted),
                )
            }
        }
        if (onAction != null && (actionIcon != null || actionLabel != null)) {
            Box {
                if (actionIcon != null && actionLabel == null) {
                    TactileIconButton(
                        icon = actionIcon,
                        contentDescription = actionContentDescription ?: "Add",
                        variant = TactileButtonVariant.Soft,
                        onClick = onAction,
                        iconSize = 15.dp,
                        visualSize = 30.dp,
                    )
                } else if (actionLabel != null) {
                    AnimatedContent(
                        targetState = actionLabel to isStrongDestructive,
                        transitionSpec = { fadeIn(tween(110)) togetherWith fadeOut(tween(90)) },
                        label = "collection_hdr_action",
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
                actionMenu?.invoke()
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

/**
 * Shared 1-tap card for saving the currently open website into a folder or root.
 */
@Composable
fun QuickAddCurrentPageRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Soodoh.colors
    val pillShape = remember { RoundedCornerShape(12.dp) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(pillShape)
            .background(colors.bgCard)
            .border(SoodohMetrics.HairlineThin, colors.borderDefault, pillShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(colors.bgInputSoft),
            contentAlignment = Alignment.Center,
        ) {
            SoodohIcon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.textDefault,
                modifier = Modifier.size(14.dp),
            )
        }
        BasicText(
            text = label,
            style = SoodohType.Label.copy(color = colors.textDefault, fontWeight = FontWeight.Medium),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        SoodohIcon(
            imageVector = PixelIcons.Plus,
            contentDescription = null,
            tint = colors.textSubtle,
            modifier = Modifier.size(14.dp),
        )
    }
}

/**
 * Shared inline row for creating a new folder. Matches SoodohInputField height cleanly.
 */
@Composable
fun FolderCreateRow(
    placeholder: String,
    onCreate: (String) -> Unit,
    modifier: Modifier = Modifier,
    buttonLabel: String = "Add",
) {
    var text by remember { mutableStateOf("") }
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SoodohInputField(
            value = text,
            placeholder = placeholder,
            onValueChange = { text = it },
            imeAction = ImeAction.Done,
            modifier = Modifier.weight(1f),
            onImeAction = {
                if (text.isNotBlank()) {
                    onCreate(text.trim())
                    text = ""
                }
            },
        )
        TactileLabelButton(
            label = buttonLabel,
            leadingIcon = PixelIcons.FolderPlus,
            variant = TactileButtonVariant.Primary,
            size = TactileButtonSize.Default,
            enabled = text.isNotBlank(),
            onClick = {
                onCreate(text.trim())
                text = ""
            },
        )
    }
}

/**
 * Compact 32.dp icon touch target for inline row actions without wasting horizontal space.
 */
@Composable
fun RowActionIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    size: Dp = 32.dp,
    iconSize: Dp = 14.dp,
) {
    val colors = Soodoh.colors
    val shape = remember { RoundedCornerShape(8.dp) }
    Box(
        modifier = Modifier
            .size(size)
            .clip(shape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        SoodohIcon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) colors.textSubtle else colors.textMuted.copy(alpha = 0.35f),
            modifier = Modifier.size(iconSize),
        )
    }
}

/**
 * Shared drag-and-drop reorderable folder list used identically by Bookmarks and Speeddials.
 *  - Hold any folder card briefly (~190 ms) and drag up or down to reorder smoothly.
 *  - Zero up/down chevron icons; subtle lift scale, shadow, and haptic tick on swap.
 *  - Tap opens the folder; inline Rename and inline Delete confirm stay right on the card.
 */
@Composable
fun ReorderableFolderList(
    folders: List<FolderRowModel>,
    canDeleteLast: Boolean,
    onOpenFolder: (FolderRowModel) -> Unit,
    onRenameFolder: (folderId: String, newName: String) -> Unit,
    onDeleteFolder: (folderId: String) -> Unit,
    onMoveFolder: (fromIndex: Int, toIndex: Int) -> Unit,
    modifier: Modifier = Modifier,
    maxHeight: Dp = 320.dp,
) {
    val colors = Soodoh.colors
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val currentFolders by rememberUpdatedState(folders)

    var renamingId by remember { mutableStateOf<String?>(null) }
    var renameText by remember { mutableStateOf("") }
    var confirmDeleteId by remember { mutableStateOf<String?>(null) }
    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight)
            .pointerInput(renamingId) {
                if (renamingId != null) return@pointerInput
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val startY = down.position.y
                    val hit = listState.layoutInfo.visibleItemsInfo.firstOrNull { info ->
                        startY >= info.offset && startY <= info.offset + info.size
                    } ?: return@awaitEachGesture
                    val hitId = hit.key as? String ?: return@awaitEachGesture
                    if (currentFolders.size <= 1) return@awaitEachGesture

                    var holdFired = false
                    var movedEarly = false
                    var localOffsetY = 0f

                    val holdJob: Job = scope.launch {
                        delay(SoodohMotion.HOLD_GESTURE_DELAY_MS)
                        if (!movedEarly) {
                            holdFired = true
                            confirmDeleteId = null
                            draggingId = hitId
                            localOffsetY = 0f
                            dragOffsetY = 0f
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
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
                                break
                            }
                            if (!holdFired) {
                                if (abs(change.position.y - startY) > touchSlop) {
                                    movedEarly = true
                                    holdJob.cancel()
                                    break
                                }
                            } else {
                                val dy = change.positionChange().y
                                change.consume()
                                localOffsetY += dy
                                dragOffsetY = localOffsetY

                                val fromItem = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == hitId }
                                    ?: continue
                                val centerY = fromItem.offset + fromItem.size / 2f + localOffsetY
                                val targetItem = listState.layoutInfo.visibleItemsInfo.firstOrNull { cand ->
                                    cand.key != hitId && centerY >= cand.offset && centerY <= cand.offset + cand.size
                                }
                                if (targetItem != null) {
                                    val fromIdx = currentFolders.indexOfFirst { it.id == hitId }
                                    val toIdx = currentFolders.indexOfFirst { it.id == targetItem.key }
                                    if (fromIdx != -1 && toIdx != -1 && fromIdx != toIdx) {
                                        localOffsetY -= (targetItem.offset - fromItem.offset)
                                        dragOffsetY = localOffsetY
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onMoveFolder(fromIdx, toIdx)
                                    }
                                }
                            }
                        }
                    } finally {
                        holdJob.cancel()
                        if (draggingId == hitId) {
                            draggingId = null
                            dragOffsetY = 0f
                        }
                    }
                }
            },
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        itemsIndexed(folders, key = { _, f -> f.id }, contentType = { _, _ -> "folder_row" }) { _, folder ->
            val isDragging = draggingId == folder.id
            val isRenaming = renamingId == folder.id
            val isConfirmDel = confirmDeleteId == folder.id
            val canDelete = canDeleteLast || folders.size > 1
            val liftScaleState = animateFloatAsState(
                targetValue = if (isDragging) 1.03f else 1f,
                animationSpec = SoodohMotion.snappySpring(),
                label = "folder_drag_scale",
            )
            val rowShape = remember { RoundedCornerShape(11.dp) }

            Column(
                modifier = Modifier
                    .zIndex(if (isDragging) 10f else 0f)
                    .then(
                        if (isDragging) Modifier else Modifier.animateItem(
                            fadeInSpec = SoodohMotion.snappySpring(),
                            fadeOutSpec = tween(140),
                            placementSpec = SoodohMotion.snappySpring(),
                        ),
                    )
                    .graphicsLayer {
                        val s = liftScaleState.value
                        scaleX = s
                        scaleY = s
                        if (isDragging) translationY = dragOffsetY
                    }
                    .then(
                        if (isDragging) {
                            Modifier.shadow(10.dp, rowShape, ambientColor = colors.shadowAmbient, spotColor = colors.shadowSpot)
                        } else {
                            Modifier
                        },
                    )
                    .fillMaxWidth()
                    .clip(rowShape)
                    .background(if (isDragging) colors.bgCard else colors.bgCard.copy(alpha = 0.72f))
                    .border(
                        width = if (isDragging) SoodohMetrics.Hairline else SoodohMetrics.HairlineThin,
                        color = if (isDragging) colors.borderDarker else colors.borderDefault,
                        shape = rowShape,
                    )
                    .clickable(enabled = !isRenaming && !isDragging) {
                        confirmDeleteId = null
                        onOpenFolder(folder)
                    }
                    .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            ) {
                if (isRenaming) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SoodohInputField(
                            value = renameText,
                            placeholder = "Folder name",
                            onValueChange = { renameText = it },
                            imeAction = ImeAction.Done,
                            modifier = Modifier.weight(1f),
                            onImeAction = {
                                if (renameText.isNotBlank()) {
                                    onRenameFolder(folder.id, renameText.trim())
                                    renamingId = null
                                }
                            },
                        )
                        TactileLabelButton(
                            label = "Save",
                            variant = TactileButtonVariant.Primary,
                            size = TactileButtonSize.Compact,
                            enabled = renameText.isNotBlank(),
                            onClick = {
                                onRenameFolder(folder.id, renameText.trim())
                                renamingId = null
                            },
                        )
                        RowActionIconButton(
                            icon = PixelIcons.Close,
                            contentDescription = "Cancel rename",
                            onClick = { renamingId = null },
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(colors.bgInputSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            SoodohIcon(
                                imageVector = PixelIcons.Folder,
                                contentDescription = null,
                                tint = if (folder.isActive) colors.textDefault else colors.textSubtle,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            BasicText(
                                text = folder.name,
                                style = SoodohType.Title.copy(
                                    color = colors.textDefault,
                                    fontWeight = if (folder.isActive) FontWeight.SemiBold else FontWeight.Medium,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            BasicText(
                                text = if (folder.isActive) "${folder.countLabel} · Current" else folder.countLabel,
                                style = SoodohType.Caption.copy(color = colors.textMuted, fontSize = 11.sp),
                                maxLines = 1,
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            RowActionIconButton(
                                icon = PixelIcons.Edit,
                                contentDescription = "Rename folder",
                                onClick = {
                                    confirmDeleteId = null
                                    renamingId = folder.id
                                    renameText = folder.name
                                },
                            )
                            if (canDelete) {
                                if (isConfirmDel) {
                                    TactileLabelButton(
                                        label = "Delete",
                                        variant = TactileButtonVariant.Danger,
                                        size = TactileButtonSize.Compact,
                                        onClick = {
                                            confirmDeleteId = null
                                            onDeleteFolder(folder.id)
                                        },
                                    )
                                } else {
                                    RowActionIconButton(
                                        icon = PixelIcons.Trash,
                                        contentDescription = "Delete folder",
                                        onClick = { confirmDeleteId = folder.id },
                                    )
                                }
                            }
                            SoodohIcon(
                                imageVector = PixelIcons.ChevronRight,
                                contentDescription = null,
                                tint = colors.textMuted.copy(alpha = 0.65f),
                                modifier = Modifier
                                    .padding(start = 2.dp, end = 4.dp)
                                    .size(13.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
