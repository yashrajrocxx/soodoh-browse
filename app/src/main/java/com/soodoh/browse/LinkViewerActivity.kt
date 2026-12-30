package com.soodoh.browse

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color as AndroidColor
import android.graphics.Outline
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.browser.customtabs.CustomTabsCallback
import androidx.browser.customtabs.CustomTabsIntent
import androidx.browser.customtabs.CustomTabsSessionToken
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cefrium.CefriumBrowser
import com.cefrium.CefriumContextMenu
import com.cefrium.CefriumJsDialogType
import com.cefrium.CefriumPermissionRequest
import com.cefrium.CefriumSslError
import com.soodoh.browse.customtabs.CustomTabSessionRegistry
import com.soodoh.browse.engine.DownloadStatus
import com.soodoh.browse.engine.SitePermissionHelper
import com.soodoh.browse.engine.SoodohDownloadManager
import com.soodoh.browse.engine.SoodohEngine
import com.soodoh.browse.engine.SoodohEngineView
import com.soodoh.browse.engine.SoodohPreferences
import com.soodoh.browse.engine.SoodohTabDelegate
import com.soodoh.browse.engine.SoodohTabSession
import com.soodoh.browse.engine.extractCleanHost
import com.soodoh.browse.engine.stripTrackingParams
import com.soodoh.browse.ui.components.ContextMenuSheet
import com.soodoh.browse.ui.components.JsDialogModal
import com.soodoh.browse.ui.components.PendingContextMenuUi
import com.soodoh.browse.ui.components.PendingJsDialogUi
import com.soodoh.browse.ui.components.PendingPermissionUi
import com.soodoh.browse.ui.components.PendingSslErrorUi
import com.soodoh.browse.ui.components.PermissionRequestDialog
import com.soodoh.browse.ui.components.SiteFavicon
import com.soodoh.browse.ui.components.SoodohIcon
import com.soodoh.browse.ui.components.SslErrorDialog
import com.soodoh.browse.ui.components.soodoh.DownloadFlyIntoBarEffect
import com.soodoh.browse.ui.components.soodoh.DownloadProgressRingIcon
import com.soodoh.browse.ui.components.soodoh.SoodohDropdownDivider
import com.soodoh.browse.ui.components.soodoh.SoodohDropdownHeader
import com.soodoh.browse.ui.components.soodoh.SoodohDropdownItem
import com.soodoh.browse.ui.components.soodoh.SoodohDropdownMenu
import com.soodoh.browse.ui.icons.PixelIcons
import com.soodoh.browse.ui.motion.SoodohMotion
import com.soodoh.browse.ui.theme.Soodoh
import com.soodoh.browse.ui.theme.SoodohMetrics
import com.soodoh.browse.ui.theme.SoodohTheme
import com.soodoh.browse.ui.theme.SoodohType
import com.soodoh.browse.ui.theme.ThemePreference
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Android Custom Tabs Activity embedded inside the calling app's task.
 *
 * - Runs in the host app's task stack (no separate Recents card, instant close back to caller).
 * - Connects to [CustomTabSessionRegistry] when launched via `CustomTabsIntent` to report
 *   TAB_SHOWN / NAVIGATION_STARTED / NAVIGATION_FINISHED / NAVIGATION_FAILED / TAB_HIDDEN.
 * - Supports host-configured toolbar colors, title visibility, and Partial Custom Tabs
 *   (draggable bottom sheet leaving the host app visible behind it).
 * - Runs on the full Cefrium Chromium 158 runtime with `adblock-rust` active.
 */
class LinkViewerActivity : ComponentActivity() {
    private lateinit var session: SoodohTabSession
    private var customTabToken: CustomTabsSessionToken? = null
    private var hostToolbarColor by mutableStateOf<Int?>(null)
    private var hostNavBarColor by mutableStateOf<Int?>(null)
    private var showTitleInBar by mutableStateOf(true)
    private var partialInitialHeightPx by mutableStateOf(0)
    private var partialResizable by mutableStateOf(true)
    private var lastNavLoading by mutableStateOf(false)

    private var themeColorArgb by mutableStateOf<Int?>(null)
    private var pendingPermission by mutableStateOf<PendingPermissionUi?>(null)
    private var pendingOsPermissionRequest: CefriumPermissionRequest? = null
    private var pendingJsDialog by mutableStateOf<PendingJsDialogUi?>(null)
    private var pendingSslError by mutableStateOf<PendingSslErrorUi?>(null)
    private var pendingContextMenu by mutableStateOf<PendingContextMenuUi?>(null)

    private val sitePermissionsLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        val req = pendingOsPermissionRequest
        pendingOsPermissionRequest = null
        if (req != null) {
            if (SitePermissionHelper.shouldGrantAfterResult(this, req, results)) {
                req.grant()
            } else {
                req.deny()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        val initialUrl = intent?.dataString?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
        if (initialUrl == null) {
            finish()
            return
        }

        parseCustomTabsExtras(intent)

        SoodohDownloadManager.init(applicationContext)

        session = SoodohEngine.createSession(
            private = false,
            delegate = object : SoodohTabDelegate {
                override fun onPermissionRequest(session: SoodohTabSession, request: CefriumPermissionRequest) {
                    pendingPermission = PendingPermissionUi("ct", request)
                }

                override fun onPermissionRequestCanceled(session: SoodohTabSession, request: CefriumPermissionRequest) {
                    if (pendingPermission?.request === request) pendingPermission = null
                }

                override fun onJsDialog(
                    session: SoodohTabSession,
                    type: CefriumJsDialogType,
                    message: String,
                    defaultPrompt: String,
                    callback: CefriumBrowser.JsDialogCallback,
                ) {
                    pendingJsDialog = PendingJsDialogUi("ct", type, message, defaultPrompt, callback)
                }

                override fun onSslError(
                    session: SoodohTabSession,
                    error: CefriumSslError,
                    callback: CefriumBrowser.SslErrorCallback,
                ) {
                    pendingSslError = PendingSslErrorUi("ct", error, callback)
                }

                override fun onContextMenuRequest(session: SoodohTabSession, menu: CefriumContextMenu): Boolean {
                    pendingContextMenu = PendingContextMenuUi("ct", menu)
                    return true
                }

                override fun onCreateWindowPopup(
                    session: SoodohTabSession,
                    popupBrowser: CefriumBrowser,
                    targetUrl: String,
                    userGesture: Boolean,
                ): Boolean {
                    runCatching { popupBrowser.close() }
                    if (targetUrl.isNotBlank()) session.loadUrl(targetUrl)
                    return true
                }

                override fun onCreateWindow(
                    session: SoodohTabSession,
                    targetUrl: String,
                    userGesture: Boolean,
                ): Boolean {
                    if (targetUrl.isNotBlank()) session.loadUrl(targetUrl)
                    return true
                }

                override fun onThemeColorChanged(session: SoodohTabSession, colorArgb: Int?) {
                    themeColorArgb = colorArgb
                }

                override fun onFullscreenChanged(session: SoodohTabSession, fullscreen: Boolean) {
                    val controller = WindowCompat.getInsetsController(window, window.decorView)
                    if (fullscreen) {
                        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        controller.hide(WindowInsetsCompat.Type.systemBars())
                        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    } else {
                        controller.show(WindowInsetsCompat.Type.systemBars())
                        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    }
                }
            },
        )
        session.loadUrl(initialUrl)

        setContent {
            val tabState by session.state.collectAsStateWithLifecycle()
            LaunchedEffect(tabState.isLoading, tabState.lastError) {
                if (tabState.isLoading && !lastNavLoading) {
                    CustomTabSessionRegistry.notifyNavigationEvent(customTabToken, CustomTabsCallback.NAVIGATION_STARTED)
                } else if (!tabState.isLoading && lastNavLoading) {
                    val event = if (tabState.lastError != null) {
                        CustomTabsCallback.NAVIGATION_FAILED
                    } else {
                        CustomTabsCallback.NAVIGATION_FINISHED
                    }
                    CustomTabSessionRegistry.notifyNavigationEvent(customTabToken, event)
                }
                lastNavLoading = tabState.isLoading
            }

            val webDarkPref by SoodohPreferences.darkModeWebsites.collectAsStateWithLifecycle()
            val themePref = when (webDarkPref) {
                true -> ThemePreference.DARK
                false -> ThemePreference.LIGHT
                null -> ThemePreference.SYSTEM
            }

            SoodohTheme(preference = themePref) {
                CustomTabRoot(
                    session = session,
                    hostToolbarColor = hostToolbarColor,
                    hostNavBarColor = hostNavBarColor,
                    themeColorArgb = themeColorArgb,
                    showTitle = showTitleInBar,
                    partialInitialHeightPx = partialInitialHeightPx,
                    partialResizable = partialResizable,
                    onClose = { finish() },
                    onOpenDownloads = {
                        val handoff = Intent(this@LinkViewerActivity, MainActivity::class.java).apply {
                            action = MainActivity.ACTION_OPEN_FROM_VIEWER
                            putExtra(MainActivity.EXTRA_OPEN_DOWNLOADS, true)
                            addFlags(
                                Intent.FLAG_ACTIVITY_NEW_TASK or
                                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                    Intent.FLAG_ACTIVITY_SINGLE_TOP,
                            )
                        }
                        startActivity(handoff)
                        finish()
                    },
                    onOpenInBrowser = { currentUrl ->
                        val handoff = Intent(this@LinkViewerActivity, MainActivity::class.java).apply {
                            action = MainActivity.ACTION_OPEN_FROM_VIEWER
                            putExtra(MainActivity.EXTRA_VIEWER_URL, currentUrl)
                            addFlags(
                                Intent.FLAG_ACTIVITY_NEW_TASK or
                                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                    Intent.FLAG_ACTIVITY_SINGLE_TOP,
                            )
                        }
                        startActivity(handoff)
                        finish()
                    },
                    pendingPermission = pendingPermission,
                    onPermissionDecision = { allow ->
                        val req = pendingPermission?.request
                        pendingPermission = null
                        if (req != null) {
                            if (!allow) {
                                req.deny()
                            } else {
                                val missing = SitePermissionHelper.missingPermissions(this@LinkViewerActivity, req)
                                if (missing.isEmpty()) {
                                    req.grant()
                                } else {
                                    pendingOsPermissionRequest = req
                                    sitePermissionsLauncher.launch(missing)
                                }
                            }
                        }
                    },
                    pendingJsDialog = pendingJsDialog,
                    onJsDialogDecision = { ok, text ->
                        pendingJsDialog?.callback?.continueDialog(ok, text)
                        pendingJsDialog = null
                    },
                    pendingSslError = pendingSslError,
                    onSslDecision = { proceed ->
                        pendingSslError?.callback?.let { if (proceed) it.proceed() else it.cancel() }
                        pendingSslError = null
                    },
                    pendingContextMenu = pendingContextMenu,
                    onDismissContextMenu = {
                        pendingContextMenu?.menu?.cancel()
                        pendingContextMenu = null
                    },
                )
            }
        }
    }

    private fun parseCustomTabsExtras(incoming: Intent) {
        customTabToken = CustomTabsSessionToken.getSessionTokenFromIntent(incoming)

        val isDarkNow = SoodohPreferences.effectiveDarkMode(this)
        val colorScheme = if (isDarkNow) {
            CustomTabsIntent.COLOR_SCHEME_DARK
        } else {
            CustomTabsIntent.COLOR_SCHEME_LIGHT
        }
        val params = runCatching {
            CustomTabsIntent.getColorSchemeParams(incoming, colorScheme)
        }.getOrNull()
        hostToolbarColor = params?.toolbarColor
            ?: if (incoming.hasExtra(CustomTabsIntent.EXTRA_TOOLBAR_COLOR)) {
                incoming.getIntExtra(CustomTabsIntent.EXTRA_TOOLBAR_COLOR, 0)
            } else {
                null
            }
        hostNavBarColor = params?.navigationBarColor
            ?: if (incoming.hasExtra(CustomTabsIntent.EXTRA_NAVIGATION_BAR_COLOR)) {
                incoming.getIntExtra(CustomTabsIntent.EXTRA_NAVIGATION_BAR_COLOR, 0)
            } else {
                null
            }

        val titleVis = incoming.getIntExtra(
            CustomTabsIntent.EXTRA_TITLE_VISIBILITY_STATE,
            CustomTabsIntent.SHOW_PAGE_TITLE,
        )
        showTitleInBar = titleVis != CustomTabsIntent.NO_TITLE

        val requestedHeight = incoming.getIntExtra(
            CustomTabsIntent.EXTRA_INITIAL_ACTIVITY_HEIGHT_PX,
            0,
        )
        partialInitialHeightPx = requestedHeight.coerceAtLeast(0)

        val resizeBehavior = incoming.getIntExtra(
            CustomTabsIntent.EXTRA_ACTIVITY_HEIGHT_RESIZE_BEHAVIOR,
            CustomTabsIntent.ACTIVITY_HEIGHT_DEFAULT,
        )
        partialResizable = resizeBehavior != CustomTabsIntent.ACTIVITY_HEIGHT_FIXED
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        parseCustomTabsExtras(intent)
        val url = intent.dataString?.takeIf { it.startsWith("http://") || it.startsWith("https://") } ?: return
        if (::session.isInitialized) {
            session.loadUrl(url)
        }
    }

    override fun onResume() {
        super.onResume()
        CustomTabSessionRegistry.notifyTabShown(customTabToken)
        if (::session.isInitialized) session.onResume()
    }

    override fun onPause() {
        CustomTabSessionRegistry.notifyTabHidden(customTabToken)
        // Keep Chromium SurfaceView alive behind translucent system sheets (Share Sheet, choosers).
        super.onPause()
    }

    override fun onStop() {
        if (::session.isInitialized && !isChangingConfigurations) session.onPause()
        super.onStop()
    }

    override fun onDestroy() {
        pendingPermission?.request?.deny()
        pendingJsDialog?.callback?.continueDialog(false, "")
        pendingSslError?.callback?.cancel()
        pendingContextMenu?.menu?.cancel()
        if (::session.isInitialized) session.close()
        super.onDestroy()
    }
}

@Composable
private fun CustomTabRoot(
    session: SoodohTabSession,
    hostToolbarColor: Int?,
    hostNavBarColor: Int?,
    themeColorArgb: Int?,
    showTitle: Boolean,
    partialInitialHeightPx: Int,
    partialResizable: Boolean,
    onClose: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenInBrowser: (String) -> Unit,
    pendingPermission: PendingPermissionUi?,
    onPermissionDecision: (Boolean) -> Unit,
    pendingJsDialog: PendingJsDialogUi?,
    onJsDialogDecision: (Boolean, String) -> Unit,
    pendingSslError: PendingSslErrorUi?,
    onSslDecision: (Boolean) -> Unit,
    pendingContextMenu: PendingContextMenuUi?,
    onDismissContextMenu: () -> Unit,
) {
    val tabState by session.state.collectAsStateWithLifecycle()
    val managedDownloads by SoodohDownloadManager.downloads.collectAsStateWithLifecycle()
    val globalAdBlockEnabled by SoodohPreferences.adBlockEnabled.collectAsStateWithLifecycle()
    val shieldDisabledHosts by SoodohPreferences.shieldDisabledHosts.collectAsStateWithLifecycle()

    val activeDownloads = remember(managedDownloads) { managedDownloads.filter { it.isActive } }
    val hasActiveDownload = activeDownloads.isNotEmpty()
    val aggregateDlProgress = remember(activeDownloads) {
        if (activeDownloads.isEmpty()) 0f
        else activeDownloads.map { it.progress }.average().toFloat().coerceIn(0f, 1f)
    }
    var seenDlIds by remember { mutableStateOf(managedDownloads.map { it.id }.toSet()) }
    var dlFlyNonce by remember { mutableStateOf(0) }
    var dlCompleteFlash by remember { mutableStateOf(false) }
    var prevActiveCount by remember { mutableStateOf(activeDownloads.size) }
    LaunchedEffect(managedDownloads) {
        val currentIds = managedDownloads.map { it.id }.toSet()
        val addedActive = managedDownloads.any { it.isActive && it.id !in seenDlIds }
        if (addedActive) dlFlyNonce++
        if (prevActiveCount > 0 && activeDownloads.isEmpty() && managedDownloads.firstOrNull()?.status == DownloadStatus.COMPLETED) {
            dlCompleteFlash = true
        }
        prevActiveCount = activeDownloads.size
        seenDlIds = currentIds
    }
    LaunchedEffect(dlCompleteFlash) {
        if (dlCompleteFlash) {
            delay(2800L)
            dlCompleteFlash = false
        }
    }

    val colors = Soodoh.colors
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val view = LocalView.current

    var menuOpen by remember { mutableStateOf(false) }
    var pullProgress by remember { mutableFloatStateOf(0f) }
    var pullArmed by remember { mutableStateOf(false) }
    var pullRefreshing by remember { mutableStateOf(false) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(pullRefreshing) {
        if (pullRefreshing) {
            delay(550L)
            pullRefreshing = false
        }
    }
    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(1800L)
            toastMessage = null
        }
    }

    val host = remember(tabState.url) { extractCleanHost(tabState.url).ifBlank { "Link" } }
    val isSecure = remember(tabState.url) { tabState.url.startsWith("https://") }
    val shieldsActiveForSite = remember(globalAdBlockEnabled, shieldDisabledHosts, tabState.url) {
        globalAdBlockEnabled && !SoodohPreferences.isShieldDisabledForHost(tabState.url)
    }

    val effectiveBarArgb = hostToolbarColor ?: themeColorArgb
    val targetBarBg = remember(effectiveBarArgb, colors.bgCard) {
        if (effectiveBarArgb != null) Color(effectiveBarArgb).copy(alpha = 1f) else colors.bgCard
    }
    val barBg by animateColorAsState(
        targetValue = targetBarBg,
        animationSpec = tween(durationMillis = 220, easing = SoodohMotion.SheetEasing),
        label = "ct_bar_bg",
    )
    val darkBar = remember(targetBarBg) { targetBarBg.luminance() < 0.45f }
    val barInk = if (darkBar) Color(0xFFF5F5F4) else Color(0xFF141413)
    val barMuted = barInk.copy(alpha = 0.64f)

    val targetNavBg = remember(hostNavBarColor, colors.bgSubtle) {
        if (hostNavBarColor != null) Color(hostNavBarColor).copy(alpha = 1f) else colors.bgSubtle
    }
    val darkNavBar = remember(targetNavBg) { targetNavBg.luminance() < 0.45f }

    val copyCleanLink = remember(context, tabState.url) {
        {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("Clean URL", stripTrackingParams(tabState.url)))
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            toastMessage = "Clean link copied"
        }
    }
    val shareCleanLink = remember(context, tabState.url, tabState.title) {
        {
            val share = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, tabState.title)
                putExtra(Intent.EXTRA_TEXT, stripTrackingParams(tabState.url))
            }
            runCatching {
                val chooser = Intent.createChooser(share, "Share link")
                if (context !is android.app.Activity) {
                    chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
            }
            Unit
        }
    }
    val toggleShields = remember(context, tabState.url, session) {
        {
            val disabledNow = SoodohPreferences.toggleShieldForHost(context, tabState.url)
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            toastMessage = if (disabledNow) "Shields paused for $host" else "Shields active for $host"
            session.reload()
        }
    }

    BackHandler {
        when {
            tabState.isFullscreen -> session.exitFullscreen()
            pendingSslError != null -> onSslDecision(false)
            pendingJsDialog != null -> onJsDialogDecision(false, "")
            pendingPermission != null -> onPermissionDecision(false)
            pendingContextMenu != null -> onDismissContextMenu()
            menuOpen -> menuOpen = false
            !session.goBack() -> onClose()
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val fullHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val isPartialMode = partialInitialHeightPx > 0 && partialInitialHeightPx < fullHeightPx * 0.96f
        val minSheetPx = if (isPartialMode) {
            partialInitialHeightPx.toFloat().coerceIn(fullHeightPx * 0.35f, fullHeightPx * 0.9f)
        } else {
            fullHeightPx
        }

        val sheetHeightAnim = remember(isPartialMode, minSheetPx) {
            Animatable(if (isPartialMode) minSheetPx else fullHeightPx)
        }
        var isDraggingSheet by remember { mutableStateOf(false) }
        var rawSheetHeight by remember { mutableFloatStateOf(if (isPartialMode) minSheetPx else fullHeightPx) }
        val activeHeightPx = if (isDraggingSheet) rawSheetHeight else sheetHeightAnim.value
        val expandedFraction = if (isPartialMode) {
            ((activeHeightPx - minSheetPx) / (fullHeightPx - minSheetPx).coerceAtLeast(1f)).coerceIn(0f, 1f)
        } else {
            1f
        }
        val activeHeightDp = with(density) { activeHeightPx.toDp() }
        val isFullSurface = !isPartialMode || expandedFraction > 0.96f

        if (!view.isInEditMode) {
            LaunchedEffect(darkBar, darkNavBar, isFullSurface, hostNavBarColor) {
                val window = (view.context as? android.app.Activity)?.window ?: return@LaunchedEffect
                val controller = WindowCompat.getInsetsController(window, view)
                if (isFullSurface) {
                    controller.isAppearanceLightStatusBars = !darkBar
                }
                controller.isAppearanceLightNavigationBars = !darkNavBar
                if (hostNavBarColor != null) {
                    @Suppress("DEPRECATION")
                    window.navigationBarColor = hostNavBarColor
                }
            }
        }

        val sheetShape = remember(isPartialMode, expandedFraction < 0.98f) {
            if (isPartialMode && expandedFraction < 0.98f) {
                RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
            } else {
                RoundedCornerShape(0.dp)
            }
        }

        // Translucent backdrop lets the calling app stay visible behind partial Custom Tabs.
        if (isPartialMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.30f + expandedFraction * 0.16f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClose,
                    ),
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .then(if (isPartialMode) Modifier.height(activeHeightDp) else Modifier.fillMaxSize())
                .clip(sheetShape)
                .background(barBg)
                .then(if (!tabState.isFullscreen) Modifier.navigationBarsPadding() else Modifier),
        ) {
            if (!tabState.isFullscreen) {
                CustomTabTopBar(
                    host = host,
                    title = tabState.title,
                    isSecure = isSecure,
                    showTitle = showTitle,
                    isPartialMode = isPartialMode,
                    partialResizable = partialResizable,
                    isFullSurface = isFullSurface,
                    barInk = barInk,
                    barMuted = barMuted,
                    isLoading = tabState.isLoading,
                    progress = tabState.progress,
                    canGoForward = tabState.canGoForward,
                    desktopMode = tabState.desktopMode,
                    shieldsActive = shieldsActiveForSite,
                    hasActiveDownload = hasActiveDownload,
                    dlCompleteFlash = dlCompleteFlash,
                    aggregateDlProgress = aggregateDlProgress,
                    menuOpen = menuOpen,
                    onMenuOpenChange = { menuOpen = it },
                    onClose = onClose,
                    onCopyLink = copyCleanLink,
                    onShare = shareCleanLink,
                    onForward = { session.goForward() },
                    onReloadOrStop = { if (tabState.isLoading) session.stopLoading() else session.reload() },
                    onToggleShields = toggleShields,
                    onToggleDesktopMode = {
                        val next = !tabState.desktopMode
                        SoodohPreferences.setDesktopModeForSite(context, tabState.url, next)
                        session.applyDesktopMode(next, reload = true)
                    },
                    onOpenDownloads = onOpenDownloads,
                    onOpenInBrowser = { onOpenInBrowser(tabState.url) },
                    dragModifier = if (isPartialMode && partialResizable) {
                        Modifier.pointerInput(minSheetPx, fullHeightPx) {
                            detectVerticalDragGestures(
                                onDragStart = {
                                    isDraggingSheet = true
                                    rawSheetHeight = sheetHeightAnim.value
                                },
                                onDragEnd = {
                                    val h = rawSheetHeight
                                    isDraggingSheet = false
                                    when {
                                        h < minSheetPx * 0.62f -> onClose()
                                        h > (minSheetPx + fullHeightPx) * 0.5f -> scope.launch {
                                            sheetHeightAnim.snapTo(h)
                                            sheetHeightAnim.animateTo(fullHeightPx, SoodohMotion.smoothSpring())
                                        }
                                        else -> scope.launch {
                                            sheetHeightAnim.snapTo(h)
                                            sheetHeightAnim.animateTo(minSheetPx, SoodohMotion.smoothSpring())
                                        }
                                    }
                                },
                                onDragCancel = {
                                    val h = rawSheetHeight
                                    isDraggingSheet = false
                                    scope.launch {
                                        sheetHeightAnim.snapTo(h)
                                        sheetHeightAnim.animateTo(minSheetPx, SoodohMotion.smoothSpring())
                                    }
                                },
                                onVerticalDrag = { change, amount ->
                                    change.consume()
                                    rawSheetHeight = (rawSheetHeight - amount).coerceIn(minSheetPx * 0.35f, fullHeightPx)
                                },
                            )
                        }
                    } else {
                        Modifier
                    },
                )
            }

            // Seamless Chromium viewport (top-bar-only minimal layout)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(colors.bgSubtle),
            ) {
                AndroidView(
                    factory = { ctx ->
                        SoodohEngineView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                            onPullProgress = { p, armed ->
                                if (!pullRefreshing) {
                                    pullProgress = p
                                    pullArmed = armed
                                }
                            }
                            onPullRelease = { shouldRefresh ->
                                pullProgress = 0f
                                pullArmed = false
                                if (shouldRefresh) pullRefreshing = true
                            }
                            attach(session)
                        }
                    },
                    onRelease = {
                        it.onPullProgress = null
                        it.onPullRelease = null
                        it.detach()
                    },
                    modifier = Modifier.fillMaxSize(),
                )

                CustomTabPullIndicator(
                    pullProgress = pullProgress,
                    pullArmed = pullArmed,
                    pullRefreshing = pullRefreshing,
                    modifier = Modifier.align(Alignment.TopCenter),
                )

                CustomTabToast(
                    message = toastMessage,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 18.dp),
                )
            }
        }

        DownloadFlyIntoBarEffect(
            triggerNonce = dlFlyNonce,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 60.dp, end = 64.dp),
        )

        PermissionRequestDialog(
            pending = pendingPermission,
            onAllow = { onPermissionDecision(true) },
            onDeny = { onPermissionDecision(false) },
        )
        JsDialogModal(
            pending = pendingJsDialog,
            onResult = onJsDialogDecision,
        )
        SslErrorDialog(
            pending = pendingSslError,
            onCancel = { onSslDecision(false) },
            onProceed = { onSslDecision(true) },
        )
        ContextMenuSheet(
            pending = pendingContextMenu,
            onDismiss = onDismissContextMenu,
        )
    }
}

@Composable
private fun CustomTabTopBar(
    host: String,
    title: String,
    isSecure: Boolean,
    showTitle: Boolean,
    isPartialMode: Boolean,
    partialResizable: Boolean,
    isFullSurface: Boolean,
    barInk: Color,
    barMuted: Color,
    isLoading: Boolean,
    progress: Int,
    canGoForward: Boolean,
    desktopMode: Boolean,
    shieldsActive: Boolean,
    hasActiveDownload: Boolean,
    dlCompleteFlash: Boolean,
    aggregateDlProgress: Float,
    menuOpen: Boolean,
    onMenuOpenChange: (Boolean) -> Unit,
    onClose: () -> Unit,
    onCopyLink: () -> Unit,
    onShare: () -> Unit,
    onForward: () -> Unit,
    onReloadOrStop: () -> Unit,
    onToggleShields: () -> Unit,
    onToggleDesktopMode: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenInBrowser: () -> Unit,
    dragModifier: Modifier,
    modifier: Modifier = Modifier,
) {
    val pillBg = barInk.copy(alpha = 0.055f)
    val pillBorder = barInk.copy(alpha = 0.08f)
    val dividerColor = barInk.copy(alpha = 0.08f)
    val pillShape = remember { RoundedCornerShape(13.dp) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (isFullSurface) Modifier.statusBarsPadding() else Modifier)
            .then(dragModifier),
    ) {
        if (isPartialMode && partialResizable) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 7.dp, bottom = 1.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(34.dp)
                        .height(3.5.dp)
                        .clip(CircleShape)
                        .background(barInk.copy(alpha = 0.22f)),
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CustomTabIconButton(
                icon = PixelIcons.Close,
                contentDescription = "Close",
                tint = barInk,
                surface = Color.Transparent,
                size = 36.dp,
                iconSize = 16.dp,
                onClick = onClose,
            )

            // Minimal interactive identity pill — tap to copy clean tracking-free link
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(pillShape)
                    .background(pillBg)
                    .border(SoodohMetrics.HairlineThin, pillBorder, pillShape)
                    .clickable(onClick = onCopyLink)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SiteFavicon(domainOrUrl = host, size = 16.dp, cornerRadius = 4.dp)
                Column(modifier = Modifier.weight(1f)) {
                    if (showTitle) {
                        BasicText(
                            text = title.ifBlank { host },
                            style = SoodohType.Label.copy(
                                color = barInk,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        if (isSecure) {
                            SoodohIcon(
                                imageVector = PixelIcons.Lock,
                                contentDescription = null,
                                tint = barMuted,
                                modifier = Modifier.size(9.5.dp),
                            )
                        }
                        BasicText(
                            text = host,
                            style = SoodohType.Caption.copy(
                                color = if (showTitle) barMuted else barInk,
                                fontSize = if (showTitle) 10.5.sp else 12.5.sp,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (hasActiveDownload || dlCompleteFlash) {
                DownloadProgressRingIcon(
                    progress = aggregateDlProgress,
                    isComplete = dlCompleteFlash && !hasActiveDownload,
                    onClick = onOpenDownloads,
                )
            }

            CustomTabIconButton(
                icon = PixelIcons.ExternalLink,
                contentDescription = "Open in Soodoh Browse",
                tint = barInk,
                surface = Color.Transparent,
                size = 36.dp,
                iconSize = 15.dp,
                onClick = onOpenInBrowser,
            )

            Box {
                CustomTabIconButton(
                    icon = PixelIcons.MoreVertical,
                    contentDescription = "More options",
                    tint = barInk,
                    surface = Color.Transparent,
                    size = 36.dp,
                    iconSize = 16.dp,
                    onClick = { onMenuOpenChange(true) },
                )
                SoodohDropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { onMenuOpenChange(false) },
                ) {
                    SoodohDropdownHeader(
                        title = host,
                        subtitle = if (isSecure) "Secure · Shields ${if (shieldsActive) "on" else "paused"}" else "Not secure",
                    )
                    SoodohDropdownDivider()
                    if (canGoForward) {
                        SoodohDropdownItem(
                            icon = PixelIcons.ArrowRight,
                            label = "Forward",
                            onClick = {
                                onMenuOpenChange(false)
                                onForward()
                            },
                        )
                    }
                    SoodohDropdownItem(
                        icon = if (isLoading) PixelIcons.Close else PixelIcons.Reload,
                        label = if (isLoading) "Stop loading" else "Reload",
                        onClick = {
                            onMenuOpenChange(false)
                            onReloadOrStop()
                        },
                    )
                    SoodohDropdownItem(
                        icon = PixelIcons.Share,
                        label = "Share link",
                        onClick = {
                            onMenuOpenChange(false)
                            onShare()
                        },
                    )
                    SoodohDropdownItem(
                        icon = PixelIcons.Copy,
                        label = "Copy clean link",
                        onClick = {
                            onMenuOpenChange(false)
                            onCopyLink()
                        },
                    )
                    SoodohDropdownItem(
                        icon = PixelIcons.Shield,
                        label = if (shieldsActive) "Pause Shields for site" else "Enable Shields for site",
                        onClick = {
                            onMenuOpenChange(false)
                            onToggleShields()
                        },
                    )
                    SoodohDropdownItem(
                        icon = PixelIcons.Monitor,
                        label = if (desktopMode) "Mobile site" else "Desktop site",
                        onClick = {
                            onMenuOpenChange(false)
                            onToggleDesktopMode()
                        },
                    )
                    SoodohDropdownDivider()
                    SoodohDropdownItem(
                        icon = PixelIcons.ExternalLink,
                        label = "Open in Soodoh Browse",
                        onClick = {
                            onMenuOpenChange(false)
                            onOpenInBrowser()
                        },
                    )
                }
            }
        }

        Box(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(SoodohMetrics.HairlineThin)
                    .background(dividerColor),
            )
            CustomTabProgressBar(
                isLoading = isLoading,
                progress = progress,
                modifier = Modifier.align(Alignment.BottomStart),
            )
        }
    }
}

@Composable
private fun CustomTabProgressBar(
    isLoading: Boolean,
    progress: Int,
    modifier: Modifier = Modifier,
) {
    val colors = Soodoh.colors
    val targetProgress = if (isLoading) (progress / 100f).coerceIn(0.08f, 0.98f) else 0f
    val animProgressState = animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = SoodohMotion.snappySpring(),
        label = "ct_progress",
    )
    val visible by remember { derivedStateOf { animProgressState.value > 0.01f } }
    if (visible) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(2.dp)
                .graphicsLayer {
                    scaleX = animProgressState.value.coerceIn(0f, 1f)
                    transformOrigin = TransformOrigin(0f, 0.5f)
                }
                .background(colors.brand500),
        )
    }
}

@Composable
private fun CustomTabPullIndicator(
    pullProgress: Float,
    pullArmed: Boolean,
    pullRefreshing: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = Soodoh.colors
    val density = LocalDensity.current
    val animPullState = animateFloatAsState(
        targetValue = if (pullRefreshing) 0.78f else pullProgress,
        animationSpec = SoodohMotion.snappySpring(),
        label = "ct_pull_refresh",
    )
    val visible by remember { derivedStateOf { animPullState.value > 0.02f } }
    if (visible) {
        val pullMaxOffsetPx = with(density) { 74.dp.toPx() }
        val topInsetPx = with(density) { 18.dp.toPx() }
        Box(
            modifier = modifier
                .graphicsLayer {
                    val p = animPullState.value
                    translationY = (p * pullMaxOffsetPx) - topInsetPx
                    alpha = (p * 1.8f).coerceIn(0f, 1f)
                    val s = 0.78f + p * 0.22f
                    scaleX = s
                    scaleY = s
                }
                .size(40.dp)
                .clip(CircleShape)
                .background(if (pullArmed || pullRefreshing) colors.brand500 else colors.bgCard)
                .border(
                    width = SoodohMetrics.Hairline,
                    color = if (pullArmed || pullRefreshing) colors.brand500 else colors.borderDarker,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            SoodohIcon(
                imageVector = PixelIcons.Reload,
                contentDescription = "Pull to refresh",
                tint = if (pullArmed || pullRefreshing) colors.onBrand else colors.textDefault,
                modifier = Modifier
                    .size(16.dp)
                    .graphicsLayer { rotationZ = if (pullRefreshing) 360f else animPullState.value * 300f },
            )
        }
    }
}

@Composable
private fun CustomTabIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    surface: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 38.dp,
    iconSize: Dp = 16.dp,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (pressed && enabled) 0.90f else 1f,
        animationSpec = SoodohMotion.snappySpring(),
        label = "ct_btn_scale",
    )
    val shape = remember { RoundedCornerShape(12.dp) }
    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .clip(shape)
            .background(surface)
            .semantics {
                this.contentDescription = contentDescription
                this.role = Role.Button
            }
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        SoodohIcon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
private fun CustomTabToast(
    message: String?,
    modifier: Modifier = Modifier,
) {
    val colors = Soodoh.colors
    val shape = remember { CircleShape }
    AnimatedVisibility(
        visible = message != null,
        enter = fadeIn(tween(150)) + slideInVertically(SoodohMotion.snappySpring()) { it / 2 },
        exit = fadeOut(tween(140)) + slideOutVertically(tween(140)) { it / 2 },
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .clip(shape)
                .background(colors.textDefault)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SoodohIcon(
                imageVector = PixelIcons.Check,
                contentDescription = null,
                tint = colors.bgCard,
                modifier = Modifier.size(13.dp),
            )
            BasicText(
                text = message.orEmpty(),
                style = SoodohType.Caption.copy(
                    color = colors.bgCard,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                ),
            )
        }
    }
}
