package com.cohra.browser.ui.components.cohra

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cohra.browser.engine.ExtensionUiItem
import com.cohra.browser.engine.ExtensionsManager
import com.cohra.browser.ui.components.CohraIcon
import com.cohra.browser.ui.icons.PixelIcons
import com.cohra.browser.ui.motion.CohraMotion
import com.cohra.browser.ui.motion.cohraPress
import com.cohra.browser.ui.theme.Cohra
import com.cohra.browser.ui.theme.CohraMetrics
import com.cohra.browser.ui.theme.CohraType
import kotlinx.coroutines.delay

/**
 * Full-screen Cohra Extensions manager powered by Cefrium 0.24.1 Manifest V3 unpacked extensions.
 * Opens Chrome Web Store directly for one-tap "Add to Cohra" installs, manages installed extensions,
 * and supports local `.zip` / `.crx` archive installation from the bottom action bar.
 */
@Composable
fun ExtensionsScreen(
    visible: Boolean,
    onInstallArchiveClick: () -> Unit,
    onOpenChromeWebStore: () -> Unit = {},
    onOpenExtensionPage: (url: String, title: String) -> Unit = { _, _ -> },
    onDismiss: () -> Unit,
) {
    val colors = Cohra.colors
    val context = LocalContext.current
    val extensions by ExtensionsManager.extensions.collectAsStateWithLifecycle()
    val supported by ExtensionsManager.supported.collectAsStateWithLifecycle()
    val busy by ExtensionsManager.isBusy.collectAsStateWithLifecycle()
    val statusMsg by ExtensionsManager.statusMessage.collectAsStateWithLifecycle()

    LaunchedEffect(visible) {
        if (visible) {
            ExtensionsManager.refresh(context)
        }
    }
    LaunchedEffect(statusMsg) {
        if (statusMsg != null) {
            delay(3200L)
            ExtensionsManager.clearStatus()
        }
    }

    CohraBottomSheet(
        visible = visible,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.90f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Unified sticky header matching Settings sub-pages
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .height(44.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TactileIconButton(
                    icon = PixelIcons.ArrowLeft,
                    contentDescription = "Back",
                    variant = TactileButtonVariant.Soft,
                    onClick = onDismiss,
                    iconSize = 15.dp,
                    visualSize = 34.dp,
                )
                BasicText(
                    text = "Extensions",
                    style = CohraType.Heading.copy(color = colors.textDefault),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                BasicText(
                    text = if (supported) {
                        if (extensions.size == 1) "1 installed" else "${extensions.size} installed"
                    } else {
                        "Initializing"
                    },
                    style = CohraType.Caption.copy(color = colors.textMuted),
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(CohraMetrics.HairlineThin)
                    .background(colors.borderDefault),
            )

            // Main scrollable content aligned identically to Settings sub-pages (12 + 4 = 16.dp)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .padding(horizontal = 4.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!statusMsg.isNullOrBlank()) {
                    val bannerShape = remember { RoundedCornerShape(12.dp) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(bannerShape)
                            .background(colors.bgCard)
                            .border(CohraMetrics.HairlineThin, colors.borderDefault, bannerShape)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(colors.brand500),
                        )
                        BasicText(
                            text = statusMsg.orEmpty(),
                            style = CohraType.Caption.copy(
                                color = colors.textDefault,
                                fontWeight = FontWeight.Medium,
                            ),
                        )
                    }
                }

                // Direct Chrome Web Store launcher card
                ChromeWebStoreBannerCard(
                    onClick = onOpenChromeWebStore,
                )

                if (extensions.isEmpty()) {
                    val emptyShape = remember { RoundedCornerShape(16.dp) }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(emptyShape)
                            .background(colors.bgCard)
                            .border(CohraMetrics.HairlineThin, colors.borderDefault.copy(alpha = 0.65f), emptyShape)
                            .padding(horizontal = 24.dp, vertical = 34.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.bgInputSoft)
                                .border(CohraMetrics.HairlineThin, colors.borderDefault, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            CohraIcon(
                                imageVector = PixelIcons.Grid,
                                contentDescription = null,
                                tint = colors.textSubtle,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        BasicText(
                            text = "No extensions installed",
                            style = CohraType.Body.copy(
                                color = colors.textDefault,
                                fontWeight = FontWeight.SemiBold,
                            ),
                        )
                        BasicText(
                            text = "Browse the Chrome Web Store above or install a local .zip or .crx file below.",
                            style = CohraType.Caption.copy(
                                color = colors.textMuted,
                                textAlign = TextAlign.Center,
                            ),
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 2.dp, bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(extensions, key = { it.id }, contentType = { "extension" }) { ext ->
                            ExtensionCard(
                                ext = ext,
                                onOpenPopup = {
                                    val target = ext.popupUrl ?: ext.optionsUrl
                                    if (target != null) onOpenExtensionPage(target, ext.name)
                                },
                                onOpenOptions = {
                                    val target = ext.optionsUrl
                                    if (target != null) onOpenExtensionPage(target, "${ext.name} settings")
                                },
                                onTogglePin = { ExtensionsManager.togglePinned(context, ext.id) },
                                onToggle = { ExtensionsManager.setEnabled(ext.id, !ext.enabled) },
                                onRemove = { ExtensionsManager.remove(context, ext.id, ext.path) },
                            )
                        }
                    }
                }
            }

            // Bottom pinned local archive installer (.zip / .crx)
            LocalArchiveInstallBar(
                busy = busy,
                onClick = onInstallArchiveClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .padding(horizontal = 4.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun ChromeWebStoreBannerCard(
    onClick: () -> Unit,
) {
    val colors = Cohra.colors
    val cardShape = remember { RoundedCornerShape(16.dp) }
    val iconShape = remember { RoundedCornerShape(11.dp) }
    val interaction = remember { MutableInteractionSource() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .cohraPress(interaction, targetScale = 0.985f)
            .clip(cardShape)
            .background(colors.bgCard)
            .border(CohraMetrics.HairlineThin, colors.borderDefault.copy(alpha = 0.7f), cardShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(iconShape)
                .background(colors.bgInputSoft)
                .border(CohraMetrics.HairlineThin, colors.borderDefault, iconShape),
            contentAlignment = Alignment.Center,
        ) {
            CohraIcon(
                imageVector = PixelIcons.Globe,
                contentDescription = null,
                tint = colors.textDefault,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BasicText(
                text = "Chrome Web Store",
                style = CohraType.Body.copy(
                    color = colors.textDefault,
                    fontWeight = FontWeight.SemiBold,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                text = "Browse extensions & tap Add to Cohra",
                style = CohraType.Caption.copy(color = colors.textMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(colors.bgInputSoft)
                .border(CohraMetrics.HairlineThin, colors.borderDefault, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            CohraIcon(
                imageVector = PixelIcons.ExternalLink,
                contentDescription = "Open Chrome Web Store",
                tint = colors.textSubtle,
                modifier = Modifier.size(13.dp),
            )
        }
    }
}

@Composable
private fun LocalArchiveInstallBar(
    busy: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Cohra.colors
    val shape = remember { RoundedCornerShape(14.dp) }
    val interaction = remember { MutableInteractionSource() }

    Row(
        modifier = modifier
            .cohraPress(interaction, targetScale = 0.985f)
            .clip(shape)
            .background(colors.bgCard)
            .border(CohraMetrics.HairlineThin, colors.borderDefault, shape)
            .clickable(
                enabled = !busy,
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(colors.bgInputSoft)
                .border(CohraMetrics.HairlineThin, colors.borderDefault, RoundedCornerShape(9.dp)),
            contentAlignment = Alignment.Center,
        ) {
            CohraIcon(
                imageVector = PixelIcons.Plus,
                contentDescription = null,
                tint = if (busy) colors.textMuted else colors.textDefault,
                modifier = Modifier.size(15.dp),
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            BasicText(
                text = if (busy) "Installing archive..." else "Install from local file",
                style = CohraType.Label.copy(
                    color = if (busy) colors.textMuted else colors.textDefault,
                    fontWeight = FontWeight.SemiBold,
                ),
            )
            BasicText(
                text = "Load an unpacked .zip or .crx extension",
                style = CohraType.Caption.copy(color = colors.textMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        CohraIcon(
            imageVector = PixelIcons.ChevronRight,
            contentDescription = null,
            tint = colors.textMuted,
            modifier = Modifier.size(14.dp),
        )
    }
}

@Composable
private fun ExtensionCard(
    ext: ExtensionUiItem,
    onOpenPopup: () -> Unit,
    onOpenOptions: () -> Unit,
    onTogglePin: () -> Unit,
    onToggle: () -> Unit,
    onRemove: () -> Unit,
) {
    val colors = Cohra.colors
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val cardShape = remember { RoundedCornerShape(16.dp) }
    var confirmRemove by remember(ext.id) { mutableStateOf(false) }
    val iconBitmap = remember(ext.iconPath) { ExtensionsManager.loadIconBitmap(ext.iconPath) }
    val primaryPageUrl = ext.popupUrl ?: ext.optionsUrl

    val travelPx = with(density) { 16.dp.toPx() }
    val progressState = animateFloatAsState(
        targetValue = if (ext.enabled) 1f else 0f,
        animationSpec = CohraMotion.snappySpring(),
        label = "ext_toggle_${ext.id}",
    )
    val trackColor by animateColorAsState(
        targetValue = if (ext.enabled) colors.switchOn else colors.basicGrayAlpha8,
        animationSpec = CohraMotion.snappySpring(),
        label = "ext_track_${ext.id}",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(colors.bgCard)
            .border(
                width = CohraMetrics.HairlineThin,
                color = if (confirmRemove) colors.danger.copy(alpha = 0.45f) else colors.borderDefault.copy(alpha = 0.65f),
                shape = cardShape,
            )
            .clickable(enabled = !confirmRemove && ext.enabled && primaryPageUrl != null, onClick = onOpenPopup)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.bgInputSoft)
                    .border(CohraMetrics.HairlineThin, colors.borderDefault, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (iconBitmap != null) {
                    Image(
                        bitmap = iconBitmap.asImageBitmap(),
                        contentDescription = ext.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(5.dp),
                    )
                } else {
                    CohraIcon(
                        imageVector = PixelIcons.Zap,
                        contentDescription = null,
                        tint = if (ext.enabled) colors.textDefault else colors.textMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                BasicText(
                    text = ext.name,
                    style = CohraType.Body.copy(
                        color = colors.textDefault,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                BasicText(
                    text = buildString {
                        if (ext.version.isNotBlank()) append("v${ext.version}")
                        if (ext.pinned) {
                            if (isNotEmpty()) append(" · ")
                            append("Pinned")
                        }
                    }.ifBlank { "Extension" },
                    style = CohraType.Caption.copy(color = if (ext.pinned) colors.brand500 else colors.textMuted),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .width(40.dp)
                    .height(24.dp)
                    .clip(CircleShape)
                    .background(trackColor)
                    .clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggle()
                    }
                    .padding(3.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .graphicsLayer { translationX = travelPx * progressState.value }
                        .shadow(1.5.dp, CircleShape)
                        .clip(CircleShape)
                        .background(if (ext.enabled) colors.textInverted else colors.onBrand),
                )
            }
        }

        // Clean hairline separator between identity row and actions / delete confirmation
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(CohraMetrics.HairlineThin)
                .background(colors.borderDefault.copy(alpha = 0.55f)),
        )

        AnimatedContent(
            targetState = confirmRemove,
            transitionSpec = {
                fadeIn(tween(140, easing = CohraMotion.SheetEasing))
                    .togetherWith(fadeOut(tween(100, easing = CohraMotion.SheetEasing)))
            },
            label = "ext_actions_${ext.id}",
        ) { confirming ->
            if (confirming) {
                // Dedicated full-width confirmation bar: two equal-width cleanly separated buttons
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    BasicText(
                        text = "Remove ${ext.name} from Cohra?",
                        style = CohraType.Caption.copy(
                            color = colors.textSubtle,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val btnShape = remember { RoundedCornerShape(10.dp) }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clip(btnShape)
                                .background(colors.bgInputSoft)
                                .border(CohraMetrics.HairlineThin, colors.borderDefault, btnShape)
                                .clickable { confirmRemove = false },
                            contentAlignment = Alignment.Center,
                        ) {
                            BasicText(
                                text = "Cancel",
                                style = CohraType.Caption.copy(
                                    color = colors.textDefault,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.5.sp,
                                ),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clip(btnShape)
                                .background(colors.danger)
                                .clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onRemove()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                CohraIcon(
                                    imageVector = PixelIcons.Trash,
                                    contentDescription = null,
                                    tint = colors.onBrand,
                                    modifier = Modifier.size(13.dp),
                                )
                                BasicText(
                                    text = "Remove",
                                    style = CohraType.Caption.copy(
                                        color = colors.onBrand,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.5.sp,
                                    ),
                                )
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (ext.enabled && primaryPageUrl != null) {
                        TactileLabelButton(
                            label = if (ext.popupUrl != null) "Open" else "Settings",
                            variant = TactileButtonVariant.Soft,
                            size = TactileButtonSize.Compact,
                            onClick = onOpenPopup,
                        )
                    }
                    if (ext.enabled && ext.popupUrl != null && ext.optionsUrl != null) {
                        TactileIconButton(
                            icon = PixelIcons.Settings,
                            contentDescription = "Extension settings",
                            variant = TactileButtonVariant.Soft,
                            onClick = onOpenOptions,
                            iconSize = 14.dp,
                            visualSize = 32.dp,
                        )
                    }
                    TactileIconButton(
                        icon = PixelIcons.Pin,
                        contentDescription = if (ext.pinned) "Unpin extension" else "Pin to menu",
                        variant = if (ext.pinned) TactileButtonVariant.Primary else TactileButtonVariant.Soft,
                        onClick = onTogglePin,
                        iconSize = 14.dp,
                        visualSize = 32.dp,
                    )
                    Spacer(Modifier.weight(1f))
                    TactileIconButton(
                        icon = PixelIcons.Trash,
                        contentDescription = "Remove extension",
                        variant = TactileButtonVariant.DangerSoft,
                        onClick = { confirmRemove = true },
                        iconSize = 14.dp,
                        visualSize = 32.dp,
                    )
                }
            }
        }
    }
}
