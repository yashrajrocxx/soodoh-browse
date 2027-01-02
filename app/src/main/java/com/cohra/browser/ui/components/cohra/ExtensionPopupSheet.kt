package com.cohra.browser.ui.components.cohra

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.cefrium.CefriumBrowser
import com.cohra.browser.engine.CohraEngine
import com.cohra.browser.engine.CohraEngineView
import com.cohra.browser.engine.CohraTabDelegate
import com.cohra.browser.engine.CohraTabSession
import com.cohra.browser.engine.ExtensionsManager
import com.cohra.browser.ui.components.CohraIcon
import com.cohra.browser.ui.icons.PixelIcons
import com.cohra.browser.ui.theme.Cohra
import com.cohra.browser.ui.theme.CohraMetrics
import com.cohra.browser.ui.theme.CohraType
import kotlinx.coroutines.flow.collectLatest

/**
 * Unified gesture-first bottom sheet hosting an extension's `default_popup`.
 * Injects a lightweight document-start bridge so `chrome.runtime.openOptionsPage()`,
 * `chrome.tabs.create()`, and `target="_blank"` links open cleanly as full Cohra tabs,
 * and `chrome.tabs.query` receives the real underlying webpage's URL and title.
 */
@Composable
fun ExtensionPopupSheet(
    visible: Boolean,
    title: String,
    iconPath: String?,
    popupUrl: String?,
    optionsUrl: String?,
    activePageUrl: String,
    activePageTitle: String,
    onOpenFullTab: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = Cohra.colors
    val context = LocalContext.current
    val activity = remember(context) { context as? android.app.Activity }
    val latestOnOpenFullTab by rememberUpdatedState(onOpenFullTab)
    val latestOnDismiss by rememberUpdatedState(onDismiss)
    val isOpen = visible && !popupUrl.isNullOrBlank()

    GestureBottomSheet(
        visible = isOpen,
        onDismiss = { latestOnDismiss() },
        contentPaddingHorizontal = 0.dp,
        contentPaddingBottom = 0.dp,
    ) {
        val url = popupUrl.orEmpty()
        if (url.isBlank()) return@GestureBottomSheet

        val extOrigin = remember(url) {
            if (url.startsWith("chrome-extension://", ignoreCase = true)) {
                "chrome-extension://${url.removePrefix("chrome-extension://").substringBefore('/')}"
            } else {
                ""
            }
        }
        val iconBmp = remember(iconPath) { ExtensionsManager.loadIconBitmap(iconPath) }

        val session = remember(url, optionsUrl, activePageUrl, activePageTitle) {
            val delegate = object : CohraTabDelegate {
                override fun onCreateWindow(
                    session: CohraTabSession,
                    targetUrl: String,
                    userGesture: Boolean,
                ): Boolean {
                    if (targetUrl.isNotBlank()) {
                        latestOnDismiss()
                        latestOnOpenFullTab(targetUrl)
                        return true
                    }
                    return false
                }

                override fun onCreateWindowPopup(
                    session: CohraTabSession,
                    popupBrowser: CefriumBrowser,
                    targetUrl: String,
                    userGesture: Boolean,
                ): Boolean {
                    runCatching { popupBrowser.close() }
                    if (targetUrl.isNotBlank()) {
                        latestOnDismiss()
                        latestOnOpenFullTab(targetUrl)
                        return true
                    }
                    return false
                }
            }
            CohraEngine.createSession(private = false, delegate = delegate).also { s ->
                s.onExtensionOpenUrl = { target ->
                    latestOnDismiss()
                    latestOnOpenFullTab(target)
                }
                s.onExtensionPopupClose = {
                    latestOnDismiss()
                }
                s.installExtensionPopupBridge(
                    popupUrl = url,
                    optionsUrl = optionsUrl,
                    activePageUrl = activePageUrl,
                    activePageTitle = activePageTitle,
                )
                s.loadUrl(url)
            }
        }
        LaunchedEffect(session, extOrigin) {
            session.state.collectLatest { st ->
                val nextUrl = st.url
                if (nextUrl.startsWith("http://") || nextUrl.startsWith("https://")) {
                    latestOnDismiss()
                    latestOnOpenFullTab(nextUrl)
                } else if (extOrigin.isNotEmpty() &&
                    nextUrl.startsWith("chrome-extension://", ignoreCase = true) &&
                    !nextUrl.startsWith(extOrigin, ignoreCase = true)
                ) {
                    latestOnDismiss()
                    latestOnOpenFullTab(nextUrl)
                }
            }
        }
        DisposableEffect(session) {
            onDispose {
                session.onExtensionOpenUrl = null
                session.onExtensionPopupClose = null
                runCatching { session.close() }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .padding(start = 14.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (iconBmp != null) {
                Image(
                    bitmap = iconBmp.asImageBitmap(),
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(20.dp)
                        .clip(RoundedCornerShape(4.dp)),
                )
            } else {
                CohraIcon(
                    imageVector = PixelIcons.Zap,
                    contentDescription = null,
                    tint = colors.textDefault,
                    modifier = Modifier.size(16.dp),
                )
            }
            BasicText(
                text = title.ifBlank { "Extension" },
                style = CohraType.Label.copy(
                    color = colors.textDefault,
                    fontWeight = FontWeight.SemiBold,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TactileIconButton(
                icon = PixelIcons.ExternalLink,
                contentDescription = "Open in tab",
                variant = TactileButtonVariant.Ghost,
                onClick = {
                    latestOnDismiss()
                    latestOnOpenFullTab(url)
                },
                iconSize = 14.dp,
                visualSize = 30.dp,
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(CohraMetrics.HairlineThin)
                .background(colors.borderDefault.copy(alpha = 0.7f)),
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(456.dp)
                .background(colors.bgSubtle),
        ) {
            if (activity != null) {
                AndroidView(
                    factory = { ctx ->
                        CohraEngineView(ctx).apply {
                            attach(session, overlayMode = true)
                        }
                    },
                    update = { view ->
                        view.attach(session, overlayMode = true)
                    },
                    onRelease = { view ->
                        view.detach()
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
