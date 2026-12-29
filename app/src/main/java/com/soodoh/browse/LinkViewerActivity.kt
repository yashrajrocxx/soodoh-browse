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
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.soodoh.browse.engine.formatDownloadSpeed
import com.soodoh.browse.engine.stripTrackingParams
import com.soodoh.browse.ui.components.ContextMenuSheet
import com.soodoh.browse.ui.components.JsDialogModal
import com.soodoh.browse.ui.components.soodoh.DownloadFlyIntoBarEffect
import com.soodoh.browse.ui.components.soodoh.DownloadProgressRingIcon
import com.soodoh.browse.ui.components.PendingContextMenuUi
import com.soodoh.browse.ui.components.PendingJsDialogUi
import com.soodoh.browse.ui.components.PendingPermissionUi
import com.soodoh.browse.ui.components.PendingSslErrorUi
import com.soodoh.browse.ui.components.PermissionRequestDialog
import com.soodoh.browse.ui.components.SiteFavicon
import com.soodoh.browse.ui.components.SoodohIcon
import com.soodoh.browse.ui.components.SslErrorDialog
import com.soodoh.browse.ui.components.soodoh.SoodohDropdownDivider
import com.soodoh.browse.ui.components.soodoh.SoodohDropdownItem
import com.soodoh.browse.ui.components.soodoh.SoodohDropdownMenu
import com.soodoh.browse.ui.components.soodoh.TactileButtonVariant
import com.soodoh.browse.ui.components.soodoh.TactileIconButton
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
    val scope = rememberCoroutineScope()
    val cornerRadiusPx = with(density) { 18.dp.toPx() }
    var menuOpen by remember { mutableStateOf(false) }
    var pullProgress by remember { mutableFloatStateOf(0f) }
    var pullArmed by remember { mutableStateOf(false) }
    var pullRefreshing by remember { mutableStateOf(false) }

    LaunchedEffect(pullRefreshing) {
        if (pullRefreshing) {
            delay(550L)
            pullRefreshing = false
        }
    }

    val effectiveBarArgb = hostToolbarColor ?: themeColorArgb
    val targetBarBg = remember(effectiveBarArgb, colors.bgSidebar) {
        if (effectiveBarArgb != null) Color(effectiveBarArgb).copy(alpha = 1f) else colors.bgSidebar
    }
    val barBg by animateColorAsState(
        targetValue = targetBarBg,
        animationSpec = tween(durationMillis = 220, easing = SoodohMotion.SheetEasing),
        label = "ct_bar_bg",
    )
    val darkBar = remember(targetBarBg) { targetBarBg.luminance() < 0.45f }
    val barInk = if (darkBar) Color(0xFFF5F5F4) else Color(0xFF141413)
    val barMuted = barInk.copy(alpha = 0.68f)
    val targetNavBg = remember(hostNavBarColor, colors.bgSubtle) {
        if (hostNavBarColor != null) Color(hostNavBarColor).copy(alpha = 1f) else colors.bgSubtle
    }
    val darkNavBar = remember(targetNavBg) { targetNavBg.luminance() < 0.45f }

    val view = LocalView.current

    val host = remember(tabState.url) { extractCleanHost(tabState.url).ifBlank { "Link" } }
    val isSecure = tabState.url.startsWith("https://")
    val animProgress by animateFloatAsState(
        targetValue = if (tabState.isLoading) (tabState.progress / 100f).coerceIn(0.06f, 0.98f) else 0f,
        animationSpec = SoodohMotion.snappySpring(),
        label = "ct_progress",
    )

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
        val minSheetPx = if (isPartialMode) partialInitialHeightPx.toFloat().coerceIn(fullHeightPx * 0.35f, fullHeightPx * 0.9f) else fullHeightPx

        val sheetHeightAnim = remember(isPartialMode, minSheetPx) { Animatable(if (isPartialMode) minSheetPx else fullHeightPx) }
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
        val sheetShape = if (isPartialMode && expandedFraction < 0.98f) {
            RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
        } else {
            RoundedCornerShape(0.dp)
        }

        // Translucent backdrop lets the calling app stay visible behind partial Custom Tabs.
        if (isPartialMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.28f + expandedFraction * 0.14f))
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
                .background(barBg),
        ) {
            // Optional draggable handle for Partial Custom Tabs
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (!isPartialMode || expandedFraction > 0.96f) Modifier.statusBarsPadding() else Modifier)
                    .then(
                        if (isPartialMode && partialResizable) {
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
                    ),
            ) {
                if (isPartialMode) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(36.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(barInk.copy(alpha = 0.24f)),
                        )
                    }
                }

                // Compact Custom Tab toolbar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                        .height(44.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    TactileIconButton(
                        icon = PixelIcons.Close,
                        contentDescription = "Close",
                        variant = TactileButtonVariant.Soft,
                        onClick = onClose,
                        iconSize = 15.dp,
                        visualSize = 34.dp,
                    )

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SiteFavicon(domainOrUrl = host, size = 18.dp, cornerRadius = 4.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            if (showTitle) {
                                BasicText(
                                    text = tabState.title.ifBlank { host },
                                    style = SoodohType.Label.copy(
                                        color = barInk,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (isSecure) {
                                    SoodohIcon(
                                        imageVector = PixelIcons.Lock,
                                        contentDescription = null,
                                        tint = barMuted,
                                        modifier = Modifier.size(10.dp),
                                    )
                                }
                                BasicText(
                                    text = host,
                                    style = SoodohType.Caption.copy(color = if (showTitle) barMuted else barInk),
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

                    TactileIconButton(
                        icon = PixelIcons.ExternalLink,
                        contentDescription = "Open in soodoh-browse",
                        variant = TactileButtonVariant.Soft,
                        onClick = { onOpenInBrowser(tabState.url) },
                        iconSize = 15.dp,
                        visualSize = 34.dp,
                    )

                    Box {
                        TactileIconButton(
                            icon = PixelIcons.MoreVertical,
                            contentDescription = "More options",
                            variant = TactileButtonVariant.Soft,
                            onClick = { menuOpen = true },
                            iconSize = 15.dp,
                            visualSize = 34.dp,
                        )
                        SoodohDropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                        ) {
                            SoodohDropdownItem(
                                icon = PixelIcons.Reload,
                                label = "Reload",
                                onClick = {
                                    menuOpen = false
                                    session.reload()
                                },
                            )
                            SoodohDropdownItem(
                                icon = PixelIcons.Copy,
                                label = "Copy link",
                                onClick = {
                                    menuOpen = false
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("Clean URL", stripTrackingParams(tabState.url)))
                                },
                            )
                            SoodohDropdownItem(
                                icon = PixelIcons.Share,
                                label = "Share",
                                onClick = {
                                    menuOpen = false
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
                                },
                            )
                            SoodohDropdownItem(
                                icon = PixelIcons.Monitor,
                                label = if (tabState.desktopMode) "Mobile site" else "Desktop site",
                                onClick = {
                                    menuOpen = false
                                    val next = !tabState.desktopMode
                                    SoodohPreferences.setDesktopModeForSite(context, tabState.url, next)
                                    session.applyDesktopMode(next, reload = true)
                                },
                            )
                            SoodohDropdownDivider()
                            SoodohDropdownItem(
                                icon = PixelIcons.ExternalLink,
                                label = "Open in soodoh-browse",
                                onClick = {
                                    menuOpen = false
                                    onOpenInBrowser(tabState.url)
                                },
                            )
                        }
                    }
                }
            }

            if (animProgress > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .height(SoodohMetrics.ProgressBarHeight)
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors.basicGrayAlpha8),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(animProgress)
                            .fillMaxHeight()
                            .background(colors.brand500),
                    )
                }
            }

            val viewportShape = remember { RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp) }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(viewportShape)
                    .background(colors.bgSubtle)
                    .border(SoodohMetrics.HairlineThin, colors.borderDefault, viewportShape),
            ) {
                AndroidView(
                    factory = { ctx ->
                        SoodohEngineView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                            outlineProvider = object : ViewOutlineProvider() {
                                override fun getOutline(view: View, outline: Outline) {
                                    if (view.width <= 0 || view.height <= 0) return
                                    outline.setRoundRect(0, 0, view.width, (view.height + cornerRadiusPx).toInt(), cornerRadiusPx)
                                }
                            }
                            clipToOutline = true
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

                val animPull by animateFloatAsState(
                    targetValue = if (pullRefreshing) 0.78f else pullProgress,
                    animationSpec = SoodohMotion.snappySpring(),
                    label = "ct_pull_refresh",
                )
                if (animPull > 0.02f) {
                    val pullMaxOffsetPx = with(density) { 74.dp.toPx() }
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .graphicsLayer {
                                translationY = (animPull * pullMaxOffsetPx) - 18.dp.toPx()
                                alpha = (animPull * 1.8f).coerceIn(0f, 1f)
                                val s = 0.78f + animPull * 0.22f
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
                                .graphicsLayer { rotationZ = if (pullRefreshing) 360f else animPull * 300f },
                        )
                    }
                }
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
