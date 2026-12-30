package com.soodoh.browse.ui.components.soodoh

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.soodoh.browse.ui.components.SoodohIcon
import com.soodoh.browse.ui.motion.SoodohMotion
import com.soodoh.browse.ui.theme.Soodoh
import com.soodoh.browse.ui.theme.SoodohMetrics
import com.soodoh.browse.ui.theme.SoodohRadii
import com.soodoh.browse.ui.theme.SoodohType
import kotlinx.coroutines.launch

/**
 * Swipe-dismissable bottom sheet using APPLE_SHEET_EASE and dimmed backdrop.
 */
@Composable
fun SoodohBottomSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    scrollable: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = Soodoh.colors
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 72.dp.toPx() }
    val flingDismissVelocityPx = with(density) { 520.dp.toPx() }
    val scope = rememberCoroutineScope()
    val dragOffsetY = remember { Animatable(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var rawDragY by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(visible) {
        if (visible) {
            isDragging = false
            rawDragY = 0f
            dragOffsetY.snapTo(0f)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = SoodohMotion.BackdropEnter,
            exit = SoodohMotion.BackdropExit,
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.backdropScrim)
                    .then(
                        // Disable scrim touch interception immediately once visible=false so instant reopen never gets swallowed.
                        if (visible) {
                            Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onDismiss,
                            )
                        } else {
                            Modifier
                        },
                    ),
            )
        }

        AnimatedVisibility(
            visible = visible,
            enter = SoodohMotion.SheetEnter,
            exit = SoodohMotion.SheetExit,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
        ) {
            val shape = remember {
                RoundedCornerShape(
                    topStart = SoodohRadii.SheetTop,
                    topEnd = SoodohRadii.SheetTop,
                    bottomStart = 0.dp,
                    bottomEnd = 0.dp,
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { translationY = if (isDragging) rawDragY else dragOffsetY.value }
                    .shadow(
                        elevation = 16.dp,
                        shape = shape,
                        ambientColor = colors.shadowAmbient,
                        spotColor = colors.shadowSpot,
                    )
                    .clip(shape)
                    .background(colors.bgMenu)
                    .border(SoodohMetrics.Hairline, colors.borderDefault, shape)
                    .navigationBarsPadding()
                    .padding(top = 8.dp, bottom = 14.dp, start = 12.dp, end = 12.dp)
                    .testTag("soodoh_bottom_sheet"),
            ) {
                // Direct 1:1 draw-phase vertical drag (no coroutine launch per MOVE event, zero jitter).
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(visible) {
                            if (!visible) return@pointerInput
                            val vt = VelocityTracker()
                            detectVerticalDragGestures(
                                onDragStart = {
                                    vt.resetTracking()
                                    rawDragY = dragOffsetY.value
                                    isDragging = true
                                },
                                onDragEnd = {
                                    val y = rawDragY
                                    val vy = vt.calculateVelocity().y
                                    val shouldDismiss = y > dismissThresholdPx || (vy > flingDismissVelocityPx && y > 16f)
                                    scope.launch {
                                        dragOffsetY.snapTo(y)
                                        isDragging = false
                                        if (shouldDismiss) {
                                            // Keep dragOffsetY at release position so SheetExit slides smoothly without snap-back.
                                            onDismiss()
                                        } else {
                                            dragOffsetY.animateTo(0f, SoodohMotion.snappySpring())
                                        }
                                    }
                                },
                                onDragCancel = {
                                    val y = rawDragY
                                    scope.launch {
                                        dragOffsetY.snapTo(y)
                                        isDragging = false
                                        dragOffsetY.animateTo(0f, SoodohMotion.snappySpring())
                                    }
                                },
                                onVerticalDrag = { change, amt ->
                                    if (amt > 0f || rawDragY > 0f) {
                                        change.consume()
                                        vt.addPosition(change.uptimeMillis, change.position)
                                        rawDragY = (rawDragY + amt).coerceAtLeast(0f)
                                    }
                                },
                            )
                        }
                        .padding(top = 2.dp, bottom = 8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(36.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(colors.borderDarker),
                    )
                    if (title != null) {
                        Spacer(Modifier.height(10.dp))
                        BasicText(
                            text = title,
                            style = SoodohType.Title.copy(
                                color = colors.textSubtle,
                                fontWeight = FontWeight.Medium,
                            ),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
                if (scrollable) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 520.dp)
                            .verticalScroll(rememberScrollState()),
                        content = content,
                    )
                } else {
                    content()
                }
            }
        }
    }
}

/**
 * Sheet row built with PixelIcons glyph + label using TactileButton feel.
 */
@Composable
fun SoodohSheetRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailingText: String? = null,
    destructive: Boolean = false,
) {
    val colors = Soodoh.colors
    val fg = if (destructive) colors.danger else colors.textDefault
    TactileButton(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                contentDescription = if (trailingText != null) "$label, $trailingText" else label
            },
        variant = TactileButtonVariant.Ghost,
        size = TactileButtonSize.Large,
        horizontalPadding = 10.dp,
    ) { _ ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 42.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SoodohIcon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(18.dp),
            )
            BasicText(
                text = label,
                style = SoodohType.Body.copy(
                    color = fg,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (trailingText != null) {
                BasicText(
                    text = trailingText,
                    style = SoodohType.Subtitle.copy(color = colors.textMuted),
                    maxLines = 1,
                )
            }
        }
    }
}
