package com.soodoh.browse.engine

import android.graphics.Outline
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.cefrium.CefriumBrowser
import com.cefrium.CefriumContextMenu
import com.cefrium.CefriumJsDialogType
import com.cefrium.CefriumPermissionRequest
import com.cefrium.CefriumSslError
import com.soodoh.browse.state.TabError
import com.soodoh.browse.state.TabState as UiTabState
import com.soodoh.browse.ui.components.SoodohIcon
import com.soodoh.browse.ui.icons.PixelIcons
import com.soodoh.browse.ui.motion.SoodohMotion
import com.soodoh.browse.ui.theme.Soodoh
import com.soodoh.browse.ui.theme.SoodohMetrics
import com.soodoh.browse.ui.theme.SoodohType
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Multi-tab Cefrium session pool keyed by `tab.id`.
 * Replaces the old Android WebViewPool with zero WebView dependencies.
 *
 * Each UI tab lazily maps to a [SoodohTabSession] backed by [CefriumBrowser].
 * [SoodohEngine] enforces the LRU live browser cap, idle hibernation timeout,
 * crash recovery, ad/tracker blocking, and renderer reaping automatically.
 */
class CefriumTabPool {
    private val sessions = mutableMapOf<String, SoodohTabSession>()
    private val collectorJobs = mutableMapOf<String, Job>()
    private val lastLoadedVersion = mutableMapOf<String, Pair<Int, Int>>() // navVersion to reloadNonce
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingReapRunnable: Runnable? = null

    var onStateUpdate: ((
        tabId: String,
        title: String?,
        url: String?,
        progress: Float?,
        isLoading: Boolean?,
        canGoBack: Boolean?,
        canGoForward: Boolean?,
        error: TabError?,
    ) -> Unit)? = null

    var onScrollStarted: ((tabId: String, scrollY: Int, maxScrollY: Int) -> Unit)? = null
    var onScrollOffsetChanged: ((tabId: String, scrollY: Int, maxScrollY: Int, activeGesture: Boolean) -> Unit)? = null
    var onFlingStarted: ((tabId: String, scrollY: Int, maxScrollY: Int) -> Unit)? = null
    var onScrollEnded: ((tabId: String, scrollY: Int, maxScrollY: Int) -> Unit)? = null
    var onFallbackDrag: ((tabId: String, dyPx: Int) -> Unit)? = null
    var onFallbackDragEnd: ((tabId: String, yVelocityPxPerSec: Float) -> Unit)? = null
    var isBottomBarHidden: (() -> Boolean)? = null
    var onPullLocked: ((Boolean) -> Unit)? = null
    var onLinkLongPress: ((String) -> Unit)? = null
    var onContextMenuRequest: ((tabId: String, menu: CefriumContextMenu) -> Unit)? = null
    var onDownloadEvent: ((tabId: String, event: DownloadEvent) -> Unit)? = null
    var onFindResult: ((tabId: String, total: Int, activeOrdinal: Int) -> Unit)? = null
    var onThemeColorChanged: ((tabId: String, colorArgb: Int?) -> Unit)? = null
    var onFullscreenChanged: ((tabId: String, fullscreen: Boolean) -> Unit)? = null
    var onDesktopModeChanged: ((tabId: String, desktopMode: Boolean) -> Unit)? = null
    var onCreateWindow: ((targetUrl: String, isPrivate: Boolean) -> Unit)? = null
    /** Called when a real popup browser should be adopted directly by a new tab ID. Returns new tab ID or null. */
    var onAdoptPopupTab: ((targetUrl: String, isPrivate: Boolean, parentTabId: String) -> String?)? = null
    /** Called when an adopted popup calls window.close(). Receives the closing popup's tab ID. */
    var onClosePopupTab: ((tabId: String) -> Unit)? = null
    var onPermissionRequest: ((tabId: String, request: CefriumPermissionRequest) -> Unit)? = null
    var onPermissionRequestCanceled: ((tabId: String, request: CefriumPermissionRequest) -> Unit)? = null
    var onJsDialog: ((
        tabId: String,
        type: CefriumJsDialogType,
        message: String,
        defaultPrompt: String,
        callback: CefriumBrowser.JsDialogCallback,
    ) -> Unit)? = null
    var onSslError: ((
        tabId: String,
        error: CefriumSslError,
        callback: CefriumBrowser.SslErrorCallback,
    ) -> Unit)? = null

    @Volatile
    var activeTabId: String? = null

    fun sessionFor(tab: UiTabState): SoodohTabSession {
        sessions[tab.id]?.let { return it }

        val tabId = tab.id
        val session = SoodohEngine.createSession(private = tab.isPrivate)
        attachSessionDelegate(tabId, session)
        sessions[tabId] = session
        val initialDesktop = if (desktopSiteKey(tab.url).isNotEmpty()) {
            SoodohPreferences.resolveDesktopModeForUrl(tab.url)
        } else {
            tab.isDesktopMode
        }
        if (initialDesktop) {
            session.applyDesktopMode(true, reload = false)
        }
        observeSessionState(tabId, session)
        return session
    }

    private fun attachSessionDelegate(tabId: String, session: SoodohTabSession) {
        session.delegate = object : SoodohTabDelegate {
            override fun onPermissionRequest(session: SoodohTabSession, request: CefriumPermissionRequest) {
                val handler = this@CefriumTabPool.onPermissionRequest
                if (handler != null) handler(tabId, request) else request.deny()
            }

            override fun onPermissionRequestCanceled(session: SoodohTabSession, request: CefriumPermissionRequest) {
                this@CefriumTabPool.onPermissionRequestCanceled?.invoke(tabId, request)
            }

            override fun onJsDialog(
                session: SoodohTabSession,
                type: CefriumJsDialogType,
                message: String,
                defaultPrompt: String,
                callback: CefriumBrowser.JsDialogCallback,
            ) {
                val handler = this@CefriumTabPool.onJsDialog
                if (handler != null) handler(tabId, type, message, defaultPrompt, callback)
                else callback.continueDialog(false, "")
            }

            override fun onSslError(
                session: SoodohTabSession,
                error: CefriumSslError,
                callback: CefriumBrowser.SslErrorCallback,
            ) {
                val handler = this@CefriumTabPool.onSslError
                if (handler != null) handler(tabId, error, callback) else callback.cancel()
            }

            override fun onContextMenuRequest(session: SoodohTabSession, menu: CefriumContextMenu): Boolean {
                val link = menu.linkUrl.orEmpty()
                if (link.isNotBlank() && onLinkLongPress != null) {
                    menu.cancel()
                    onLinkLongPress?.invoke(link)
                    return true
                }
                val handler = this@CefriumTabPool.onContextMenuRequest
                if (handler != null && menu.items.isNotEmpty()) {
                    handler(tabId, menu)
                    return true
                }
                return false
            }

            override fun onCreateWindowPopup(
                session: SoodohTabSession,
                popupBrowser: CefriumBrowser,
                targetUrl: String,
                userGesture: Boolean,
            ): Boolean {
                val adopt = this@CefriumTabPool.onAdoptPopupTab ?: return false
                val newTabId = adopt(targetUrl, session.isPrivate, tabId) ?: return false
                val newSession = SoodohEngine.createSession(private = session.isPrivate)
                attachSessionDelegate(newTabId, newSession)
                newSession.adoptPopupBrowser(
                    popup = popupBrowser,
                    initialUrl = targetUrl,
                    activity = session.attachedActivityOrNull(),
                    opener = session,
                )
                sessions[newTabId] = newSession
                lastLoadedVersion[newTabId] = 1 to 0
                observeSessionState(newTabId, newSession)
                return true
            }

            override fun onCreateWindow(
                session: SoodohTabSession,
                targetUrl: String,
                userGesture: Boolean,
            ): Boolean {
                val handler = this@CefriumTabPool.onCreateWindow ?: return false
                handler(targetUrl, session.isPrivate)
                return true
            }

            override fun onCloseWindow(session: SoodohTabSession, popupBrowser: CefriumBrowser) {
                // Match the EXACT closing popup browser instance, never the opener tab (`tabId`).
                val popupTabId = sessions.entries.firstOrNull { it.value.browser === popupBrowser }?.key
                if (popupTabId != null && popupTabId != tabId) {
                    sessions[popupTabId]?.openerSession = null
                    this@CefriumTabPool.onClosePopupTab?.invoke(popupTabId)
                }
            }

            override fun onDownloadEvent(session: SoodohTabSession, event: DownloadEvent) {
                this@CefriumTabPool.onDownloadEvent?.invoke(tabId, event)
            }

            override fun onFindResult(session: SoodohTabSession, activeMatchOrdinal: Int, totalMatches: Int) {
                this@CefriumTabPool.onFindResult?.invoke(tabId, totalMatches, activeMatchOrdinal)
            }

            override fun onThemeColorChanged(session: SoodohTabSession, colorArgb: Int?) {
                this@CefriumTabPool.onThemeColorChanged?.invoke(tabId, colorArgb)
            }

            override fun onFullscreenChanged(session: SoodohTabSession, fullscreen: Boolean) {
                this@CefriumTabPool.onFullscreenChanged?.invoke(tabId, fullscreen)
            }

            override fun onDesktopModeChanged(session: SoodohTabSession, desktopMode: Boolean) {
                this@CefriumTabPool.onDesktopModeChanged?.invoke(tabId, desktopMode)
            }

            override fun onScrollStarted(session: SoodohTabSession, scrollY: Int, maxScrollY: Int) {
                if (activeTabId == tabId) {
                    this@CefriumTabPool.onScrollStarted?.invoke(tabId, scrollY, maxScrollY)
                }
            }

            override fun onScrollOffsetChanged(
                session: SoodohTabSession,
                scrollY: Int,
                maxScrollY: Int,
                activeGesture: Boolean,
            ) {
                if (activeTabId == tabId) {
                    this@CefriumTabPool.onScrollOffsetChanged?.invoke(tabId, scrollY, maxScrollY, activeGesture)
                }
            }

            override fun onFlingStarted(session: SoodohTabSession, scrollY: Int, maxScrollY: Int) {
                if (activeTabId == tabId) {
                    this@CefriumTabPool.onFlingStarted?.invoke(tabId, scrollY, maxScrollY)
                }
            }

            override fun onScrollEnded(session: SoodohTabSession, scrollY: Int, maxScrollY: Int) {
                if (activeTabId == tabId) {
                    this@CefriumTabPool.onScrollEnded?.invoke(tabId, scrollY, maxScrollY)
                }
            }
        }
    }

    private fun observeSessionState(tabId: String, session: SoodohTabSession) {
        collectorJobs.remove(tabId)?.cancel()
        collectorJobs[tabId] = scope.launch {
            session.state.collect { engineState ->
                val errorObj = engineState.lastError?.let { msg ->
                    val errUrl = engineState.lastErrorUrl?.takeIf { it.isNotBlank() } ?: engineState.url
                    TabError(
                        url = errUrl,
                        domain = extractCleanHost(errUrl).ifBlank { errUrl },
                        reason = msg,
                    )
                }
                onStateUpdate?.invoke(
                    tabId,
                    engineState.title.takeIf { it.isNotBlank() },
                    engineState.url.takeIf {
                        it.startsWith("http://") ||
                            it.startsWith("https://") ||
                            it.startsWith("soodoh://") ||
                            it.startsWith("chrome-extension://")
                    },
                    engineState.progress / 100f,
                    engineState.isLoading,
                    engineState.canGoBack,
                    engineState.canGoForward,
                    errorObj,
                )
            }
        }
    }

    fun syncLoadIfNeeded(session: SoodohTabSession, tab: UiTabState) {
        if (tab.isNewTab) return
        val version = tab.navVersion to tab.reloadNonce
        val prev = lastLoadedVersion[tab.id]
        when {
            prev == null -> {
                lastLoadedVersion[tab.id] = version
                // Never clobber an adopted popup browser or an in-flight redirect.
                if (!session.wasAdoptedPopup() && session.state.value.url != tab.url) {
                    session.loadUrl(tab.url)
                }
            }
            prev.first != tab.navVersion -> {
                lastLoadedVersion[tab.id] = version
                session.loadUrl(tab.url)
            }
            prev.second != tab.reloadNonce -> {
                lastLoadedVersion[tab.id] = version
                if (session.state.value.url.isBlank()) {
                    session.loadUrl(tab.url)
                } else {
                    session.reload()
                }
            }
        }
    }

    fun goBack(tabId: String): Boolean = sessions[tabId]?.goBack() == true

    fun goForward(tabId: String): Boolean = sessions[tabId]?.goForward() == true

    fun reload(tabId: String) {
        sessions[tabId]?.reload()
    }

    fun stopLoading(tabId: String) {
        sessions[tabId]?.stopLoading()
    }

    fun findAllAsync(tabId: String, query: String) {
        val session = sessions[tabId] ?: return
        if (query.isBlank()) {
            session.clearFind()
            onFindResult?.invoke(tabId, 0, 0)
        } else {
            session.findInPage(query)
        }
    }

    fun findNext(tabId: String, forward: Boolean) {
        sessions[tabId]?.findNext(forward)
    }

    fun clearFindMatches(tabId: String) {
        sessions[tabId]?.clearFind()
    }

    fun exitFullscreen(tabId: String) {
        sessions[tabId]?.exitFullscreen()
    }

    fun setDesktopMode(tabId: String, enabled: Boolean, reload: Boolean = true) {
        sessions[tabId]?.applyDesktopMode(enabled, reload)
    }

    fun isAudioMuted(tabId: String): Boolean = sessions[tabId]?.isAudioMuted() == true

    fun toggleAudioMute(tabId: String): Boolean = sessions[tabId]?.toggleAudioMute() == true

    fun printPage(tabId: String) {
        sessions[tabId]?.printPage()
    }

    fun savePageAsPdf(tabId: String, fileName: String, onDone: (String?) -> Unit) {
        val s = sessions[tabId]
        if (s == null) {
            onDone(null)
            return
        }
        s.savePageAsPdf(fileName, onDone)
    }

    fun getNavigationEntries(tabId: String): List<CefriumBrowser.NavigationEntry> =
        sessions[tabId]?.getNavigationEntries().orEmpty()

    fun goBackOrForward(tabId: String, delta: Int) {
        sessions[tabId]?.goBackOrForward(delta)
    }

    fun onResume(tabId: String?) {
        tabId?.let { sessions[it]?.onResume() }
    }

    fun onPause(tabId: String?) {
        tabId?.let { sessions[it]?.onPause() }
    }

    fun hibernateTabs(tabIds: List<String>) {
        tabIds.forEach { id ->
            sessions[id]?.hibernate()
        }
        SoodohEngine.reapIdleRenderers()
    }

    fun destroyTabs(tabIds: List<String>) {
        if (tabIds.isEmpty()) return
        val toClose = mutableListOf<SoodohTabSession>()
        tabIds.forEach { id ->
            collectorJobs.remove(id)?.cancel()
            lastLoadedVersion.remove(id)
            sessions.remove(id)?.let { toClose.add(it) }
        }
        if (toClose.isEmpty()) return
        // Defer native browser teardown & renderer reaping briefly so closing to Home
        // animates at full display refresh rate without blocking frame 0.
        pendingReapRunnable?.let { mainHandler.removeCallbacks(it) }
        mainHandler.postDelayed({
            toClose.forEach { runCatching { it.close() } }
            val r = Runnable { SoodohEngine.reapIdleRenderers() }
            pendingReapRunnable = r
            mainHandler.postDelayed(r, 120L)
        }, 220L)
    }

    fun destroyAll() {
        pendingReapRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingReapRunnable = null
        collectorJobs.values.forEach { it.cancel() }
        collectorJobs.clear()
        sessions.values.forEach { it.close() }
        sessions.clear()
        lastLoadedVersion.clear()
        scope.cancel()
    }
}

/**
 * Isolated single-container BrowserViewport composable backed by [CefriumTabPool] and [SoodohEngineView].
 * Renders live Chromium 158 webpages with rounded top-corner clipping and editorial error canvas.
 * Pull-to-refresh is handled natively by Chromium's OverscrollRefreshHandler.
 */
@Composable
fun BrowserViewport(
    tab: UiTabState,
    pool: CefriumTabPool,
    findQuery: String,
    findStepNonce: Int,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    isFullscreen: Boolean = false,
) {
    val tokens = Soodoh.tokens
    val colors = Soodoh.colors
    val density = LocalDensity.current
    val cornerRadiusPx = with(density) { 16.dp.toPx() }
    val pullMaxOffsetPx = with(density) { 74.dp.toPx() }

    // Isolate pull-to-refresh state into its own composable so dragging NEVER recomposes AndroidView.
    val pullProgressState = remember(tab.id) { mutableFloatStateOf(0f) }
    val pullArmedState = remember(tab.id) { mutableStateOf(false) }
    val pullRefreshingState = remember(tab.id) { mutableStateOf(false) }

    LaunchedEffect(tab.id) {
        pool.activeTabId = tab.id
    }

    LaunchedEffect(tab.id, findQuery) {
        pool.findAllAsync(tab.id, findQuery)
    }

    var prevFindNonce by remember { mutableIntStateOf(0) }
    LaunchedEffect(findStepNonce) {
        if (findStepNonce != prevFindNonce && findQuery.isNotBlank()) {
            val forward = findStepNonce > prevFindNonce
            prevFindNonce = findStepNonce
            pool.findNext(tab.id, forward)
        }
    }

    val backdropColor = remember(colors.isDark) {
        if (colors.isDark) androidx.compose.ui.graphics.Color(0xFF0A0B0E) else androidx.compose.ui.graphics.Color.White
    }
    val backdropArgb = if (colors.isDark) 0xFF0A0B0E.toInt() else android.graphics.Color.WHITE

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(backdropColor),
    ) {
        key(tab.id) {
            AndroidView(
                factory = { ctx ->
                    SoodohEngineView(ctx).apply {
                        setBackgroundColor(backdropArgb)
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
                        clipToOutline = !isFullscreen
                        onFallbackDrag = { dyPx ->
                            pool.onFallbackDrag?.invoke(tab.id, dyPx)
                        }
                        onFallbackDragEnd = { yVelocity ->
                            pool.onFallbackDragEnd?.invoke(tab.id, yVelocity)
                        }
                        isBottomBarHidden = {
                            pool.isBottomBarHidden?.invoke() == true
                        }
                        onPullLocked = { locked ->
                            pool.onPullLocked?.invoke(locked)
                        }
                        onPullProgress = { p, armed ->
                            if (!pullRefreshingState.value) {
                                pullProgressState.floatValue = p
                                pullArmedState.value = armed
                            }
                        }
                        onPullRelease = { shouldRefresh ->
                            pullProgressState.floatValue = 0f
                            pullArmedState.value = false
                            if (shouldRefresh) {
                                pullRefreshingState.value = true
                            }
                        }
                        val session = pool.sessionFor(tab)
                        attach(session)
                        pool.syncLoadIfNeeded(session, tab)
                    }
                },
                update = { engineView ->
                    engineView.setBackgroundColor(backdropArgb)
                    engineView.clipToOutline = !isFullscreen
                    val session = pool.sessionFor(tab)
                    engineView.attach(session)
                    pool.syncLoadIfNeeded(session, tab)
                },
                onRelease = { engineView ->
                    engineView.onFallbackDrag = null
                    engineView.onFallbackDragEnd = null
                    engineView.isBottomBarHidden = null
                    engineView.onPullLocked = null
                    engineView.onPullProgress = null
                    engineView.onPullRelease = null
                    engineView.detach()
                },
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (!isFullscreen) {
            PullToRefreshOverlay(
                pullProgressState = pullProgressState,
                pullArmedState = pullArmedState,
                pullRefreshingState = pullRefreshingState,
                pullMaxOffsetPx = pullMaxOffsetPx,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }

        tab.error?.let { err ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(tokens.canvas)
                    .padding(horizontal = 32.dp)
                    .testTag("editorial_error_screen"),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BasicText(
                    text = "Couldn't load ${err.domain}",
                    style = SoodohType.Input.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 18.sp,
                        color = tokens.ink,
                        textAlign = TextAlign.Center,
                    ),
                )
                Spacer(Modifier.height(8.dp))
                BasicText(
                    text = err.reason,
                    style = SoodohType.RowSubtitle.copy(
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp,
                        color = tokens.mutedInk,
                        textAlign = TextAlign.Center,
                    ),
                )
                Spacer(Modifier.height(22.dp))
                Box(
                    modifier = Modifier
                        .height(42.dp)
                        .clip(CircleShape)
                        .background(tokens.ink)
                        .clickable(onClick = onRetry)
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = "Try again",
                        style = SoodohType.ChipLabel.copy(color = tokens.pillSurface),
                    )
                }
            }
        }
    }
}

@Composable
private fun PullToRefreshOverlay(
    pullProgressState: androidx.compose.runtime.MutableFloatState,
    pullArmedState: androidx.compose.runtime.MutableState<Boolean>,
    pullRefreshingState: androidx.compose.runtime.MutableState<Boolean>,
    pullMaxOffsetPx: Float,
    modifier: Modifier = Modifier,
) {
    val colors = Soodoh.colors
    val pullRefreshing = pullRefreshingState.value
    val pullArmed = pullArmedState.value
    val targetPull = if (pullRefreshing) 0.78f else pullProgressState.floatValue
    val animatedPull by animateFloatAsState(
        targetValue = targetPull,
        animationSpec = SoodohMotion.snappySpring(),
        label = "pull_refresh_progress",
    )

    LaunchedEffect(pullRefreshing) {
        if (pullRefreshing) {
            kotlinx.coroutines.delay(550L)
            pullRefreshingState.value = false
        }
    }

    if (animatedPull <= 0.02f) return
    Box(
        modifier = modifier
            .graphicsLayer {
                translationY = (animatedPull * pullMaxOffsetPx) - 18.dp.toPx()
                alpha = (animatedPull * 1.8f).coerceIn(0f, 1f)
                val s = 0.78f + animatedPull * 0.22f
                scaleX = s
                scaleY = s
            }
            .size(40.dp)
            .shadow(
                elevation = 8.dp,
                shape = CircleShape,
                ambientColor = colors.shadowAmbient,
                spotColor = colors.shadowSpot,
            )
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
                .graphicsLayer {
                    rotationZ = if (pullRefreshing) 360f else animatedPull * 300f
                },
        )
    }
}

/**
 * Lightweight isolated Cefrium session used strictly inside the Link Long-Press Peek preview sheet.
 * Always closes its native browser immediately when the sheet is dismissed.
 */
@Composable
fun PeekPreviewView(
    url: String,
    isPrivate: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val session = remember(url, isPrivate) {
        SoodohEngine.createSession(private = isPrivate).also { it.loadUrl(url) }
    }
    DisposableEffect(session) {
        onDispose {
            session.close()
        }
    }
    AndroidView(
        factory = { ctx ->
            SoodohEngineView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                attach(session)
            }
        },
        onRelease = { view ->
            view.detach()
        },
        modifier = modifier,
    )
}
