package com.cohra.browser.engine

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import com.cefrium.Cefrium
import com.cefrium.CefriumBrowser
import com.cefrium.CefriumProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.lang.ref.WeakReference
import java.net.URLDecoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

enum class DownloadStatus {
    CONNECTING,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELED,
}

@Immutable
data class ManagedDownload(
    val id: String,
    val fileName: String,
    val url: String,
    val sourceDomain: String,
    val mimeType: String = "application/octet-stream",
    val totalBytes: Long = 0L,
    val downloadedBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long = -1L,
    val status: DownloadStatus = DownloadStatus.CONNECTING,
    val destinationUri: String = "",
    val errorMessage: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
) {
    val progress: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f

    val isActive: Boolean
        get() = status == DownloadStatus.CONNECTING || status == DownloadStatus.DOWNLOADING
}

/**
 * Thin reactive wrapper over Chromium's native download manager
 * ([CefriumProfile.setDownloadObserver], [CefriumProfile.getDownloads], [CefriumBrowser.DownloadItem]).
 * Supports full cookie jar, POST downloads, redirects, blob/data URLs, HTTP/3, Range resume,
 * and native ParallelDownloading with zero custom HttpURLConnection workers.
 */
object CohraDownloadManager {
    private val initialized = AtomicBoolean(false)
    private val observerAttached = AtomicBoolean(false)
    private val activeBrowserHandles = ConcurrentHashMap<String, Pair<WeakReference<CefriumBrowser>, Int>>()
    private val profileHandles = ConcurrentHashMap<String, CefriumProfile.Download>()
    private val displayNames = ConcurrentHashMap<String, String>()
    private val stagedPaths = ConcurrentHashMap<String, String>()
    private val guidToPrimaryId = ConcurrentHashMap<String, String>()
    private val pathToPrimaryId = ConcurrentHashMap<String, String>()
    private val urlToPrimaryId = ConcurrentHashMap<String, String>()
    private val autoRetryCounts = ConcurrentHashMap<String, Int>()
    private val autoRetryJobs = ConcurrentHashMap<String, Job>()
    private val publishingIds = ConcurrentHashMap.newKeySet<String>()
    private const val MAX_AUTO_RETRIES = 3
    private val RETRY_DELAYS_MS = longArrayOf(2_000L, 5_000L, 10_000L)

    @Volatile
    private var appContext: Context? = null

    fun appContextOrNull(): Context? = appContext

    private val _downloads = MutableStateFlow<List<ManagedDownload>>(emptyList())
    val downloads: StateFlow<List<ManagedDownload>> = _downloads.asStateFlow()

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        DownloadNotificationHelper.ensureChannels(ctx)
        initialized.set(true)
        attachProfileObserverIfReady()
    }

    fun attachProfileObserverIfReady() {
        if (!Cefrium.isInitialized()) return
        if (!observerAttached.compareAndSet(false, true)) return
        // Load historical completed downloads ONCE from Chromium's profile database.
        // Live downloads are owned exclusively by CefriumDownloadClient (onBeforeDownload/onDownloadUpdated)
        // keyed strictly by each download's unique native item.id - preventing random temp-name duplicates
        // and duplicate notifications / cross-canceled handles.
        runCatching {
            val profile = CefriumProfile.getDefault()
            profile.getDownloads { list ->
                list.orEmpty().forEach { dl ->
                    if (dl.state == CefriumProfile.DOWNLOAD_COMPLETE) {
                        upsertHistoricalProfileDownload(dl)
                    }
                }
            }
        }.onFailure {
            observerAttached.set(false)
        }
    }

    /** Registers a live browser download handle from [CefriumDownloadClient.onBeforeDownload]. */
    fun registerBrowserDownload(
        browser: CefriumBrowser,
        item: CefriumBrowser.DownloadItem,
        fileName: String,
        stagedDestPath: String?,
    ) {
        val normUrl = normalizeDlUrl(item.url)
        val id = keyFor(item.id, item.url)
        activeBrowserHandles[id] = WeakReference(browser) to item.id
        displayNames[id] = fileName
        if (normUrl.isNotBlank()) urlToPrimaryId[normUrl] = id
        if (!stagedDestPath.isNullOrBlank()) {
            stagedPaths[stagedDestPath] = fileName
            pathToPrimaryId[stagedDestPath] = id
        }
        val mapped = ManagedDownload(
            id = id,
            fileName = fileName,
            url = item.url.orEmpty(),
            sourceDomain = extractCleanHost(item.url.orEmpty()),
            mimeType = item.mimeType?.takeIf { it.isNotBlank() } ?: guessMimeType(fileName),
            totalBytes = item.totalBytes.coerceAtLeast(0L),
            downloadedBytes = item.receivedBytes.coerceAtLeast(0L),
            speedBytesPerSec = item.currentSpeed.coerceAtLeast(0L),
            etaSeconds = computeEta(item.receivedBytes, item.totalBytes, item.currentSpeed),
            status = DownloadStatus.CONNECTING,
        )
        upsert(mapped, notify = true)
    }

    /** Updates progress, completion, or failure from [CefriumDownloadClient.onDownloadUpdated]. */
    fun onBrowserDownloadUpdated(browser: CefriumBrowser, item: CefriumBrowser.DownloadItem) {
        val normUrl = normalizeDlUrl(item.url)
        val id = keyFor(item.id, item.url)
        activeBrowserHandles[id] = WeakReference(browser) to item.id
        if (normUrl.isNotBlank()) urlToPrimaryId[normUrl] = id
        val fileName = displayNames[id]
            ?: item.suggestedName?.takeIf { it.isNotBlank() }
            ?: item.fullPath?.let { File(it).name }
            ?: guessFileNameFromUrl(item.url.orEmpty())
        displayNames[id] = fileName

        val status = when {
            item.isCanceled -> DownloadStatus.CANCELED
            item.isInterrupted -> DownloadStatus.FAILED
            item.isComplete -> DownloadStatus.COMPLETED
            item.isPaused -> DownloadStatus.PAUSED
            item.receivedBytes > 0L -> DownloadStatus.DOWNLOADING
            else -> DownloadStatus.CONNECTING
        }

        val fullPath = item.fullPath.orEmpty()
        if (fullPath.isNotBlank()) pathToPrimaryId[fullPath] = id
        var finalDest = fullPath
        val interruptionName = item.interruption?.name.orEmpty()
        if (status == DownloadStatus.DOWNLOADING) {
            // Reset auto-retry counter once bytes are actively flowing again.
            autoRetryCounts.remove(id)
            autoRetryJobs.remove(id)?.cancel()
        }
        if (status == DownloadStatus.COMPLETED && fullPath.isNotBlank()) {
            val stagedName = stagedPaths.remove(fullPath)
            val ctx = appContext
            activeBrowserHandles.remove(id)
            autoRetryCounts.remove(id)
            autoRetryJobs.remove(id)?.cancel()
            if (stagedName != null && ctx != null && publishingIds.add(id)) {
                // Publish staged file into public MediaStore Downloads off the main thread
                // so media playback and UI stay 100% fluid even for large multi-hundred-MB files.
                val mime = item.mimeType
                CohraEngine.ioScope.launch {
                    try {
                        val published = moveStagedFileToPublicDownloads(ctx, File(fullPath), stagedName, mime)
                        if (published != null) {
                            pathToPrimaryId[published] = id
                            var updatedItem: ManagedDownload? = null
                            _downloads.update { list ->
                                list.map {
                                    if (it.id == id) {
                                        it.copy(destinationUri = published, status = DownloadStatus.COMPLETED)
                                            .also { next -> updatedItem = next }
                                    } else {
                                        it
                                    }
                                }
                            }
                            updatedItem?.let { DownloadNotificationHelper.notify(ctx, it, force = true) }
                        }
                    } finally {
                        publishingIds.remove(id)
                    }
                }
            } else if (stagedName == null && ctx != null) {
                MediaScannerConnection.scanFile(ctx, arrayOf(fullPath), null, null)
            }
        } else if (status == DownloadStatus.CANCELED) {
            stagedPaths.remove(fullPath)
            activeBrowserHandles.remove(id)
            autoRetryCounts.remove(id)
            autoRetryJobs.remove(id)?.cancel()
        }
        // Keep activeBrowserHandles and stagedPaths intact on FAILED so native Range-resume
        // and automatic backoff retries can continue from the partial file.

        val willAutoRetry = status == DownloadStatus.FAILED &&
            isTransientInterruption(interruptionName) &&
            (autoRetryCounts[id] ?: 0) < MAX_AUTO_RETRIES

        val nextAttempt = (autoRetryCounts[id] ?: 0) + 1
        val effectiveStatus = if (willAutoRetry) DownloadStatus.CONNECTING else status
        val effectiveError = when {
            willAutoRetry -> "Connection interrupted · retrying ($nextAttempt/$MAX_AUTO_RETRIES)..."
            status == DownloadStatus.FAILED -> interruptionName
                .takeIf { it.isNotBlank() }
                ?.replace('_', ' ')
                ?.lowercase(Locale.US)
                ?.replaceFirstChar { it.uppercase() }
                ?: "Download interrupted"
            else -> ""
        }

        val mapped = ManagedDownload(
            id = id,
            fileName = fileName,
            url = item.url.orEmpty(),
            sourceDomain = extractCleanHost(item.url.orEmpty()),
            mimeType = item.mimeType?.takeIf { it.isNotBlank() } ?: guessMimeType(fileName),
            totalBytes = item.totalBytes.coerceAtLeast(0L),
            downloadedBytes = item.receivedBytes.coerceAtLeast(0L),
            speedBytesPerSec = if (effectiveStatus == DownloadStatus.DOWNLOADING) item.currentSpeed.coerceAtLeast(0L) else 0L,
            etaSeconds = if (effectiveStatus == DownloadStatus.DOWNLOADING) {
                computeEta(item.receivedBytes, item.totalBytes, item.currentSpeed)
            } else {
                -1L
            },
            status = effectiveStatus,
            destinationUri = finalDest,
            errorMessage = effectiveError,
        )
        upsert(mapped, notify = true)
        if (willAutoRetry) {
            scheduleAutoRetry(id, nextAttempt)
        }
    }

    private fun isTransientInterruption(reason: String): Boolean {
        if (reason.isBlank()) return true
        val upper = reason.uppercase(Locale.US)
        if (upper.contains("USER_") || upper.contains("CANCEL") || upper.contains("DISK_FULL") ||
            upper.contains("ACCESS_DENIED") || upper.contains("BLOCKED") || upper.contains("FORBIDDEN")
        ) {
            return false
        }
        return true
    }

    private fun scheduleAutoRetry(id: String, attempt: Int) {
        autoRetryCounts[id] = attempt
        autoRetryJobs.remove(id)?.cancel()
        val delayMs = RETRY_DELAYS_MS[(attempt - 1).coerceIn(0, RETRY_DELAYS_MS.lastIndex)]
        autoRetryJobs[id] = CohraEngine.ioScope.launch {
            delay(delayMs)
            val current = _downloads.value.firstOrNull { it.id == id } ?: return@launch
            if (current.status == DownloadStatus.CANCELED ||
                current.status == DownloadStatus.COMPLETED ||
                current.status == DownloadStatus.PAUSED
            ) {
                return@launch
            }
            withContext(Dispatchers.Main) {
                performNativeResumeOrRestart(id, resetRetryCounter = false)
            }
        }
    }

    private fun upsertHistoricalProfileDownload(dl: CefriumProfile.Download) {
        val guid = dl.guid?.takeIf { it.isNotBlank() } ?: return
        val path = dl.path.orEmpty()
        if (path.isBlank()) return
        val rawName = File(path).name
        // Skip Chromium internal temp / partial / random hash filenames
        if (rawName.endsWith(".crdownload", ignoreCase = true) ||
            rawName.startsWith(".com.google.Chrome", ignoreCase = true) ||
            rawName.matches(Regex("^[0-9a-f]{32,}$", RegexOption.IGNORE_CASE))
        ) {
            return
        }
        val url = dl.url.orEmpty()
        val id = "p_$guid"
        if (_downloads.value.any { it.id == id || (it.destinationUri.isNotBlank() && it.destinationUri == path) }) {
            return
        }
        profileHandles[id] = dl
        displayNames[id] = rawName
        upsert(
            ManagedDownload(
                id = id,
                fileName = rawName,
                url = url,
                sourceDomain = extractCleanHost(url),
                mimeType = dl.mimeType?.takeIf { it.isNotBlank() } ?: guessMimeType(rawName),
                totalBytes = dl.totalBytes.coerceAtLeast(dl.receivedBytes.coerceAtLeast(0L)),
                downloadedBytes = dl.receivedBytes.coerceAtLeast(0L),
                speedBytesPerSec = 0L,
                etaSeconds = -1L,
                status = DownloadStatus.COMPLETED,
                destinationUri = path,
                createdAtMs = if (dl.startTime > 0L) dl.startTime else System.currentTimeMillis(),
            ),
            notify = false,
        )
    }

    private fun normalizeDlUrl(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw.trim().substringBefore('#').trimEnd('/')
    }

    fun rename(context: Context, id: String, rawNewName: String): Boolean {
        val item = _downloads.value.firstOrNull { it.id == id } ?: return false
        val cleaned = rawNewName.trim().replace(Regex("[/\\\\:*?\"<>|]"), "_")
        if (cleaned.isBlank()) return false
        val ext = item.fileName.substringAfterLast('.', "")
        val finalName = if (ext.isNotEmpty() && !cleaned.contains('.')) "$cleaned.$ext" else cleaned

        var updatedDest = item.destinationUri
        if (item.destinationUri.startsWith("content://")) {
            val ok = runCatching {
                val uri = Uri.parse(item.destinationUri)
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, finalName)
                }
                context.contentResolver.update(uri, values, null, null) > 0
            }.getOrDefault(false)
            if (!ok) return false
        } else if (item.destinationUri.isNotBlank()) {
            val src = File(item.destinationUri)
            if (src.exists()) {
                val dst = File(src.parentFile ?: return false, finalName)
                if (!dst.exists() && src.renameTo(dst)) {
                    updatedDest = dst.absolutePath
                    pathToPrimaryId[updatedDest] = id
                    MediaScannerConnection.scanFile(context, arrayOf(updatedDest), null, null)
                } else {
                    return false
                }
            }
        }
        displayNames[id] = finalName
        _downloads.update { list ->
            list.map { if (it.id == id) it.copy(fileName = finalName, destinationUri = updatedDest) else it }
        }
        return true
    }

    fun startDownload(browser: CefriumBrowser, url: String) {
        if (url.isBlank()) return
        runCatching { browser.startDownload(url) }
    }

    fun pause(id: String) {
        autoRetryJobs.remove(id)?.cancel()
        activeBrowserHandles[id]?.let { (ref, nativeId) ->
            ref.get()?.let { b -> runCatching { b.pauseDownload(nativeId) } }
        }
        profileHandles[id]?.let { dl -> runCatching { dl.pause() } }
        updateStatus(id, DownloadStatus.PAUSED)
    }

    fun resume(id: String) {
        performNativeResumeOrRestart(id, resetRetryCounter = true)
    }

    fun retry(id: String) {
        performNativeResumeOrRestart(id, resetRetryCounter = true)
    }

    private fun performNativeResumeOrRestart(id: String, resetRetryCounter: Boolean) {
        autoRetryJobs.remove(id)?.cancel()
        if (resetRetryCounter) autoRetryCounts.remove(id)

        var resumedNatively = false
        activeBrowserHandles[id]?.let { (ref, nativeId) ->
            val b = ref.get()
            if (b != null) {
                resumedNatively = runCatching { b.resumeDownload(nativeId); true }.getOrDefault(false)
            }
        }
        if (!resumedNatively) {
            profileHandles[id]?.let { dl ->
                resumedNatively = runCatching { dl.resume(); true }.getOrDefault(false)
            }
        }
        if (resumedNatively) {
            updateStatus(id, DownloadStatus.CONNECTING)
            return
        }

        // Native handle was released (e.g. tab closed or app restarted): restart cleanly from URL.
        val item = _downloads.value.firstOrNull { it.id == id } ?: return
        val activeBrowser = CohraEngine.activeSession?.get()?.browser
        if (activeBrowser != null && item.url.startsWith("http", ignoreCase = true)) {
            remove(id)
            runCatching { activeBrowser.startDownload(item.url) }
        } else {
            updateStatus(id, DownloadStatus.FAILED)
        }
    }

    fun cancel(id: String) {
        autoRetryJobs.remove(id)?.cancel()
        autoRetryCounts.remove(id)
        activeBrowserHandles[id]?.let { (ref, nativeId) ->
            ref.get()?.let { b -> runCatching { b.cancelDownload(nativeId) } }
        }
        profileHandles[id]?.let { dl -> runCatching { dl.cancel() } }
        updateStatus(id, DownloadStatus.CANCELED)
    }

    fun remove(id: String) {
        autoRetryJobs.remove(id)?.cancel()
        autoRetryCounts.remove(id)
        profileHandles.remove(id)?.let { dl -> runCatching { dl.remove() } }
        activeBrowserHandles.remove(id)
        displayNames.remove(id)
        guidToPrimaryId.entries.removeAll { it.value == id }
        pathToPrimaryId.entries.removeAll { it.value == id }
        urlToPrimaryId.entries.removeAll { it.value == id }
        appContext?.let { DownloadNotificationHelper.cancel(it, id) }
        _downloads.update { list -> list.filterNot { it.id == id } }
        syncForegroundService()
    }

    fun clearFinished() {
        val toRemove = _downloads.value.filterNot { it.isActive || it.status == DownloadStatus.PAUSED }
        toRemove.forEach { item ->
            profileHandles.remove(item.id)?.let { dl -> runCatching { dl.remove() } }
            activeBrowserHandles.remove(item.id)
            displayNames.remove(item.id)
        }
        _downloads.update { list -> list.filter { it.isActive || it.status == DownloadStatus.PAUSED } }
    }

    fun openFile(context: Context, item: ManagedDownload): Boolean {
        if (item.destinationUri.isBlank()) return false
        val uri = resolveShareableUri(context, item.destinationUri) ?: return false
        val isApk = item.fileName.endsWith(".apk", ignoreCase = true) ||
            item.mimeType.equals("application/vnd.android.package-archive", ignoreCase = true)
        if (isApk && !context.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching {
                context.startActivity(permIntent)
                Toast.makeText(context, "Allow installing unknown apps to open this APK", Toast.LENGTH_LONG).show()
            }
            return true
        }
        val resolvedMime = if (isApk) {
            "application/vnd.android.package-archive"
        } else {
            item.mimeType.ifBlank { guessMimeType(item.fileName) }
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, resolvedMime)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return runCatching { context.startActivity(intent); true }.getOrDefault(false)
    }

    fun shareFile(context: Context, item: ManagedDownload): Boolean {
        if (item.destinationUri.isBlank()) return false
        val uri = resolveShareableUri(context, item.destinationUri) ?: return false
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = item.mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Share file").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(chooser); true }.getOrDefault(false)
    }

    private fun resolveShareableUri(context: Context, raw: String): Uri? = runCatching {
        if (raw.startsWith("content://")) {
            Uri.parse(raw)
        } else {
            val file = File(raw)
            if (!file.exists()) return null
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }
    }.getOrNull()

    private fun moveStagedFileToPublicDownloads(
        context: Context,
        stagedFile: File,
        displayName: String,
        mimeHint: String?,
    ): String? {
        if (!stagedFile.exists()) return null
        val mime = mimeHint?.takeIf { it.isNotBlank() } ?: guessMimeType(displayName)
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, displayName)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
        return runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                stagedFile.inputStream().use { input -> input.copyTo(out) }
            } ?: error("Failed to open MediaStore output stream")
            resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            stagedFile.delete()
            uri.toString()
        }.onFailure {
            runCatching { resolver.delete(uri, null, null) }
            stagedFile.delete()
        }.getOrNull()
    }

    private fun upsert(item: ManagedDownload, notify: Boolean = false) {
        _downloads.update { list ->
            val idx = list.indexOfFirst { it.id == item.id }
            if (idx >= 0) {
                list.toMutableList().apply { this[idx] = item }
            } else {
                listOf(item) + list
            }
        }
        if (notify) {
            appContext?.let { DownloadNotificationHelper.notify(it, item) }
        }
        syncForegroundService()
    }

    private fun updateStatus(id: String, status: DownloadStatus) {
        var updated: ManagedDownload? = null
        _downloads.update { list ->
            list.map {
                if (it.id == id) {
                    it.copy(
                        status = status,
                        speedBytesPerSec = if (status == DownloadStatus.DOWNLOADING) it.speedBytesPerSec else 0L,
                        etaSeconds = if (status == DownloadStatus.DOWNLOADING) it.etaSeconds else -1L,
                    ).also { next -> updated = next }
                } else {
                    it
                }
            }
        }
        updated?.let { item ->
            appContext?.let { DownloadNotificationHelper.notify(it, item, force = true) }
        }
        syncForegroundService()
    }

    private fun syncForegroundService() {
        val ctx = appContext ?: return
        val hasActive = _downloads.value.any { it.isActive }
        CohraDownloadForegroundService.sync(ctx, hasActive)
    }

    private fun keyFor(nativeId: Int, url: String?): String = "b_$nativeId"

    private fun computeEta(received: Long, total: Long, speed: Long): Long {
        if (total <= 0L || speed <= 0L || received >= total) return -1L
        return ((total - received) / speed).coerceAtLeast(0L)
    }

    private fun guessFileNameFromUrl(url: String): String {
        val clean = url.substringBefore('?').substringBefore('#')
        val last = clean.substringAfterLast('/').trim()
        return if (last.isNotBlank() && last.length <= 160) {
            runCatching { URLDecoder.decode(last, "UTF-8") }.getOrDefault(last)
        } else {
            "download_${System.currentTimeMillis()}"
        }
    }

    private fun guessMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        return if (ext.isNotEmpty()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        } else {
            "application/octet-stream"
        }
    }
}

fun formatDownloadBytes(bytes: Long): String = when {
    bytes <= 0L -> "0 B"
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> "${(bytes / 1024L).coerceAtLeast(1L)} KB"
    bytes < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
    else -> String.format(Locale.US, "%.2f GB", bytes / (1024f * 1024f * 1024f))
}

fun formatDownloadSpeed(bytesPerSec: Long): String = when {
    bytesPerSec <= 0L -> "0 KB/s"
    bytesPerSec < 1024L * 1024L -> "${(bytesPerSec / 1024L).coerceAtLeast(1L)} KB/s"
    else -> String.format(Locale.US, "%.2f MB/s", bytesPerSec / (1024f * 1024f))
}

fun formatDownloadEta(seconds: Long): String = when {
    seconds < 0L -> ""
    seconds < 60L -> "${seconds}s left"
    seconds < 3600L -> "${seconds / 60L}m ${seconds % 60L}s left"
    else -> "${seconds / 3600L}h ${(seconds % 3600L) / 60L}m left"
}
