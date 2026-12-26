package com.soodoh.browse.engine

import android.graphics.Outline
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.soodoh.browse.state.TabError
import com.soodoh.browse.state.TabState as UiTabState
import com.soodoh.browse.ui.theme.Soodoh
import com.soodoh.browse.ui.theme.SoodohType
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
    private val lastDesktopState = mutableMapOf<String, Boolean>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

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
    var onLinkLongPress: ((String) -> Unit)? = null
    var onContextMenuRequest: ((tabId: String, menu: CefriumContextMenu) -> Unit)? = null
    var onDownloadEvent: ((tabId: String, event: DownloadEvent) -> Unit)? = null
    var onFindResult: ((tabId: String, total: Int, activeOrdinal: Int) -> Unit)? = null
    var onThemeColorChanged: ((tabId: String, colorArgb: Int?) -> Unit)? = null
    var onCreateWindow: ((targetUrl: String, isPrivate: Boolean) -> Unit)? = null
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
        sessions[tab.id]?.let { existing ->
            val prevDesktop = lastDesktopState[tab.id]
            if (prevDesktop != null && prevDesktop != tab.isDesktopMode) {
                lastDesktopState[tab.id] = tab.isDesktopMode
                existing.applyDesktopMode(tab.isDesktopMode, reload = false)
            }
            return existing
        }

        val tabId = tab.id
        val delegate = object : SoodohTabDelegate {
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
                if (handler != null) {
                    handler(tabId, type, message, defaultPrompt, callback)
                } else {
                    callback.continueDialog(false, "")
                }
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

            override fun onCreateWindow(
                session: SoodohTabSession,
                targetUrl: String,
                userGesture: Boolean,
            ): Boolean {
                val handler = this@CefriumTabPool.onCreateWindow ?: return false
                handler(targetUrl, session.isPrivate)
                return true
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

        val session = SoodohEngine.createSession(private = tab.isPrivate, delegate = delegate)
        sessions[tabId] = session
        lastDesktopState[tabId] = tab.isDesktopMode
        if (tab.isDesktopMode) {
            session.applyDesktopMode(true, reload = false)
        }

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
                    engineState.url.takeIf { it.startsWith("http://") || it.startsWith("https://") },
                    engineState.progress / 100f,
                    engineState.isLoading,
                    engineState.canGoBack,
                    engineState.canGoForward,
                    errorObj,
                )
            }
        }

        return session
    }

    fun syncLoadIfNeeded(session: SoodohTabSession, tab: UiTabState) {
        if (tab.isNewTab) return
        val version = tab.navVersion to tab.reloadNonce
        val prev = lastLoadedVersion[tab.id]
        when {
            prev == null -> {
                lastLoadedVersion[tab.id] = version
                if (session.state.value.url != tab.url) {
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
        tabIds.forEach { id ->
            collectorJobs.remove(id)?.cancel()
            lastLoadedVersion.remove(id)
            lastDesktopState.remove(id)
            sessions.remove(id)?.close()
        }
        if (tabIds.isNotEmpty()) {
            SoodohEngine.reapIdleRenderers()
        }
    }

    fun destroyAll() {
        collectorJobs.values.forEach { it.cancel() }
        collectorJobs.clear()
        sessions.values.forEach { it.close() }
        sessions.clear()
        lastLoadedVersion.clear()
        lastDesktopState.clear()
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
) {
    val tokens = Soodoh.tokens
    val cornerRadiusPx = with(LocalDensity.current) { 16.dp.toPx() }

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

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(tokens.canvas),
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
                    onFallbackDrag = { dyPx ->
                        pool.onFallbackDrag?.invoke(tab.id, dyPx)
                    }
                    onFallbackDragEnd = { yVelocity ->
                        pool.onFallbackDragEnd?.invoke(tab.id, yVelocity)
                    }
                    val session = pool.sessionFor(tab)
                    attach(session)
                    pool.syncLoadIfNeeded(session, tab)
                }
            },
            update = { engineView ->
                engineView.onFallbackDrag = { dyPx ->
                    pool.onFallbackDrag?.invoke(tab.id, dyPx)
                }
                engineView.onFallbackDragEnd = { yVelocity ->
                    pool.onFallbackDragEnd?.invoke(tab.id, yVelocity)
                }
                val session = pool.sessionFor(tab)
                engineView.attach(session)
                pool.syncLoadIfNeeded(session, tab)
            },
            onRelease = { engineView ->
                engineView.onFallbackDrag = null
                engineView.onFallbackDragEnd = null
                engineView.detach()
            },
            modifier = Modifier.fillMaxSize(),
        )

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
