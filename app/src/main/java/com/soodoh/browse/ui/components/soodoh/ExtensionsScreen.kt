package com.soodoh.browse.ui.components.soodoh

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.width
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soodoh.browse.engine.ExtensionUiItem
import com.soodoh.browse.engine.ExtensionsManager
import com.soodoh.browse.ui.components.SoodohIcon
import com.soodoh.browse.ui.icons.PixelIcons
import com.soodoh.browse.ui.motion.SoodohMotion
import com.soodoh.browse.ui.theme.Soodoh
import com.soodoh.browse.ui.theme.SoodohMetrics
import com.soodoh.browse.ui.theme.SoodohType
import kotlinx.coroutines.delay

/**
 * Full-screen Soodoh Extensions manager powered by Cefrium 0.24.1 Manifest V3 unpacked extensions.
 * Allows installing `.zip` or `.crx` archives, toggling extensions on/off, and removing them.
 */
@Composable
fun ExtensionsScreen(
    visible: Boolean,
    onInstallArchiveClick: () -> Unit,
    onOpenExtensionPage: (url: String, title: String) -> Unit = { _, _ -> },
    onDismiss: () -> Unit,
) {
    val colors = Soodoh.colors
    val context = LocalContext.current
    val extensions by ExtensionsManager.extensions.collectAsStateWithLifecycle()
    val supported by ExtensionsManager.supported.collectAsStateWithLifecycle()
    val busy by ExtensionsManager.isBusy.collectAsStateWithLifecycle()
    val statusMsg by ExtensionsManager.statusMessage.collectAsStateWithLifecycle()
    var storeUrlInput by remember { mutableStateOf("") }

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

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(170, easing = SoodohMotion.SheetEasing)) +
            slideInVertically(SoodohMotion.smoothSpring()) { it / 12 },
        exit = fadeOut(tween(130, easing = SoodohMotion.SheetEasing)) +
            slideOutVertically(SoodohMotion.sheetEase(160)) { it / 16 },
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.bgSubtle)
                .statusBarsPadding()
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TactileIconButton(
                    icon = PixelIcons.ArrowLeft,
                    contentDescription = "Back",
                    variant = TactileButtonVariant.Soft,
                    onClick = onDismiss,
                    iconSize = 15.dp,
                    visualSize = 36.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    BasicText(
                        text = "Extensions",
                        style = SoodohType.Heading.copy(color = colors.textDefault),
                    )
                    BasicText(
                        text = if (supported) "Manifest V3 · ${extensions.size} installed" else "Initializing runtime",
                        style = SoodohType.Caption.copy(color = colors.textMuted),
                    )
                }
                TactileLabelButton(
                    label = if (busy) "Loading..." else "Install",
                    leadingIcon = PixelIcons.Plus,
                    variant = TactileButtonVariant.Primary,
                    size = TactileButtonSize.Compact,
                    enabled = !busy,
                    onClick = onInstallArchiveClick,
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!statusMsg.isNullOrBlank()) {
                    val bannerShape = remember { RoundedCornerShape(12.dp) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(bannerShape)
                            .background(colors.bgCard)
                            .border(SoodohMetrics.HairlineThin, colors.borderDefault, bannerShape)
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
                            style = SoodohType.Caption.copy(
                                color = colors.textDefault,
                                fontWeight = FontWeight.Medium,
                            ),
                        )
                    }
                }

                val storeCardShape = remember { RoundedCornerShape(14.dp) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(storeCardShape)
                        .background(colors.bgCard)
                        .border(SoodohMetrics.HairlineThin, colors.borderDefault.copy(alpha = 0.65f), storeCardShape)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BasicText(
                        text = "Install from Chrome Web Store",
                        style = SoodohType.Label.copy(
                            color = colors.textDefault,
                            fontWeight = FontWeight.SemiBold,
                        ),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SoodohInputField(
                            value = storeUrlInput,
                            placeholder = "Paste Web Store link or ID",
                            onValueChange = { storeUrlInput = it },
                            onImeAction = {
                                if (storeUrlInput.isNotBlank() && !busy) {
                                    ExtensionsManager.installFromChromeWebStore(context, storeUrlInput)
                                    storeUrlInput = ""
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                        TactileLabelButton(
                            label = "Add",
                            variant = TactileButtonVariant.Primary,
                            size = TactileButtonSize.Compact,
                            enabled = storeUrlInput.isNotBlank() && !busy,
                            onClick = {
                                ExtensionsManager.installFromChromeWebStore(context, storeUrlInput)
                                storeUrlInput = ""
                            },
                        )
                    }
                    BasicText(
                        text = "On mobile Chrome Web Store shows Added to Desktop. Open any extension page and tap Install extension in the 3-dot menu, or paste its link above.",
                        style = SoodohType.Caption.copy(color = colors.textMuted),
                    )
                }

                if (extensions.isEmpty()) {
                    val emptyShape = remember { RoundedCornerShape(16.dp) }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(emptyShape)
                            .background(colors.bgCard)
                            .border(SoodohMetrics.HairlineThin, colors.borderDefault.copy(alpha = 0.65f), emptyShape)
                            .padding(horizontal = 24.dp, vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.bgInputSoft)
                                .border(SoodohMetrics.HairlineThin, colors.borderDefault, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            SoodohIcon(
                                imageVector = PixelIcons.Grid,
                                contentDescription = null,
                                tint = colors.textSubtle,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        BasicText(
                            text = "No extensions installed",
                            style = SoodohType.Body.copy(
                                color = colors.textDefault,
                                fontWeight = FontWeight.SemiBold,
                            ),
                        )
                        BasicText(
                            text = "Install Manifest V3 extensions from a .zip or .crx file, such as uBlock Origin Lite, SponsorBlock, or Dark Reader.",
                            style = SoodohType.Caption.copy(color = colors.textMuted),
                        )
                        Spacer(Modifier.height(4.dp))
                        TactileLabelButton(
                            label = "Choose .zip or .crx",
                            leadingIcon = PixelIcons.Plus,
                            variant = TactileButtonVariant.Soft,
                            size = TactileButtonSize.Default,
                            enabled = !busy,
                            onClick = onInstallArchiveClick,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(extensions, key = { it.id }) { ext ->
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
        }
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
    val colors = Soodoh.colors
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val cardShape = remember { RoundedCornerShape(16.dp) }
    var confirmRemove by remember(ext.id) { mutableStateOf(false) }
    val iconBitmap = remember(ext.iconPath) { ExtensionsManager.loadIconBitmap(ext.iconPath) }
    val primaryPageUrl = ext.popupUrl ?: ext.optionsUrl

    val travelPx = with(density) { 16.dp.toPx() }
    val progressState = animateFloatAsState(
        targetValue = if (ext.enabled) 1f else 0f,
        animationSpec = SoodohMotion.snappySpring(),
        label = "ext_toggle_${ext.id}",
    )
    val trackColor by animateColorAsState(
        targetValue = if (ext.enabled) colors.switchOn else colors.basicGrayAlpha8,
        animationSpec = SoodohMotion.snappySpring(),
        label = "ext_track_${ext.id}",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(colors.bgCard)
            .border(SoodohMetrics.HairlineThin, colors.borderDefault.copy(alpha = 0.65f), cardShape)
            .clickable(enabled = ext.enabled && primaryPageUrl != null, onClick = onOpenPopup)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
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
                    .border(SoodohMetrics.HairlineThin, colors.borderDefault, RoundedCornerShape(10.dp)),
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
                    SoodohIcon(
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
                    style = SoodohType.Body.copy(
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
                    style = SoodohType.Caption.copy(color = if (ext.pinned) colors.brand500 else colors.textMuted),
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
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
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
            if (confirmRemove) {
                TactileLabelButton(
                    label = "Cancel",
                    variant = TactileButtonVariant.Soft,
                    size = TactileButtonSize.Compact,
                    onClick = { confirmRemove = false },
                )
                TactileLabelButton(
                    label = "Confirm",
                    leadingIcon = PixelIcons.Trash,
                    variant = TactileButtonVariant.Danger,
                    size = TactileButtonSize.Compact,
                    onClick = onRemove,
                )
            } else {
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
