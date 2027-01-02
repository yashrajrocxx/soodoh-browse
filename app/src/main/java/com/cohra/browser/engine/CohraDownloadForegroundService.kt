package com.cohra.browser.engine

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Foreground service (dataSync) that keeps Chromium's native download pipeline alive when the
 * user switches apps or turns off the screen, preventing aggressive OEM process freezing
 * (e.g. OxygenOS / ColorOS OplusHansManager) from stalling downloads midway.
 */
class CohraDownloadForegroundService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collectorJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        DownloadNotificationHelper.ensureChannels(this)
        val active = CohraDownloadManager.downloads.value.filter { it.isActive }
        val notif = DownloadNotificationHelper.buildForegroundSummaryNotification(this, active)
        val started = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    DownloadNotificationHelper.FOREGROUND_NOTIF_ID,
                    notif,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                )
            } else {
                startForeground(DownloadNotificationHelper.FOREGROUND_NOTIF_ID, notif)
            }
            foregroundEntered = true
            true
        }.getOrDefault(false)

        if (!started || active.isEmpty()) {
            stopSelfCleanly()
            return START_NOT_STICKY
        }

        if (collectorJob == null) {
            collectorJob = scope.launch {
                CohraDownloadManager.downloads.collectLatest { all ->
                    val currentActive = all.filter { it.isActive }
                    if (currentActive.isEmpty()) {
                        stopSelfCleanly()
                    } else {
                        val updated = DownloadNotificationHelper.buildForegroundSummaryNotification(
                            this@CohraDownloadForegroundService,
                            currentActive,
                        )
                        DownloadNotificationHelper.postForegroundSummary(
                            this@CohraDownloadForegroundService,
                            updated,
                        )
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun stopSelfCleanly() {
        running = false
        foregroundEntered = false
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
        stopSelf()
    }

    override fun onDestroy() {
        running = false
        foregroundEntered = false
        collectorJob?.cancel()
        collectorJob = null
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        @Volatile
        private var running = false

        @Volatile
        private var foregroundEntered = false

        fun sync(context: Context, hasActiveDownloads: Boolean) {
            val appCtx = context.applicationContext
            if (hasActiveDownloads) {
                if (running) return
                running = true
                foregroundEntered = false
                runCatching {
                    val intent = Intent(appCtx, CohraDownloadForegroundService::class.java)
                    ContextCompat.startForegroundService(appCtx, intent)
                }.onFailure {
                    running = false
                }
            } else if (running && foregroundEntered) {
                // Only call stopService after startForeground() has run; otherwise onStartCommand
                // will see active.isEmpty() right after startForeground() and stopSelfCleanly(),
                // avoiding Android 12+ ForegroundServiceDidNotStartInTimeException on fast downloads.
                running = false
                foregroundEntered = false
                runCatching {
                    appCtx.stopService(Intent(appCtx, CohraDownloadForegroundService::class.java))
                }
            }
        }
    }
}
