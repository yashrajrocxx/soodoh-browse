package com.soodoh.browse

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soodoh.browse.engine.BrowserViewport
import com.soodoh.browse.engine.CefriumTabPool
import com.soodoh.browse.engine.DownloadEvent
import com.soodoh.browse.engine.DownloadNotificationHelper
import com.soodoh.browse.engine.DownloadStatus
import com.soodoh.browse.engine.ExtensionsManager
import com.soodoh.browse.engine.FaviconCache
import com.soodoh.browse.engine.SitePermissionHelper
import com.soodoh.browse.engine.SoodohDownloadManager
import com.soodoh.browse.engine.SoodohEngine
import com.soodoh.browse.engine.SoodohPreferences
import com.soodoh.browse.engine.desktopSiteKey
import com.soodoh.browse.engine.formatDownloadSpeed
import com.soodoh.browse.engine.stripTrackingParams
import com.soodoh.browse.state.BrowserStore
import com.soodoh.browse.state.OverlayPanel
import com.soodoh.browse.ui.components.BottomBarScrollController
import com.soodoh.browse.ui.components.ContextMenuSheet
import com.soodoh.browse.ui.components.FloatingFindPill
import com.soodoh.browse.ui.components.FloatingLinkPeek
import com.soodoh.browse.ui.components.JsDialogModal
import com.soodoh.browse.ui.components.PendingContextMenuUi
import com.soodoh.browse.ui.components.PendingJsDialogUi
import com.soodoh.browse.ui.components.PendingPermissionUi
import com.soodoh.browse.ui.components.PendingSslErrorUi
import com.soodoh.browse.ui.components.PermissionRequestDialog
import com.soodoh.browse.ui.components.SoodohIcon
import com.soodoh.browse.ui.components.SslErrorDialog
import com.soodoh.browse.ui.components.UtilityPanelsHost
import com.soodoh.browse.ui.components.soodoh.UrlBottomSheet
import com.soodoh.browse.ui.components.soodoh.AboutScreen
import com.soodoh.browse.ui.components.soodoh.DownloadFlyIntoBarEffect
import com.soodoh.browse.ui.components.soodoh.ExtensionPopupSheet
import com.soodoh.browse.ui.components.soodoh.ExtensionsScreen
import com.soodoh.browse.ui.components.soodoh.FilterListsScreen
import com.soodoh.browse.ui.components.soodoh.FloatingBottomBar
import com.soodoh.browse.ui.components.soodoh.SettingsDialog
import com.soodoh.browse.ui.components.soodoh.SoodohBottomSheet
import com.soodoh.browse.ui.components.soodoh.SoodohSheetRow
import com.soodoh.browse.ui.components.soodoh.SoodohSidebar
import com.soodoh.browse.ui.components.soodoh.SpeedDialHomepage
import com.soodoh.browse.ui.components.soodoh.LocalHomeVisible
import com.soodoh.browse.ui.components.soodoh.LocalWidgetGradientsEnabled
import com.soodoh.browse.ui.components.soodoh.WidgetsSheet
import com.soodoh.browse.ui.components.soodoh.clearWallpaperPhoto
import com.soodoh.browse.ui.components.soodoh.importWallpaperPhoto
import com.soodoh.browse.ui.components.soodoh.TactileButtonSize
import com.soodoh.browse.ui.components.soodoh.TactileButtonVariant
import com.soodoh.browse.ui.components.soodoh.TactileIconButton
import com.soodoh.browse.ui.components.soodoh.TactileLabelButton
import com.soodoh.browse.ui.components.soodoh.VerticalTabSwitcher
import com.soodoh.browse.ui.components.soodoh.TopTabBar
import com.soodoh.browse.ui.icons.PixelIcons
import com.soodoh.browse.ui.motion.SoodohMotion
import com.soodoh.browse.ui.motion.soodohPress
import com.soodoh.browse.ui.theme.Soodoh
import com.soodoh.browse.ui.theme.SoodohMetrics
import com.soodoh.browse.ui.theme.SoodohType
import com.soodoh.browse.ui.theme.SoodohTheme
import com.soodoh.browse.ui.theme.ThemePreference
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    companion object {
        const val ACTION_OPEN_FROM_VIEWER = "com.soodoh.browse.ACTION_OPEN_FROM_VIEWER"
        const val EXTRA_VIEWER_URL = "extra_viewer_url"
        const val EXTRA_OPEN_DOWNLOADS = "extra_open_downloads"
    }

    private lateinit var tabPool: CefriumTabPool
    private lateinit var browserStore: BrowserStore
    private lateinit var scrollController: BottomBarScrollController

    private var pendingPermission by mutableStateOf<PendingPermissionUi?>(null)
    private var pendingOsPermissionRequest: com.cefrium.CefriumPermissionRequest? = null
    private var pendingJsDialog by mutableStateOf<PendingJsDialogUi?>(null)
    private var pendingSslError by mutableStateOf<PendingSslErrorUi?>(null)
    private var pendingContextMenu by mutableStateOf<PendingContextMenuUi?>(null)
    private var fullscreenTabId by mutableStateOf<String?>(null)

    private val sitePermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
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

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.setDecorFitsSystemWindows(window, false)

        val density = resources.displayMetrics.density
        val minFlingVel = android.view.ViewConfiguration.get(this).scaledMinimumFlingVelocity.toFloat()
        scrollController = BottomBarScrollController(
            travelPx = 88f * density,
            minFlingVelocityPx = minFlingVel,
        )

        tabPool = CefriumTabPool()
        browserStore = BrowserStore(
            context = applicationContext,
            onDestroyWebViews = { ids -> tabPool.destroyTabs(ids) },
        )

        wireEngineCallbacks()
        handleIncomingIntent(intent)

        setContent {
            val state by browserStore.state.collectAsStateWithLifecycle()
            val hibernationTimeout by SoodohPreferences.tabHibernationTimeout.collectAsStateWithLifecycle()
            val preloadPagesMode by SoodohPreferences.preloadPagesMode.collectAsStateWithLifecycle()
            val safeBrowsingMode by SoodohPreferences.safeBrowsingMode.collectAsStateWithLifecycle()
            val desktopSiteDefault by SoodohPreferences.desktopSiteDefault.collectAsStateWithLifecycle()
            val isDark = when (state.settings.themePreference) {
                ThemePreference.SYSTEM -> isSystemInDarkTheme()
                ThemePreference.LIGHT -> false
                ThemePreference.DARK -> true
            }

            // Keep Cefrium engine preferences synchronized with UI settings.
            LaunchedEffect(state.settings.blockAdsAndTrackers) {
                SoodohPreferences.setAdBlockEnabled(applicationContext, state.settings.blockAdsAndTrackers)
            }
            LaunchedEffect(state.settings.blockThirdPartyCookies) {
                SoodohPreferences.setBlockThirdPartyCookies(applicationContext, state.settings.blockThirdPartyCookies)
            }
            LaunchedEffect(state.settings.themePreference) {
                val webDark = when (state.settings.themePreference) {
                    ThemePreference.SYSTEM -> null
                    ThemePreference.LIGHT -> false
                    ThemePreference.DARK -> true
                }
                SoodohPreferences.setDarkModeWebsites(applicationContext, webDark)
            }

            LaunchedEffect(Unit) {
                val domains = state.speedDialFolders.flatMap { f -> f.sites.map { it.domain } }
                FaviconCache.warmUpDomains(domains)
                // Frame 1 (Speed Dial) is now rendered: warm Chromium on the main-thread idle queue
                // so the very first tile tap or URL submit starts immediately.
                SoodohEngine.scheduleIdleWarmUp(applicationContext) {
                    if (SoodohPreferences.preloadPagesMode.value == com.soodoh.browse.engine.PreloadPagesMode.EXTENDED) {
                        val latest = browserStore.state.value
                        SoodohEngine.preconnect("https://${latest.settings.searchEngine.domain}")
                        latest.activeFolder.sites.take(2).forEach { pin ->
                            SoodohEngine.preconnect(pin.url)
                        }
                    }
                }
            }

            LaunchedEffect(state.activeTabId, state.activeTab.navVersion, state.activeTab.isNewTab, state.activeTab.error) {
                scrollController.reset()
            }

            SoodohTheme(preference = state.settings.themePreference) {
                SoodohBrowserRoot(
                    store = browserStore,
                    pool = tabPool,
                    scrollController = scrollController,
                    isDarkTheme = isDark,
                    hibernationTimeout = hibernationTimeout,
                    preloadPagesMode = preloadPagesMode,
                    safeBrowsingMode = safeBrowsingMode,
                    desktopSiteDefault = desktopSiteDefault,
                    pendingPermission = pendingPermission,
                    onPermissionDecision = { allow ->
                        val req = pendingPermission?.request
                        pendingPermission = null
                        if (req != null) {
                            if (!allow) {
                                req.deny()
                            } else {
                                val missing = SitePermissionHelper.missingPermissions(this@MainActivity, req)
                                if (missing.isEmpty()) {
                                    req.grant()
                                } else {
                                    pendingOsPermissionRequest = req
                                    sitePermissionsLauncher.launch(missing)
                                }
                            }
                        }
                    },
                    onEnsureNotificationPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            !DownloadNotificationHelper.hasNotificationPermission(this@MainActivity)
                        ) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    pendingJsDialog = pendingJsDialog,
                    onJsDialogDecision = { ok, input ->
                        pendingJsDialog?.callback?.continueDialog(ok, input)
                        pendingJsDialog = null
                    },
                    pendingSslError = pendingSslError,
                    onSslDecision = { proceed ->
                        pendingSslError?.callback?.let { cb ->
                            if (proceed) cb.proceed() else cb.cancel()
                        }
                        pendingSslError = null
                    },
                    pendingContextMenu = pendingContextMenu,
                    onDismissContextMenu = {
                        pendingContextMenu?.menu?.cancel()
                        pendingContextMenu = null
                    },
                    isFullscreen = fullscreenTabId != null && fullscreenTabId == state.activeTabId,
                    onFullscreenEffect = { fs -> applyFullscreenWindow(fs) },
                )
            }
        }
    }

    private fun wireEngineCallbacks() {
        tabPool.onStateUpdate = { tabId, title, url, progress, isLoading, canBack, canFwd, error ->
            browserStore.onWebViewStateChanged(
                tabId = tabId,
                title = title,
                url = url,
                progress = progress,
                isLoading = isLoading,
                canGoBack = canBack,
                canGoForward = canFwd,
                error = error,
            )
            if (error != null) {
                scrollController.show()
            }
        }

        // Exact Chromium compositor scroll tracking (1:1 finger tracking + fling snap)
        tabPool.onScrollStarted = { _, scrollY, maxScrollY ->
            if (maxScrollY > 0) {
                scrollController.onCompositorScrollStarted(scrollY)
            }
        }
        tabPool.onScrollOffsetChanged = { _, scrollY, maxScrollY, activeGesture ->
            scrollController.onCompositorScroll(
                scrollY = scrollY,
                maxScrollY = maxScrollY,
                isDraggingOrFlinging = activeGesture,
            )
        }
        tabPool.onFlingStarted = { _, scrollY, maxScrollY ->
            scrollController.onCompositorFlingStart(scrollY, maxScrollY)
        }
        tabPool.onScrollEnded = { _, scrollY, maxScrollY ->
            scrollController.onCompositorScrollEnded(scrollY, maxScrollY)
        }
        // Fallback 1:1 drag + VelocityTracker snap strictly for inner-div (`overflow: auto`) SPAs
        tabPool.onFallbackDrag = { _, dyPx ->
            scrollController.onFallbackDrag(dyPx)
        }
        tabPool.onFallbackDragEnd = { _, yVelocityPxPerSec ->
            scrollController.onFallbackDragEnd(yVelocityPxPerSec)
        }
        tabPool.isBottomBarHidden = {
            scrollController.hideFraction > 0.25f
        }
        tabPool.onPullLocked = { locked ->
            scrollController.setPullLocked(locked)
        }

        tabPool.onLinkLongPress = { url ->
            browserStore.openLinkPeek(url)
        }
        tabPool.onDesktopModeChanged = { tabId, isDesktop ->
            browserStore.setTabDesktopMode(tabId, isDesktop)
        }
        tabPool.onContextMenuRequest = { tabId, menu ->
            pendingContextMenu = PendingContextMenuUi(tabId, menu)
        }
        tabPool.onCreateWindow = { targetUrl, isPrivate ->
            browserStore.openNewTab(
                focusSearch = false,
                url = targetUrl,
                switchToIt = true,
                isPrivate = isPrivate,
            )
        }
        tabPool.onAdoptPopupTab = { targetUrl, isPrivate, parentTabId ->
            browserStore.openNewTab(
                focusSearch = false,
                url = targetUrl,
                switchToIt = true,
                isPrivate = isPrivate,
                parentTabId = parentTabId,
                forceWebTab = true,
            )
        }
        tabPool.onClosePopupTab = { tabId ->
            browserStore.closeTab(tabId)
        }
        SoodohDownloadManager.init(applicationContext)
        tabPool.onPermissionRequest = { tabId, request ->
            pendingPermission = PendingPermissionUi(tabId, request)
        }
        tabPool.onPermissionRequestCanceled = { _, request ->
            if (pendingPermission?.request === request) {
                pendingPermission = null
            }
        }
        tabPool.onJsDialog = { tabId, type, message, defaultPrompt, callback ->
            pendingJsDialog = PendingJsDialogUi(tabId, type, message, defaultPrompt, callback)
        }
        tabPool.onSslError = { tabId, error, callback ->
            pendingSslError = PendingSslErrorUi(tabId, error, callback)
        }
        tabPool.onDownloadEvent = { _, _ ->
            // Native Chromium downloads are owned authoritatively by SoodohDownloadManager.
        }
        tabPool.onFindResult = { _, total, activeOrdinal ->
            browserStore.updateFindResult(total, activeOrdinal)
        }
        tabPool.onThemeColorChanged = { tabId, argb ->
            browserStore.updateTabThemeColor(tabId, argb)
        }
        tabPool.onFullscreenChanged = { tabId, fullscreen ->
            fullscreenTabId = if (fullscreen) tabId else if (fullscreenTabId == tabId) null else fullscreenTabId
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == ACTION_OPEN_FROM_VIEWER && intent.getBooleanExtra(EXTRA_OPEN_DOWNLOADS, false)) {
            browserStore.openPanel(OverlayPanel.DOWNLOADS)
            return
        }
        val url = when (intent?.action) {
            ACTION_OPEN_FROM_VIEWER -> intent.getStringExtra(EXTRA_VIEWER_URL)
            Intent.ACTION_VIEW -> intent.dataString
            else -> null
        }?.takeIf { it.isNotBlank() } ?: return
        SoodohEngine.preconnect(url)
        browserStore.openNewTab(focusSearch = false, url = url, switchToIt = true)
    }

    private fun applyFullscreenWindow(fullscreen: Boolean) {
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

    override fun onResume() {
        super.onResume()
        SoodohEngine.syncAcceptLanguages(this)
        if (::tabPool.isInitialized && ::browserStore.isInitialized) {
            tabPool.onResume(browserStore.state.value.activeTabId)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        SoodohEngine.syncAcceptLanguages(this)
    }

    override fun onPause() {
        // Keep Chromium SurfaceView alive behind translucent system sheets (Share Sheet, choosers, dialogs).
        super.onPause()
    }

    @Deprecated("Forwarded to Cefrium for file chooser / external intents")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (!SoodohEngine.dispatchActivityResult(requestCode, resultCode, data)) {
            @Suppress("DEPRECATION")
            super.onActivityResult(requestCode, resultCode, data)
        }
    }

    @Deprecated("Forwarded to Cefrium for runtime permission requests")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray,
    ) {
        if (!SoodohEngine.dispatchRequestPermissionsResult(requestCode, permissions, grantResults)) {
            @Suppress("DEPRECATION")
            super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        FaviconCache.trim()
        SoodohEngine.trimMemory(level)
    }

    override fun onStop() {
        if (::tabPool.isInitialized && ::browserStore.isInitialized && !isChangingConfigurations) {
            tabPool.onPause(browserStore.state.value.activeTabId)
        }
        if (::browserStore.isInitialized) {
            browserStore.flushPersist()
        }
        super.onStop()
    }

    override fun onDestroy() {
        scrollController.cancel()
        pendingPermission?.request?.deny()
        pendingOsPermissionRequest?.deny()
        pendingJsDialog?.callback?.continueDialog(false, "")
        pendingSslError?.callback?.cancel()
        pendingContextMenu?.menu?.cancel()
        if (::tabPool.isInitialized) {
            tabPool.destroyAll()
        }
        super.onDestroy()
    }
}

@Composable
private fun SoodohBrowserRoot(
    store: BrowserStore,
    pool: CefriumTabPool,
    scrollController: BottomBarScrollController,
    isDarkTheme: Boolean,
    hibernationTimeout: com.soodoh.browse.engine.TabHibernationTimeout,
    preloadPagesMode: com.soodoh.browse.engine.PreloadPagesMode,
    safeBrowsingMode: com.soodoh.browse.engine.SafeBrowsingMode,
    desktopSiteDefault: Boolean,
    pendingPermission: PendingPermissionUi?,
    onPermissionDecision: (Boolean) -> Unit,
    onEnsureNotificationPermission: () -> Unit = {},
    pendingJsDialog: PendingJsDialogUi?,
    onJsDialogDecision: (Boolean, String) -> Unit,
    pendingSslError: PendingSslErrorUi?,
    onSslDecision: (Boolean) -> Unit,
    pendingContextMenu: PendingContextMenuUi?,
    onDismissContextMenu: () -> Unit,
    isFullscreen: Boolean = false,
    onFullscreenEffect: (Boolean) -> Unit = {},
) {
    LaunchedEffect(isFullscreen) {
        onFullscreenEffect(isFullscreen)
    }
    val state by store.state.collectAsStateWithLifecycle()
    val colors = Soodoh.colors
    val context = LocalContext.current

    val activeTab = state.activeTab
    val activeFolder = state.activeFolder
    val isBookmarked = remember(state.bookmarks, activeTab.url) {
        !activeTab.isNewTab && state.bookmarks.any { it.url == activeTab.url }
    }
    val activeMetaColor = if (activeTab.isNewTab || state.isSwitcherOpen) null else activeTab.themeColor

    val targetBarBg = remember(activeMetaColor, colors.bgSidebar) {
        if (activeMetaColor != null) Color(activeMetaColor).copy(alpha = 1f) else colors.bgSidebar
    }
    val barBg by animateColorAsState(
        targetValue = targetBarBg,
        animationSpec = tween(durationMillis = 280, easing = SoodohMotion.SheetEasing),
        label = "shared_chrome_bg",
    )
    val targetIsDarkBar = remember(targetBarBg) { targetBarBg.luminance() < 0.45f }
    val topArchBorderColor = remember(
        targetBarBg,
        targetIsDarkBar,
        colors.borderDefault,
        activeMetaColor,
        colors.textDefault,
        colors.textInverted,
        colors.isLight,
    ) {
        if (activeMetaColor != null) {
            val darkInk = if (colors.isLight) colors.textDefault else colors.textInverted
            val lightInk = if (colors.isLight) colors.textInverted else colors.textDefault
            lerp(targetBarBg, if (targetIsDarkBar) lightInk else darkInk, 0.14f)
        } else {
            colors.borderDefault
        }
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        val useLightStatusIcons = !targetIsDarkBar
        LaunchedEffect(useLightStatusIcons) {
            val window = (view.context as? android.app.Activity)?.window ?: return@LaunchedEffect
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = useLightStatusIcons
        }
    }

    var showMoreSheet by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showWidgetsSheet by remember { mutableStateOf(false) }
    val wallpaperScope = rememberCoroutineScope()
    val wallpaperPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            wallpaperScope.launch {
                val savedPath = importWallpaperPhoto(context, uri)
                if (savedPath != null) {
                    store.setHomepageWallpaperPhoto(savedPath)
                }
            }
        }
    }
    var showFilterListsScreen by remember { mutableStateOf(false) }
    var showExtensionsScreen by remember { mutableStateOf(false) }
    var activeExtPopup by remember { mutableStateOf<com.soodoh.browse.engine.ExtensionUiItem?>(null) }
    var showAboutScreen by remember { mutableStateOf(false) }
    androidx.compose.runtime.DisposableEffect(Unit) {
        ExtensionsManager.onOpenExtensionsUi = { showExtensionsScreen = true }
        onDispose { ExtensionsManager.onOpenExtensionsUi = null }
    }
    var findStepNonce by remember { mutableIntStateOf(0) }
    val extensionPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            ExtensionsManager.installFromArchive(context, uri)
        }
    }
    val shieldDisabledHosts by SoodohPreferences.shieldDisabledHosts.collectAsStateWithLifecycle()
    val desktopEnabledHosts by SoodohPreferences.desktopEnabledHosts.collectAsStateWithLifecycle()
    val desktopDisabledHosts by SoodohPreferences.desktopDisabledHosts.collectAsStateWithLifecycle()

    val toggleTheme: () -> Unit = {
        store.setThemePreference(if (isDarkTheme) ThemePreference.LIGHT else ThemePreference.DARK)
    }

    val openNewTabWithSheet: (Boolean) -> Unit = { isPrivate ->
        scrollController.reset()
        store.setIslandCollapsed(false)
        store.openNewTab(
            focusSearch = true,
            isPrivate = isPrivate,
            clipboardHint = inspectClipboardSilently(context),
        )
    }

    val openArcSheet: () -> Unit = {
        scrollController.show()
        store.openSearch(
            prefillCurrentUrl = !activeTab.isNewTab,
            clipboardHint = inspectClipboardSilently(context),
        )
    }

    val shouldInterceptBack = isFullscreen ||
        state.isSearchOpen ||
        showMoreSheet ||
        showWidgetsSheet ||
        showAboutScreen ||
        activeExtPopup != null ||
        showExtensionsScreen ||
        showFilterListsScreen ||
        showSettingsDialog ||
        state.linkPeek != null ||
        pendingContextMenu != null ||
        pendingPermission != null ||
        pendingJsDialog != null ||
        pendingSslError != null ||
        state.activePanel != OverlayPanel.NONE ||
        state.findState.active ||
        state.isSwitcherOpen ||
        !activeTab.isNewTab ||
        state.activeFolderIndex > 0

    BackHandler(enabled = shouldInterceptBack) {
        when {
            isFullscreen -> pool.exitFullscreen(activeTab.id)
            pendingSslError != null -> onSslDecision(false)
            pendingJsDialog != null -> onJsDialogDecision(false, "")
            pendingPermission != null -> onPermissionDecision(false)
            pendingContextMenu != null -> onDismissContextMenu()
            showWidgetsSheet -> showWidgetsSheet = false
            showAboutScreen -> showAboutScreen = false
            activeExtPopup != null -> activeExtPopup = null
            showExtensionsScreen -> showExtensionsScreen = false
            showFilterListsScreen -> showFilterListsScreen = false
            showSettingsDialog -> showSettingsDialog = false
            showMoreSheet -> showMoreSheet = false
            state.linkPeek != null -> store.closeLinkPeek()
            state.activePanel != OverlayPanel.NONE -> store.closePanel()
            state.findState.active -> {
                pool.clearFindMatches(activeTab.id)
                store.closeFindInPage()
            }
            state.isSearchOpen -> store.closeSearch()
            state.isSwitcherOpen -> store.closeSwitcher()
            !activeTab.isNewTab -> {
                if (!pool.goBack(activeTab.id)) {
                    scrollController.reset()
                    store.setIslandCollapsed(false)
                    store.openHome()
                }
            }
            state.activeFolderIndex > 0 -> store.setActiveFolderIndex(0)
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bgSubtle),
    ) {
        val isTabletOrDesktop = maxWidth >= 768.dp && !isFullscreen
        val bottomBarCenterFocus = remember { androidx.compose.ui.focus.FocusRequester() }
        val reducedMotion = Soodoh.reducedMotion

        Row(modifier = Modifier.fillMaxSize()) {
            if (isTabletOrDesktop) {
                SoodohSidebar(
                    tabs = state.tabs,
                    activeTabId = state.activeTabId,
                    isSwitcherOpen = state.isSwitcherOpen,
                    isDarkTheme = isDarkTheme,
                    onSelectTab = { store.selectTab(it) },
                    onCloseTab = { store.closeTab(it) },
                    onNewTab = { openNewTabWithSheet(false) },
                    onOpenTabs = { store.openSwitcher() },
                    onOpenBookmarks = { store.openPanel(OverlayPanel.BOOKMARKS) },
                    onOpenHistory = { store.openPanel(OverlayPanel.HISTORY) },
                    onOpenDownloads = { store.openPanel(OverlayPanel.DOWNLOADS) },
                    onOpenSettings = { showSettingsDialog = true },
                    onToggleTheme = toggleTheme,
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .background(if (isFullscreen) Color.Black else barBg),
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    if (!isFullscreen) {
                        TopTabBar(
                            tabs = state.tabs,
                            activeTabId = state.activeTabId,
                            tabBarStyle = state.settings.tabBarStyle,
                            barBackground = barBg,
                            targetBarBackground = targetBarBg,
                            activeTabLoading = activeTab.isLoading,
                            activeTabProgress = activeTab.loadProgress,
                            onSelectTab = { id ->
                                scrollController.reset()
                                store.setIslandCollapsed(false)
                                store.selectTab(id)
                            },
                            onCloseTab = { id -> store.closeTab(id) },
                            onTogglePinTab = { id -> store.togglePinTab(id) },
                            onDuplicateTab = { id -> store.duplicateTab(id) },
                            onCloseOtherTabs = { id -> store.closeOtherTabs(id) },
                            onNewTab = { openNewTabWithSheet(false) },
                            onNewPrivateTab = { openNewTabWithSheet(true) },
                        )
                    }

                    val viewportShape = remember(isFullscreen) {
                        if (isFullscreen) {
                            androidx.compose.ui.graphics.RectangleShape
                        } else {
                            RoundedCornerShape(
                                topStart = 16.dp,
                                topEnd = 16.dp,
                                bottomStart = 0.dp,
                                bottomEnd = 0.dp,
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(viewportShape)
                            .background(if (isFullscreen) Color.Black else colors.bgSubtle),
                    ) {
                        if (!activeTab.isNewTab) {
                            BrowserViewport(
                                tab = activeTab,
                                pool = pool,
                                findQuery = if (state.findState.active) state.findState.query else "",
                                findStepNonce = findStepNonce,
                                onRetry = { store.clearTabErrorAndReload(activeTab.id) },
                                isFullscreen = isFullscreen,
                            )
                        }

                        // Keep SpeedDialHomepage smoothly fading in without frame-0 placement jitter.
                        androidx.compose.animation.AnimatedVisibility(
                            visible = activeTab.isNewTab,
                            enter = fadeIn(tween(210, easing = SoodohMotion.SheetEasing)) +
                                scaleIn(tween(230, easing = SoodohMotion.SheetEasing), initialScale = 0.975f),
                            exit = fadeOut(tween(150, easing = SoodohMotion.SheetEasing)),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            val isHomeWallpaperVisible = activeTab.isNewTab &&
                                !state.isSwitcherOpen &&
                                !state.isSearchOpen &&
                                !showMoreSheet &&
                                !showWidgetsSheet &&
                                state.activePanel == OverlayPanel.NONE &&
                                !showSettingsDialog &&
                                !showAboutScreen &&
                                !showFilterListsScreen &&
                                !showExtensionsScreen
                            CompositionLocalProvider(
                        LocalHomeVisible provides isHomeWallpaperVisible,
                        LocalWidgetGradientsEnabled provides state.settings.widgetGradientsEnabled,
                    ) {
                                SpeedDialHomepage(
                                folders = state.speedDialFolders,
                                activeFolderIndex = state.activeFolderIndex,
                                editingPinId = state.editingPinId,
                                onFolderIndexChanged = { store.setActiveFolderIndex(it) },
                                onSiteClick = { pin -> store.navigateActiveTab(pin.url, pin.name) },
                                onOpenInNewTab = { pin ->
                                    store.openNewTab(focusSearch = false, url = pin.url, switchToIt = true)
                                },
                                onOpenInBackground = { pin ->
                                    store.openNewTab(focusSearch = false, url = pin.url, switchToIt = false)
                                },
                                onCopySiteLink = { pin ->
                                    val out = if (state.settings.stripTrackingLinks) stripTrackingParams(pin.url) else pin.url
                                    copyToClipboard(context, out)
                                },
                                onEditSite = { id -> store.openEditPin(id) },
                                onRemoveSite = { folderId, pinId -> store.removeSiteFromFolder(folderId, pinId) },
                                onRemoveWidget = { folderId, widgetId -> store.removeWidgetFromFolder(folderId, widgetId) },
                                onResizeWidget = { folderId, widgetId, newSize ->
                                    store.resizeWidgetInFolder(folderId, widgetId, newSize)
                                },
                                onReorderEntries = { folderId, fromKey, toKey ->
                                    store.reorderEntriesInFolder(folderId, fromKey, toKey)
                                },
                                onMoveEntryToFolder = { fromFolderId, entryKey, toFolderId ->
                                    store.moveEntryToFolder(fromFolderId, entryKey, toFolderId, switchPage = true)
                                },
                                onAddSiteClick = { store.openPanel(OverlayPanel.ADD_PIN) },
                                onCancelEdit = { store.startEditingPin(null) },
                                homepageWallpaper = state.settings.homepageWallpaper,
                                wallpaperPhotoPath = state.settings.homepageWallpaperPhotoPath,
                                isDarkTheme = isDarkTheme,
                                gridLayout = state.settings.speedDialLayout,
                                gridColumns = state.settings.speedDialColumns,
                                showTitles = state.settings.showSpeedDialTitles,
                                isWallpaperActive = isHomeWallpaperVisible,
                            )
                            }
                        }

                        if (!isFullscreen) {
                            Spacer(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(30.dp)
                                    .align(Alignment.TopCenter)
                                    .drawWithCache {
                                        val strokeW = SoodohMetrics.Hairline.toPx()
                                        val inset = strokeW / 2f
                                        val r = 16.dp.toPx() - inset
                                        val path = Path().apply {
                                            moveTo(inset, size.height)
                                            lineTo(inset, r + inset)
                                            arcTo(
                                                rect = Rect(
                                                    left = inset,
                                                    top = inset,
                                                    right = inset + r * 2f,
                                                    bottom = inset + r * 2f,
                                                ),
                                                startAngleDegrees = 180f,
                                                sweepAngleDegrees = 90f,
                                                forceMoveTo = false,
                                            )
                                            lineTo(size.width - inset - r, inset)
                                            arcTo(
                                                rect = Rect(
                                                    left = size.width - inset - r * 2f,
                                                    top = inset,
                                                    right = size.width - inset,
                                                    bottom = inset + r * 2f,
                                                ),
                                                startAngleDegrees = 270f,
                                                sweepAngleDegrees = 90f,
                                                forceMoveTo = false,
                                            )
                                            lineTo(size.width - inset, size.height)
                                        }
                                        val stroke = Stroke(width = strokeW, cap = StrokeCap.Round)
                                        val archBrush = Brush.verticalGradient(
                                            0f to topArchBorderColor,
                                            0.55f to topArchBorderColor.copy(alpha = 0.72f),
                                            1f to Color.Transparent,
                                        )
                                        onDrawBehind {
                                            drawPath(
                                                path = path,
                                                brush = archBrush,
                                                style = stroke,
                                            )
                                        }
                                    },
                            )
                        }
                    }
                }

                val overlayHidesBottomBar = isFullscreen ||
                    state.isSwitcherOpen ||
                    state.findState.active ||
                    state.isSearchOpen ||
                    state.activePanel != OverlayPanel.NONE ||
                    state.linkPeek != null
                val showBottomBar = !overlayHidesBottomBar

                val density = LocalDensity.current
                val navBarBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
                val maxBarTravelPx = navBarBottomPx + with(density) { 72.dp.toPx() }
                val managedDl by SoodohDownloadManager.downloads.collectAsStateWithLifecycle()
                val activeDlList = remember(managedDl) { managedDl.filter { it.isActive } }
                val downloadActive = activeDlList.isNotEmpty()
                val downloadProgress = remember(activeDlList) {
                    if (activeDlList.isEmpty()) 0f
                    else activeDlList.map { it.progress }.average().toFloat().coerceIn(0f, 1f)
                }
                var seenDlIds by remember { mutableStateOf(managedDl.map { it.id }.toSet()) }
                var downloadFlyNonce by remember { mutableStateOf(0) }
                var downloadCompleteFlash by remember { mutableStateOf(false) }
                var prevDlActiveCount by remember { mutableStateOf(activeDlList.size) }
                LaunchedEffect(managedDl) {
                    val currentIds = managedDl.map { it.id }.toSet()
                    if (managedDl.any { it.isActive && it.id !in seenDlIds }) {
                        downloadFlyNonce++
                        scrollController.show()
                        onEnsureNotificationPermission()
                    }
                    if (prevDlActiveCount > 0 && activeDlList.isEmpty() && managedDl.firstOrNull()?.status == DownloadStatus.COMPLETED) {
                        downloadCompleteFlash = true
                        scrollController.show()
                    }
                    prevDlActiveCount = activeDlList.size
                    seenDlIds = currentIds
                }
                LaunchedEffect(downloadCompleteFlash) {
                    if (downloadCompleteFlash) {
                        delay(2800L)
                        downloadCompleteFlash = false
                    }
                }

                // Subtle fly-down indicator animating new downloads straight into the bottom bar
                DownloadFlyIntoBarEffect(
                    triggerNonce = downloadFlyNonce,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(bottom = 26.dp),
                )

                // Bottom bar stays mounted for 1:1 compositor finger tracking at 120 FPS (zero recomposition).
                androidx.compose.animation.AnimatedVisibility(
                    visible = showBottomBar,
                    enter = SoodohMotion.bottomBarEnter(reducedMotion),
                    exit = SoodohMotion.bottomBarExit(reducedMotion),
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    FloatingBottomBar(
                        isNewTab = activeTab.isNewTab,
                        centerLabel = if (activeTab.isNewTab) activeFolder.name else activeTab.domain.ifBlank { activeTab.url },
                        domainOrUrl = activeTab.domain.ifBlank { activeTab.url },
                        folderPageLabel = if (activeTab.isNewTab && state.speedDialFolders.size > 1) {
                            "${state.activeFolderIndex + 1}/${state.speedDialFolders.size}"
                        } else {
                            null
                        },
                        pageIndex = if (activeTab.isNewTab) {
                            state.activeFolderIndex
                        } else {
                            state.tabs.indexOfFirst { it.id == activeTab.id }.coerceAtLeast(0)
                        },
                        downloadActive = downloadActive,
                        downloadProgress = downloadProgress,
                        downloadCompleteFlash = downloadCompleteFlash,
                        onDownloadClick = { store.openPanel(OverlayPanel.DOWNLOADS) },
                        centerFocusRequester = bottomBarCenterFocus,
                        isSecure = activeTab.isSecure,
                        isPrivate = activeTab.isPrivate,
                        isMinimized = false,
                        modifier = Modifier.graphicsLayer {
                            val f = if (activeTab.isNewTab) 0f else scrollController.hideFraction
                            translationY = f * maxBarTravelPx
                            alpha = (1f - f * f * 0.3f).coerceIn(0f, 1f)
                        },
                        onHomeClick = {
                            scrollController.reset()
                            store.setIslandCollapsed(false)
                            if (!activeTab.isNewTab) {
                                store.openHome()
                            } else {
                                store.setActiveFolderIndex(0)
                            }
                        },
                        onCenterClick = openArcSheet,
                        onExpandClick = {
                            scrollController.show()
                        },
                        onSwipeLeft = {
                            if (activeTab.isNewTab) {
                                store.stepSpeedDialFolder(1)
                            } else {
                                store.stepAdjacentTab(1)
                            }
                        },
                        onSwipeRight = {
                            if (activeTab.isNewTab) {
                                store.stepSpeedDialFolder(-1)
                            } else {
                                store.stepAdjacentTab(-1)
                            }
                        },
                        onMoreClick = { showMoreSheet = true },
                    )
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = state.isSwitcherOpen,
                    enter = SoodohMotion.TabPanelEnter,
                    exit = SoodohMotion.TabPanelExit,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    VerticalTabSwitcher(
                        tabs = state.tabs,
                        activeTabId = state.activeTabId,
                        archivedCount = state.archivedTabs.size,
                        onSelectTab = { store.selectTab(it) },
                        onCloseTab = { store.closeTab(it) },
                        onTogglePinTab = { store.togglePinTab(it) },
                        onOpenArchive = {
                            store.closeSwitcher()
                            store.openPanel(OverlayPanel.ARCHIVE)
                        },
                        onNewTab = { openNewTabWithSheet(false) },
                        onNewPrivateTab = { openNewTabWithSheet(true) },
                        onCloseAll = { store.closeAllTabs() },
                        onDismiss = { store.closeSwitcher() },
                    )
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = state.findState.active,
                    enter = fadeIn(SoodohMotion.snappySpring()) + slideInVertically(SoodohMotion.smoothSpring()) { it / 2 },
                    exit = fadeOut(SoodohMotion.snappySpring()) + slideOutVertically(SoodohMotion.snappySpring()) { it / 2 },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                        .padding(bottom = 12.dp),
                ) {
                    FloatingFindPill(
                        state = state.findState,
                        onQueryChange = { q -> store.updateFindQuery(q) },
                        onStepPrev = { findStepNonce-- },
                        onStepNext = { findStepNonce++ },
                        onClose = {
                            pool.clearFindMatches(activeTab.id)
                            store.closeFindInPage()
                        },
                    )
                }
            }
        }

        UrlBottomSheet(
            visible = state.isSearchOpen,
            query = state.searchQuery,
            activeSiteChip = state.activeSiteChip,
            clipboardHint = state.clipboardHint,
            clipboardSuggestion = state.clipboardSuggestion,
            suggestions = state.suggestions,
            recentHistory = state.history,
            bookmarks = state.bookmarks,
            searchEngine = state.settings.searchEngine,
            currentPageDomain = if (activeTab.isNewTab) "" else activeTab.domain,
            currentPageUrl = if (activeTab.isNewTab) "" else activeTab.url,
            currentPageSecure = activeTab.isSecure,
            onQueryChange = { store.onSearchQueryChanged(it) },
            onClearSiteChip = { store.clearActiveSiteChip() },
            onSubmit = { store.submitSearch() },
            onCycleEngine = { store.cycleSearchEngine() },
            onCopyCurrentUrl = {
                val out = if (state.settings.stripTrackingLinks) stripTrackingParams(activeTab.url) else activeTab.url
                copyToClipboard(context, out, isSensitive = activeTab.isPrivate)
            },
            onShareCurrentUrl = {
                val out = if (state.settings.stripTrackingLinks) stripTrackingParams(activeTab.url) else activeTab.url
                shareUrl(context, activeTab.title, out)
                store.closeSearch()
            },
            onClipboardGo = { clip -> store.navigateActiveTab(clip.targetUrl, null) },
            onClipboardPaste = {
                val raw = readClipboardText(context)
                if (!raw.isNullOrBlank()) {
                    store.navigateClipboardText(raw)
                }
            },
            onSuggestionClick = { s -> store.navigateActiveTab(s.targetUrl, s.title) },
            onOpenUrl = { url, title -> store.navigateActiveTab(url, title) },
            onDismiss = { store.closeSearch() },
            openerFocusRequester = bottomBarCenterFocus,
        )

        val managedDownloads by SoodohDownloadManager.downloads.collectAsStateWithLifecycle()
        val pinnedExtensions by ExtensionsManager.extensions.collectAsStateWithLifecycle()
        val totalDownloadsCount = remember(managedDownloads, state.downloads) {
            val managedUrls = managedDownloads.map { it.url.trimEnd('/') }.toSet()
            val managedNames = managedDownloads.map { it.fileName.lowercase() }.toSet()
            managedDownloads.size + state.downloads.count { d ->
                (d.url.isBlank() || d.url.trimEnd('/') !in managedUrls) &&
                    d.fileName.lowercase() !in managedNames
            }
        }
        val activeDownloadsCount = managedDownloads.count { it.isActive }

        SoodohBottomSheet(
            visible = showMoreSheet,
            onDismiss = { showMoreSheet = false },
            scrollable = true,
            title = null,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val visiblePinned = remember(pinnedExtensions) {
                    pinnedExtensions.filter { it.pinned && it.enabled && (it.popupUrl != null || it.optionsUrl != null) }
                }
                if (visiblePinned.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        visiblePinned.forEach { ext ->
                            val bmp = remember(ext.iconPath) { ExtensionsManager.loadIconBitmap(ext.iconPath) }
                            val pillShape = remember { RoundedCornerShape(12.dp) }
                            Row(
                                modifier = Modifier
                                    .clip(pillShape)
                                    .background(colors.bgCard)
                                    .border(SoodohMetrics.HairlineThin, colors.borderDefault, pillShape)
                                    .clickable {
                                        showMoreSheet = false
                                        val popup = ext.popupUrl
                                        if (popup != null) {
                                            activeExtPopup = ext
                                        } else if (ext.optionsUrl != null) {
                                            store.openNewTab(focusSearch = false, url = ext.optionsUrl, switchToIt = true)
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                Box {
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = ext.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(20.dp)
                                                .clip(RoundedCornerShape(4.dp)),
                                        )
                                    } else {
                                        SoodohIcon(
                                            imageVector = PixelIcons.Zap,
                                            contentDescription = null,
                                            tint = colors.textDefault,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                    val badge = ext.badgeText?.takeIf { it.isNotBlank() }
                                    if (badge != null) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(colors.brand500)
                                                .padding(horizontal = 3.dp, vertical = 0.5.dp),
                                        ) {
                                            BasicText(
                                                text = badge,
                                                style = SoodohType.Caption.copy(
                                                    color = colors.onBrand,
                                                    fontSize = androidx.compose.ui.unit.TextUnit(8.5f, androidx.compose.ui.unit.TextUnitType.Sp),
                                                    fontWeight = FontWeight.Bold,
                                                ),
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                                BasicText(
                                    text = ext.name,
                                    style = SoodohType.Caption.copy(
                                        color = colors.textDefault,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                if (activeTab.isNewTab) {
                    // Home quick action tile row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MenuQuickTile(
                            icon = PixelIcons.Plus,
                            label = "New tab",
                            onClick = {
                                showMoreSheet = false
                                openNewTabWithSheet(false)
                            },
                            modifier = Modifier.weight(1f),
                        )
                        MenuQuickTile(
                            icon = PixelIcons.Shield,
                            label = "Private",
                            onClick = {
                                showMoreSheet = false
                                openNewTabWithSheet(true)
                            },
                            modifier = Modifier.weight(1f),
                        )
                        MenuQuickTile(
                            icon = PixelIcons.FolderPlus,
                            label = "Shortcut",
                            onClick = {
                                showMoreSheet = false
                                store.openPanel(OverlayPanel.ADD_PIN)
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else {
                    // Website quick navigation strip inside a crisp tonal card
                    val navCardShape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(navCardShape)
                            .background(colors.bgCard)
                            .border(SoodohMetrics.HairlineThin, colors.borderDefault, navCardShape)
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TactileIconButton(
                            icon = PixelIcons.ArrowLeft,
                            contentDescription = "Back",
                            enabled = activeTab.canGoBack,
                            variant = TactileButtonVariant.Ghost,
                            onClick = {
                                pool.goBack(activeTab.id)
                                showMoreSheet = false
                            },
                        )
                        TactileIconButton(
                            icon = PixelIcons.ArrowRight,
                            contentDescription = "Forward",
                            enabled = activeTab.canGoForward,
                            variant = TactileButtonVariant.Ghost,
                            onClick = {
                                pool.goForward(activeTab.id)
                                showMoreSheet = false
                            },
                        )
                        TactileIconButton(
                            icon = PixelIcons.Reload,
                            contentDescription = "Reload",
                            variant = TactileButtonVariant.Ghost,
                            onClick = {
                                store.reloadActiveTab()
                                showMoreSheet = false
                            },
                        )
                        TactileIconButton(
                            icon = if (isBookmarked) PixelIcons.BookmarkFilled else PixelIcons.Bookmark,
                            contentDescription = if (isBookmarked) "Remove bookmark" else "Bookmark page",
                            variant = TactileButtonVariant.Ghost,
                            onClick = {
                                store.toggleBookmarkActive()
                                showMoreSheet = false
                            },
                        )
                        TactileIconButton(
                            icon = PixelIcons.Share,
                            contentDescription = "Share",
                            variant = TactileButtonVariant.Ghost,
                            onClick = {
                                showMoreSheet = false
                                val out = if (state.settings.stripTrackingLinks) stripTrackingParams(activeTab.url) else activeTab.url
                                shareUrl(context, activeTab.title, out)
                            },
                        )
                    }

                    // Website page controls
                    MenuSectionCard {
                        SoodohSheetRow(
                            icon = PixelIcons.Plus,
                            label = "New tab",
                            onClick = {
                                showMoreSheet = false
                                openNewTabWithSheet(false)
                            },
                        )
                        MenuRowDivider()
                        SoodohSheetRow(
                            icon = PixelIcons.Shield,
                            label = "New private tab",
                            onClick = {
                                showMoreSheet = false
                                openNewTabWithSheet(true)
                            },
                        )
                        MenuRowDivider()
                        SoodohSheetRow(
                            icon = PixelIcons.Search,
                            label = "Find in page",
                            onClick = {
                                showMoreSheet = false
                                store.openFindInPage()
                            },
                        )
                        MenuRowDivider()
                        val desktopTargetUrl = activeTab.url.ifBlank { activeTab.domain }
                        val hasDesktopOverride = remember(
                            desktopTargetUrl,
                            desktopEnabledHosts,
                            desktopDisabledHosts,
                        ) {
                            desktopSiteKey(desktopTargetUrl).isNotEmpty() &&
                                SoodohPreferences.hasDesktopSiteOverride(desktopTargetUrl)
                        }
                        SoodohSheetRow(
                            icon = PixelIcons.Monitor,
                            label = if (activeTab.isDesktopMode) "Mobile site" else "Desktop site",
                            trailingText = if (hasDesktopOverride) {
                                if (activeTab.isDesktopMode) "Desktop" else "Mobile"
                            } else {
                                null
                            },
                            onClick = {
                                val next = !activeTab.isDesktopMode
                                showMoreSheet = false
                                SoodohPreferences.setDesktopModeForSite(context, desktopTargetUrl, next)
                                store.setActiveTabDesktopMode(next, reload = false)
                                pool.setDesktopMode(activeTab.id, next, reload = true)
                            },
                        )
                        MenuRowDivider()
                        val hostDisabled = remember(activeTab.url, activeTab.domain, shieldDisabledHosts) {
                            SoodohPreferences.isShieldDisabledForHost(activeTab.url.ifBlank { activeTab.domain })
                        }
                        SoodohSheetRow(
                            icon = PixelIcons.Shield,
                            label = "Shields for site",
                            trailingText = if (hostDisabled) "Off" else "On",
                            onClick = {
                                SoodohPreferences.toggleShieldForHost(
                                    context,
                                    activeTab.url.ifBlank { activeTab.domain },
                                )
                                store.reloadActiveTab()
                                showMoreSheet = false
                            },
                        )
                        MenuRowDivider()
                        val tabMuted = remember(activeTab.id, showMoreSheet) {
                            if (showMoreSheet) pool.isAudioMuted(activeTab.id) else false
                        }
                        SoodohSheetRow(
                            icon = PixelIcons.Zap,
                            label = if (tabMuted) "Unmute tab" else "Mute tab",
                            trailingText = if (tabMuted) "Muted" else null,
                            onClick = {
                                pool.toggleAudioMute(activeTab.id)
                                showMoreSheet = false
                            },
                        )
                        MenuRowDivider()
                        SoodohSheetRow(
                            icon = PixelIcons.Download,
                            label = "Save as PDF",
                            onClick = {
                                showMoreSheet = false
                                pool.savePageAsPdf(activeTab.id, activeTab.title.ifBlank { activeTab.domain }) {}
                            },
                        )
                        MenuRowDivider()
                        SoodohSheetRow(
                            icon = PixelIcons.Copy,
                            label = "Print",
                            onClick = {
                                showMoreSheet = false
                                pool.printPage(activeTab.id)
                            },
                        )
                        val cwsExtId = remember(activeTab.url) {
                            ExtensionsManager.parseChromeWebStoreExtensionId(activeTab.url)
                        }
                        if (cwsExtId != null) {
                            MenuRowDivider()
                            SoodohSheetRow(
                                icon = PixelIcons.Plus,
                                label = "Install extension",
                                trailingText = "Web Store",
                                onClick = {
                                    showMoreSheet = false
                                    ExtensionsManager.installFromChromeWebStore(context, activeTab.url)
                                    showExtensionsScreen = true
                                },
                            )
                        }
                    }
                }

                // Library group
                MenuSectionCard {
                    SoodohSheetRow(
                        icon = PixelIcons.Tabs,
                        label = "All tabs",
                        trailingText = "${state.tabs.size}",
                        onClick = {
                            showMoreSheet = false
                            store.openSwitcher()
                        },
                    )
                    MenuRowDivider()
                    SoodohSheetRow(
                        icon = PixelIcons.Bookmark,
                        label = "Bookmarks",
                        trailingText = if (state.bookmarks.isNotEmpty()) "${state.bookmarks.size}" else null,
                        onClick = {
                            showMoreSheet = false
                            store.openPanel(OverlayPanel.BOOKMARKS)
                        },
                    )
                    MenuRowDivider()
                    SoodohSheetRow(
                        icon = PixelIcons.History,
                        label = "History",
                        trailingText = if (state.history.isNotEmpty()) "${state.history.size}" else null,
                        onClick = {
                            showMoreSheet = false
                            store.openPanel(OverlayPanel.HISTORY)
                        },
                    )
                    MenuRowDivider()
                    SoodohSheetRow(
                        icon = PixelIcons.Download,
                        label = "Downloads",
                        trailingText = when {
                            activeDownloadsCount > 0 -> "$activeDownloadsCount active"
                            totalDownloadsCount > 0 -> "$totalDownloadsCount"
                            else -> null
                        },
                        onClick = {
                            showMoreSheet = false
                            store.openPanel(OverlayPanel.DOWNLOADS)
                        },
                    )
                    MenuRowDivider()
                    SoodohSheetRow(
                        icon = PixelIcons.Folder,
                        label = "Speeddials",
                        trailingText = "${state.speedDialFolders.size}",
                        onClick = {
                            showMoreSheet = false
                            store.openPanel(OverlayPanel.MANAGE_FOLDERS)
                        },
                    )
                    MenuRowDivider()
                    SoodohSheetRow(
                        icon = PixelIcons.Grid,
                        label = "Widgets",
                        trailingText = if (activeFolder.widgets.isNotEmpty()) "${activeFolder.widgets.size}" else null,
                        onClick = {
                            showMoreSheet = false
                            showWidgetsSheet = true
                        },
                    )
                    MenuRowDivider()
                    val installedExtensions by ExtensionsManager.extensions.collectAsStateWithLifecycle()
                    SoodohSheetRow(
                        icon = PixelIcons.Zap,
                        label = "Extensions",
                        trailingText = if (installedExtensions.isNotEmpty()) "${installedExtensions.size}" else null,
                        onClick = {
                            showMoreSheet = false
                            showExtensionsScreen = true
                        },
                    )
                }

                // Appearance & Settings group
                MenuSectionCard {
                    SoodohSheetRow(
                        icon = if (isDarkTheme) PixelIcons.Sun else PixelIcons.Moon,
                        label = if (isDarkTheme) "Light theme" else "Dark theme",
                        onClick = {
                            showMoreSheet = false
                            toggleTheme()
                        },
                    )
                    MenuRowDivider()
                    SoodohSheetRow(
                        icon = PixelIcons.Settings,
                        label = "Settings",
                        onClick = {
                            showMoreSheet = false
                            showSettingsDialog = true
                        },
                    )
                }
            }
        }

        WidgetsSheet(
            visible = showWidgetsSheet,
            activeFolderName = activeFolder.name,
            widgetGradientsEnabled = state.settings.widgetGradientsEnabled,
            onAddWidget = { type, size ->
                store.addWidgetToFolder(activeFolder.id, type, size)
            },
            onDismiss = { showWidgetsSheet = false },
        )

        SettingsDialog(
            visible = showSettingsDialog,
            store = store,
            settings = state.settings,
            archivedCount = state.archivedTabs.size,
            hibernationTimeout = hibernationTimeout,
            preloadPagesMode = preloadPagesMode,
            safeBrowsingMode = safeBrowsingMode,
            safeBrowsingSupported = remember(showSettingsDialog) { SoodohEngine.isSafeBrowsingSupported() },
            desktopSiteDefault = desktopSiteDefault,
            desktopOverrideCount = desktopEnabledHosts.size + desktopDisabledHosts.size,
            isDarkTheme = isDarkTheme,
            onDismiss = { showSettingsDialog = false },
            onThemeChange = { store.setThemePreference(it) },
            onTabBarStyleChange = { store.setTabBarStyle(it) },
            onWallpaperChange = { store.setHomepageWallpaper(it) },
            onPickWallpaperPhoto = {
                wallpaperPicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            },
            onRemoveWallpaperPhoto = {
                val oldPath = state.settings.homepageWallpaperPhotoPath
                store.setHomepageWallpaperPhoto("")
                clearWallpaperPhoto(oldPath)
            },
            onSpeedDialLayoutChange = { store.setSpeedDialLayout(it) },
            onSpeedDialColumnsChange = { store.setSpeedDialColumns(it) },
            onShowSpeedDialTitlesChange = { store.setShowSpeedDialTitles(it) },
            onWidgetGradientsChange = { store.setWidgetGradientsEnabled(it) },
            onOpenExtensions = { showExtensionsScreen = true },
            onSearchEngineChange = { store.setSearchEngine(it) },
            onAutoArchiveChange = { store.setAutoArchive(it) },
            onHibernationTimeoutChange = { SoodohPreferences.setTabHibernationTimeout(context, it) },
            onPreloadPagesModeChange = { SoodohPreferences.setPreloadPagesMode(context, it) },
            onSafeBrowsingModeChange = { SoodohPreferences.setSafeBrowsingMode(context, it) },
            onDesktopSiteDefaultChange = { enabled ->
                SoodohPreferences.setDesktopSiteDefault(context, enabled)
                store.syncDesktopModesWithPreferences()
            },
            onClearDesktopOverrides = {
                SoodohPreferences.clearDesktopSiteOverrides(context)
                store.syncDesktopModesWithPreferences()
            },
            onSearchSuggestionsChange = { store.setSearchSuggestionsEnabled(it) },
            onHomepageChange = { store.setHomepageUrl(it) },
            onBlockAdsChange = { store.setBlockAdsAndTrackers(it) },
            onStripTrackingChange = { store.setStripTrackingLinks(it) },
            onBlockCookiesChange = { store.setBlockThirdPartyCookies(it) },
            onOpenFilterLists = { showFilterListsScreen = true },
            onOpenAbout = { showAboutScreen = true },
            onOpenArchive = {
                showSettingsDialog = false
                store.openPanel(OverlayPanel.ARCHIVE)
            },
            onClearData = {
                SoodohEngine.clearAllBrowsingData(private = false)
                SoodohEngine.clearAllBrowsingData(private = true)
                FaviconCache.clearAll()
                store.clearBrowsingData(clearHistory = true)
            },
        )

        FilterListsScreen(
            visible = showFilterListsScreen,
            onDismiss = { showFilterListsScreen = false },
        )

        ExtensionsScreen(
            visible = showExtensionsScreen,
            onInstallArchiveClick = {
                extensionPicker.launch(
                    arrayOf("application/zip", "application/x-chrome-extension", "application/octet-stream", "*/*"),
                )
            },
            onOpenChromeWebStore = {
                showExtensionsScreen = false
                showSettingsDialog = false
                store.openNewTab(
                    focusSearch = false,
                    url = "https://chromewebstore.google.com/",
                    switchToIt = true,
                )
            },
            onOpenExtensionPage = { url, title ->
                val isOptionsPage = title.endsWith("settings", ignoreCase = true)
                showExtensionsScreen = false
                if (isOptionsPage) {
                    store.openNewTab(focusSearch = false, url = url, switchToIt = true)
                } else {
                    val match = ExtensionsManager.extensions.value.firstOrNull { it.popupUrl == url }
                    activeExtPopup = match ?: com.soodoh.browse.engine.ExtensionUiItem(
                        id = url,
                        name = title,
                        version = "",
                        path = "",
                        enabled = true,
                        popupUrl = url,
                    )
                }
            },
            onDismiss = { showExtensionsScreen = false },
        )

        ExtensionPopupSheet(
            visible = activeExtPopup != null,
            title = activeExtPopup?.name.orEmpty(),
            iconPath = activeExtPopup?.iconPath,
            popupUrl = activeExtPopup?.popupUrl,
            optionsUrl = activeExtPopup?.optionsUrl,
            activePageUrl = if (activeTab.isNewTab) "" else activeTab.url,
            activePageTitle = if (activeTab.isNewTab) "" else activeTab.title,
            onOpenFullTab = { url ->
                store.openNewTab(focusSearch = false, url = url, switchToIt = true)
            },
            onDismiss = { activeExtPopup = null },
        )

        AboutScreen(
            visible = showAboutScreen,
            onDismiss = { showAboutScreen = false },
        )

        UtilityPanelsHost(
            panel = state.activePanel,
            bookmarks = state.bookmarks,
            bookmarkFolders = state.bookmarkFolders,
            history = state.history,
            downloads = state.downloads,
            archivedTabs = state.archivedTabs,
            editingPin = state.editingPin,
            speedDialFolders = state.speedDialFolders,
            activeFolderIndex = state.activeFolderIndex,
            activeFolderId = activeFolder.id,
            activeFolderName = activeFolder.name,
            currentPageTitle = if (activeTab.isNewTab) "" else activeTab.title,
            currentPageUrl = if (activeTab.isNewTab) "" else activeTab.url,
            onDismiss = { store.closePanel() },
            onOpenUrl = { url, title -> store.navigateActiveTab(url, title) },
            onAddBookmark = { title, url, folderId -> store.addBookmark(title, url, folderId) },
            onUpdateBookmark = { id, title, url, folderId -> store.updateBookmark(id, title, url, folderId) },
            onRemoveBookmark = { store.removeBookmark(it) },
            onAddBookmarkFolder = { store.addBookmarkFolder(it) },
            onRenameBookmarkFolder = { id, name -> store.renameBookmarkFolder(id, name) },
            onDeleteBookmarkFolder = { store.deleteBookmarkFolder(it) },
            onMoveBookmarkFolder = { from, to -> store.moveBookmarkFolder(from, to) },
            onDeleteHistory = { store.deleteHistory(it) },
            onClearHistory = { durationMs -> store.clearHistorySince(durationMs) },
            onDeleteDownload = { store.deleteDownload(it) },
            onClearDownloads = { store.clearDownloads() },
            onRestoreArchived = { store.restoreArchived(it) },
            onClearArchive = { store.clearArchive() },
            onAddPin = { name, url, color -> store.addSiteToActiveFolder(name, url, color) },
            onUpdatePin = { folderId, pinId, name, url, color ->
                store.updateSiteInFolder(folderId, pinId, name, url, color)
            },
            onRemovePin = { folderId, pinId -> store.removeSiteFromFolder(folderId, pinId) },
            onMovePinToFolder = { fromId, pinId, toId -> store.moveSiteToFolder(fromId, pinId, toId) },
            onAddFolder = { store.addSpeedDialFolder(it) },
            onRenameFolder = { id, name -> store.renameSpeedDialFolder(id, name) },
            onDeleteFolder = { store.deleteSpeedDialFolder(it) },
            onMoveFolder = { from, to -> store.moveSpeedDialFolder(from, to) },
            onSelectFolderIndex = { store.setActiveFolderIndex(it) },
            onOpenAddPin = { store.openPanel(OverlayPanel.ADD_PIN) },
            onOpenEditPin = { pinId -> store.openEditPin(pinId) },
        )

        FloatingLinkPeek(
            peek = state.linkPeek,
            isPrivate = activeTab.isPrivate,
            onDismiss = { store.closeLinkPeek() },
            onOpenNewTab = { p ->
                store.closeLinkPeek()
                store.openNewTab(focusSearch = false, url = p.url, switchToIt = true, isPrivate = activeTab.isPrivate)
            },
            onOpenBackground = { p ->
                store.closeLinkPeek()
                store.openNewTab(focusSearch = false, url = p.url, switchToIt = false, isPrivate = activeTab.isPrivate)
            },
            onCopyCleanLink = { p ->
                val out = if (state.settings.stripTrackingLinks) stripTrackingParams(p.url) else p.url
                copyToClipboard(context, out)
                store.closeLinkPeek()
            },
            onShare = { p ->
                val out = if (state.settings.stripTrackingLinks) stripTrackingParams(p.url) else p.url
                shareUrl(context, p.domain, out)
                store.closeLinkPeek()
            },
        )

        // Cefrium engine delegate dialogs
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
private fun MenuQuickTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Soodoh.colors
    val shape = remember { RoundedCornerShape(14.dp) }
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .soodohPress(interaction, targetScale = 0.95f)
            .clip(shape)
            .background(colors.bgCard)
            .border(SoodohMetrics.HairlineThin, colors.borderDefault, shape)
            .semantics(mergeDescendants = true) { contentDescription = label }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SoodohIcon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.textDefault,
            modifier = Modifier.size(18.dp),
        )
        BasicText(
            text = label,
            style = SoodohType.Caption.copy(
                color = colors.textSubtle,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
        )
    }
}

@Composable
private fun MenuSectionCard(
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = Soodoh.colors
    val shape = remember { RoundedCornerShape(14.dp) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.bgCard)
            .border(SoodohMetrics.HairlineThin, colors.borderDefault, shape)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        content = content,
    )
}

@Composable
private fun MenuRowDivider() {
    val colors = Soodoh.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 44.dp, end = 12.dp)
            .height(SoodohMetrics.HairlineThin)
            .background(colors.borderDefault.copy(alpha = 0.65f)),
    )
}

/**
 * Inspects clipboard metadata ONLY (`primaryClipDescription`) so Android 12+ does not
 * show an unsolicited "soodoh-browse pasted from your clipboard" SystemUI toast when opening Search.
 */
private fun inspectClipboardSilently(context: Context): com.soodoh.browse.state.ClipboardHint? {
    return runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
        val desc = cm.primaryClipDescription ?: return null

        val isSensitive = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            desc.extras?.getBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, false) == true
        } else {
            desc.extras?.getBoolean("android.content.extra.IS_SENSITIVE", false) == true
        }
        if (isSensitive) return null

        val hasText = desc.hasMimeType(android.content.ClipDescription.MIMETYPE_TEXT_PLAIN) ||
            desc.hasMimeType(android.content.ClipDescription.MIMETYPE_TEXT_HTML)
        if (!hasText) return null

        val likelyUrl = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            desc.classificationStatus == android.content.ClipDescription.CLASSIFICATION_COMPLETE
        ) {
            desc.getConfidenceScore(android.view.textclassifier.TextClassifier.TYPE_URL) >= 0.7f
        } else {
            false
        }

        com.soodoh.browse.state.ClipboardHint(
            timestamp = desc.timestamp,
            isLikelyUrl = likelyUrl,
            hasPlainText = true,
        )
    }.getOrNull()
}

private fun readClipboardText(context: Context): String? {
    return runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = cm?.primaryClip ?: return null
        if (clip.itemCount > 0) clip.getItemAt(0).coerceToText(context)?.toString() else null
    }.getOrNull()
}

private fun copyToClipboard(context: Context, text: String, isSensitive: Boolean = false) {
    runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = ClipData.newPlainText("Clean URL", text)
        if (isSensitive) {
            val extras = android.os.PersistableBundle().apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true)
                } else {
                    putBoolean("android.content.extra.IS_SENSITIVE", true)
                }
            }
            clip.description.extras = extras
        }
        cm?.setPrimaryClip(clip)
    }
}

private fun shareUrl(context: Context, title: String, url: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, title)
        putExtra(Intent.EXTRA_TEXT, url)
    }
    runCatching {
        val chooser = Intent.createChooser(intent, "Share link")
        if (context !is android.app.Activity) {
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}
