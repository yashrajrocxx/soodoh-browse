package com.cohra.browser.engine

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.cefrium.CefriumMediaAction
import com.cohra.browser.MainActivity
import java.lang.ref.WeakReference

/**
 * Pure, unit-testable notification model derived from the active media session state.
 * Enforces strict Private-tab metadata masking so Private tab titles, artists, domains,
 * and artwork never leak onto the lockscreen or notification shade.
 */
data class CohraMediaNotificationModel(
    val title: String,
    val subtitle: String,
    val artwork: Bitmap?,
    val visibility: Int,
    val isPlaying: Boolean,
    val canPrevious: Boolean,
    val canNext: Boolean,
    val canSeek: Boolean,
    val durationMs: Long,
    val positionMs: Long,
    val playbackRate: Float,
    val isPrivate: Boolean,
    val tabId: String?,
) {
    companion object {
        const val PRIVATE_TITLE = "Private tab"
        const val PRIVATE_SUBTITLE = "Playing media"
        const val FALLBACK_TITLE = "Playing media"

        fun from(
            rawTitle: String,
            rawArtist: String,
            pageTitle: String,
            domain: String,
            artwork: Bitmap?,
            isPrivate: Boolean,
            isPlaying: Boolean,
            supportedActions: Set<CefriumMediaAction>,
            durationMs: Long,
            positionMs: Long,
            playbackRate: Float,
            tabId: String?,
        ): CohraMediaNotificationModel {
            if (isPrivate) {
                return CohraMediaNotificationModel(
                    title = PRIVATE_TITLE,
                    subtitle = PRIVATE_SUBTITLE,
                    artwork = null,
                    visibility = Notification.VISIBILITY_SECRET,
                    isPlaying = isPlaying,
                    canPrevious = CefriumMediaAction.PREVIOUS_TRACK in supportedActions,
                    canNext = CefriumMediaAction.NEXT_TRACK in supportedActions,
                    canSeek = CefriumMediaAction.SEEK_TO in supportedActions,
                    durationMs = durationMs.coerceAtLeast(0L),
                    positionMs = positionMs.coerceAtLeast(0L),
                    playbackRate = if (isPlaying) playbackRate.takeIf { it > 0f } ?: 1f else 0f,
                    isPrivate = true,
                    tabId = tabId,
                )
            }
            val resolvedTitle = rawTitle.trim()
                .ifEmpty { pageTitle.trim() }
                .ifEmpty { FALLBACK_TITLE }
            val resolvedSubtitle = rawArtist.trim()
                .ifEmpty { domain.removePrefix("www.").trim() }
            return CohraMediaNotificationModel(
                title = resolvedTitle,
                subtitle = resolvedSubtitle,
                artwork = artwork,
                visibility = Notification.VISIBILITY_PUBLIC,
                isPlaying = isPlaying,
                canPrevious = CefriumMediaAction.PREVIOUS_TRACK in supportedActions,
                canNext = CefriumMediaAction.NEXT_TRACK in supportedActions,
                canSeek = CefriumMediaAction.SEEK_TO in supportedActions,
                durationMs = durationMs.coerceAtLeast(0L),
                positionMs = positionMs.coerceAtLeast(0L),
                playbackRate = if (isPlaying) playbackRate.takeIf { it > 0f } ?: 1f else 0f,
                isPrivate = false,
                tabId = tabId,
            )
        }
    }
}

/**
 * Pure policy & Android 12+ foreground-service race-guard state machine, unit-tested on JVM.
 */
object CohraMediaServicePolicy {
    const val PAUSE_AUTO_STOP_DELAY_MS = 30_000L

    /**
     * An actively playing tab is protected from eviction/hibernation only while
     * Background audio playback is enabled.
     */
    fun shouldProtectFromHibernation(
        isPlayingAudio: Boolean,
        backgroundAudioEnabled: Boolean,
    ): Boolean = isPlayingAudio && backgroundAudioEnabled

    /**
     * Tracks whether a `startForegroundService()` launch is in flight before `startForeground()`
     * has executed, guaranteeing Android 12+ never throws `ForegroundServiceDidNotStartInTimeException`
     * if playback stops immediately after starting.
     */
    class ForegroundRaceGuard {
        var foregroundEntered: Boolean = false
            private set
        var pendingStartCount: Int = 0
            private set
        var stopDeferred: Boolean = false
            private set

        fun onStartRequested() {
            pendingStartCount++
            stopDeferred = false
        }

        /**
         * Returns `true` if the caller can call `stopService()` immediately, or `false` if a
         * `startForegroundService()` call is still in flight and stop must be deferred until
         * `onStartCommand()` enters foreground.
         */
        fun onStopRequested(): Boolean {
            if (pendingStartCount > 0 && !foregroundEntered) {
                stopDeferred = true
                return false
            }
            stopDeferred = false
            return true
        }

        fun onStartCommandReceived(): Boolean {
            if (pendingStartCount > 0) pendingStartCount--
            return stopDeferred && pendingStartCount == 0
        }

        fun onForegroundEntered() {
            foregroundEntered = true
        }

        fun onServiceStopped() {
            foregroundEntered = false
            pendingStartCount = 0
            stopDeferred = false
        }
    }
}

/**
 * Coordinates Chromium `MediaSession` callbacks across all live [CohraTabSession] instances
 * and drives the single [CohraMediaPlaybackService] foreground notification.
 */
object CohraMediaCoordinator {
    private val mainHandler = Handler(Looper.getMainLooper())
    internal val raceGuard = CohraMediaServicePolicy.ForegroundRaceGuard()

    private class SessionMediaInfo(
        val sessionRef: WeakReference<CohraTabSession>,
        var isControllable: Boolean = false,
        var isSuspended: Boolean = true,
        var title: String = "",
        var artist: String = "",
        var durationMs: Long = 0L,
        var positionMs: Long = 0L,
        var playbackRate: Float = 1f,
        var supportedActions: Set<CefriumMediaAction> = emptySet(),
    )

    private val sessions = LinkedHashMap<String, SessionMediaInfo>()
    @Volatile
    private var activeSessionId: String? = null
    @Volatile
    private var appContext: Context? = null
    @Volatile
    private var activeService: WeakReference<CohraMediaPlaybackService>? = null

    fun attachAppContext(context: Context) {
        if (appContext == null) {
            appContext = context.applicationContext
        }
    }

    internal fun bindService(service: CohraMediaPlaybackService) {
        activeService = WeakReference(service)
    }

    internal fun unbindService(service: CohraMediaPlaybackService) {
        if (activeService?.get() === service) {
            activeService = null
        }
    }

    internal fun currentModel(): CohraMediaNotificationModel? {
        val id = activeSessionId ?: return null
        val info = sessions[id] ?: return null
        val session = info.sessionRef.get() ?: return null
        if (!info.isControllable) return null
        val st = session.state.value
        val domain = extractCleanHost(st.url)
        return CohraMediaNotificationModel.from(
            rawTitle = info.title,
            rawArtist = info.artist,
            pageTitle = st.title,
            domain = domain,
            artwork = null,
            isPrivate = session.isPrivate,
            isPlaying = !info.isSuspended,
            supportedActions = info.supportedActions,
            durationMs = info.durationMs,
            positionMs = info.positionMs,
            playbackRate = info.playbackRate,
            tabId = session.tabId,
        )
    }

    fun onStateChanged(session: CohraTabSession, isControllable: Boolean, isSuspended: Boolean) {
        runOnMain {
            val info = getOrCreateInfo(session)
            info.isControllable = isControllable
            info.isSuspended = isSuspended
            if (isControllable && !isSuspended) {
                activeSessionId = session.sessionId
                syncService()
            } else if (!isControllable) {
                sessions.remove(session.sessionId)
                if (activeSessionId == session.sessionId) {
                    activeSessionId = pickFallbackSessionId()
                }
                syncService()
            } else if (activeSessionId == session.sessionId) {
                syncService()
            }
        }
    }

    fun onMetadataChanged(session: CohraTabSession, title: String?, artist: String?) {
        runOnMain {
            val info = getOrCreateInfo(session)
            info.title = title.orEmpty()
            info.artist = artist.orEmpty()
            if (activeSessionId == session.sessionId) {
                syncService()
            }
        }
    }

    fun onPositionChanged(
        session: CohraTabSession,
        durationMs: Long,
        positionMs: Long,
        playbackRate: Float,
    ) {
        runOnMain {
            val info = getOrCreateInfo(session)
            info.durationMs = durationMs.coerceAtLeast(0L)
            info.positionMs = positionMs.coerceAtLeast(0L)
            info.playbackRate = playbackRate
            if (activeSessionId == session.sessionId) {
                activeService?.get()?.updateFromCoordinator()
            }
        }
    }

    fun onActionsChanged(session: CohraTabSession, actions: Set<CefriumMediaAction>) {
        runOnMain {
            val info = getOrCreateInfo(session)
            info.supportedActions = actions
            if (activeSessionId == session.sessionId) {
                syncService()
            }
        }
    }

    fun onSessionClosed(session: CohraTabSession) {
        runOnMain {
            sessions.remove(session.sessionId)
            if (activeSessionId == session.sessionId) {
                activeSessionId = pickFallbackSessionId()
                syncService()
            }
        }
    }

    fun onBackgroundAudioSettingChanged(enabled: Boolean) {
        runOnMain {
            if (!enabled) {
                val ctx = appContext ?: return@runOnMain
                stopServiceSafe(ctx)
            } else {
                syncService()
            }
        }
    }

    fun dispatchAction(action: CefriumMediaAction) {
        runOnMain {
            val session = activeSessionOrNull() ?: return@runOnMain
            if (action == CefriumMediaAction.STOP) {
                session.stopMediaSession()
                sessions.remove(session.sessionId)
                activeSessionId = pickFallbackSessionId()
                syncService()
            } else {
                session.performMediaAction(action)
            }
        }
    }

    fun dispatchSeek(positionMs: Long) {
        runOnMain {
            activeSessionOrNull()?.seekMediaSession(positionMs.coerceAtLeast(0L))
        }
    }

    fun stopActivePlayback() {
        runOnMain {
            val all = sessions.values.mapNotNull { it.sessionRef.get() }
            sessions.clear()
            activeSessionId = null
            all.forEach { runCatching { it.stopAllMedia() } }
            appContext?.let { stopServiceSafe(it) }
        }
    }

    private fun activeSessionOrNull(): CohraTabSession? {
        val id = activeSessionId ?: return null
        return sessions[id]?.sessionRef?.get()
    }

    private fun getOrCreateInfo(session: CohraTabSession): SessionMediaInfo =
        sessions.getOrPut(session.sessionId) { SessionMediaInfo(WeakReference(session)) }

    private fun pickFallbackSessionId(): String? {
        // Prefer another playing controllable session; otherwise null.
        val playing = sessions.entries.lastOrNull { (_, info) ->
            info.sessionRef.get() != null && info.isControllable && !info.isSuspended
        }
        return playing?.key
    }

    private fun syncService() {
        val ctx = appContext ?: return
        val model = currentModel()
        val bgEnabled = CohraPreferences.backgroundAudioEnabled.value

        if (model == null || !bgEnabled) {
            stopServiceSafe(ctx)
            return
        }

        val running = activeService?.get()
        if (running != null) {
            running.updateFromCoordinator()
            return
        }

        // Only launch the foreground service while audio is actively playing (never start cold while paused).
        if (!model.isPlaying) return

        val intent = Intent(ctx, CohraMediaPlaybackService::class.java).apply {
            action = CohraMediaPlaybackService.ACTION_SYNC
        }
        raceGuard.onStartRequested()
        try {
            ContextCompat.startForegroundService(ctx, intent)
        } catch (_: ForegroundServiceStartNotAllowedException) {
            raceGuard.onServiceStopped()
        } catch (_: SecurityException) {
            raceGuard.onServiceStopped()
        } catch (_: IllegalStateException) {
            raceGuard.onServiceStopped()
        }
    }

    private fun stopServiceSafe(ctx: Context) {
        val running = activeService?.get()
        if (running != null) {
            running.stopCleanly()
            return
        }
        if (raceGuard.onStopRequested()) {
            runCatching { ctx.stopService(Intent(ctx, CohraMediaPlaybackService::class.java)) }
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }
}

/**
 * Lightweight media-playback foreground service for Cohra.
 *
 * - Runs ONLY while web audio is actively playing with Background audio playback enabled.
 * - Exposes a single platform [MediaSession] + [Notification.MediaStyle] notification
 *   (Previous / Play-Pause / Next / Stop) and zero duplicate Cefrium notifications.
 * - Masks Private tab metadata strictly (`"Private tab"` / `"Playing media"` / `VISIBILITY_SECRET`).
 * - Pauses automatically on `ACTION_AUDIO_BECOMING_NOISY` (headphone / Bluetooth disconnect).
 * - Auto-stops after 30 seconds of being paused to guarantee zero idle battery/RAM overhead.
 * - Stops playback and tears down cleanly in [onTaskRemoved].
 */
class CohraMediaPlaybackService : Service() {

    private var mediaSession: MediaSession? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var noisyReceiverRegistered = false
    private var foregroundEntered = false

    private val pauseAutoStopRunnable = Runnable {
        val model = CohraMediaCoordinator.currentModel()
        if (model == null || !model.isPlaying) {
            stopCleanly()
        }
    }

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                CohraMediaCoordinator.dispatchAction(CefriumMediaAction.PAUSE)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        CohraMediaCoordinator.attachAppContext(applicationContext)
        ensureChannel()
        val session = MediaSession(this, "CohraMediaSession").apply {
            setCallback(
                object : MediaSession.Callback() {
                    override fun onPlay() {
                        CohraMediaCoordinator.dispatchAction(CefriumMediaAction.PLAY)
                    }

                    override fun onPause() {
                        CohraMediaCoordinator.dispatchAction(CefriumMediaAction.PAUSE)
                    }

                    override fun onStop() {
                        CohraMediaCoordinator.dispatchAction(CefriumMediaAction.STOP)
                        stopCleanly()
                    }

                    override fun onSkipToPrevious() {
                        CohraMediaCoordinator.dispatchAction(CefriumMediaAction.PREVIOUS_TRACK)
                    }

                    override fun onSkipToNext() {
                        CohraMediaCoordinator.dispatchAction(CefriumMediaAction.NEXT_TRACK)
                    }

                    override fun onSeekTo(pos: Long) {
                        CohraMediaCoordinator.dispatchSeek(pos)
                    }
                },
            )
            isActive = true
        }
        mediaSession = session
        registerNoisyReceiver()
        CohraMediaCoordinator.bindService(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val deferredStop = CohraMediaCoordinator.raceGuard.onStartCommandReceived()

        when (intent?.action) {
            ACTION_PLAY -> CohraMediaCoordinator.dispatchAction(CefriumMediaAction.PLAY)
            ACTION_PAUSE -> CohraMediaCoordinator.dispatchAction(CefriumMediaAction.PAUSE)
            ACTION_PREV -> CohraMediaCoordinator.dispatchAction(CefriumMediaAction.PREVIOUS_TRACK)
            ACTION_NEXT -> CohraMediaCoordinator.dispatchAction(CefriumMediaAction.NEXT_TRACK)
            ACTION_STOP -> {
                // Ensure Android 12+ startForeground contract is satisfied before stopping.
                if (!foregroundEntered) {
                    enterForeground(buildFallbackNotification())
                }
                CohraMediaCoordinator.dispatchAction(CefriumMediaAction.STOP)
                stopCleanly()
                return START_NOT_STICKY
            }
        }

        val model = CohraMediaCoordinator.currentModel()
        val bgEnabled = CohraPreferences.backgroundAudioEnabled.value

        if (deferredStop || model == null || !bgEnabled) {
            // Android 12+ race guard: ALWAYS enter foreground before stopping if launched via startForegroundService.
            if (!foregroundEntered) {
                enterForeground(buildFallbackNotification())
            }
            stopCleanly()
            return START_NOT_STICKY
        }

        applyModel(model)
        return START_NOT_STICKY
    }

    internal fun updateFromCoordinator() {
        val model = CohraMediaCoordinator.currentModel()
        if (model == null || !CohraPreferences.backgroundAudioEnabled.value) {
            stopCleanly()
            return
        }
        applyModel(model)
    }

    internal fun stopCleanly() {
        mainHandler.removeCallbacks(pauseAutoStopRunnable)
        if (foregroundEntered) {
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            foregroundEntered = false
        }
        runCatching {
            val nm = getSystemService(NotificationManager::class.java)
            nm?.cancel(NOTIFICATION_ID)
        }
        CohraMediaCoordinator.raceGuard.onServiceStopped()
        stopSelf()
    }

    private fun applyModel(model: CohraMediaNotificationModel) {
        updateMediaSession(model)
        val notification = buildNotification(model)
        if (!foregroundEntered) {
            enterForeground(notification)
        } else {
            runCatching {
                val nm = getSystemService(NotificationManager::class.java)
                nm?.notify(NOTIFICATION_ID, notification)
            }
        }

        mainHandler.removeCallbacks(pauseAutoStopRunnable)
        if (!model.isPlaying) {
            mainHandler.postDelayed(pauseAutoStopRunnable, CohraMediaServicePolicy.PAUSE_AUTO_STOP_DELAY_MS)
        }
    }

    private fun enterForeground(notification: Notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            foregroundEntered = true
            CohraMediaCoordinator.raceGuard.onForegroundEntered()
        } catch (_: ForegroundServiceStartNotAllowedException) {
            CohraMediaCoordinator.raceGuard.onServiceStopped()
            stopSelf()
        } catch (_: SecurityException) {
            CohraMediaCoordinator.raceGuard.onServiceStopped()
            stopSelf()
        } catch (_: IllegalStateException) {
            CohraMediaCoordinator.raceGuard.onServiceStopped()
            stopSelf()
        }
    }

    private fun updateMediaSession(model: CohraMediaNotificationModel) {
        val session = mediaSession ?: return
        val metadataBuilder = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, model.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, model.subtitle)
        if (model.durationMs > 0L) {
            metadataBuilder.putLong(MediaMetadata.METADATA_KEY_DURATION, model.durationMs)
        }
        if (!model.isPrivate && model.artwork != null) {
            metadataBuilder.putBitmap(MediaMetadata.METADATA_KEY_ART, model.artwork)
        }
        session.setMetadata(metadataBuilder.build())

        var actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_STOP
        if (model.canPrevious) actions = actions or PlaybackState.ACTION_SKIP_TO_PREVIOUS
        if (model.canNext) actions = actions or PlaybackState.ACTION_SKIP_TO_NEXT
        if (model.canSeek) actions = actions or PlaybackState.ACTION_SEEK_TO

        val stateCode = if (model.isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
        val playbackState = PlaybackState.Builder()
            .setActions(actions)
            .setState(
                stateCode,
                model.positionMs,
                model.playbackRate,
                SystemClock.elapsedRealtime(),
            )
            .build()
        session.setPlaybackState(playbackState)
        session.setSessionActivity(buildContentIntent(model.tabId))
    }

    private fun buildNotification(model: CohraMediaNotificationModel): Notification {
        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(
                if (model.isPlaying) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause,
            )
            .setContentTitle(model.title)
            .setContentText(model.subtitle)
            .setOngoing(model.isPlaying)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(model.visibility)
            .setContentIntent(buildContentIntent(model.tabId))
            .setDeleteIntent(servicePendingIntent(ACTION_STOP, 104))

        if (!model.isPrivate && model.artwork != null) {
            builder.setLargeIcon(model.artwork)
        }

        val compactIndices = mutableListOf<Int>()
        var actionIndex = 0

        if (model.canPrevious) {
            builder.addAction(
                Notification.Action.Builder(
                    android.graphics.drawable.Icon.createWithResource(
                        this,
                        android.R.drawable.ic_media_previous,
                    ),
                    "Previous",
                    servicePendingIntent(ACTION_PREV, 100),
                ).build(),
            )
            compactIndices.add(actionIndex++)
        }

        val toggleAction = if (model.isPlaying) ACTION_PAUSE else ACTION_PLAY
        val toggleIcon = if (model.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        val toggleLabel = if (model.isPlaying) "Pause" else "Play"
        builder.addAction(
            Notification.Action.Builder(
                android.graphics.drawable.Icon.createWithResource(this, toggleIcon),
                toggleLabel,
                servicePendingIntent(toggleAction, 101),
            ).build(),
        )
        compactIndices.add(actionIndex++)

        if (model.canNext) {
            builder.addAction(
                Notification.Action.Builder(
                    android.graphics.drawable.Icon.createWithResource(
                        this,
                        android.R.drawable.ic_media_next,
                    ),
                    "Next",
                    servicePendingIntent(ACTION_NEXT, 102),
                ).build(),
            )
            compactIndices.add(actionIndex++)
        }

        builder.addAction(
            Notification.Action.Builder(
                android.graphics.drawable.Icon.createWithResource(
                    this,
                    android.R.drawable.ic_menu_close_clear_cancel,
                ),
                "Stop",
                servicePendingIntent(ACTION_STOP, 103),
            ).build(),
        )
        if (compactIndices.size < 3) {
            compactIndices.add(actionIndex)
        }

        val mediaStyle = Notification.MediaStyle()
            .setShowActionsInCompactView(*compactIndices.take(3).toIntArray())
        mediaSession?.sessionToken?.let { mediaStyle.setMediaSession(it) }
        builder.setStyle(mediaStyle)

        return builder.build()
    }

    private fun buildFallbackNotification(): Notification {
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(CohraMediaNotificationModel.FALLBACK_TITLE)
            .setVisibility(Notification.VISIBILITY_SECRET)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .build()
    }

    private fun buildContentIntent(tabId: String?): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            action = MainActivity.ACTION_FOCUS_MEDIA_TAB
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (!tabId.isNullOrBlank()) {
                putExtra(MainActivity.EXTRA_FOCUS_TAB_ID, tabId)
            }
        }
        return PendingIntent.getActivity(
            this,
            200,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun servicePendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, CohraMediaPlaybackService::class.java).apply {
            this.action = action
        }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Media playback",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Controls for audio and video playing in Cohra"
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannel(channel)
    }

    private fun registerNoisyReceiver() {
        if (noisyReceiverRegistered) return
        runCatching {
            ContextCompat.registerReceiver(
                this,
                becomingNoisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            noisyReceiverRegistered = true
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        CohraMediaCoordinator.stopActivePlayback()
        stopCleanly()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(pauseAutoStopRunnable)
        if (noisyReceiverRegistered) {
            runCatching { unregisterReceiver(becomingNoisyReceiver) }
            noisyReceiverRegistered = false
        }
        mediaSession?.let {
            runCatching {
                it.isActive = false
                it.release()
            }
        }
        mediaSession = null
        CohraMediaCoordinator.unbindService(this)
        CohraMediaCoordinator.raceGuard.onServiceStopped()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val CHANNEL_ID = "cohra_media_playback"
        const val NOTIFICATION_ID = 52988

        const val ACTION_SYNC = "com.cohra.browser.media.SYNC"
        const val ACTION_PLAY = "com.cohra.browser.media.PLAY"
        const val ACTION_PAUSE = "com.cohra.browser.media.PAUSE"
        const val ACTION_PREV = "com.cohra.browser.media.PREV"
        const val ACTION_NEXT = "com.cohra.browser.media.NEXT"
        const val ACTION_STOP = "com.cohra.browser.media.STOP"
    }
}
