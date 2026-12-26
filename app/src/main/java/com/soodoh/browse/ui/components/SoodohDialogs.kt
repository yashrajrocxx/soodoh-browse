package com.soodoh.browse.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.cefrium.CefriumBrowser
import com.cefrium.CefriumContextMenu
import com.cefrium.CefriumJsDialogType
import com.cefrium.CefriumPermission
import com.cefrium.CefriumPermissionRequest
import com.cefrium.CefriumSslError
import com.soodoh.browse.engine.extractCleanHost
import com.soodoh.browse.ui.components.soodoh.SoodohBottomSheet
import com.soodoh.browse.ui.components.soodoh.SoodohInputField
import com.soodoh.browse.ui.components.soodoh.SoodohSheetRow
import com.soodoh.browse.ui.components.soodoh.TactileButtonVariant
import com.soodoh.browse.ui.components.soodoh.TactileIconButton
import com.soodoh.browse.ui.components.soodoh.TactileLabelButton
import com.soodoh.browse.ui.icons.PixelIcons
import com.soodoh.browse.ui.motion.SoodohMotion
import com.soodoh.browse.ui.theme.Soodoh
import com.soodoh.browse.ui.theme.SoodohMetrics
import com.soodoh.browse.ui.theme.SoodohRadii
import com.soodoh.browse.ui.theme.SoodohType

data class PendingPermissionUi(
    val tabId: String,
    val request: CefriumPermissionRequest,
)

data class PendingJsDialogUi(
    val tabId: String,
    val type: CefriumJsDialogType,
    val message: String,
    val defaultPrompt: String,
    val callback: CefriumBrowser.JsDialogCallback,
)

data class PendingSslErrorUi(
    val tabId: String,
    val error: CefriumSslError,
    val callback: CefriumBrowser.SslErrorCallback,
)

data class PendingContextMenuUi(
    val tabId: String,
    val menu: CefriumContextMenu,
)

data class DownloadBannerUi(
    val id: Int,
    val fileName: String,
    val statusText: String,
    val isComplete: Boolean = false,
    val isError: Boolean = false,
)

@Composable
fun PermissionRequestDialog(
    pending: PendingPermissionUi?,
    onAllow: () -> Unit,
    onDeny: () -> Unit,
) {
    val item = pending ?: return
    val colors = Soodoh.colors
    val origin = extractCleanHost(item.request.origin.orEmpty()).ifBlank { item.request.origin.orEmpty() }
    val permNames = remember(item.request) {
        item.request.permissions.joinToString(", ") { perm ->
            when (perm) {
                CefriumPermission.GEOLOCATION -> "location"
                CefriumPermission.CAMERA -> "camera"
                CefriumPermission.MICROPHONE -> "microphone"
                CefriumPermission.NOTIFICATIONS -> "notifications"
                CefriumPermission.CLIPBOARD_READ -> "clipboard"
                CefriumPermission.NFC -> "NFC"
                CefriumPermission.OTHER -> "device access"
            }
        }.ifBlank { "site permission" }
    }

    SoodohModalShell(onDismiss = onDeny) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SoodohIcon(
                imageVector = PixelIcons.Shield,
                contentDescription = null,
                tint = colors.textDefault,
                modifier = Modifier.size(18.dp),
            )
            BasicText(
                text = "Permission request",
                style = SoodohType.Heading.copy(color = colors.textDefault),
                modifier = Modifier.weight(1f),
            )
        }
        BasicText(
            text = "$origin wants to use your $permNames.",
            style = SoodohType.Body.copy(color = colors.textSubtle),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TactileLabelButton(
                label = "Block",
                variant = TactileButtonVariant.Soft,
                onClick = onDeny,
                modifier = Modifier.weight(1f),
            )
            TactileLabelButton(
                label = "Allow",
                variant = TactileButtonVariant.Primary,
                onClick = onAllow,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
fun JsDialogModal(
    pending: PendingJsDialogUi?,
    onResult: (ok: Boolean, input: String) -> Unit,
) {
    val item = pending ?: return
    val colors = Soodoh.colors
    var promptText by remember(item) { mutableStateOf(item.defaultPrompt) }
    val title = when (item.type) {
        CefriumJsDialogType.ALERT -> "Page says"
        CefriumJsDialogType.CONFIRM -> "Confirm"
        CefriumJsDialogType.PROMPT -> "Prompt"
    }

    SoodohModalShell(
        onDismiss = { onResult(false, "") },
    ) {
        BasicText(
            text = title,
            style = SoodohType.Heading.copy(color = colors.textDefault),
        )
        if (item.message.isNotBlank()) {
            BasicText(
                text = item.message,
                style = SoodohType.Body.copy(color = colors.textSubtle),
                maxLines = 8,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (item.type == CefriumJsDialogType.PROMPT) {
            SoodohInputField(
                value = promptText,
                placeholder = "Enter value",
                onValueChange = { promptText = it },
                onImeAction = { onResult(true, promptText) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (item.type != CefriumJsDialogType.ALERT) {
                TactileLabelButton(
                    label = "Cancel",
                    variant = TactileButtonVariant.Soft,
                    onClick = { onResult(false, "") },
                    modifier = Modifier.weight(1f),
                )
            }
            TactileLabelButton(
                label = "OK",
                variant = TactileButtonVariant.Primary,
                onClick = { onResult(true, promptText) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
fun SslErrorDialog(
    pending: PendingSslErrorUi?,
    onCancel: () -> Unit,
    onProceed: () -> Unit,
) {
    val item = pending ?: return
    val colors = Soodoh.colors
    val host = extractCleanHost(item.error.url.orEmpty()).ifBlank { item.error.url.orEmpty() }
    val reason = when (item.error.errorCode) {
        -200 -> "Certificate name mismatch"
        -201 -> "Certificate has expired or is not yet valid"
        -202 -> "Certificate authority is not trusted"
        -207 -> "Certificate is invalid"
        else -> "Certificate verification failed (${item.error.errorCode})"
    }

    SoodohModalShell(onDismiss = onCancel) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SoodohIcon(
                imageVector = PixelIcons.Shield,
                contentDescription = null,
                tint = colors.danger,
                modifier = Modifier.size(18.dp),
            )
            BasicText(
                text = "Connection not private",
                style = SoodohType.Heading.copy(color = colors.textDefault),
                modifier = Modifier.weight(1f),
            )
        }
        BasicText(
            text = "$reason for $host. Someone could be intercepting this connection.",
            style = SoodohType.Body.copy(color = colors.textSubtle),
        )
        item.error.certificate?.subjectX500Principal?.name?.takeIf { it.isNotBlank() }?.let { subject ->
            BasicText(
                text = subject,
                style = SoodohType.Caption.copy(color = colors.textMuted),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TactileLabelButton(
                label = "Go back",
                variant = TactileButtonVariant.Primary,
                onClick = onCancel,
                modifier = Modifier.weight(1.2f),
            )
            TactileLabelButton(
                label = "Proceed",
                variant = TactileButtonVariant.DangerSoft,
                onClick = onProceed,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
fun ContextMenuSheet(
    pending: PendingContextMenuUi?,
    onDismiss: () -> Unit,
) {
    val menu = pending?.menu
    val title = remember(menu) {
        when {
            menu == null -> ""
            !menu.sourceUrl.isNullOrBlank() -> extractCleanHost(menu.sourceUrl).ifBlank { "Media" }
            !menu.selectionText.isNullOrBlank() -> menu.selectionText.take(28)
            else -> extractCleanHost(menu.pageUrl.orEmpty()).ifBlank { "Actions" }
        }
    }

    SoodohBottomSheet(
        visible = menu != null,
        onDismiss = onDismiss,
        title = title,
    ) {
        menu?.items?.filter { it.isEnabled && !it.label.isNullOrBlank() }?.forEach { entry ->
            SoodohSheetRow(
                icon = PixelIcons.ChevronRight,
                label = entry.label,
                onClick = {
                    entry.execute()
                    onDismiss()
                },
            )
        }
    }
}

@Composable
fun DownloadStatusBanner(
    banner: DownloadBannerUi?,
    onOpenDownloads: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Soodoh.colors
    AnimatedVisibility(
        visible = banner != null,
        enter = fadeIn(SoodohMotion.snappySpring()) + slideInVertically(SoodohMotion.smoothSpring()) { it / 2 },
        exit = fadeOut(SoodohMotion.snappySpring()) + slideOutVertically(SoodohMotion.snappySpring()) { it / 2 },
        modifier = modifier,
    ) {
        banner?.let { b ->
            val shape = remember { RoundedCornerShape(SoodohRadii.Card) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .padding(horizontal = 12.dp)
                    .shadow(10.dp, shape, ambientColor = colors.shadowAmbient, spotColor = colors.shadowSpot)
                    .clip(shape)
                    .background(colors.bgMenu)
                    .border(
                        SoodohMetrics.Hairline,
                        if (b.isError) colors.danger.copy(alpha = 0.5f) else colors.borderDefault,
                        shape,
                    )
                    .clickable(onClick = onOpenDownloads)
                    .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SoodohIcon(
                    imageVector = if (b.isComplete) PixelIcons.Check else PixelIcons.Download,
                    contentDescription = null,
                    tint = if (b.isError) colors.danger else colors.textDefault,
                    modifier = Modifier.size(16.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    BasicText(
                        text = b.fileName,
                        style = SoodohType.Label.copy(color = colors.textDefault, fontWeight = FontWeight.Medium),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    BasicText(
                        text = b.statusText,
                        style = SoodohType.Caption.copy(
                            color = if (b.isError) colors.danger else colors.textMuted,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TactileIconButton(
                    icon = PixelIcons.Close,
                    contentDescription = "Dismiss",
                    onClick = onDismiss,
                    iconSize = 14.dp,
                    visualSize = 30.dp,
                )
            }
        }
    }
}

@Composable
private fun SoodohModalShell(
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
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
                .imePadding()
                .navigationBarsPadding()
                .padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            val shape = remember { RoundedCornerShape(SoodohRadii.Modal) }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .shadow(18.dp, shape, ambientColor = colors.shadowAmbient, spotColor = colors.shadowSpot)
                    .clip(shape)
                    .background(colors.bgMenu)
                    .border(SoodohMetrics.Hairline, colors.borderDefault, shape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                content()
            }
        }
    }
}
