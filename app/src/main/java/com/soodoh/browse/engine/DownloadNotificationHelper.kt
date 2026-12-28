package com.soodoh.browse.engine

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.soodoh.browse.MainActivity
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Posts crisp Android system download notifications (progress + Pause/Resume/Cancel actions,
 * completion tap-to-open, and failure alerts) with per-item rate limiting.
 */
object DownloadNotificationHelper {
    private const val CHANNEL_PROGRESS = "soodoh_downloads_progress"
    private const val CHANNEL_COMPLETE = "soodoh_downloads_done"

    const val ACTION_PAUSE = "com.soodoh.browse.DL_PAUSE"
    const val ACTION_RESUME = "com.soodoh.browse.DL_RESUME"
    const val ACTION_CANCEL = "com.soodoh.browse.DL_CANCEL"
    const val ACTION_OPEN = "com.soodoh.browse.DL_OPEN"
    const val EXTRA_DL_ID = "extra_dl_id"

    private val channelsCreated = ConcurrentHashMap.newKeySet<String>()
    private val lastProgressPostMs = ConcurrentHashMap<String, Long>()
    private val lastPostedStatus = ConcurrentHashMap<String, DownloadStatus>()

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (!channelsCreated.add("ok")) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val progressChannel = NotificationChannel(
            CHANNEL_PROGRESS,
            "Active downloads",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Shows progress for ongoing downloads"
            setShowBadge(false)
        }
        val completeChannel = NotificationChannel(
            CHANNEL_COMPLETE,
            "Completed downloads",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Notifies when a file finishes downloading"
        }
        nm.createNotificationChannel(progressChannel)
        nm.createNotificationChannel(completeChannel)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    fun notify(context: Context, item: ManagedDownload, force: Boolean = false) {
        val appCtx = context.applicationContext
        ensureChannels(appCtx)
        if (!hasNotificationPermission(appCtx)) return

        val prevStatus = lastPostedStatus[item.id]
        val statusChanged = prevStatus != item.status
        val now = System.currentTimeMillis()
        if (!force && !statusChanged && item.status == DownloadStatus.DOWNLOADING) {
            val last = lastProgressPostMs[item.id] ?: 0L
            if (now - last < 450L) return
        }
        lastProgressPostMs[item.id] = now
        lastPostedStatus[item.id] = item.status

        val notifId = notifIdFor(item.id)
        val nm = NotificationManagerCompat.from(appCtx)

        val openDownloadsIntent = PendingIntent.getActivity(
            appCtx,
            notifId + 1,
            Intent(appCtx, MainActivity::class.java).apply {
                action = MainActivity.ACTION_OPEN_FROM_VIEWER
                putExtra(MainActivity.EXTRA_OPEN_DOWNLOADS, true)
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = when (item.status) {
            DownloadStatus.CONNECTING, DownloadStatus.DOWNLOADING -> {
                val pct = (item.progress * 100f).toInt().coerceIn(0, 100)
                val detail = buildString {
                    if (item.totalBytes > 0L) {
                        append("${formatDownloadBytes(item.downloadedBytes)} / ${formatDownloadBytes(item.totalBytes)}")
                    } else if (item.downloadedBytes > 0L) {
                        append(formatDownloadBytes(item.downloadedBytes))
                    } else {
                        append("Connecting...")
                    }
                    if (item.status == DownloadStatus.DOWNLOADING && item.speedBytesPerSec > 0L) {
                        append(" · ${formatDownloadSpeed(item.speedBytesPerSec)}")
                    }
                    val eta = formatDownloadEta(item.etaSeconds)
                    if (eta.isNotEmpty()) append(" · $eta")
                }
                NotificationCompat.Builder(appCtx, CHANNEL_PROGRESS)
                    .setSmallIcon(android.R.drawable.stat_sys_download)
                    .setContentTitle(item.fileName)
                    .setContentText(detail)
                    .setSubText(if (item.totalBytes > 0L) "$pct%" else null)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .setSilent(true)
                    .setProgress(100, pct, item.totalBytes <= 0L)
                    .setContentIntent(openDownloadsIntent)
                    .addAction(
                        android.R.drawable.ic_media_pause,
                        "Pause",
                        actionPendingIntent(appCtx, ACTION_PAUSE, item.id, notifId + 2),
                    )
                    .addAction(
                        android.R.drawable.ic_menu_close_clear_cancel,
                        "Cancel",
                        actionPendingIntent(appCtx, ACTION_CANCEL, item.id, notifId + 3),
                    )
            }
            DownloadStatus.PAUSED -> {
                val pct = (item.progress * 100f).toInt().coerceIn(0, 100)
                NotificationCompat.Builder(appCtx, CHANNEL_PROGRESS)
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle(item.fileName)
                    .setContentText("Paused · ${formatDownloadBytes(item.downloadedBytes)}")
                    .setOngoing(false)
                    .setOnlyAlertOnce(true)
                    .setSilent(true)
                    .setProgress(100, pct, false)
                    .setContentIntent(openDownloadsIntent)
                    .addAction(
                        android.R.drawable.ic_media_play,
                        "Resume",
                        actionPendingIntent(appCtx, ACTION_RESUME, item.id, notifId + 4),
                    )
                    .addAction(
                        android.R.drawable.ic_menu_close_clear_cancel,
                        "Cancel",
                        actionPendingIntent(appCtx, ACTION_CANCEL, item.id, notifId + 5),
                    )
            }
            DownloadStatus.COMPLETED -> {
                val openFilePi = actionPendingIntent(appCtx, ACTION_OPEN, item.id, notifId + 6)
                NotificationCompat.Builder(appCtx, CHANNEL_COMPLETE)
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle(item.fileName)
                    .setContentText("Download complete · ${formatDownloadBytes(item.downloadedBytes)}")
                    .setAutoCancel(true)
                    .setContentIntent(openFilePi)
            }
            DownloadStatus.FAILED -> {
                NotificationCompat.Builder(appCtx, CHANNEL_COMPLETE)
                    .setSmallIcon(android.R.drawable.stat_notify_error)
                    .setContentTitle(item.fileName)
                    .setContentText(item.errorMessage.ifBlank { "Download failed" })
                    .setAutoCancel(true)
                    .setContentIntent(openDownloadsIntent)
            }
            DownloadStatus.CANCELED -> {
                nm.cancel(notifId)
                lastProgressPostMs.remove(item.id)
                lastPostedStatus.remove(item.id)
                return
            }
        }

        runCatching { nm.notify(notifId, builder.build()) }
    }

    fun cancel(context: Context, id: String) {
        lastProgressPostMs.remove(id)
        lastPostedStatus.remove(id)
        runCatching { NotificationManagerCompat.from(context.applicationContext).cancel(notifIdFor(id)) }
    }

    private fun actionPendingIntent(
        context: Context,
        action: String,
        dlId: String,
        requestCode: Int,
    ): PendingIntent {
        val intent = Intent(context, DownloadActionReceiver::class.java).apply {
            this.action = action
            putExtra(EXTRA_DL_ID, dlId)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun notifIdFor(id: String): Int = 40_000 + (abs(id.hashCode()) % 10_000)
}

/** Handles Pause / Resume / Cancel / Open taps straight from Android download notifications. */
class DownloadActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val id = intent?.getStringExtra(DownloadNotificationHelper.EXTRA_DL_ID) ?: return
        when (intent.action) {
            DownloadNotificationHelper.ACTION_PAUSE -> SoodohDownloadManager.pause(id)
            DownloadNotificationHelper.ACTION_RESUME -> SoodohDownloadManager.resume(id)
            DownloadNotificationHelper.ACTION_CANCEL -> SoodohDownloadManager.cancel(id)
            DownloadNotificationHelper.ACTION_OPEN -> {
                val item = SoodohDownloadManager.downloads.value.firstOrNull { it.id == id }
                if (item != null) {
                    SoodohDownloadManager.openFile(context, item)
                }
            }
        }
    }
}
