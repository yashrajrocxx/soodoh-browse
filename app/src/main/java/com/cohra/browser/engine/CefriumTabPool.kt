package com.cohra.browser.engine

import android.graphics.Outline
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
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
import com.cohra.browser.state.TabError
import com.cohra.browser.state.TabState as UiTabState
import com.cohra.browser.ui.theme.Cohra
import com.cohra.browser.ui.theme.CohraType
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
 * Each UI tab lazily maps to a [CohraTabSession] backed by [CefriumBrowser].
 * [CohraEngine] enforces the LRU live browser cap, idle hibernation timeout,
 * crash recovery, ad/tracker blocking, and renderer reaping automatically.
 */
class CefriumTabPool {
    private val sessions = mutableMapOf<String, CohraTabSession>()
    private val collectorJobs = mutableMapOf<String, Job>()
    private val lastLoadedVersion = mutableMapOf<String, Pair<Int, Int>>() // navVersion to reloadNonce
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingReapRunnable: Runnable? = null
    private val pendingCloseRunnables = mutableSetOf<Runnable>()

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
    var onCreateWindow: ((targetUrl: String, isPrivate: Boolean, parentTabId: String) -> Unit)? = null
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

    @Volatile
    private var activeEngineViewRef: java.lang.ref.WeakReference<CohraEngineView>? = null

    @Volatile
    private var lastWindowImeBottomPx: Int = 0

    internal fun registerActiveEngineView(view: CohraEngineView) {
        activeEngineViewRef = java.lang.ref.WeakReference(view)
        if (lastWindowImeBottomPx > 0) {
            view.updateWindowImeInset(lastWindowImeBottomPx, animationEnded = false)
        }
    }

    internal fun unregisterEngineView(view: CohraEngineView) {
        if (activeEngineViewRef?.get() === view) {
            activeEngineViewRef = null
        }
    }

    internal fun dispatchImeBottomInset(imeBottomPx: Int, animationEnded: Boolean) {
        lastWindowImeBottomPx = imeBottomPx.coerceAtLeast(0)
        activeEngineViewRef?.get()?.updateWindowImeInset(lastWindowImeBottomPx, animationEnded)
    }

    fun sessionFor(tab: UiTabState): CohraTabSession {
        sessions[tab.id]?.let { return it }

        val tabId = tab.id
        val session = CohraEngine.createSession(private = tab.isPrivate).also { it.tabId = tabId }
        attachSessionDelegate(tabId, session)
        sessions[tabId] = session
        val initialDesktop = if (desktopSiteKey(tab.url).isNotEmpty()) {
            CohraPreferences.resolveDesktopModeForUrl(tab.url)
        } else {
            tab.isDesktopMode
        }
        if (initialDesktop) {
            session.applyDesktopMode(true, reload = false)
        }
        observeSessionState(tabId, session)
        return session
    }

    private fun attachSessionDelegate(tabId: String, session: CohraTabSession) {
        session.delegate = object : CohraTabDelegate {
            override fun onPermissionRequest(session: CohraTabSession, request: CefriumPermissionRequest) {
                val handler = this@CefriumTabPool.onPermissionRequest
                if (handler != null) handler(tabId, request) else request.deny()
            }

            override fun onPermissionRequestCanceled(session: CohraTabSession, request: CefriumPermissionRequest) {
                this@CefriumTabPool.onPermissionRequestCanceled?.invoke(tabId, request)
            }

            override fun onJsDialog(
                session: CohraTabSession,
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
                session: CohraTabSession,
                error: CefriumSslError,
                callback: CefriumBrowser.SslErrorCallback,
            ) {
                val handler = this@CefriumTabPool.onSslError
                if (handler != null) handler(tabId, error, callback) else callback.cancel()
            }

            override fun onContextMenuRequest(session: CohraTabSession, menu: CefriumContextMenu): Boolean {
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
                session: CohraTabSession,
                popupBrowser: CefriumBrowser,
                targetUrl: String,
                userGesture: Boolean,
            ): Boolean {
                val adopt = this@CefriumTabPool.onAdoptPopupTab ?: return false
                val newTabId = adopt(targetUrl, session.isPrivate, tabId) ?: return false
                val newSession = CohraEngine.createSession(private = session.isPrivate).also { it.tabId = newTabId }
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
                session: CohraTabSession,
                targetUrl: String,
                userGesture: Boolean,
            ): Boolean {
                val handler = this@CefriumTabPool.onCreateWindow ?: return false
                handler(targetUrl, session.isPrivate, tabId)
                return true
            }

            override fun onCloseWindow(session: CohraTabSession, popupBrowser: CefriumBrowser) {
                // Match the EXACT closing popup browser instance, never the opener tab (`tabId`).
                val popupTabId = sessions.entries.firstOrNull { it.value.browser === popupBrowser }?.key
                if (popupTabId != null && popupTabId != tabId) {
                    sessions[popupTabId]?.openerSession = null
                    this@CefriumTabPool.onClosePopupTab?.invoke(popupTabId)
                }
            }

            override fun onDownloadEvent(session: CohraTabSession, event: DownloadEvent) {
                this@CefriumTabPool.onDownloadEvent?.invoke(tabId, event)
            }

            override fun onFindResult(session: CohraTabSession, activeMatchOrdinal: Int, totalMatches: Int) {
                this@CefriumTabPool.onFindResult?.invoke(tabId, totalMatches, activeMatchOrdinal)
            }

            override fun onThemeColorChanged(session: CohraTabSession, colorArgb: Int?) {
                this@CefriumTabPool.onThemeColorChanged?.invoke(tabId, colorArgb)
            }

            override fun onFullscreenChanged(session: CohraTabSession, fullscreen: Boolean) {
                this@CefriumTabPool.onFullscreenChanged?.invoke(tabId, fullscreen)
            }

            override fun onDesktopModeChanged(session: CohraTabSession, desktopMode: Boolean) {
                this@CefriumTabPool.onDesktopModeChanged?.invoke(tabId, desktopMode)
            }

            override fun onScrollStarted(session: CohraTabSession, scrollY: Int, maxScrollY: Int) {
                if (activeTabId == tabId) {
                    this@CefriumTabPool.onScrollStarted?.invoke(tabId, scrollY, maxScrollY)
                }
            }

            override fun onScrollOffsetChanged(
                session: CohraTabSession,
                scrollY: Int,
                maxScrollY: Int,
                activeGesture: Boolean,
            ) {
                if (activeTabId == tabId) {
                    this@CefriumTabPool.onScrollOffsetChanged?.invoke(tabId, scrollY, maxScrollY, activeGesture)
                }
            }

            override fun onFlingStarted(session: CohraTabSession, scrollY: Int, maxScrollY: Int) {
                if (activeTabId == tabId) {
                    this@CefriumTabPool.onFlingStarted?.invoke(tabId, scrollY, maxScrollY)
                }
            }

            override fun onScrollEnded(session: CohraTabSession, scrollY: Int, maxScrollY: Int) {
                if (activeTabId == tabId) {
                    this@CefriumTabPool.onScrollEnded?.invoke(tabId, scrollY, maxScrollY)
                }
            }
        }
    }

    private fun observeSessionState(tabId: String, session: CohraTabSession) {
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
                            it.startsWith("cohra://") ||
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

    fun darkSessionIdForTab(tabId: String): String? = sessions[tabId]?.sessionId

    fun syncLoadIfNeeded(session: CohraTabSession, tab: UiTabState) {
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

    fun applyPageZoom(tabId: String, percent: Int) {
        sessions[tabId]?.applyPageZoom(percent)
    }

    fun extractReaderArticle(tabId: String, context: android.content.Context, onResult: (ReaderArticle?) -> Unit) {
        val s = sessions[tabId]
        if (s == null) {
            onResult(null)
            return
        }
        s.extractReaderArticle(context, onResult)
    }

    fun loadUrlDirectly(tabId: String, url: String) {
        sessions[tabId]?.loadUrl(url)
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

    fun clearSiteData(tabId: String, onDone: (Boolean) -> Unit = {}) {
        val s = sessions[tabId]
        if (s == null) {
            onDone(false)
            return
        }
        s.clearSiteData(onDone)
    }

    fun applySitePermission(
        tabId: String,
        originOrUrl: String,
        type: SitePermissionType,
        decision: PermissionDecision,
    ) {
        sessions[tabId]?.applySitePermission(originOrUrl, type, decision)
    }

    fun resetSitePermissions(tabId: String, originOrUrl: String) {
        sessions[tabId]?.resetSitePermissions(originOrUrl)
    }

    fun captureFullPageScreenshot(tabId: String, suggestedName: String, onDone: (String?) -> Unit = {}) {
        val s = sessions[tabId]
        if (s == null) {
            onDone(null)
            return
        }
        s.captureFullPageScreenshot(suggestedName, onDone)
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
        CohraEngine.reapIdleRenderers()
    }

    fun destroyTabs(tabIds: List<String>) {
        if (tabIds.isEmpty()) return
        val toClose = mutableListOf<CohraTabSession>()
        tabIds.forEach { id ->
            collectorJobs.remove(id)?.cancel()
            lastLoadedVersion.remove(id)
            CohraHttpsOnlyManager.clearTab(id)
            sessions.remove(id)?.let { toClose.add(it) }
        }
        if (toClose.isEmpty()) return
        // Defer native browser teardown & renderer reaping (matching v0.6-beta: 220 ms + 120 ms)
        // so closing tabs to Home animates at full display refresh rate without blocking frame 0.
        pendingReapRunnable?.let { mainHandler.removeCallbacks(it) }
        lateinit var closeRunnable: Runnable
        closeRunnable = Runnable {
            pendingCloseRunnables.remove(closeRunnable)
            toClose.forEach { runCatching { it.close() } }
            val r = Runnable { CohraEngine.reapIdleRenderers() }
            pendingReapRunnable = r
            mainHandler.postDelayed(r, 120L)
        }
        pendingCloseRunnables.add(closeRunnable)
        mainHandler.postDelayed(closeRunnable, 220L)
    }

    fun destroyAll() {
        pendingReapRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingReapRunnable = null
        pendingCloseRunnables.forEach { mainHandler.removeCallbacks(it) }
        pendingCloseRunnables.clear()
        collectorJobs.values.forEach { it.cancel() }
        collectorJobs.clear()
        sessions.values.forEach { it.close() }
        sessions.clear()
        lastLoadedVersion.clear()
        scope.cancel()
    }
}

/**
 * Isolated single-container BrowserViewport composable backed by [CefriumTabPool] and [CohraEngineView].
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
    imeInsetEnabled: Boolean = true,
    isViewportHidden: Boolean = false,
) {
    val tokens = Cohra.tokens
    val colors = Cohra.colors
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val cornerRadiusPx = with(density) { 16.dp.toPx() }
    val refreshThresholdPx = with(density) { 84.dp.toPx() }

    // Synchronous raw pull state for 1:1 zero-jitter tracking + bouncy spring snap-back (0.72f / 440f).
    // Kept across tab switches so the warm CohraEngineView host is reused without SurfaceView teardown.
    val pullOffsetAnim = remember { Animatable(0f) }
    val isPullingState = remember { mutableStateOf(false) }
    val rawPullOffsetPxState = remember { mutableFloatStateOf(0f) }
    val latestTabId by rememberUpdatedState(tab.id)

    LaunchedEffect(tab.id) {
        pool.activeTabId = tab.id
        isPullingState.value = false
        rawPullOffsetPxState.floatValue = 0f
        pullOffsetAnim.snapTo(0f)
    }

    LaunchedEffect(tab.id, tab.isNewTab, findQuery) {
        if (!tab.isNewTab) {
            pool.findAllAsync(tab.id, findQuery)
        }
    }

    var prevFindNonce by remember { mutableIntStateOf(0) }
    LaunchedEffect(findStepNonce) {
        if (!tab.isNewTab && findStepNonce != prevFindNonce && findQuery.isNotBlank()) {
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
                    CohraEngineView(ctx).apply {
                        setBackgroundColor(backdropArgb)
                        setCompositorBackdropColor(backdropArgb)
                        this.imeInsetEnabled = imeInsetEnabled
                        setViewportHidden(isViewportHidden)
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
                            pool.onFallbackDrag?.invoke(latestTabId, dyPx)
                        }
                        onFallbackDragEnd = { yVelocity ->
                            pool.onFallbackDragEnd?.invoke(latestTabId, yVelocity)
                        }
                        isBottomBarHidden = {
                            pool.isBottomBarHidden?.invoke() == true
                        }
                        onPullLocked = { locked ->
                            pool.onPullLocked?.invoke(locked)
                        }
                        onPullProgress = { p, _ ->
                            isPullingState.value = p > 0f
                            rawPullOffsetPxState.floatValue = (p * refreshThresholdPx * 1.25f)
                                .coerceIn(0f, refreshThresholdPx * 1.45f)
                        }
                        onPullRelease = { _ ->
                            val startPx = rawPullOffsetPxState.floatValue
                            isPullingState.value = false
                            rawPullOffsetPxState.floatValue = 0f
                            scope.launch {
                                pullOffsetAnim.snapTo(startPx)
                                pullOffsetAnim.animateTo(
                                    targetValue = 0f,
                                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 440f),
                                )
                            }
                        }
                        val session = pool.sessionFor(tab)
                        attach(session)
                        pool.syncLoadIfNeeded(session, tab)
                        pool.registerActiveEngineView(this)
                    }
                },
                update = { engineView ->
                    engineView.setCompositorBackdropColor(backdropArgb)
                    engineView.imeInsetEnabled = imeInsetEnabled
                    engineView.setViewportHidden(isViewportHidden)
                    if (engineView.clipToOutline != !isFullscreen) {
                        engineView.clipToOutline = !isFullscreen
                    }
                    val session = pool.sessionFor(tab)
                    engineView.attach(session)
                    pool.syncLoadIfNeeded(session, tab)
                    pool.registerActiveEngineView(engineView)
                },
                onRelease = { engineView ->
                    pool.unregisterEngineView(engineView)
                    engineView.onFallbackDrag = null
                    engineView.onFallbackDragEnd = null
                    engineView.isBottomBarHidden = null
                    engineView.onPullLocked = null
                    engineView.onPullProgress = null
                    engineView.onPullRelease = null
                    engineView.detach()
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        // Whole webpage pulls down smoothly at 0.35x elastic distance (zero recomposition).
                        val offsetPx = if (isPullingState.value) rawPullOffsetPxState.floatValue else pullOffsetAnim.value
                        translationY = offsetPx * 0.35f
                    },
            )
        }

        if (!tab.isNewTab) tab.error?.let { err ->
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
                    style = CohraType.Input.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 18.sp,
                        color = tokens.ink,
                        textAlign = TextAlign.Center,
                    ),
                )
                Spacer(Modifier.height(8.dp))
                BasicText(
                    text = err.reason,
                    style = CohraType.RowSubtitle.copy(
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
                        style = CohraType.ChipLabel.copy(color = tokens.pillSurface),
                    )
                }
            }
        }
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
        CohraEngine.createSession(private = isPrivate).also { it.loadUrl(url) }
    }
    DisposableEffect(session) {
        onDispose {
            session.close()
        }
    }
    AndroidView(
        factory = { ctx ->
            CohraEngineView(ctx).apply {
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
