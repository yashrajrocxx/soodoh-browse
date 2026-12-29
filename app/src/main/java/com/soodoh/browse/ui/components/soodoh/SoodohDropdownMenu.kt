package com.soodoh.browse.ui.components.soodoh

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.soodoh.browse.ui.components.SoodohIcon
import com.soodoh.browse.ui.motion.SoodohMotion
import com.soodoh.browse.ui.theme.Soodoh
import com.soodoh.browse.ui.theme.SoodohMetrics
import com.soodoh.browse.ui.theme.SoodohRadii
import com.soodoh.browse.ui.theme.SoodohType

/**
 * Anchored popup menu with dynamic origin bloom:
 *  - Dynamically anchors directly beneath (or flips cleanly above) the trigger control.
 *  - Computes its scale `TransformOrigin` from the actual anchor corner relative to the popup
 *    so right-edge Speed Dial tiles and tabs bloom naturally from the top-right corner.
 *  - Crisp spring bloom (`0.88f -> 1.0f`) + subtle fade + hairline rim + soft elevation shadow.
 */
@Composable
fun SoodohDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 212.dp,
    offsetY: Dp = 6.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val transitionState = remember { MutableTransitionState(false) }
    LaunchedEffect(expanded) {
        transitionState.targetState = expanded
    }

    if (!transitionState.currentState && !transitionState.targetState) return

    val colors = Soodoh.colors
    val density = LocalDensity.current
    val verticalGapPx = with(density) { offsetY.roundToPx() }
    val screenMarginPx = with(density) { 10.dp.roundToPx() }
    var origin by remember { mutableStateOf(TransformOrigin(0.2f, 0f)) }

    val positionProvider = remember(verticalGapPx, screenMarginPx) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                val maxX = (windowSize.width - popupContentSize.width - screenMarginPx).coerceAtLeast(screenMarginPx)
                val anchorCenterX = (anchorBounds.left + anchorBounds.right) / 2f
                val preferredLeft = if (anchorCenterX > windowSize.width * 0.55f) {
                    anchorBounds.right - popupContentSize.width
                } else {
                    anchorBounds.left
                }
                val x = preferredLeft.coerceIn(screenMarginPx, maxX)

                val belowY = anchorBounds.bottom + verticalGapPx
                val fitsBelow = belowY + popupContentSize.height + screenMarginPx <= windowSize.height
                val y = if (fitsBelow) {
                    belowY
                } else {
                    (anchorBounds.top - popupContentSize.height - verticalGapPx).coerceAtLeast(screenMarginPx)
                }

                val pivotX = if (popupContentSize.width > 0) {
                    ((anchorCenterX - x) / popupContentSize.width.toFloat()).coerceIn(0.08f, 0.92f)
                } else {
                    0.5f
                }
                val pivotY = if (fitsBelow) 0f else 1f
                origin = TransformOrigin(pivotX, pivotY)

                return IntOffset(x, y)
            }
        }
    }

    val transition = rememberTransition(transitionState, label = "soodoh_dropdown")
    val alphaState = transition.animateFloat(
        transitionSpec = {
            if (false isTransitioningTo true) {
                tween(durationMillis = 120, easing = SoodohMotion.SheetEasing)
            } else {
                tween(durationMillis = 90, easing = SoodohMotion.SheetEasing)
            }
        },
        label = "dropdown_alpha",
    ) { isOpen -> if (isOpen) 1f else 0f }

    val scaleState = transition.animateFloat(
        transitionSpec = {
            if (false isTransitioningTo true) {
                SoodohMotion.snappySpring()
            } else {
                tween(durationMillis = 90, easing = SoodohMotion.SheetEasing)
            }
        },
        label = "dropdown_scale",
    ) { isOpen -> if (isOpen) 1f else 0.88f }

    val menuShape = remember { RoundedCornerShape(12.dp) }

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(
            focusable = true,
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
        ),
    ) {
        Column(
            modifier = modifier
                .width(width)
                .graphicsLayer {
                    this.alpha = alphaState.value
                    val s = scaleState.value
                    scaleX = s
                    scaleY = s
                    transformOrigin = origin
                }
                .shadow(
                    elevation = 18.dp,
                    shape = menuShape,
                    ambientColor = colors.shadowAmbient,
                    spotColor = colors.shadowSpot,
                )
                .clip(menuShape)
                .background(colors.bgMenu)
                .border(SoodohMetrics.Hairline, colors.borderDefault, menuShape)
                .padding(5.dp)
                .testTag("soodoh_dropdown_menu"),
            verticalArrangement = Arrangement.spacedBy(1.dp),
            content = content,
        )
    }
}

@Composable
fun SoodohDropdownHeader(
    title: String,
    subtitle: String? = null,
) {
    val colors = Soodoh.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        BasicText(
            text = title,
            style = SoodohType.Label.copy(
                color = colors.textDefault,
                fontWeight = FontWeight.SemiBold,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!subtitle.isNullOrBlank()) {
            BasicText(
                text = subtitle,
                style = SoodohType.Caption.copy(color = colors.textMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun SoodohDropdownItem(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailingText: String? = null,
    destructive: Boolean = false,
) {
    val colors = Soodoh.colors
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val pressed by interaction.collectIsPressedAsState()
    val rowShape = remember { RoundedCornerShape(SoodohRadii.Button) }
    val fg = if (destructive) colors.danger else colors.textDefault
    val bg = when {
        pressed -> if (destructive) colors.dangerSoft else colors.stateSoft
        hovered -> if (destructive) colors.dangerSoft else colors.stateGhostHover
        else -> Color.Transparent
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 42.dp)
            .clip(rowShape)
            .background(bg)
            .hoverable(interactionSource = interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SoodohIcon(
            imageVector = icon,
            contentDescription = null,
            tint = if (destructive) colors.danger else colors.textSubtle,
            modifier = Modifier.size(15.dp),
        )
        BasicText(
            text = label,
            style = SoodohType.Label.copy(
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
                style = SoodohType.Tabular.copy(color = colors.textMuted),
                maxLines = 1,
            )
        }
    }
}

@Composable
fun SoodohDropdownDivider() {
    val colors = Soodoh.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 3.dp)
            .height(SoodohMetrics.HairlineThin)
            .background(colors.borderDefault),
    )
}
