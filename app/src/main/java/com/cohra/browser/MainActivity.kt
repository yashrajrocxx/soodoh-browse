package com.cohra.browser

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.shape.CircleShape
import kotlinx.coroutines.CancellationException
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
import com.cohra.browser.engine.BrowserViewport
import com.cohra.browser.engine.CefriumTabPool
import com.cohra.browser.engine.DownloadNotificationHelper
import com.cohra.browser.engine.DownloadStatus
import com.cohra.browser.engine.ExtensionsManager
import com.cohra.browser.engine.FaviconCache
import com.cohra.browser.engine.SitePermissionHelper
import com.cohra.browser.engine.CohraDarkWebEngine
import com.cohra.browser.engine.CohraHttpsOnlyManager
import com.cohra.browser.engine.CohraZoomManager
import com.cohra.browser.engine.ReaderArticle
import com.cohra.browser.engine.SiteZoomStore
import com.cohra.browser.engine.CohraDownloadManager
import com.cohra.browser.engine.CohraEngine
import com.cohra.browser.engine.CohraPreferences
import com.cohra.browser.engine.CohraPrivateLockManager
import com.cohra.browser.engine.CohraSitePermissions
import com.cohra.browser.engine.PermissionDecision
import com.cohra.browser.engine.ResolvedStatus
import com.cohra.browser.engine.SiteDarkMode
import com.cohra.browser.engine.SitePermissionType
import com.cohra.browser.engine.desktopSiteKey
import com.cohra.browser.engine.stripTrackingParams
import com.cohra.browser.state.BrowserStore
import com.cohra.browser.state.OverlayPanel
import com.cohra.browser.ui.components.BottomBarScrollController
import com.cohra.browser.ui.components.ContextMenuSheet
import com.cohra.browser.ui.components.FloatingFindPill
import com.cohra.browser.ui.components.FloatingLinkPeek
import com.cohra.browser.ui.components.JsDialogModal
import com.cohra.browser.ui.components.PendingContextMenuUi
import com.cohra.browser.ui.components.PendingJsDialogUi
import com.cohra.browser.ui.components.PendingPermissionUi
import com.cohra.browser.ui.components.PendingSslErrorUi
import com.cohra.browser.ui.components.PermissionRequestDialog
import com.cohra.browser.ui.components.CohraIcon
import com.cohra.browser.ui.components.SslErrorDialog
import com.cohra.browser.ui.components.UtilityPanelsHost
import com.cohra.browser.ui.components.cohra.UrlBottomSheet
import com.cohra.browser.ui.components.cohra.AboutScreen
import com.cohra.browser.ui.components.cohra.DownloadFlyIntoBarEffect
import com.cohra.browser.ui.components.cohra.ExtensionPopupSheet
import com.cohra.browser.ui.components.cohra.ExtensionsScreen
import com.cohra.browser.ui.components.cohra.FilterListsScreen
import com.cohra.browser.ui.components.cohra.FloatingBottomBar
import com.cohra.browser.ui.components.cohra.HttpsFallbackScreen
import com.cohra.browser.ui.components.cohra.ReaderModeOverlay
import com.cohra.browser.ui.components.cohra.SettingsDialog
import com.cohra.browser.ui.components.cohra.SiteInfoSheet
import com.cohra.browser.ui.components.cohra.CohraBottomSheet
import com.cohra.browser.ui.components.cohra.CohraSheetRow
import com.cohra.browser.ui.components.cohra.CohraSidebar
import com.cohra.browser.ui.components.cohra.SpeedDialHomepage
import com.cohra.browser.ui.components.cohra.LocalHomeVisible
import com.cohra.browser.ui.components.cohra.LocalWidgetGradientsEnabled
import com.cohra.browser.ui.components.cohra.WidgetsSheet
import com.cohra.browser.ui.components.cohra.clearWallpaperPhoto
import com.cohra.browser.ui.components.cohra.importWallpaperPhoto
import com.cohra.browser.ui.components.cohra.TactileButtonSize
import com.cohra.browser.ui.components.cohra.TactileButtonVariant
import com.cohra.browser.ui.components.cohra.TactileIconButton
import com.cohra.browser.ui.components.cohra.TactileLabelButton
import com.cohra.browser.ui.components.cohra.VerticalTabSwitcher
import com.cohra.browser.ui.components.cohra.TopTabBar
import com.cohra.browser.ui.icons.PixelIcons
import com.cohra.browser.ui.motion.CohraMotion
import com.cohra.browser.ui.motion.cohraPress
import com.cohra.browser.ui.theme.Cohra
import com.cohra.browser.ui.theme.CohraMetrics
import com.cohra.browser.ui.theme.CohraType
import com.cohra.browser.ui.theme.CohraTheme
import com.cohra.browser.ui.theme.ThemePreference
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    companion object {
        const val ACTION_OPEN_FROM_VIEWER = "com.cohra.browser.ACTION_OPEN_FROM_VIEWER"
        const val ACTION_FOCUS_MEDIA_TAB = "com.cohra.browser.ACTION_FOCUS_MEDIA_TAB"
        const val EXTRA_VIEWER_URL = "extra_viewer_url"
        const val EXTRA_OPEN_DOWNLOADS = "extra_open_downloads"
        const val EXTRA_FOCUS_TAB_ID = "extra_focus_tab_id"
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
        installRootImeObserver()
        browserStore = BrowserStore(
            context = applicationContext,
            onDestroyWebViews = { ids -> tabPool.destroyTabs(ids) },
        )

        wireEngineCallbacks()
        handleIncomingIntent(intent)

        setContent {
            val state by browserStore.state.collectAsStateWithLifecycle()
            val hibernationTimeout by CohraPreferences.tabHibernationTimeout.collectAsStateWithLifecycle()
            val preloadPagesMode by CohraPreferences.preloadPagesMode.collectAsStateWithLifecycle()
            val safeBrowsingMode by CohraPreferences.safeBrowsingMode.collectAsStateWithLifecycle()
            val desktopSiteDefault by CohraPreferences.desktopSiteDefault.collectAsStateWithLifecycle()
            val isDark = when (state.settings.themePreference) {
                ThemePreference.SYSTEM -> isSystemInDarkTheme()
                ThemePreference.LIGHT -> false
                ThemePreference.DARK -> true
            }

            // Keep Cefrium engine preferences synchronized with UI settings.
            LaunchedEffect(state.settings.blockAdsAndTrackers) {
                CohraPreferences.setAdBlockEnabled(applicationContext, state.settings.blockAdsAndTrackers)
            }
            LaunchedEffect(state.settings.blockThirdPartyCookies) {
                CohraPreferences.setBlockThirdPartyCookies(applicationContext, state.settings.blockThirdPartyCookies)
            }
            LaunchedEffect(state.settings.themePreference) {
                val webDark = when (state.settings.themePreference) {
                    ThemePreference.SYSTEM -> null
                    ThemePreference.LIGHT -> false
                    ThemePreference.DARK -> true
                }
                CohraPreferences.setDarkModeWebsites(applicationContext, webDark)
            }

            LaunchedEffect(Unit) {
                val domains = state.speedDialFolders.flatMap { f -> f.sites.map { it.domain } }
                FaviconCache.warmUpDomains(domains)
                // Frame 1 (Speed Dial) is now rendered: warm Chromium on the main-thread idle queue
                // so the very first tile tap or URL submit starts immediately.
                CohraEngine.scheduleIdleWarmUp(applicationContext) {
                    val mode = CohraPreferences.preloadPagesMode.value
                    val latest = browserStore.state.value
                    if (mode != com.cohra.browser.engine.PreloadPagesMode.OFF) {
                        CohraEngine.preconnect("https://${latest.settings.searchEngine.domain}")
                    }
                    if (mode == com.cohra.browser.engine.PreloadPagesMode.EXTENDED) {
                        latest.activeFolder.sites.take(4).forEach { pin ->
                            CohraEngine.preconnect(pin.url)
                        }
                    }
                }
            }

            LaunchedEffect(state.activeTabId, state.activeTab.navVersion, state.activeTab.isNewTab, state.activeTab.error) {
                scrollController.reset()
            }

            CohraTheme(preference = state.settings.themePreference) {
                CohraBrowserRoot(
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
                        val pending = pendingPermission
                        val req = pending?.request
                        pendingPermission = null
                        if (req != null) {
                            val isPrivateTab = browserStore.state.value.tabs
                                .firstOrNull { it.id == pending.tabId }?.isPrivate == true
                            val supportedTypes = req.permissions.mapNotNull { SitePermissionType.fromCefrium(it) }
                            val decision = if (allow) PermissionDecision.ALLOW else PermissionDecision.BLOCK
                            val origin = req.origin.orEmpty()
                            supportedTypes.forEach { type ->
                                CohraSitePermissions.setDecision(applicationContext, origin, type, decision, isPrivateTab)
                                tabPool.applySitePermission(pending.tabId, origin, type, decision)
                            }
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
                        val item = pendingSslError
                        item?.callback?.let { cb ->
                            if (proceed) cb.proceed() else cb.cancel()
                        }
                        pendingSslError = null
                        if (!proceed && item != null) {
                            if (!tabPool.goBack(item.tabId)) {
                                browserStore.openHome()
                            }
                        }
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
        tabPool.onCreateWindow = { targetUrl, isPrivate, parentTabId ->
            browserStore.openNewTab(
                focusSearch = false,
                url = targetUrl,
                switchToIt = true,
                isPrivate = isPrivate,
                parentTabId = parentTabId,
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
        tabPool.onPermissionRequest = { tabId, request ->
            val isPrivateTab = browserStore.state.value.tabs.firstOrNull { it.id == tabId }?.isPrivate == true
            val supportedTypes = request.permissions.mapNotNull { SitePermissionType.fromCefrium(it) }
            when (CohraSitePermissions.evaluateRequest(request.origin.orEmpty(), supportedTypes, isPrivateTab)) {
                PermissionDecision.BLOCK -> request.deny()
                PermissionDecision.ALLOW -> {
                    val missing = SitePermissionHelper.missingPermissions(this@MainActivity, request)
                    if (missing.isEmpty()) {
                        request.grant()
                    } else {
                        pendingOsPermissionRequest = request
                        sitePermissionsLauncher.launch(missing)
                    }
                }
                PermissionDecision.ASK -> {
                    pendingPermission = PendingPermissionUi(tabId, request)
                }
            }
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
            // Native Chromium downloads are owned authoritatively by CohraDownloadManager.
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

    /**
     * Observes live IME height on the Activity's root [android.view.Window.getDecorView] so
     * Android 14–16 / OEM skins (where deep Compose `AndroidView` children can miss frames)
     * still drive Chromium's viewport 1:1 at 120Hz with zero Compose recompositions.
     */
    private fun installRootImeObserver() {
        val decor = window.decorView
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(decor) { view, insets ->
            val imeBottom = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            tabPool.dispatchImeBottomInset(imeBottom, animationEnded = false)
            androidx.core.view.ViewCompat.onApplyWindowInsets(view, insets)
        }
        androidx.core.view.ViewCompat.setWindowInsetsAnimationCallback(
            decor,
            object : androidx.core.view.WindowInsetsAnimationCompat.Callback(
                DISPATCH_MODE_CONTINUE_ON_SUBTREE,
            ) {
                override fun onProgress(
                    insets: WindowInsetsCompat,
                    runningAnimations: MutableList<androidx.core.view.WindowInsetsAnimationCompat>,
                ): WindowInsetsCompat {
                    val hasIme = runningAnimations.any {
                        (it.typeMask and WindowInsetsCompat.Type.ime()) != 0
                    }
                    if (hasIme) {
                        val imeBottom = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
                        tabPool.dispatchImeBottomInset(imeBottom, animationEnded = false)
                    }
                    return insets
                }

                override fun onEnd(animation: androidx.core.view.WindowInsetsAnimationCompat) {
                    if ((animation.typeMask and WindowInsetsCompat.Type.ime()) != 0) {
                        val imeBottom = androidx.core.view.ViewCompat.getRootWindowInsets(decor)
                            ?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
                        tabPool.dispatchImeBottomInset(imeBottom, animationEnded = true)
                    }
                }
            },
        )
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == ACTION_FOCUS_MEDIA_TAB) {
            val focusTabId = intent.getStringExtra(EXTRA_FOCUS_TAB_ID)
            if (!focusTabId.isNullOrBlank()) {
                browserStore.selectTab(focusTabId)
            }
            return
        }
        if (intent?.action == ACTION_OPEN_FROM_VIEWER && intent.getBooleanExtra(EXTRA_OPEN_DOWNLOADS, false)) {
            browserStore.openPanel(OverlayPanel.DOWNLOADS)
            return
        }
        val url = when (intent?.action) {
            ACTION_OPEN_FROM_VIEWER -> intent.getStringExtra(EXTRA_VIEWER_URL)
            Intent.ACTION_VIEW -> intent.dataString
            else -> null
        }?.takeIf { it.isNotBlank() } ?: return
        CohraEngine.preconnect(url)
        val active = browserStore.state.value.activeTab
        if (active.isNewTab && !active.isPrivate) {
            browserStore.navigateActiveTab(url)
        } else {
            browserStore.openNewTab(
                focusSearch = false,
                url = url,
                switchToIt = true,
                parentTabId = active.id.takeIf { !active.isNewTab },
            )
        }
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
        CohraEngine.syncAcceptLanguages(this)
        if (::tabPool.isInitialized && ::browserStore.isInitialized) {
            tabPool.onResume(browserStore.state.value.activeTabId)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        CohraEngine.syncAcceptLanguages(this)
    }

    override fun onPause() {
        // Keep Chromium SurfaceView alive behind translucent system sheets (Share Sheet, choosers, dialogs).
        super.onPause()
    }

    @Deprecated("Forwarded to Cefrium for file chooser / external intents")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (!CohraEngine.dispatchActivityResult(requestCode, resultCode, data)) {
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
        if (!CohraEngine.dispatchRequestPermissionsResult(requestCode, permissions, grantResults)) {
            @Suppress("DEPRECATION")
            super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        FaviconCache.trim()
        CohraEngine.trimMemory(level)
    }

    override fun onStop() {
        if (::tabPool.isInitialized && ::browserStore.isInitialized && !isChangingConfigurations) {
            tabPool.onPause(browserStore.state.value.activeTabId)
        }
        if (::browserStore.isInitialized) {
            val hasPrivate = browserStore.state.value.tabs.any { it.isPrivate }
            CohraPrivateLockManager.onActivityBackgrounded(
                lockEnabled = CohraPreferences.lockPrivateTabsEnabled.value,
                hasPrivateTabs = hasPrivate,
                isChangingConfigurations = isChangingConfigurations,
            )
            browserStore.flushPersist()
        }
        super.onStop()
    }

    override fun onDestroy() {
        CohraPrivateLockManager.cancelActivePrompt()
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CohraBrowserRoot(
    store: BrowserStore,
    pool: CefriumTabPool,
    scrollController: BottomBarScrollController,
    isDarkTheme: Boolean,
    hibernationTimeout: com.cohra.browser.engine.TabHibernationTimeout,
    preloadPagesMode: com.cohra.browser.engine.PreloadPagesMode,
    safeBrowsingMode: com.cohra.browser.engine.SafeBrowsingMode,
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
    val colors = Cohra.colors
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
        animationSpec = tween(durationMillis = 180, easing = CohraMotion.SheetEasing),
        label = "shared_chrome_bg",
    )
    val targetIsDarkBar = remember(targetBarBg) { targetBarBg.luminance() < 0.45f }
    val targetTopArchBorderColor = remember(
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
    val topArchBorderColor by animateColorAsState(
        targetValue = targetTopArchBorderColor,
        animationSpec = tween(durationMillis = 180, easing = CohraMotion.SheetEasing),
        label = "shared_chrome_arch_border",
    )

    val isPrivateLocked by CohraPrivateLockManager.isPrivateLocked.collectAsStateWithLifecycle()
    val privateTabCount = remember(state.tabs) { state.tabs.count { it.isPrivate } }
    LaunchedEffect(privateTabCount) {
        CohraPrivateLockManager.onPrivateTabsCountChanged(privateTabCount)
        if (privateTabCount == 0) {
            CohraSitePermissions.clearPrivateSession()
            CohraZoomManager.clearPrivateSession()
            CohraHttpsOnlyManager.clearPrivateSession()
        }
    }
    var activeReaderArticle by remember { mutableStateOf<ReaderArticle?>(null) }
    LaunchedEffect(activeTab.id, activeTab.url) {
        activeReaderArticle = null
    }
    val httpsFallbacks by CohraHttpsOnlyManager.fallbacksByTab.collectAsStateWithLifecycle()
    val activeHttpsFallback = httpsFallbacks[activeTab.id]
    val isPrivateSurfaceLocked = isPrivateLocked && activeTab.isPrivate
    val hostActivity = remember(context) {
        tailrec fun unwrap(ctx: Context?): android.app.Activity? = when (ctx) {
            is android.app.Activity -> ctx
            is android.content.ContextWrapper -> unwrap(ctx.baseContext)
            else -> null
        }
        unwrap(context)
    }
    LaunchedEffect(isPrivateSurfaceLocked, state.isSwitcherOpen) {
        val viewingLockedPrivate = isPrivateSurfaceLocked && !state.isSwitcherOpen
        if (CohraPrivateLockManager.shouldAutoPromptNow(viewingLockedPrivate)) {
            hostActivity?.let { act ->
                CohraPrivateLockManager.authenticate(
                    activity = act,
                    onSuccess = {},
                    onCancelOrError = {},
                )
            }
        }
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        val useLightStatusIcons = !targetIsDarkBar && !isPrivateSurfaceLocked
        LaunchedEffect(useLightStatusIcons) {
            val window = (view.context as? android.app.Activity)?.window ?: return@LaunchedEffect
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = useLightStatusIcons
        }
        // Instant Private-tab Recents masking: prevent Private tabs (and the Tab Switcher when
        // Private tabs are listed, or any locked Private session) from leaking into Recents/screenshots.
        val needsSecureWindow = activeTab.isPrivate ||
            (state.isSwitcherOpen && state.tabs.any { it.isPrivate }) ||
            (isPrivateLocked && state.tabs.any { it.isPrivate })
        LaunchedEffect(needsSecureWindow) {
            val window = (view.context as? android.app.Activity)?.window ?: return@LaunchedEffect
            if (needsSecureWindow) {
                window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            } else {
                window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }

    var showMoreSheet by remember { mutableStateOf(false) }
    var showSiteInfoSheet by remember { mutableStateOf(false) }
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
    var activeExtPopup by remember { mutableStateOf<com.cohra.browser.engine.ExtensionUiItem?>(null) }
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
    val shieldDisabledHosts by CohraPreferences.shieldDisabledHosts.collectAsStateWithLifecycle()
    val desktopEnabledHosts by CohraPreferences.desktopEnabledHosts.collectAsStateWithLifecycle()
    val desktopDisabledHosts by CohraPreferences.desktopDisabledHosts.collectAsStateWithLifecycle()
    val darkWebpagesEnabled by CohraPreferences.darkWebpagesEnabled.collectAsStateWithLifecycle()
    val darkWebpagesOverrides by CohraPreferences.darkWebpagesSiteOverrides.collectAsStateWithLifecycle()
    val darkTabStatuses by CohraDarkWebEngine.tabStatuses.collectAsStateWithLifecycle()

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

    val backSwipeProgressState = remember { mutableFloatStateOf(0f) }
    val backSwipeEdgeState = remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }

    PredictiveBackHandler(enabled = shouldInterceptBack) { progressFlow ->
        try {
            progressFlow.collect { backEvent ->
                backSwipeProgressState.floatValue = backEvent.progress.coerceIn(0f, 1f)
                backSwipeEdgeState.intValue = backEvent.swipeEdge
            }
            backSwipeProgressState.floatValue = 0f
            when {
                isFullscreen -> pool.exitFullscreen(activeTab.id)
                pendingSslError != null -> onSslDecision(false)
                pendingJsDialog != null -> onJsDialogDecision(false, "")
                pendingPermission != null -> onPermissionDecision(false)
                pendingContextMenu != null -> onDismissContextMenu()
                !activeTab.isNewTab && !state.isSearchOpen && !state.findState.active &&
                    view.rootWindowInsets?.let {
                        WindowInsetsCompat.toWindowInsetsCompat(it).isVisible(WindowInsetsCompat.Type.ime())
                    } == true -> {
                    (view.context as? android.app.Activity)?.window?.let { win ->
                        WindowCompat.getInsetsController(win, view).hide(WindowInsetsCompat.Type.ime())
                    }
                }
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
                        val hasLiveParent = activeTab.parentTabId != null &&
                            state.tabs.any { it.id == activeTab.parentTabId }
                        if (hasLiveParent) {
                            store.closeTab(activeTab.id)
                        } else {
                            store.openHome()
                        }
                    }
                }
                state.activeFolderIndex > 0 -> store.setActiveFolderIndex(0)
            }
        } catch (_: CancellationException) {
            backSwipeProgressState.floatValue = 0f
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bgSubtle),
    ) {
        // Show the desktop/tablet sidebar only on genuine wide+tall surfaces (tablets, unfolded
        // foldables, desktop windows) — never on phones rotated into short landscape.
        val isTabletOrDesktop = maxWidth >= 840.dp && maxHeight >= 520.dp && !isFullscreen
        val bottomBarCenterFocus = remember { androidx.compose.ui.focus.FocusRequester() }
        val reducedMotion = Cohra.reducedMotion

        Row(modifier = Modifier.fillMaxSize()) {
            if (isTabletOrDesktop) {
                CohraSidebar(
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
                    val overlayBlocksWebIme = state.isSwitcherOpen ||
                        state.findState.active ||
                        state.isSearchOpen ||
                        state.activePanel != OverlayPanel.NONE ||
                        state.linkPeek != null ||
                        showMoreSheet ||
                        showSiteInfoSheet ||
                        showSettingsDialog ||
                        showWidgetsSheet ||
                        showExtensionsScreen ||
                        showFilterListsScreen ||
                        showAboutScreen ||
                        activeExtPopup != null
                    // Chrome-grade IME handling: keep the Chromium SurfaceView at its full, fixed
                    // height at all times (never padding/resizing the SurfaceView on IME open/close),
                    // while CohraEngineView smoothly drives WebContents.setSize() via
                    // WindowInsetsAnimationCompat so bottom composers glide with zero black strips.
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
                                imeInsetEnabled = !overlayBlocksWebIme,
                                isViewportHidden = isPrivateSurfaceLocked ||
                                    activeReaderArticle != null ||
                                    activeHttpsFallback != null ||
                                    pendingSslError != null,
                            )
                        }

                        // Keep SpeedDialHomepage unmounted while browsing webpages (matching v0.6-beta)
                        // so tab switches never pay for Homepage layout/widgets, and closing the last
                        // tab to Home plays the crisp scale+fade reveal smoothly.
                        androidx.compose.animation.AnimatedVisibility(
                            visible = activeTab.isNewTab,
                            enter = fadeIn(tween(210, easing = CohraMotion.SheetEasing)) +
                                scaleIn(tween(230, easing = CohraMotion.SheetEasing), initialScale = 0.975f),
                            exit = fadeOut(tween(150, easing = CohraMotion.SheetEasing)),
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
                                        val strokeW = CohraMetrics.Hairline.toPx()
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

                            // Isolated so progress/alpha animations never recompose the root composable.
                            // Exact same thickness as the top viewport border hairline so it integrates cleanly.
                            ViewportLoadingLine(
                                active = !activeTab.isNewTab &&
                                    (activeTab.isLoading || (activeTab.loadProgress > 0.01f && activeTab.loadProgress < 0.99f)),
                                progress = activeTab.loadProgress,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .height(CohraMetrics.Hairline)
                                    .align(Alignment.TopCenter),
                            )
                        }

                        // Isolated so edge-swipe frames update in draw-phase only (zero root recomposition).
                        PredictiveBackEdgePill(
                            progressState = backSwipeProgressState,
                            edgeState = backSwipeEdgeState,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

                val density = LocalDensity.current
                val imeInsets = WindowInsets.ime
                val imeTargetInsets = WindowInsets.imeAnimationTarget
                val imeCurrentlyOpen by remember(density, imeInsets, imeTargetInsets) {
                    androidx.compose.runtime.derivedStateOf {
                        imeInsets.getBottom(density) > 0 || imeTargetInsets.getBottom(density) > 0
                    }
                }
                val webImeVisible = !activeTab.isNewTab && imeCurrentlyOpen
                val overlayHidesBottomBar = isFullscreen ||
                    isPrivateSurfaceLocked ||
                    state.isSwitcherOpen ||
                    state.findState.active ||
                    state.isSearchOpen ||
                    state.activePanel != OverlayPanel.NONE ||
                    state.linkPeek != null ||
                    webImeVisible
                val showBottomBar = !overlayHidesBottomBar

                val navBarBottomPx = WindowInsets.navigationBars.getBottom(density).toFloat()
                val maxBarTravelPx = navBarBottomPx + with(density) { 72.dp.toPx() }
                val managedDl by CohraDownloadManager.downloads.collectAsStateWithLifecycle()
                val activeDlList = remember(managedDl) { managedDl.filter { it.isActive } }
                val downloadActive = activeDlList.isNotEmpty()
                val downloadIndeterminate = remember(activeDlList) { activeDlList.any { it.totalBytes <= 0L } }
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
                    enter = CohraMotion.bottomBarEnter(reducedMotion),
                    exit = CohraMotion.bottomBarExit(reducedMotion),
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
                        downloadIndeterminate = downloadIndeterminate,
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
                        onSiteInfoClick = if (!activeTab.isNewTab && CohraDarkWebEngine.isWebScheme(activeTab.url)) {
                            { showSiteInfoSheet = true }
                        } else {
                            null
                        },
                        onExpandClick = {
                            scrollController.show()
                        },
                        onSwipeLeft = {
                            if (activeTab.isNewTab && state.speedDialFolders.size > 1) {
                                store.stepSpeedDialFolder(1)
                            } else {
                                store.stepAdjacentTab(1)
                            }
                        },
                        onSwipeRight = {
                            if (activeTab.isNewTab && state.speedDialFolders.size > 1) {
                                store.stepSpeedDialFolder(-1)
                            } else {
                                store.stepAdjacentTab(-1)
                            }
                        },
                        onMoreClick = { showMoreSheet = true },
                    )
                }

                if (activeHttpsFallback != null && !isPrivateSurfaceLocked) {
                    HttpsFallbackScreen(
                        host = activeHttpsFallback.host,
                        onGoBack = {
                            CohraHttpsOnlyManager.dismissFallback(activeTab.id)
                            if (!pool.goBack(activeTab.id)) {
                                store.openHome()
                            }
                        },
                        onContinueToHttp = {
                            CohraHttpsOnlyManager.allowHttpOnceForSession(activeTab.id)?.let { httpUrl ->
                                pool.loadUrlDirectly(activeTab.id, httpUrl)
                            }
                        },
                    )
                }

                if (activeReaderArticle != null && !isPrivateSurfaceLocked) {
                    val readerTheme by CohraPreferences.readerTheme.collectAsStateWithLifecycle()
                    val readerTypeface by CohraPreferences.readerTypeface.collectAsStateWithLifecycle()
                    val readerTextSize by CohraPreferences.readerTextSizePercent.collectAsStateWithLifecycle()
                    ReaderModeOverlay(
                        article = activeReaderArticle!!,
                        theme = readerTheme,
                        typeface = readerTypeface,
                        textSizePercent = readerTextSize,
                        onSelectTheme = { CohraPreferences.setReaderTheme(context, it) },
                        onSelectTypeface = { CohraPreferences.setReaderTypeface(context, it) },
                        onSelectTextSizePercent = { CohraPreferences.setReaderTextSizePercent(context, it) },
                        onOpenLink = { linkUrl ->
                            activeReaderArticle = null
                            store.navigateActiveTab(linkUrl, null)
                        },
                        onExit = { activeReaderArticle = null },
                    )
                }

                if (isPrivateSurfaceLocked) {
                    PrivateLockScreen(
                        onUnlockClick = {
                            hostActivity?.let { act ->
                                CohraPrivateLockManager.authenticate(
                                    activity = act,
                                    onSuccess = {},
                                    onCancelOrError = {},
                                )
                            }
                        },
                        onSwitchToNormalTabs = {
                            val normalTab = state.tabs.firstOrNull { !it.isPrivate }
                            if (normalTab != null) {
                                store.selectTab(normalTab.id)
                            } else {
                                store.openNewTab(focusSearch = false, isPrivate = false, switchToIt = true)
                            }
                        },
                    )
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = state.isSwitcherOpen,
                    enter = CohraMotion.TabPanelEnter,
                    exit = CohraMotion.TabPanelExit,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    VerticalTabSwitcher(
                        tabs = state.tabs,
                        activeTabId = state.activeTabId,
                        archivedCount = state.archivedTabs.size,
                        isPrivateLocked = isPrivateLocked,
                        onSelectTab = { targetId ->
                            val target = state.tabs.firstOrNull { it.id == targetId }
                            if (isPrivateLocked && target?.isPrivate == true) {
                                hostActivity?.let { act ->
                                    CohraPrivateLockManager.authenticate(
                                        activity = act,
                                        onSuccess = { store.selectTab(targetId) },
                                        onCancelOrError = {},
                                    )
                                }
                            } else {
                                store.selectTab(targetId)
                            }
                        },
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
                    enter = fadeIn(CohraMotion.snappySpring()) + slideInVertically(CohraMotion.smoothSpring()) { it / 2 },
                    exit = fadeOut(CohraMotion.snappySpring()) + slideOutVertically(CohraMotion.snappySpring()) { it / 2 },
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
            onOpenSiteInfo = if (!activeTab.isNewTab && CohraDarkWebEngine.isWebScheme(activeTab.url)) {
                {
                    store.closeSearch()
                    showSiteInfoSheet = true
                }
            } else {
                null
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

        val managedDownloads by CohraDownloadManager.downloads.collectAsStateWithLifecycle()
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

        CohraBottomSheet(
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
                                    .border(CohraMetrics.HairlineThin, colors.borderDefault, pillShape)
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
                                        CohraIcon(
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
                                                style = CohraType.Caption.copy(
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
                                    style = CohraType.Caption.copy(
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
                            .border(CohraMetrics.HairlineThin, colors.borderDefault, navCardShape)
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
                        CohraSheetRow(
                            icon = PixelIcons.Plus,
                            label = "New tab",
                            onClick = {
                                showMoreSheet = false
                                openNewTabWithSheet(false)
                            },
                        )
                        MenuRowDivider()
                        CohraSheetRow(
                            icon = PixelIcons.Shield,
                            label = "New private tab",
                            onClick = {
                                showMoreSheet = false
                                openNewTabWithSheet(true)
                            },
                        )
                        MenuRowDivider()
                        CohraSheetRow(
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
                                CohraPreferences.hasDesktopSiteOverride(desktopTargetUrl)
                        }
                        CohraSheetRow(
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
                                CohraPreferences.setDesktopModeForSite(context, desktopTargetUrl, next)
                                store.setActiveTabDesktopMode(next, reload = false)
                                pool.setDesktopMode(activeTab.id, next, reload = true)
                            },
                        )
                        MenuRowDivider()
                        val hostDisabled = remember(activeTab.url, activeTab.domain, shieldDisabledHosts) {
                            CohraPreferences.isShieldDisabledForHost(activeTab.url.ifBlank { activeTab.domain })
                        }
                        CohraSheetRow(
                            icon = PixelIcons.Shield,
                            label = "Shields for site",
                            trailingText = if (hostDisabled) "Off" else "On",
                            onClick = {
                                CohraPreferences.toggleShieldForHost(
                                    context,
                                    activeTab.url.ifBlank { activeTab.domain },
                                )
                                store.reloadActiveTab()
                                showMoreSheet = false
                            },
                        )
                        val darkTargetUrl = activeTab.url.ifBlank { activeTab.domain }
                        val darkHost = remember(darkTargetUrl) { CohraDarkWebEngine.normalizeHost(darkTargetUrl) }
                        if (CohraDarkWebEngine.isWebScheme(activeTab.url) && darkHost.isNotEmpty()) {
                            MenuRowDivider()
                            val currentOverride = SiteDarkMode.fromCode(darkWebpagesOverrides[darkHost] ?: 0)
                            val darkSessionId = remember(activeTab.id, showMoreSheet) {
                                pool.darkSessionIdForTab(activeTab.id)
                            }
                            val liveDarkStatus = if (!darkWebpagesEnabled) {
                                ResolvedStatus.OFF_GLOBAL
                            } else {
                                darkSessionId?.let { darkTabStatuses[it] } ?: when (currentOverride) {
                                    SiteDarkMode.FORCE_DARK -> ResolvedStatus.ON_USER
                                    SiteDarkMode.FORCE_LIGHT -> ResolvedStatus.OFF_USER
                                    SiteDarkMode.AUTO -> ResolvedStatus.ON_AUTO
                                }
                            }
                            if (!darkWebpagesEnabled) {
                                CohraSheetRow(
                                    icon = PixelIcons.Moon,
                                    label = "Dark page",
                                    trailingText = "Off",
                                    onClick = {
                                        CohraPreferences.setDarkWebpagesEnabled(context, true)
                                        CohraDarkWebEngine.onGlobalEnabledChanged()
                                    },
                                )
                            } else {
                                val menuColors = Cohra.colors
                                val pillShape = RoundedCornerShape(10.dp)
                                val segmentShape = RoundedCornerShape(8.dp)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    CohraIcon(
                                        imageVector = PixelIcons.Moon,
                                        contentDescription = null,
                                        tint = menuColors.textDefault,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(1.dp),
                                    ) {
                                        BasicText(
                                            text = "Dark page",
                                            style = CohraType.Body.copy(
                                                color = menuColors.textDefault,
                                                fontWeight = FontWeight.Medium,
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        BasicText(
                                            text = liveDarkStatus.menuLabel,
                                            style = CohraType.Caption.copy(
                                                color = menuColors.textMuted,
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Row(
                                        modifier = Modifier
                                            .clip(pillShape)
                                            .background(menuColors.basicGrayAlpha8)
                                            .padding(2.dp),
                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        val options = listOf(
                                            SiteDarkMode.AUTO,
                                            SiteDarkMode.FORCE_LIGHT,
                                            SiteDarkMode.FORCE_DARK,
                                        )
                                        options.forEach { mode ->
                                            val selected = currentOverride == mode
                                            Box(
                                                modifier = Modifier
                                                    .clip(segmentShape)
                                                    .background(
                                                        if (selected) menuColors.bgMenu else Color.Transparent,
                                                    )
                                                    .clickable {
                                                        if (currentOverride != mode) {
                                                            CohraPreferences.setDarkWebpageSiteOverride(
                                                                context,
                                                                darkHost,
                                                                mode,
                                                            )
                                                            CohraDarkWebEngine.onSiteOverrideChanged(darkHost)
                                                        }
                                                    }
                                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                BasicText(
                                                    text = mode.label,
                                                    style = CohraType.Caption.copy(
                                                        color = if (selected) {
                                                            menuColors.textDefault
                                                        } else {
                                                            menuColors.textMuted
                                                        },
                                                        fontWeight = if (selected) {
                                                            FontWeight.SemiBold
                                                        } else {
                                                            FontWeight.Medium
                                                        },
                                                    ),
                                                    maxLines = 1,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (SiteZoomStore.isZoomableUrl(activeTab.url)) {
                            MenuRowDivider()
                            val zoomRevision by CohraZoomManager.revision.collectAsStateWithLifecycle()
                            val currentZoomPct = remember(activeTab.url, activeTab.isPrivate, zoomRevision) {
                                CohraZoomManager.getZoomPercent(activeTab.url, activeTab.isPrivate)
                            }
                            val zoomColors = Cohra.colors
                            val zoomPillShape = RoundedCornerShape(10.dp)
                            val zoomBtnShape = RoundedCornerShape(8.dp)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CohraIcon(
                                    imageVector = PixelIcons.Search,
                                    contentDescription = null,
                                    tint = zoomColors.textDefault,
                                    modifier = Modifier.size(18.dp),
                                )
                                BasicText(
                                    text = "Page zoom",
                                    style = CohraType.Body.copy(
                                        color = zoomColors.textDefault,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    modifier = Modifier.weight(1f),
                                )
                                Row(
                                    modifier = Modifier
                                        .clip(zoomPillShape)
                                        .background(zoomColors.bgInputSoft)
                                        .border(CohraMetrics.HairlineThin, zoomColors.borderDefault, zoomPillShape)
                                        .padding(2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    val canZoomOut = currentZoomPct > SiteZoomStore.MIN_PERCENT
                                    val canZoomIn = currentZoomPct < SiteZoomStore.MAX_PERCENT
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(zoomBtnShape)
                                            .clickable(enabled = canZoomOut) {
                                                val next = CohraZoomManager.stepDown(
                                                    context,
                                                    activeTab.url,
                                                    activeTab.isPrivate,
                                                )
                                                pool.applyPageZoom(activeTab.id, next)
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        BasicText(
                                            text = "−",
                                            style = CohraType.Body.copy(
                                                color = if (canZoomOut) zoomColors.textDefault else zoomColors.textMuted,
                                                fontWeight = FontWeight.SemiBold,
                                            ),
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(zoomBtnShape)
                                            .background(
                                                if (currentZoomPct != SiteZoomStore.DEFAULT_PERCENT) {
                                                    zoomColors.bgMenu
                                                } else {
                                                    Color.Transparent
                                                },
                                            )
                                            .clickable {
                                                val next = CohraZoomManager.resetZoom(
                                                    context,
                                                    activeTab.url,
                                                    activeTab.isPrivate,
                                                )
                                                pool.applyPageZoom(activeTab.id, next)
                                            }
                                            .padding(horizontal = 8.dp, vertical = 5.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        BasicText(
                                            text = "$currentZoomPct%",
                                            style = CohraType.Caption.copy(
                                                color = if (currentZoomPct != SiteZoomStore.DEFAULT_PERCENT) {
                                                    zoomColors.brand500
                                                } else {
                                                    zoomColors.textDefault
                                                },
                                                fontWeight = FontWeight.SemiBold,
                                            ),
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(zoomBtnShape)
                                            .clickable(enabled = canZoomIn) {
                                                val next = CohraZoomManager.stepUp(
                                                    context,
                                                    activeTab.url,
                                                    activeTab.isPrivate,
                                                )
                                                pool.applyPageZoom(activeTab.id, next)
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        BasicText(
                                            text = "+",
                                            style = CohraType.Body.copy(
                                                color = if (canZoomIn) zoomColors.textDefault else zoomColors.textMuted,
                                                fontWeight = FontWeight.SemiBold,
                                            ),
                                        )
                                    }
                                }
                            }
                            MenuRowDivider()
                            CohraSheetRow(
                                icon = PixelIcons.Bookmark,
                                label = "Reader view",
                                trailingText = if (activeReaderArticle != null) "Active" else null,
                                onClick = {
                                    showMoreSheet = false
                                    if (activeReaderArticle != null) {
                                        activeReaderArticle = null
                                    } else {
                                        pool.extractReaderArticle(activeTab.id, context) { article ->
                                            if (article != null) {
                                                activeReaderArticle = article
                                            } else {
                                                android.widget.Toast.makeText(
                                                    context,
                                                    "No article detected on this page",
                                                    android.widget.Toast.LENGTH_SHORT,
                                                ).show()
                                            }
                                        }
                                    }
                                },
                            )
                        }
                        MenuRowDivider()
                        val tabMuted = remember(activeTab.id, showMoreSheet) {
                            if (showMoreSheet) pool.isAudioMuted(activeTab.id) else false
                        }
                        CohraSheetRow(
                            icon = PixelIcons.Zap,
                            label = if (tabMuted) "Unmute tab" else "Mute tab",
                            trailingText = if (tabMuted) "Muted" else null,
                            onClick = {
                                pool.toggleAudioMute(activeTab.id)
                                showMoreSheet = false
                            },
                        )
                        MenuRowDivider()
                        CohraSheetRow(
                            icon = PixelIcons.Download,
                            label = "Save as PDF",
                            onClick = {
                                showMoreSheet = false
                                pool.savePageAsPdf(activeTab.id, activeTab.title.ifBlank { activeTab.domain }) {}
                            },
                        )
                        MenuRowDivider()
                        CohraSheetRow(
                            icon = PixelIcons.Copy,
                            label = "Full-page screenshot",
                            onClick = {
                                showMoreSheet = false
                                pool.captureFullPageScreenshot(
                                    activeTab.id,
                                    activeTab.title.ifBlank { activeTab.domain },
                                )
                            },
                        )
                        if (CohraDarkWebEngine.isWebScheme(activeTab.url)) {
                            MenuRowDivider()
                            CohraSheetRow(
                                icon = PixelIcons.ExternalLink,
                                label = "Add to Home screen",
                                onClick = {
                                    showMoreSheet = false
                                    pinStandaloneWebAppShortcut(
                                        context = context,
                                        url = activeTab.url,
                                        title = activeTab.title.ifBlank { activeTab.domain },
                                        domain = activeTab.domain,
                                    )
                                },
                            )
                            MenuRowDivider()
                            CohraSheetRow(
                                icon = PixelIcons.Trash,
                                label = "Clear site data",
                                onClick = {
                                    showMoreSheet = false
                                    pool.clearSiteData(activeTab.id)
                                },
                            )
                        }
                        MenuRowDivider()
                        CohraSheetRow(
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
                            CohraSheetRow(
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
                    CohraSheetRow(
                        icon = PixelIcons.Tabs,
                        label = "All tabs",
                        trailingText = "${state.tabs.size}",
                        onClick = {
                            showMoreSheet = false
                            store.openSwitcher()
                        },
                    )
                    MenuRowDivider()
                    CohraSheetRow(
                        icon = PixelIcons.Bookmark,
                        label = "Bookmarks",
                        trailingText = if (state.bookmarks.isNotEmpty()) "${state.bookmarks.size}" else null,
                        onClick = {
                            showMoreSheet = false
                            store.openPanel(OverlayPanel.BOOKMARKS)
                        },
                    )
                    MenuRowDivider()
                    CohraSheetRow(
                        icon = PixelIcons.History,
                        label = "History",
                        trailingText = if (state.history.isNotEmpty()) "${state.history.size}" else null,
                        onClick = {
                            showMoreSheet = false
                            store.openPanel(OverlayPanel.HISTORY)
                        },
                    )
                    MenuRowDivider()
                    CohraSheetRow(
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
                    CohraSheetRow(
                        icon = PixelIcons.Folder,
                        label = "Speeddials",
                        trailingText = "${state.speedDialFolders.size}",
                        onClick = {
                            showMoreSheet = false
                            store.openPanel(OverlayPanel.MANAGE_FOLDERS)
                        },
                    )
                    MenuRowDivider()
                    CohraSheetRow(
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
                    CohraSheetRow(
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
                    CohraSheetRow(
                        icon = if (isDarkTheme) PixelIcons.Sun else PixelIcons.Moon,
                        label = if (isDarkTheme) "Light theme" else "Dark theme",
                        onClick = {
                            showMoreSheet = false
                            toggleTheme()
                        },
                    )
                    MenuRowDivider()
                    CohraSheetRow(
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
            safeBrowsingSupported = remember(showSettingsDialog) { CohraEngine.isSafeBrowsingSupported() },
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
            onHibernationTimeoutChange = { CohraPreferences.setTabHibernationTimeout(context, it) },
            onPreloadPagesModeChange = { CohraPreferences.setPreloadPagesMode(context, it) },
            onSafeBrowsingModeChange = { CohraPreferences.setSafeBrowsingMode(context, it) },
            onDesktopSiteDefaultChange = { enabled ->
                CohraPreferences.setDesktopSiteDefault(context, enabled)
                store.syncDesktopModesWithPreferences()
            },
            onClearDesktopOverrides = {
                CohraPreferences.clearDesktopSiteOverrides(context)
                store.syncDesktopModesWithPreferences()
            },
            onSearchSuggestionsChange = { store.setSearchSuggestionsEnabled(it) },
            onHomepageChange = { store.setHomepageUrl(it) },
            onBlockAdsChange = { store.setBlockAdsAndTrackers(it) },
            onStripTrackingChange = { store.setStripTrackingLinks(it) },
            onBlockCookiesChange = { store.setBlockThirdPartyCookies(it) },
            onToggleLockPrivateTabs = { enable ->
                if (enable) {
                    CohraPreferences.setLockPrivateTabsEnabled(context, true)
                } else if (isPrivateLocked || privateTabCount > 0) {
                    hostActivity?.let { act ->
                        CohraPrivateLockManager.authenticate(
                            activity = act,
                            title = "Disable Private tab lock",
                            subtitle = "Verify to turn off Private tab lock",
                            onSuccess = {
                                CohraPreferences.setLockPrivateTabsEnabled(context, false)
                            },
                            onCancelOrError = {},
                        )
                    } ?: CohraPreferences.setLockPrivateTabsEnabled(context, false)
                } else {
                    CohraPreferences.setLockPrivateTabsEnabled(context, false)
                }
            },
            onOpenFilterLists = { showFilterListsScreen = true },
            onOpenAbout = { showAboutScreen = true },
            onOpenArchive = {
                showSettingsDialog = false
                store.openPanel(OverlayPanel.ARCHIVE)
            },
            onClearData = {
                CohraEngine.clearAllBrowsingData(private = false)
                CohraEngine.clearAllBrowsingData(private = true)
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
                    activeExtPopup = match ?: com.cohra.browser.engine.ExtensionUiItem(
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
                store.openNewTab(
                    focusSearch = false,
                    url = p.url,
                    switchToIt = true,
                    isPrivate = activeTab.isPrivate,
                    parentTabId = activeTab.id,
                )
            },
            onOpenBackground = { p ->
                store.closeLinkPeek()
                store.openNewTab(
                    focusSearch = false,
                    url = p.url,
                    switchToIt = false,
                    isPrivate = activeTab.isPrivate,
                    parentTabId = activeTab.id,
                )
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

        SiteInfoSheet(
            visible = showSiteInfoSheet && !activeTab.isNewTab && CohraDarkWebEngine.isWebScheme(activeTab.url),
            url = activeTab.url,
            isSecure = activeTab.isSecure,
            isPrivate = activeTab.isPrivate,
            onPermissionChange = { type, decision ->
                CohraSitePermissions.setDecision(
                    context = context,
                    originOrUrl = activeTab.url,
                    type = type,
                    decision = decision,
                    isPrivate = activeTab.isPrivate,
                )
                pool.applySitePermission(activeTab.id, activeTab.url, type, decision)
            },
            onResetPermissions = {
                CohraSitePermissions.resetOrigin(context, activeTab.url, activeTab.isPrivate)
                pool.resetSitePermissions(activeTab.id, activeTab.url)
            },
            onClearSiteData = {
                pool.clearSiteData(activeTab.id)
            },
            onReloadPage = {
                pool.reload(activeTab.id)
            },
            onDismiss = { showSiteInfoSheet = false },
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
private fun PrivateLockScreen(
    onUnlockClick: () -> Unit,
    onSwitchToNormalTabs: () -> Unit,
) {
    val colors = Cohra.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0B0E))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
            .padding(horizontal = 32.dp)
            .semantics {
                contentDescription = "Private tabs locked"
            },
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White.copy(alpha = 0.06f))
                .border(CohraMetrics.Hairline, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            CohraIcon(
                imageVector = PixelIcons.Lock,
                contentDescription = null,
                tint = colors.brand500,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.height(18.dp))
        BasicText(
            text = "Private tabs locked",
            style = CohraType.Heading.copy(
                color = Color(0xFFF3F4F6),
                fontWeight = FontWeight.SemiBold,
            ),
        )
        Spacer(Modifier.height(6.dp))
        BasicText(
            text = "Verify with fingerprint or PIN to resume",
            style = CohraType.Caption.copy(
                color = Color(0xFF9CA3AF),
            ),
        )
        Spacer(Modifier.height(24.dp))
        TactileLabelButton(
            label = "Unlock",
            variant = TactileButtonVariant.Accent,
            size = TactileButtonSize.Large,
            onClick = onUnlockClick,
        )
        Spacer(Modifier.height(12.dp))
        TactileLabelButton(
            label = "Switch to normal tabs",
            variant = TactileButtonVariant.Ghost,
            size = TactileButtonSize.Compact,
            onClick = onSwitchToNormalTabs,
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
    val colors = Cohra.colors
    val shape = remember { RoundedCornerShape(14.dp) }
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .cohraPress(interaction, targetScale = 0.95f)
            .clip(shape)
            .background(colors.bgCard)
            .border(CohraMetrics.HairlineThin, colors.borderDefault, shape)
            .semantics(mergeDescendants = true) { contentDescription = label }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        CohraIcon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.textDefault,
            modifier = Modifier.size(18.dp),
        )
        BasicText(
            text = label,
            style = CohraType.Caption.copy(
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
    val colors = Cohra.colors
    val shape = remember { RoundedCornerShape(14.dp) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.bgCard)
            .border(CohraMetrics.HairlineThin, colors.borderDefault, shape)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        content = content,
    )
}

@Composable
private fun MenuRowDivider() {
    val colors = Cohra.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 44.dp, end = 12.dp)
            .height(CohraMetrics.HairlineThin)
            .background(colors.borderDefault.copy(alpha = 0.65f)),
    )
}

/**
 * Inspects clipboard metadata ONLY (`primaryClipDescription`) so Android 12+ does not
 * show an unsolicited "cohra pasted from your clipboard" SystemUI toast when opening Search.
 */
private fun inspectClipboardSilently(context: Context): com.cohra.browser.state.ClipboardHint? {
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

        com.cohra.browser.state.ClipboardHint(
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

private fun pinStandaloneWebAppShortcut(
    context: Context,
    url: String,
    title: String,
    domain: String,
) {
    val shortcutManager = context.getSystemService(android.content.pm.ShortcutManager::class.java)
    if (shortcutManager == null || !shortcutManager.isRequestPinShortcutSupported) {
        android.widget.Toast.makeText(
            context,
            "Home screen shortcuts aren't supported by this launcher",
            android.widget.Toast.LENGTH_SHORT,
        ).show()
        return
    }
    val label = title.trim().ifBlank { domain.removePrefix("www.").ifBlank { "Web App" } }.take(32)
    val host = domain.ifBlank { android.net.Uri.parse(url).host.orEmpty() }
    val shortcutId = "cohra_webapp_${url.hashCode()}"
    val launchIntent = Intent(context, LinkViewerActivity::class.java).apply {
        action = Intent.ACTION_VIEW
        data = android.net.Uri.parse(url)
        putExtra(EXTRA_STANDALONE_WEB_APP, true)
    }
    val cachedBitmap = FaviconCache.get(host)
    val icon = if (cachedBitmap != null && !cachedBitmap.isRecycled) {
        // Render favicon inside the 66dp adaptive safe zone on a crisp 192x192 canvas so Android
        // launcher icon masks never crop off the outer edges of the site logo.
        val canvasSize = 192
        val padded = android.graphics.Bitmap.createBitmap(
            canvasSize,
            canvasSize,
            android.graphics.Bitmap.Config.ARGB_8888,
        )
        val c = android.graphics.Canvas(padded)
        c.drawColor(0xFF141519.toInt())
        val inset = 46
        val dst = android.graphics.Rect(inset, inset, canvasSize - inset, canvasSize - inset)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(cachedBitmap, null, dst, paint)
        android.graphics.drawable.Icon.createWithAdaptiveBitmap(padded)
    } else {
        android.graphics.drawable.Icon.createWithResource(context, R.mipmap.cohra_launcher)
    }
    val shortcut = android.content.pm.ShortcutInfo.Builder(context, shortcutId)
        .setShortLabel(label)
        .setLongLabel(label)
        .setIcon(icon)
        .setIntent(launchIntent)
        .build()
    runCatching {
        shortcutManager.requestPinShortcut(shortcut, null)
    }.onFailure {
        android.widget.Toast.makeText(context, "Could not add shortcut", android.widget.Toast.LENGTH_SHORT).show()
    }
}

/**
 * Isolated zero-layout-shift loading progress hairline drawn strictly in draw/layer phase
 * so progress ticks never recompose [CohraBrowserRoot].
 */
@Composable
private fun ViewportLoadingLine(
    active: Boolean,
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val colors = Cohra.colors
    val targetProgress = if (active) progress.coerceIn(0.08f, 1f) else 1f
    val animatedProgress = animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(durationMillis = 150, easing = CohraMotion.SheetEasing),
        label = "viewport_line_progress",
    )
    val animatedAlpha = animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (active) 90 else 180,
            easing = CohraMotion.SheetEasing,
        ),
        label = "viewport_line_progress_alpha",
    )
    val progressFill = colors.brand500
    Spacer(
        modifier = modifier
            .graphicsLayer { alpha = animatedAlpha.value }
            .drawBehind {
                if (animatedAlpha.value <= 0.005f) return@drawBehind
                val p = animatedProgress.value.coerceIn(0f, 1f)
                val r = CornerRadius(size.height / 2f, size.height / 2f)
                if (p > 0.001f) {
                    drawRoundRect(
                        color = progressFill,
                        size = Size(size.width * p, size.height),
                        cornerRadius = r,
                    )
                }
            },
    )
}

/**
 * Isolated Predictive Back edge-swipe pill reading [progressState] in draw-phase only
 * so edge swipes never recompose [CohraBrowserRoot].
 */
@Composable
private fun PredictiveBackEdgePill(
    progressState: androidx.compose.runtime.FloatState,
    edgeState: androidx.compose.runtime.IntState,
    modifier: Modifier = Modifier,
) {
    val isVisible by remember { androidx.compose.runtime.derivedStateOf { progressState.floatValue > 0.005f } }
    if (!isVisible) return
    val readyToCommit by remember { androidx.compose.runtime.derivedStateOf { progressState.floatValue >= 0.35f } }
    val isRightEdge by remember { androidx.compose.runtime.derivedStateOf { edgeState.intValue == BackEventCompat.EDGE_RIGHT } }
    val colors = Cohra.colors
    val pillBg = if (readyToCommit) colors.brand500 else colors.bgDefault
    val pillIconTint = if (readyToCommit) Color.White else colors.textDefault
    val pillBorder = if (readyToCommit) colors.brand500 else colors.borderDefault

    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .align(if (isRightEdge) Alignment.CenterEnd else Alignment.CenterStart)
                .padding(horizontal = 14.dp)
                .graphicsLayer {
                    val p = progressState.floatValue.coerceIn(0f, 1f)
                    val travel = 42.dp.toPx() * (1f - p)
                    translationX = if (isRightEdge) travel else -travel
                    val s = 0.78f + 0.24f * p
                    scaleX = s
                    scaleY = s
                    alpha = (p * 3.2f).coerceIn(0f, 1f)
                    shadowElevation = 10.dp.toPx()
                    shape = CircleShape
                    clip = false
                }
                .size(44.dp)
                .clip(CircleShape)
                .background(pillBg)
                .border(CohraMetrics.Hairline, pillBorder, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            CohraIcon(
                imageVector = PixelIcons.ArrowLeft,
                contentDescription = null,
                tint = pillIconTint,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
