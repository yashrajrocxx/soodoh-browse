package com.soodoh.browse.ui.components.soodoh

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.soodoh.browse.engine.SoodohEngine
import com.soodoh.browse.engine.SoodohEngineView
import com.soodoh.browse.ui.icons.PixelIcons
import com.soodoh.browse.ui.theme.Soodoh
import com.soodoh.browse.ui.theme.SoodohMetrics

/**
 * Compact floating sheet hosting an extension's `default_popup` URL so the active webpage
 * remains loaded and undisturbed directly behind the popup (instead of replacing the tab).
 * Full `options_page` settings still open in a dedicated tab for desktop-sized layouts.
 */
@Composable
fun ExtensionPopupSheet(
    visible: Boolean,
    title: String,
    popupUrl: String?,
    onOpenFullTab: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = Soodoh.colors
    val context = LocalContext.current
    val activity = remember(context) { context as? android.app.Activity }

    SoodohBottomSheet(
        visible = visible && !popupUrl.isNullOrBlank(),
        onDismiss = onDismiss,
        title = title.ifBlank { "Extension" },
    ) {
        if (!popupUrl.isNullOrBlank()) {
            val session = remember(popupUrl) {
                SoodohEngine.createSession(private = false).also { s ->
                    s.loadUrl(popupUrl)
                }
            }
            DisposableEffect(session) {
                onDispose {
                    runCatching { session.close() }
                }
            }

            val boxShape = remember { RoundedCornerShape(14.dp) }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(440.dp)
                    .clip(boxShape)
                    .background(colors.bgSubtle)
                    .border(SoodohMetrics.HairlineThin, colors.borderDefault, boxShape),
            ) {
                if (activity != null) {
                    AndroidView(
                        factory = { ctx ->
                            SoodohEngineView(ctx).apply {
                                attach(session)
                            }
                        },
                        update = { view ->
                            view.attach(session)
                        },
                        onRelease = { view ->
                            view.detach()
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TactileLabelButton(
                    label = "Open in tab",
                    leadingIcon = PixelIcons.ExternalLink,
                    variant = TactileButtonVariant.Soft,
                    size = TactileButtonSize.Compact,
                    onClick = {
                        onDismiss()
                        onOpenFullTab(popupUrl)
                    },
                )
            }
        }
    }
}
