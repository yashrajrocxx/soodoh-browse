package com.cohra.browser

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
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
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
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
import com.cohra.browser.customtabs.CustomTabSessionRegistry
import com.cohra.browser.engine.DownloadNotificationHelper
import com.cohra.browser.engine.DownloadStatus
import com.cohra.browser.engine.ManagedDownload
import com.cohra.browser.engine.SitePermissionHelper
import com.cohra.browser.engine.CohraDownloadManager
import com.cohra.browser.engine.CohraEngine
import com.cohra.browser.engine.CohraEngineView
import com.cohra.browser.engine.CohraPreferences
import com.cohra.browser.engine.CohraSitePermissions
import com.cohra.browser.engine.PermissionDecision
import com.cohra.browser.engine.SitePermissionType
import com.cohra.browser.engine.CohraTabDelegate
import com.cohra.browser.engine.CohraTabSession
import com.cohra.browser.engine.extractCleanHost
import com.cohra.browser.engine.formatDownloadBytes
import com.cohra.browser.engine.stripTrackingParams
import com.cohra.browser.ui.components.ContextMenuSheet
import com.cohra.browser.ui.components.JsDialogModal
import com.cohra.browser.ui.components.PendingContextMenuUi
import com.cohra.browser.ui.components.PendingJsDialogUi
import com.cohra.browser.ui.components.PendingPermissionUi
import com.cohra.browser.ui.components.PendingSslErrorUi
import com.cohra.browser.ui.components.PermissionRequestDialog
import com.cohra.browser.ui.components.CohraIcon
import com.cohra.browser.ui.components.SslErrorDialog
import com.cohra.browser.ui.components.cohra.DownloadFlyIntoBarEffect
import com.cohra.browser.ui.components.cohra.DownloadProgressRingIcon
import com.cohra.browser.ui.components.cohra.SiteInfoSheet
import com.cohra.browser.ui.components.cohra.CohraDropdownDivider
import com.cohra.browser.ui.components.cohra.CohraDropdownHeader
import com.cohra.browser.ui.components.cohra.CohraDropdownItem
import com.cohra.browser.ui.components.cohra.CohraDropdownMenu
import com.cohra.browser.ui.icons.PixelIcons
import com.cohra.browser.ui.motion.CohraMotion
import com.cohra.browser.ui.theme.Cohra
import com.cohra.browser.ui.theme.CohraMetrics
import com.cohra.browser.ui.theme.CohraTheme
import com.cohra.browser.ui.theme.CohraType
import com.cohra.browser.ui.theme.ThemePreference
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
    private lateinit var session: CohraTabSession
    private var customTabToken: CustomTabsSessionToken? = null
    private var hostToolbarColor by mutableStateOf<Int?>(null)
    private var hostNavBarColor by mutableStateOf<Int?>(null)
    private var showTitleInBar by mutableStateOf(true)
    private var isStandaloneWebApp by mutableStateOf(false)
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

    private val notificationPermissionLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { }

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

        isStandaloneWebApp = intent?.getBooleanExtra(EXTRA_STANDALONE_WEB_APP, false) == true
        parseCustomTabsExtras(intent)

        CohraDownloadManager.init(applicationContext)

        session = CohraEngine.createSession(
            private = false,
            delegate = object : CohraTabDelegate {
                override fun onPermissionRequest(session: CohraTabSession, request: CefriumPermissionRequest) {
                    val supportedTypes = request.permissions.mapNotNull { SitePermissionType.fromCefrium(it) }
                    when (CohraSitePermissions.evaluateRequest(request.origin.orEmpty(), supportedTypes, isPrivate = false)) {
                        PermissionDecision.BLOCK -> request.deny()
                        PermissionDecision.ALLOW -> {
                            val missing = SitePermissionHelper.missingPermissions(this@LinkViewerActivity, request)
                            if (missing.isEmpty()) {
                                request.grant()
                            } else {
                                pendingOsPermissionRequest = request
                                sitePermissionsLauncher.launch(missing)
                            }
                        }
                        PermissionDecision.ASK -> {
                            pendingPermission = PendingPermissionUi("ct", request)
                        }
                    }
                }

                override fun onPermissionRequestCanceled(session: CohraTabSession, request: CefriumPermissionRequest) {
                    if (pendingPermission?.request === request) pendingPermission = null
                }

                override fun onJsDialog(
                    session: CohraTabSession,
                    type: CefriumJsDialogType,
                    message: String,
                    defaultPrompt: String,
                    callback: CefriumBrowser.JsDialogCallback,
                ) {
                    pendingJsDialog = PendingJsDialogUi("ct", type, message, defaultPrompt, callback)
                }

                override fun onSslError(
                    session: CohraTabSession,
                    error: CefriumSslError,
                    callback: CefriumBrowser.SslErrorCallback,
                ) {
                    pendingSslError = PendingSslErrorUi("ct", error, callback)
                }

                override fun onContextMenuRequest(session: CohraTabSession, menu: CefriumContextMenu): Boolean {
                    pendingContextMenu = PendingContextMenuUi("ct", menu)
                    return true
                }

                override fun onCreateWindowPopup(
                    session: CohraTabSession,
                    popupBrowser: CefriumBrowser,
                    targetUrl: String,
                    userGesture: Boolean,
                ): Boolean {
                    runCatching { popupBrowser.close() }
                    if (targetUrl.isNotBlank()) session.loadUrl(targetUrl)
                    return true
                }

                override fun onCreateWindow(
                    session: CohraTabSession,
                    targetUrl: String,
                    userGesture: Boolean,
                ): Boolean {
                    if (targetUrl.isNotBlank()) session.loadUrl(targetUrl)
                    return true
                }

                override fun onThemeColorChanged(session: CohraTabSession, colorArgb: Int?) {
                    themeColorArgb = colorArgb
                }

                override fun onFullscreenChanged(session: CohraTabSession, fullscreen: Boolean) {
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

            val webDarkPref by CohraPreferences.darkModeWebsites.collectAsStateWithLifecycle()
            val themePref = when (webDarkPref) {
                true -> ThemePreference.DARK
                false -> ThemePreference.LIGHT
                null -> ThemePreference.SYSTEM
            }

            CohraTheme(preference = themePref) {
                CustomTabRoot(
                    session = session,
                    hostToolbarColor = hostToolbarColor,
                    hostNavBarColor = hostNavBarColor,
                    themeColorArgb = themeColorArgb,
                    showTitle = showTitleInBar,
                    isStandaloneWebApp = isStandaloneWebApp,
                    partialInitialHeightPx = partialInitialHeightPx,
                    partialResizable = partialResizable,
                    onClose = { finish() },
                    onEnsureNotificationPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            !DownloadNotificationHelper.hasNotificationPermission(this@LinkViewerActivity)
                        ) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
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
                            val supportedTypes = req.permissions.mapNotNull { SitePermissionType.fromCefrium(it) }
                            val decision = if (allow) PermissionDecision.ALLOW else PermissionDecision.BLOCK
                            val origin = req.origin.orEmpty()
                            supportedTypes.forEach { type ->
                                CohraSitePermissions.setDecision(applicationContext, origin, type, decision, isPrivate = false)
                                session.applySitePermission(origin, type, decision)
                            }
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

        val isDarkNow = CohraPreferences.effectiveDarkMode(this)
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
        isStandaloneWebApp = intent.getBooleanExtra(EXTRA_STANDALONE_WEB_APP, false)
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomTabRoot(
    session: CohraTabSession,
    hostToolbarColor: Int?,
    hostNavBarColor: Int?,
    themeColorArgb: Int?,
    showTitle: Boolean,
    isStandaloneWebApp: Boolean = false,
    partialInitialHeightPx: Int,
    partialResizable: Boolean,
    onClose: () -> Unit,
    onEnsureNotificationPermission: () -> Unit,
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
    val managedDownloads by CohraDownloadManager.downloads.collectAsStateWithLifecycle()
    val globalAdBlockEnabled by CohraPreferences.adBlockEnabled.collectAsStateWithLifecycle()
    val shieldDisabledHosts by CohraPreferences.shieldDisabledHosts.collectAsStateWithLifecycle()

    val activeDownloads = remember(managedDownloads) { managedDownloads.filter { it.isActive } }
    val hasActiveDownload = activeDownloads.isNotEmpty()
    val hasIndeterminateDownload = remember(activeDownloads) {
        activeDownloads.any { it.totalBytes <= 0L }
    }
    val aggregateDlProgress = remember(activeDownloads) {
        if (activeDownloads.isEmpty()) 0f
        else activeDownloads.map { it.progress }.average().toFloat().coerceIn(0f, 1f)
    }
    var seenDlIds by remember { mutableStateOf(managedDownloads.map { it.id }.toSet()) }
    var sessionDlIds by remember { mutableStateOf(emptySet<String>()) }
    var dlFlyNonce by remember { mutableStateOf(0) }
    var hasSessionDownload by remember { mutableStateOf(false) }
    var dlBannerItem by remember { mutableStateOf<ManagedDownload?>(null) }
    var prevActiveCount by remember { mutableStateOf(activeDownloads.size) }
    LaunchedEffect(managedDownloads) {
        val currentIds = managedDownloads.map { it.id }.toSet()
        val newlyAdded = managedDownloads.filter { it.id !in seenDlIds && (it.isActive || it.status == DownloadStatus.COMPLETED) }
        if (newlyAdded.isNotEmpty()) {
            sessionDlIds = sessionDlIds + newlyAdded.map { it.id }
            hasSessionDownload = true
            if (newlyAdded.any { it.isActive }) {
                dlFlyNonce++
                onEnsureNotificationPermission()
            }
            dlBannerItem = newlyAdded.first()
        } else if (dlBannerItem != null) {
            val updated = managedDownloads.firstOrNull { it.id == dlBannerItem?.id }
            if (updated != null) {
                dlBannerItem = updated
            }
        }
        val latestSessionDone = managedDownloads.firstOrNull {
            it.id in sessionDlIds && (it.status == DownloadStatus.COMPLETED || it.status == DownloadStatus.FAILED)
        }
        if (prevActiveCount > 0 && activeDownloads.isEmpty() && latestSessionDone != null) {
            hasSessionDownload = true
            dlBannerItem = latestSessionDone
        }
        prevActiveCount = activeDownloads.size
        seenDlIds = currentIds
    }
    LaunchedEffect(dlBannerItem?.id, dlBannerItem?.status) {
        val item = dlBannerItem ?: return@LaunchedEffect
        if (!item.isActive) {
            delay(4200L)
            if (dlBannerItem?.id == item.id && dlBannerItem?.status == item.status) {
                dlBannerItem = null
            }
        }
    }

    val colors = Cohra.colors
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val view = LocalView.current

    var menuOpen by remember { mutableStateOf(false) }
    var showSiteInfoSheet by remember { mutableStateOf(false) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(1800L)
            toastMessage = null
        }
    }

    val host = remember(tabState.url) { extractCleanHost(tabState.url).ifBlank { "Link" } }
    val isSecure = remember(tabState.url) { tabState.url.startsWith("https://") }
    val shieldsActiveForSite = remember(globalAdBlockEnabled, shieldDisabledHosts, tabState.url) {
        globalAdBlockEnabled && !CohraPreferences.isShieldDisabledForHost(tabState.url)
    }

    val effectiveBarArgb = hostToolbarColor ?: themeColorArgb
    val targetBarBg = remember(effectiveBarArgb, colors.bgCard) {
        if (effectiveBarArgb != null) Color(effectiveBarArgb).copy(alpha = 1f) else colors.bgCard
    }
    val barBg by animateColorAsState(
        targetValue = targetBarBg,
        animationSpec = tween(durationMillis = 220, easing = CohraMotion.SheetEasing),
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
            val disabledNow = CohraPreferences.toggleShieldForHost(context, tabState.url)
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            toastMessage = if (disabledNow) "Shields paused for $host" else "Shields active for $host"
            session.reload()
        }
    }

    BackHandler {
        val imeOpen = view.rootWindowInsets?.let {
            WindowInsetsCompat.toWindowInsetsCompat(it).isVisible(WindowInsetsCompat.Type.ime())
        } == true
        when {
            tabState.isFullscreen -> session.exitFullscreen()
            pendingSslError != null -> onSslDecision(false)
            pendingJsDialog != null -> onJsDialogDecision(false, "")
            pendingPermission != null -> onPermissionDecision(false)
            pendingContextMenu != null -> onDismissContextMenu()
            imeOpen -> {
                (view.context as? android.app.Activity)?.window?.let { win ->
                    WindowCompat.getInsetsController(win, view).hide(WindowInsetsCompat.Type.ime())
                }
            }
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

        // Keep Chromium's SurfaceView at full height (never resized by IME); CohraEngineView
        // drives WebContents.setSize() smoothly via WindowInsetsAnimationCompat with zero black flash.
        val hideChrome = tabState.isFullscreen || isStandaloneWebApp
        val ctBottomInsetPx = if (!tabState.isFullscreen) {
            WindowInsets.navigationBars.getBottom(density)
        } else {
            0
        }
        val ctBottomInsetDp = with(density) { ctBottomInsetPx.toDp() }
        val horizontalSafe = androidx.compose.foundation.layout.WindowInsets.displayCutout
            .only(androidx.compose.foundation.layout.WindowInsetsSides.Horizontal)
            .union(WindowInsets.navigationBars.only(androidx.compose.foundation.layout.WindowInsetsSides.Horizontal))

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .then(if (isPartialMode) Modifier.height(activeHeightDp) else Modifier.fillMaxSize())
                .clip(sheetShape)
                .background(barBg)
                .then(
                    if (isStandaloneWebApp && !tabState.isFullscreen) {
                        Modifier.statusBarsPadding().windowInsetsPadding(horizontalSafe)
                    } else {
                        Modifier
                    },
                )
                .padding(bottom = ctBottomInsetDp),
        ) {
            if (!hideChrome) {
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
                    hasIndeterminateDownload = hasIndeterminateDownload,
                    showDownloadIcon = hasActiveDownload || hasSessionDownload,
                    aggregateDlProgress = aggregateDlProgress,
                    menuOpen = menuOpen,
                    onMenuOpenChange = { menuOpen = it },
                    onClose = onClose,
                    onOpenSiteInfo = { showSiteInfoSheet = true },
                    onCopyLink = copyCleanLink,
                    onShare = shareCleanLink,
                    onForward = { session.goForward() },
                    onReloadOrStop = { if (tabState.isLoading) session.stopLoading() else session.reload() },
                    onToggleShields = toggleShields,
                    onToggleDesktopMode = {
                        val next = !tabState.desktopMode
                        CohraPreferences.setDesktopModeForSite(context, tabState.url, next)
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
                                            sheetHeightAnim.animateTo(fullHeightPx, CohraMotion.smoothSpring())
                                        }
                                        else -> scope.launch {
                                            sheetHeightAnim.snapTo(h)
                                            sheetHeightAnim.animateTo(minSheetPx, CohraMotion.smoothSpring())
                                        }
                                    }
                                },
                                onDragCancel = {
                                    val h = rawSheetHeight
                                    isDraggingSheet = false
                                    scope.launch {
                                        sheetHeightAnim.snapTo(h)
                                        sheetHeightAnim.animateTo(minSheetPx, CohraMotion.smoothSpring())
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
                val webBg = if (colors.isDark) 0xFF0A0B0E.toInt() else android.graphics.Color.WHITE
                AndroidView(
                    factory = { ctx ->
                        CohraEngineView(ctx).apply {
                            setBackgroundColor(webBg)
                            setCompositorBackdropColor(webBg)
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                            attach(session)
                        }
                    },
                    update = { engineView ->
                        engineView.setCompositorBackdropColor(webBg)
                        engineView.attach(session)
                    },
                    onRelease = {
                        it.detach()
                    },
                    modifier = Modifier.fillMaxSize(),
                )

                CustomTabDownloadBanner(
                    item = dlBannerItem,
                    onOpenFile = { item ->
                        dlBannerItem = null
                        CohraDownloadManager.openFile(context, item)
                    },
                    onOpenDownloads = {
                        dlBannerItem = null
                        onOpenDownloads()
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                )

                CustomTabToast(
                    message = if (dlBannerItem == null) toastMessage else null,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 18.dp),
                )
            }
        }

        DownloadFlyIntoBarEffect(
            triggerNonce = dlFlyNonce,
            flyUp = true,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 12.dp, end = 86.dp),
        )

        SiteInfoSheet(
            visible = showSiteInfoSheet && (tabState.url.startsWith("http://") || tabState.url.startsWith("https://")),
            url = tabState.url,
            isSecure = isSecure,
            isPrivate = false,
            onPermissionChange = { type, decision ->
                CohraSitePermissions.setDecision(
                    context = context,
                    originOrUrl = tabState.url,
                    type = type,
                    decision = decision,
                    isPrivate = false,
                )
                session.applySitePermission(tabState.url, type, decision)
            },
            onResetPermissions = {
                CohraSitePermissions.resetOrigin(context, tabState.url, isPrivate = false)
                session.resetSitePermissions(tabState.url)
            },
            onClearSiteData = {
                session.clearSiteData()
            },
            onReloadPage = {
                session.reload()
            },
            onDismiss = { showSiteInfoSheet = false },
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
    hasIndeterminateDownload: Boolean,
    showDownloadIcon: Boolean,
    aggregateDlProgress: Float,
    menuOpen: Boolean,
    onMenuOpenChange: (Boolean) -> Unit,
    onClose: () -> Unit,
    onOpenSiteInfo: () -> Unit,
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
                    .border(CohraMetrics.HairlineThin, pillBorder, pillShape)
                    .clickable(onClick = onCopyLink)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onOpenSiteInfo),
                    contentAlignment = Alignment.Center,
                ) {
                    CohraIcon(
                        imageVector = if (isSecure) PixelIcons.Lock else PixelIcons.Shield,
                        contentDescription = if (isSecure) "Site info, connection secure" else "Site info, connection not secure",
                        tint = if (isSecure) barMuted else Cohra.colors.brand500,
                        modifier = Modifier.size(13.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    if (showTitle) {
                        BasicText(
                            text = title.ifBlank { host },
                            style = CohraType.Label.copy(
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
                        BasicText(
                            text = host,
                            style = CohraType.Caption.copy(
                                color = if (showTitle) barMuted else barInk,
                                fontSize = if (showTitle) 10.5.sp else 12.5.sp,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = showDownloadIcon,
                enter = fadeIn(tween(180)) + expandHorizontally(tween(220, easing = FastOutSlowInEasing)),
                exit = fadeOut(tween(180)) + shrinkHorizontally(tween(220, easing = FastOutSlowInEasing)),
            ) {
                DownloadProgressRingIcon(
                    progress = if (!hasActiveDownload) 1f else aggregateDlProgress,
                    isComplete = !hasActiveDownload,
                    isIndeterminate = hasActiveDownload && hasIndeterminateDownload,
                    inkColor = barInk,
                    onClick = onOpenDownloads,
                )
            }

            CustomTabIconButton(
                icon = PixelIcons.ExternalLink,
                contentDescription = "Open in Cohra",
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
                CohraDropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { onMenuOpenChange(false) },
                ) {
                    CohraDropdownHeader(
                        title = host,
                        subtitle = if (isSecure) "Secure · Shields ${if (shieldsActive) "on" else "paused"}" else "Not secure",
                    )
                    CohraDropdownDivider()
                    if (canGoForward) {
                        CohraDropdownItem(
                            icon = PixelIcons.ArrowRight,
                            label = "Forward",
                            onClick = {
                                onMenuOpenChange(false)
                                onForward()
                            },
                        )
                    }
                    CohraDropdownItem(
                        icon = if (isLoading) PixelIcons.Close else PixelIcons.Reload,
                        label = if (isLoading) "Stop loading" else "Reload",
                        onClick = {
                            onMenuOpenChange(false)
                            onReloadOrStop()
                        },
                    )
                    CohraDropdownItem(
                        icon = PixelIcons.Share,
                        label = "Share link",
                        onClick = {
                            onMenuOpenChange(false)
                            onShare()
                        },
                    )
                    CohraDropdownItem(
                        icon = PixelIcons.Copy,
                        label = "Copy clean link",
                        onClick = {
                            onMenuOpenChange(false)
                            onCopyLink()
                        },
                    )
                    CohraDropdownItem(
                        icon = PixelIcons.Shield,
                        label = if (shieldsActive) "Pause Shields for site" else "Enable Shields for site",
                        onClick = {
                            onMenuOpenChange(false)
                            onToggleShields()
                        },
                    )
                    CohraDropdownItem(
                        icon = PixelIcons.Monitor,
                        label = if (desktopMode) "Mobile site" else "Desktop site",
                        onClick = {
                            onMenuOpenChange(false)
                            onToggleDesktopMode()
                        },
                    )
                    CohraDropdownDivider()
                    CohraDropdownItem(
                        icon = PixelIcons.Download,
                        label = "Downloads",
                        onClick = {
                            onMenuOpenChange(false)
                            onOpenDownloads()
                        },
                    )
                    CohraDropdownItem(
                        icon = PixelIcons.ExternalLink,
                        label = "Open in Cohra",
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
                    .height(CohraMetrics.HairlineThin)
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
    val colors = Cohra.colors
    val targetProgress = if (isLoading) (progress / 100f).coerceIn(0.08f, 0.98f) else 0f
    val animProgressState = animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = CohraMotion.snappySpring(),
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
        animationSpec = CohraMotion.snappySpring(),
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
        CohraIcon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
private fun CustomTabDownloadBanner(
    item: ManagedDownload?,
    onOpenFile: (ManagedDownload) -> Unit,
    onOpenDownloads: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Cohra.colors
    val shape = remember { RoundedCornerShape(16.dp) }
    AnimatedVisibility(
        visible = item != null,
        enter = fadeIn(tween(180)) + slideInVertically(CohraMotion.snappySpring()) { it / 2 },
        exit = fadeOut(tween(160)) + slideOutVertically(tween(160)) { it / 2 },
        modifier = modifier,
    ) {
        val current = item ?: return@AnimatedVisibility
        val isDone = current.status == DownloadStatus.COMPLETED
        val isFailed = current.status == DownloadStatus.FAILED
        val subtitle = when {
            isDone -> "Downloaded · ${formatDownloadBytes(current.downloadedBytes.coerceAtLeast(current.totalBytes))}"
            isFailed -> current.errorMessage.ifBlank { "Download failed" }
            current.totalBytes > 0L -> {
                val pct = (current.progress * 100f).toInt().coerceIn(0, 100)
                "Downloading · $pct% (${formatDownloadBytes(current.downloadedBytes)} / ${formatDownloadBytes(current.totalBytes)})"
            }
            current.downloadedBytes > 0L -> "Downloading · ${formatDownloadBytes(current.downloadedBytes)}"
            else -> "Starting download..."
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.bgCard)
                .border(CohraMetrics.Hairline, colors.borderDefault, shape)
                .clickable {
                    if (isDone) onOpenFile(current) else onOpenDownloads()
                }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            DownloadProgressRingIcon(
                progress = if (isDone) 1f else current.progress,
                isComplete = isDone,
                isIndeterminate = current.isActive && current.totalBytes <= 0L,
                onClick = { if (isDone) onOpenFile(current) else onOpenDownloads() },
            )
            Column(modifier = Modifier.weight(1f)) {
                BasicText(
                    text = current.fileName,
                    style = CohraType.Label.copy(
                        color = colors.textDefault,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                BasicText(
                    text = subtitle,
                    style = CohraType.Caption.copy(
                        color = if (isFailed) colors.danger else colors.textMuted,
                        fontSize = 11.sp,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (isDone) colors.brand500 else colors.bgSubtle)
                    .clickable { if (isDone) onOpenFile(current) else onOpenDownloads() }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    text = if (isDone) "Open" else "View",
                    style = CohraType.Caption.copy(
                        color = if (isDone) colors.onBrand else colors.textDefault,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.5.sp,
                    ),
                )
            }
        }
    }
}

@Composable
private fun CustomTabToast(
    message: String?,
    modifier: Modifier = Modifier,
) {
    val colors = Cohra.colors
    val shape = remember { CircleShape }
    AnimatedVisibility(
        visible = message != null,
        enter = fadeIn(tween(150)) + slideInVertically(CohraMotion.snappySpring()) { it / 2 },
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
            CohraIcon(
                imageVector = PixelIcons.Check,
                contentDescription = null,
                tint = colors.bgCard,
                modifier = Modifier.size(13.dp),
            )
            BasicText(
                text = message.orEmpty(),
                style = CohraType.Caption.copy(
                    color = colors.bgCard,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                ),
            )
        }
    }
}

internal const val EXTRA_STANDALONE_WEB_APP = "cohra.extra.STANDALONE_WEB_APP"
