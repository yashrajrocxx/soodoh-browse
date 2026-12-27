package com.soodoh.browse.ui.components.soodoh

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.soodoh.browse.ui.components.SoodohIcon
import com.soodoh.browse.ui.motion.soodohPress
import com.soodoh.browse.ui.theme.Soodoh
import com.soodoh.browse.ui.theme.SoodohMetrics
import com.soodoh.browse.ui.theme.SoodohRadii
import com.soodoh.browse.ui.theme.SoodohType

/**
 * Exact port of soodoh-ui TactileButton variants.
 */
enum class TactileButtonVariant {
    Primary,
    Ghost,
    Light,
    Soft,
    Danger,
    DangerSoft,
    Accent,
}

enum class TactileButtonSize {
    Compact,
    Default,
    Large,
    Icon,
}

/**
 * Every clickable button in the app uses TactileButton:
 *  - 8.dp radius by default (soodoh-ui standard)
 *  - 0.5.dp / 1.dp hairline borders on tonal variants
 *  - 0.97f tactile spring press scale
 *  - Minimum 48.dp interactive touch target reserved automatically
 */
@Composable
fun TactileButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: TactileButtonVariant = TactileButtonVariant.Soft,
    size: TactileButtonSize = TactileButtonSize.Default,
    enabled: Boolean = true,
    fillWidth: Boolean = false,
    shape: Shape = RoundedCornerShape(SoodohRadii.Button),
    contentDescription: String? = null,
    horizontalPadding: Dp = when (size) {
        TactileButtonSize.Compact -> 10.dp
        TactileButtonSize.Default -> 14.dp
        TactileButtonSize.Large -> 18.dp
        TactileButtonSize.Icon -> 0.dp
    },
    content: @Composable (contentColor: Color) -> Unit,
) {
    val colors = Soodoh.colors
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()

    val visualHeight = when (size) {
        TactileButtonSize.Compact -> SoodohMetrics.ButtonHeightCompact
        TactileButtonSize.Default -> SoodohMetrics.ButtonHeight
        TactileButtonSize.Large -> SoodohMetrics.ButtonHeightLarge
        TactileButtonSize.Icon -> 34.dp
    }
    val visualMinWidth = when (size) {
        TactileButtonSize.Icon -> 34.dp
        TactileButtonSize.Compact -> 36.dp
        else -> 48.dp
    }

    val (bg, fg, border) = when (variant) {
        TactileButtonVariant.Primary -> Triple(
            if (hovered && enabled) colors.statePrimary.copy(alpha = 0.88f) else colors.statePrimary,
            colors.textInverted,
            null,
        )
        TactileButtonVariant.Ghost -> Triple(
            if (hovered && enabled) colors.stateGhostHover else Color.Transparent,
            colors.textDefault,
            null,
        )
        TactileButtonVariant.Light -> Triple(
            if (hovered && enabled) colors.stateSoft else colors.bgCard,
            colors.textDefault,
            BorderStroke(SoodohMetrics.Hairline, colors.borderDefault),
        )
        TactileButtonVariant.Soft -> Triple(
            if (hovered && enabled) colors.basicGrayAlpha8 else colors.stateSoft,
            colors.textDefault,
            BorderStroke(SoodohMetrics.HairlineThin, colors.basicGrayAlpha4),
        )
        TactileButtonVariant.Danger -> Triple(
            if (hovered && enabled) colors.danger.copy(alpha = 0.9f) else colors.danger,
            colors.onBrand,
            null,
        )
        TactileButtonVariant.DangerSoft -> Triple(
            if (hovered && enabled) colors.danger.copy(alpha = 0.2f) else colors.dangerSoft,
            colors.danger,
            BorderStroke(SoodohMetrics.HairlineThin, colors.danger.copy(alpha = 0.22f)),
        )
        TactileButtonVariant.Accent -> Triple(
            if (hovered && enabled) colors.brand500.copy(alpha = 0.9f) else colors.brand500,
            colors.onBrand,
            null,
        )
    }

    Box(
        modifier = modifier
            .defaultMinSize(
                minWidth = SoodohMetrics.TouchTarget,
                minHeight = SoodohMetrics.TouchTarget,
            )
            .hoverable(interactionSource = interaction, enabled = enabled)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else Modifier,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier.defaultMinSize(minWidth = visualMinWidth))
                .height(visualHeight)
                .soodohPress(interactionSource = interaction)
                .alpha(if (enabled) 1f else 0.42f)
                .clip(shape)
                .background(bg)
                .then(
                    if (border != null) Modifier.border(border, shape) else Modifier,
                )
                .padding(horizontal = horizontalPadding),
            contentAlignment = Alignment.Center,
        ) {
            content(fg)
        }
    }
}

/**
 * Convenience labeled TactileButton with optional leading PixelIcons glyph.
 */
@Composable
fun TactileLabelButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    variant: TactileButtonVariant = TactileButtonVariant.Soft,
    size: TactileButtonSize = TactileButtonSize.Default,
    enabled: Boolean = true,
    fillWidth: Boolean = false,
) {
    TactileButton(
        onClick = onClick,
        modifier = modifier,
        variant = variant,
        size = size,
        enabled = enabled,
        fillWidth = fillWidth,
    ) { fg ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (leadingIcon != null) {
                SoodohIcon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(if (size == TactileButtonSize.Compact) 14.dp else 16.dp),
                )
            }
            BasicText(
                text = label,
                style = SoodohType.Label.copy(color = fg),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Convenience square icon TactileButton (34.dp visual, 48.dp touch target).
 */
@Composable
fun TactileIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: TactileButtonVariant = TactileButtonVariant.Ghost,
    enabled: Boolean = true,
    iconSize: Dp = 18.dp,
    visualSize: Dp = 34.dp,
    shape: Shape = RoundedCornerShape(SoodohRadii.Button),
) {
    TactileButton(
        onClick = onClick,
        modifier = modifier,
        variant = variant,
        size = TactileButtonSize.Icon,
        enabled = enabled,
        shape = shape,
        contentDescription = contentDescription,
    ) { fg ->
        Box(
            modifier = Modifier.size(visualSize),
            contentAlignment = Alignment.Center,
        ) {
            SoodohIcon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

/**
 * Tab count pill button built strictly on TactileButton.
 */
@Composable
fun TactileTabCountButton(
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Soodoh.colors
    TactileButton(
        onClick = onClick,
        modifier = modifier,
        variant = TactileButtonVariant.Ghost,
        size = TactileButtonSize.Icon,
        contentDescription = "Open tab switcher ($count tabs)",
    ) { fg ->
        Box(
            modifier = Modifier
                .width(24.dp)
                .height(24.dp)
                .clip(RoundedCornerShape(6.dp))
                .border(1.5.dp, colors.textDefault, RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                text = if (count > 99) "∞" else count.toString(),
                style = SoodohType.Tabular.copy(color = fg),
                maxLines = 1,
            )
        }
    }
}
