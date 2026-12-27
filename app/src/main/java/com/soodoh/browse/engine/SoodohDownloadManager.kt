package com.soodoh.browse.engine

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.coroutines.coroutineContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

enum class DownloadStatus {
    CONNECTING,
    DOWNLOADING,
    MERGING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELED,
}

data class ManagedDownload(
    val id: String,
    val fileName: String,
    val url: String,
    val sourceDomain: String,
    val mimeType: String = "application/octet-stream",
    val referer: String = "",
    val userAgent: String = "",
    val cookieHeader: String = "",
    val totalBytes: Long = 0L,
    val downloadedBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long = -1L,
    val status: DownloadStatus = DownloadStatus.CONNECTING,
    val activeThreads: Int = 0,
    val maxThreads: Int = 4,
    val supportsRange: Boolean = false,
    val destinationUri: String = "",
    val errorMessage: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
) {
    val progress: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f

    val isActive: Boolean
        get() = status == DownloadStatus.CONNECTING ||
            status == DownloadStatus.DOWNLOADING ||
            status == DownloadStatus.MERGING
}

/**
 * Multi-threaded HTTP range download manager with pause, resume, retry, cancel,
 * live speed/ETA smoothing, connection count control, and MediaStore.Downloads output.
 */
object SoodohDownloadManager {
    private const val PREFS_NAME = "soodoh_downloads_prefs"
    private const val KEY_THREADS = "download_thread_count"
    private const val KEY_ITEMS_JSON = "download_items_json"
    private const val MIN_RANGE_SPLIT_BYTES = 512L * 1024L
    private const val CHUNK_BUFFER_SIZE = 32 * 1024
    private const val PROGRESS_EMIT_INTERVAL_MS = 180L
    private const val DEFAULT_THREADS = 4

    val ALLOWED_THREAD_COUNTS = listOf(1, 2, 4, 8)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = ConcurrentHashMap<String, Job>()
    private val pauseFlags = ConcurrentHashMap<String, AtomicBoolean>()
    private val cancelFlags = ConcurrentHashMap<String, AtomicBoolean>()
    private val initialized = AtomicBoolean(false)

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var prefs: SharedPreferences? = null

    private val _downloads = MutableStateFlow<List<ManagedDownload>>(emptyList())
    val downloads: StateFlow<List<ManagedDownload>> = _downloads.asStateFlow()

    private val _defaultThreads = MutableStateFlow(DEFAULT_THREADS)
    val defaultThreads: StateFlow<Int> = _defaultThreads.asStateFlow()

    /** Optional UI listener notified on start, throttled progress, completion, or failure. */
    @Volatile
    var onBannerEvent: ((ManagedDownload) -> Unit)? = null

    fun init(context: Context) {
        if (!initialized.compareAndSet(false, true)) return
        val ctx = context.applicationContext
        appContext = ctx
        val sp = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sp
        val threads = sp.getInt(KEY_THREADS, DEFAULT_THREADS)
        _defaultThreads.value = if (threads in ALLOWED_THREAD_COUNTS) threads else DEFAULT_THREADS

        val restored = loadItems(sp).map { item ->
            if (item.isActive) {
                item.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L, etaSeconds = -1L, activeThreads = 0)
            } else {
                item
            }
        }
        _downloads.value = restored
    }

    fun setDefaultThreads(count: Int) {
        val safe = if (count in ALLOWED_THREAD_COUNTS) count else DEFAULT_THREADS
        _defaultThreads.value = safe
        prefs?.edit()?.putInt(KEY_THREADS, safe)?.apply()
    }

    fun enqueue(
        url: String,
        suggestedName: String? = null,
        mimeType: String? = null,
        totalBytesHint: Long = 0L,
        referer: String = "",
        userAgent: String = "",
        cookieHeader: String = "",
        threadCount: Int = _defaultThreads.value,
    ): ManagedDownload {
        val cleanUrl = url.trim()
        val id = UUID.randomUUID().toString()
        val safeName = sanitizeFileName(
            suggestedName?.takeIf { it.isNotBlank() } ?: guessFileNameFromUrl(cleanUrl),
        )
        val threads = if (threadCount in ALLOWED_THREAD_COUNTS) threadCount else _defaultThreads.value
        val resolvedMime = mimeType?.takeIf { it.isNotBlank() } ?: guessMimeType(safeName)

        val item = ManagedDownload(
            id = id,
            fileName = safeName,
            url = cleanUrl,
            sourceDomain = extractCleanHost(cleanUrl),
            mimeType = resolvedMime,
            referer = referer,
            userAgent = userAgent,
            cookieHeader = cookieHeader,
            totalBytes = totalBytesHint.coerceAtLeast(0L),
            maxThreads = threads,
            status = DownloadStatus.CONNECTING,
        )

        _downloads.update { listOf(item) + it }
        persistNow()
        onBannerEvent?.invoke(item)
        startWorker(id)
        return item
    }

    fun pause(id: String) {
        pauseFlags[id]?.set(true)
        jobs[id]?.cancel()
        updateItem(id) {
            if (it.isActive) {
                it.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L, etaSeconds = -1L, activeThreads = 0)
            } else {
                it
            }
        }
        persistNow()
    }

    fun resume(id: String) {
        val item = _downloads.value.firstOrNull { it.id == id } ?: return
        if (item.status == DownloadStatus.COMPLETED || item.isActive) return
        updateItem(id) {
            it.copy(
                status = DownloadStatus.CONNECTING,
                errorMessage = "",
                speedBytesPerSec = 0L,
                etaSeconds = -1L,
            )
        }
        persistNow()
        startWorker(id)
    }

    fun retry(id: String) {
        val item = _downloads.value.firstOrNull { it.id == id } ?: return
        cleanChunks(item.id)
        updateItem(id) {
            it.copy(
                downloadedBytes = 0L,
                speedBytesPerSec = 0L,
                etaSeconds = -1L,
                activeThreads = 0,
                status = DownloadStatus.CONNECTING,
                errorMessage = "",
            )
        }
        persistNow()
        startWorker(id)
    }

    fun cancel(id: String) {
        cancelFlags[id]?.set(true)
        jobs[id]?.cancel()
        cleanChunks(id)
        updateItem(id) {
            it.copy(
                status = DownloadStatus.CANCELED,
                speedBytesPerSec = 0L,
                etaSeconds = -1L,
                activeThreads = 0,
            )
        }
        persistNow()
    }

    fun remove(id: String) {
        cancelFlags[id]?.set(true)
        jobs.remove(id)?.cancel()
        cleanChunks(id)
        _downloads.update { list -> list.filterNot { it.id == id } }
        persistNow()
    }

    fun clearFinished() {
        val keep = _downloads.value.filter { it.isActive || it.status == DownloadStatus.PAUSED }
        val removedIds = _downloads.value.filterNot { it.isActive || it.status == DownloadStatus.PAUSED }.map { it.id }
        removedIds.forEach { cleanChunks(it) }
        _downloads.value = keep
        persistNow()
    }

    fun openFile(context: Context, item: ManagedDownload): Boolean {
        if (item.destinationUri.isBlank()) return false
        val uri = resolveShareableUri(context, item.destinationUri) ?: return false
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, item.mimeType.ifBlank { "*/*" })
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

    private fun chunkDir(id: String): File? {
        val ctx = appContext ?: return null
        return File(ctx.cacheDir, "dl_chunks/$id").apply { mkdirs() }
    }

    private fun cleanChunks(id: String) {
        val ctx = appContext ?: return
        runCatching { File(ctx.cacheDir, "dl_chunks/$id").deleteRecursively() }
    }

    private fun startWorker(id: String) {
        jobs.remove(id)?.cancel()
        val pauseFlag = AtomicBoolean(false)
        val cancelFlag = AtomicBoolean(false)
        pauseFlags[id] = pauseFlag
        cancelFlags[id] = cancelFlag

        val job = scope.launch {
            try {
                runDownload(id, pauseFlag, cancelFlag)
            } catch (_: CancellationException) {
                if (cancelFlag.get()) {
                    cleanChunks(id)
                    updateItem(id) {
                        it.copy(status = DownloadStatus.CANCELED, speedBytesPerSec = 0L, etaSeconds = -1L, activeThreads = 0)
                    }
                } else if (pauseFlag.get()) {
                    updateItem(id) {
                        it.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L, etaSeconds = -1L, activeThreads = 0)
                    }
                }
                persistNow()
            } catch (t: Throwable) {
                if (!pauseFlag.get() && !cancelFlag.get()) {
                    updateItem(id) {
                        it.copy(
                            status = DownloadStatus.FAILED,
                            errorMessage = t.message?.take(80)?.ifBlank { "Download error" } ?: "Download error",
                            speedBytesPerSec = 0L,
                            etaSeconds = -1L,
                            activeThreads = 0,
                        )
                    }
                    _downloads.value.firstOrNull { it.id == id }?.let { onBannerEvent?.invoke(it) }
                    persistNow()
                }
            } finally {
                jobs.remove(id)
                pauseFlags.remove(id)
                cancelFlags.remove(id)
            }
        }
        jobs[id] = job
    }

    private data class ProbeResult(
        val finalUrl: String,
        val totalBytes: Long,
        val supportsRange: Boolean,
        val contentType: String?,
        val contentDispositionName: String?,
    )

    private fun openConfiguredConnection(
        rawUrl: String,
        referer: String,
        userAgent: String,
        cookieHeader: String,
        method: String = "GET",
        rangeHeader: String? = null,
    ): HttpURLConnection {
        val conn = (URL(rawUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 12_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            setRequestProperty("Accept-Encoding", "identity")
            if (userAgent.isNotBlank()) {
                setRequestProperty("User-Agent", userAgent)
            } else {
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Mobile Safari/537.36")
            }
            if (referer.isNotBlank()) setRequestProperty("Referer", referer)
            if (cookieHeader.isNotBlank()) setRequestProperty("Cookie", cookieHeader)
            if (rangeHeader != null) setRequestProperty("Range", rangeHeader)
        }
        return conn
    }

    private fun probe(item: ManagedDownload): ProbeResult {
        val conn = openConfiguredConnection(
            rawUrl = item.url,
            referer = item.referer,
            userAgent = item.userAgent,
            cookieHeader = item.cookieHeader,
            method = "GET",
            rangeHeader = "bytes=0-0",
        )
        return try {
            val code = conn.responseCode
            val finalUrl = conn.url?.toString().orEmpty().ifBlank { item.url }
            val acceptRanges = conn.getHeaderField("Accept-Ranges").orEmpty()
            val contentRange = conn.getHeaderField("Content-Range").orEmpty()
            val disp = conn.getHeaderField("Content-Disposition").orEmpty()
            val cType = conn.contentType?.substringBefore(';')?.trim()

            val rangeTotal = if (code == HttpURLConnection.HTTP_PARTIAL && contentRange.contains('/')) {
                contentRange.substringAfter('/').trim().toLongOrNull() ?: -1L
            } else {
                -1L
            }
            val lengthTotal = conn.getHeaderFieldLong("Content-Length", -1L)
            val total = when {
                rangeTotal > 0L -> rangeTotal
                lengthTotal > 0L && code in 200..299 -> lengthTotal
                else -> item.totalBytes
            }
            val supportsRange = code == HttpURLConnection.HTTP_PARTIAL ||
                acceptRanges.equals("bytes", ignoreCase = true)

            ProbeResult(
                finalUrl = finalUrl,
                totalBytes = total.coerceAtLeast(0L),
                supportsRange = supportsRange && total >= MIN_RANGE_SPLIT_BYTES,
                contentType = cType?.takeIf { it.isNotBlank() },
                contentDispositionName = parseDispositionFileName(disp),
            )
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun runDownload(
        id: String,
        pauseFlag: AtomicBoolean,
        cancelFlag: AtomicBoolean,
    ) {
        val initial = _downloads.value.firstOrNull { it.id == id } ?: return
        val dir = chunkDir(id) ?: error("Cache unavailable")

        val metaFile = File(dir, "meta.json")
        val probed = if (metaFile.isFile && initial.downloadedBytes > 0L) {
            runCatching {
                val obj = JSONObject(metaFile.readText())
                ProbeResult(
                    finalUrl = obj.optString("finalUrl", initial.url),
                    totalBytes = obj.optLong("totalBytes", initial.totalBytes),
                    supportsRange = obj.optBoolean("supportsRange", initial.supportsRange),
                    contentType = obj.optString("contentType").takeIf { it.isNotBlank() },
                    contentDispositionName = null,
                )
            }.getOrNull() ?: probe(initial)
        } else {
            probe(initial)
        }

        val effectiveThreads = if (probed.supportsRange) initial.maxThreads.coerceIn(1, 8) else 1
        val finalName = sanitizeFileName(
            probed.contentDispositionName?.takeIf { it.isNotBlank() } ?: initial.fileName,
        )
        val mime = probed.contentType ?: initial.mimeType

        metaFile.writeText(
            JSONObject().apply {
                put("finalUrl", probed.finalUrl)
                put("totalBytes", probed.totalBytes)
                put("supportsRange", probed.supportsRange)
                put("contentType", mime)
                put("threads", effectiveThreads)
            }.toString(),
        )

        val currentItem = initial.copy(
            fileName = finalName,
            mimeType = mime,
            totalBytes = probed.totalBytes,
            supportsRange = probed.supportsRange,
            maxThreads = effectiveThreads,
            status = DownloadStatus.DOWNLOADING,
            activeThreads = 0,
        )
        updateItem(id) { currentItem }
        persistNow()

        val activeThreads = AtomicInteger(0)
        val downloadedTotal = AtomicLong(0L)
        val lastEmitMs = AtomicLong(0L)
        val lastSampleMs = AtomicLong(SystemClock.elapsedRealtime())
        val lastSampleBytes = AtomicLong(0L)
        val smoothedSpeed = AtomicLong(0L)

        fun emitProgress(force: Boolean = false) {
            val now = SystemClock.elapsedRealtime()
            val prevEmit = lastEmitMs.get()
            if (!force && now - prevEmit < PROGRESS_EMIT_INTERVAL_MS) return
            if (!force && !lastEmitMs.compareAndSet(prevEmit, now)) return
            if (force) lastEmitMs.set(now)

            val done = downloadedTotal.get()
            val dtMs = (now - lastSampleMs.get()).coerceAtLeast(1L)
            if (dtMs >= 200L || force) {
                val deltaBytes = (done - lastSampleBytes.get()).coerceAtLeast(0L)
                val inst = (deltaBytes * 1000L) / dtMs
                val prevSpeed = smoothedSpeed.get()
                val nextSpeed = if (prevSpeed <= 1L) inst else ((prevSpeed * 65L) + (inst * 35L)) / 100L
                smoothedSpeed.set(nextSpeed)
                lastSampleMs.set(now)
                lastSampleBytes.set(done)
            }
            val speed = smoothedSpeed.get().coerceAtLeast(0L)
            val remaining = (probed.totalBytes - done).coerceAtLeast(0L)
            val eta = if (probed.totalBytes > 0L && speed > 1024L) remaining / speed else -1L
            val updated = updateItemAndGet(id) {
                it.copy(
                    downloadedBytes = done,
                    speedBytesPerSec = speed,
                    etaSeconds = eta,
                    activeThreads = activeThreads.get(),
                    status = DownloadStatus.DOWNLOADING,
                )
            }
            if (updated != null && (force || now % 900L < PROGRESS_EMIT_INTERVAL_MS)) {
                onBannerEvent?.invoke(updated)
            }
        }

        val partFiles: List<File> = if (effectiveThreads > 1 && probed.totalBytes >= MIN_RANGE_SPLIT_BYTES) {
            val chunkSize = (probed.totalBytes + effectiveThreads - 1) / effectiveThreads
            val segments = (0 until effectiveThreads).mapNotNull { idx ->
                val start = idx * chunkSize
                if (start >= probed.totalBytes) return@mapNotNull null
                val end = minOf(start + chunkSize - 1, probed.totalBytes - 1)
                Triple(idx, start, end)
            }
            val preExisting = segments.sumOf { (idx, _, _) ->
                val f = File(dir, "part_$idx")
                if (f.exists()) f.length() else 0L
            }
            downloadedTotal.set(preExisting)
            lastSampleBytes.set(preExisting)

            coroutineScope {
                segments.map { (idx, segStart, segEnd) ->
                    async(Dispatchers.IO) {
                        val partFile = File(dir, "part_$idx")
                        val existing = if (partFile.exists()) partFile.length() else 0L
                        val expectedLen = segEnd - segStart + 1
                        if (existing >= expectedLen) return@async partFile

                        val rangeStart = segStart + existing
                        activeThreads.incrementAndGet()
                        emitProgress(force = true)
                        try {
                            val conn = openConfiguredConnection(
                                rawUrl = probed.finalUrl,
                                referer = initial.referer,
                                userAgent = initial.userAgent,
                                cookieHeader = initial.cookieHeader,
                                rangeHeader = "bytes=$rangeStart-$segEnd",
                            )
                            try {
                                val code = conn.responseCode
                                if (code != HttpURLConnection.HTTP_PARTIAL && code != HttpURLConnection.HTTP_OK) {
                                    error("HTTP $code")
                                }
                                val append = existing > 0L && code == HttpURLConnection.HTTP_PARTIAL
                                if (!append && existing > 0L) {
                                    downloadedTotal.addAndGet(-existing)
                                }
                                RandomAccessFile(partFile, "rw").use { raf ->
                                    if (append) raf.seek(existing) else raf.setLength(0L)
                                    BufferedInputStream(conn.inputStream, CHUNK_BUFFER_SIZE).use { input ->
                                        val buf = ByteArray(CHUNK_BUFFER_SIZE)
                                        while (coroutineContext.isActive && !pauseFlag.get() && !cancelFlag.get()) {
                                            val read = input.read(buf)
                                            if (read <= 0) break
                                            raf.write(buf, 0, read)
                                            downloadedTotal.addAndGet(read.toLong())
                                            emitProgress()
                                        }
                                    }
                                }
                            } finally {
                                conn.disconnect()
                            }
                        } finally {
                            activeThreads.decrementAndGet()
                        }
                        partFile
                    }
                }.awaitAll()
            }
        } else {
            val partFile = File(dir, "part_0")
            val existing = if (partFile.exists()) partFile.length() else 0L
            downloadedTotal.set(existing)
            lastSampleBytes.set(existing)
            activeThreads.incrementAndGet()
            emitProgress(force = true)
            try {
                val rangeHdr = if (existing > 0L && probed.supportsRange) "bytes=$existing-" else null
                val conn = openConfiguredConnection(
                    rawUrl = probed.finalUrl,
                    referer = initial.referer,
                    userAgent = initial.userAgent,
                    cookieHeader = initial.cookieHeader,
                    rangeHeader = rangeHdr,
                )
                try {
                    val code = conn.responseCode
                    if (code !in 200..299 && code != HttpURLConnection.HTTP_PARTIAL) {
                        error("HTTP $code")
                    }
                    val append = rangeHdr != null && code == HttpURLConnection.HTTP_PARTIAL
                    if (!append && existing > 0L) {
                        downloadedTotal.set(0L)
                    }
                    FileOutputStream(partFile, append).use { out ->
                        BufferedInputStream(conn.inputStream, CHUNK_BUFFER_SIZE).use { input ->
                            val buf = ByteArray(CHUNK_BUFFER_SIZE)
                            while (coroutineContext.isActive && !pauseFlag.get() && !cancelFlag.get()) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                out.write(buf, 0, read)
                                downloadedTotal.addAndGet(read.toLong())
                                emitProgress()
                            }
                        }
                    }
                } finally {
                    conn.disconnect()
                }
            } finally {
                activeThreads.decrementAndGet()
            }
            listOf(partFile)
        }

        if (pauseFlag.get()) {
            updateItem(id) {
                it.copy(
                    downloadedBytes = downloadedTotal.get(),
                    status = DownloadStatus.PAUSED,
                    speedBytesPerSec = 0L,
                    etaSeconds = -1L,
                    activeThreads = 0,
                )
            }
            persistNow()
            return
        }
        if (cancelFlag.get()) {
            cleanChunks(id)
            updateItem(id) {
                it.copy(status = DownloadStatus.CANCELED, speedBytesPerSec = 0L, etaSeconds = -1L, activeThreads = 0)
            }
            persistNow()
            return
        }

        // Merge chunks cleanly into public Downloads
        updateItem(id) {
            it.copy(
                downloadedBytes = downloadedTotal.get(),
                status = DownloadStatus.MERGING,
                activeThreads = 0,
                speedBytesPerSec = 0L,
                etaSeconds = 0L,
            )
        }
        val destUri = publishMergedFile(partFiles, finalName, mime) ?: error("Could not save to Downloads")
        cleanChunks(id)

        val finalBytes = if (probed.totalBytes > 0L) probed.totalBytes else downloadedTotal.get()
        val doneItem = updateItemAndGet(id) {
            it.copy(
                downloadedBytes = finalBytes,
                totalBytes = finalBytes,
                status = DownloadStatus.COMPLETED,
                destinationUri = destUri,
                activeThreads = 0,
                speedBytesPerSec = 0L,
                etaSeconds = 0L,
                errorMessage = "",
            )
        }
        persistNow()
        doneItem?.let { onBannerEvent?.invoke(it) }
    }

    private fun publishMergedFile(parts: List<File>, displayName: String, mime: String): String? {
        val ctx = appContext ?: return null
        val publicDownloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val directWritable = (publicDownloads.exists() || publicDownloads.mkdirs()) && publicDownloads.canWrite()

        if (directWritable) {
            val dest = uniqueFile(publicDownloads, displayName)
            return runCatching {
                FileOutputStream(dest).use { out ->
                    val buf = ByteArray(CHUNK_BUFFER_SIZE)
                    parts.forEach { part ->
                        if (!part.exists()) return@forEach
                        part.inputStream().buffered(CHUNK_BUFFER_SIZE).use { input ->
                            while (true) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                out.write(buf, 0, read)
                            }
                        }
                    }
                }
                MediaScannerConnection.scanFile(ctx, arrayOf(dest.absolutePath), arrayOf(mime), null)
                dest.absolutePath
            }.onFailure { dest.delete() }.getOrNull()
        }

        val resolver = ctx.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, displayName)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
        return runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                val buf = ByteArray(CHUNK_BUFFER_SIZE)
                parts.forEach { part ->
                    if (!part.exists()) return@forEach
                    part.inputStream().buffered(CHUNK_BUFFER_SIZE).use { input ->
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            out.write(buf, 0, read)
                        }
                    }
                }
            } ?: error("Failed to open output stream")
            resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            uri.toString()
        }.onFailure {
            runCatching { resolver.delete(uri, null, null) }
        }.getOrNull()
    }

    private fun updateItem(id: String, transform: (ManagedDownload) -> ManagedDownload) {
        _downloads.update { list -> list.map { if (it.id == id) transform(it) else it } }
    }

    private fun updateItemAndGet(id: String, transform: (ManagedDownload) -> ManagedDownload): ManagedDownload? {
        var result: ManagedDownload? = null
        _downloads.update { list ->
            list.map {
                if (it.id == id) {
                    val next = transform(it)
                    result = next
                    next
                } else {
                    it
                }
            }
        }
        return result
    }

    private fun persistNow() {
        val sp = prefs ?: return
        val arr = JSONArray()
        _downloads.value.take(60).forEach { d ->
            arr.put(
                JSONObject().apply {
                    put("id", d.id)
                    put("fileName", d.fileName)
                    put("url", d.url)
                    put("sourceDomain", d.sourceDomain)
                    put("mimeType", d.mimeType)
                    put("referer", d.referer)
                    put("totalBytes", d.totalBytes)
                    put("downloadedBytes", d.downloadedBytes)
                    put("status", d.status.name)
                    put("maxThreads", d.maxThreads)
                    put("supportsRange", d.supportsRange)
                    put("destinationUri", d.destinationUri)
                    put("errorMessage", d.errorMessage)
                    put("createdAtMs", d.createdAtMs)
                },
            )
        }
        sp.edit().putString(KEY_ITEMS_JSON, arr.toString()).apply()
    }

    private fun loadItems(sp: SharedPreferences): List<ManagedDownload> {
        val raw = sp.getString(KEY_ITEMS_JSON, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val status = runCatching {
                        DownloadStatus.valueOf(o.optString("status", DownloadStatus.COMPLETED.name))
                    }.getOrDefault(DownloadStatus.COMPLETED)
                    add(
                        ManagedDownload(
                            id = o.optString("id", UUID.randomUUID().toString()),
                            fileName = o.optString("fileName", "download"),
                            url = o.optString("url"),
                            sourceDomain = o.optString("sourceDomain"),
                            mimeType = o.optString("mimeType", "application/octet-stream"),
                            referer = o.optString("referer"),
                            totalBytes = o.optLong("totalBytes", 0L),
                            downloadedBytes = o.optLong("downloadedBytes", 0L),
                            status = status,
                            maxThreads = o.optInt("maxThreads", DEFAULT_THREADS).coerceIn(1, 8),
                            supportsRange = o.optBoolean("supportsRange", false),
                            destinationUri = o.optString("destinationUri"),
                            errorMessage = o.optString("errorMessage"),
                            createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun parseDispositionFileName(header: String): String? {
        if (header.isBlank()) return null
        val utf8Match = Regex("filename\\*=UTF-8''([^;]+)", RegexOption.IGNORE_CASE).find(header)
        if (utf8Match != null) {
            return runCatching { URLDecoder.decode(utf8Match.groupValues[1].trim(), "UTF-8") }.getOrNull()
        }
        val plainMatch = Regex("filename=\"?([^\";]+)\"?", RegexOption.IGNORE_CASE).find(header)
        return plainMatch?.groupValues?.get(1)?.trim()
    }

    private fun guessFileNameFromUrl(url: String): String {
        val clean = url.substringBefore('?').substringBefore('#')
        val last = clean.substringAfterLast('/').trim()
        return if (last.isNotBlank() && last.length <= 120) {
            runCatching { URLDecoder.decode(last, "UTF-8") }.getOrDefault(last)
        } else {
            "download_${System.currentTimeMillis()}"
        }
    }

    private fun guessMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return if (ext.isNotEmpty()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        } else {
            "application/octet-stream"
        }
    }

    private fun sanitizeFileName(raw: String): String =
        raw.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifEmpty { "download_${System.currentTimeMillis()}" }

    private fun uniqueFile(dir: File, fileName: String): File {
        var candidate = File(dir, fileName)
        if (!candidate.exists()) return candidate
        val base = fileName.substringBeforeLast('.', fileName)
        val ext = fileName.substringAfterLast('.', "")
        var idx = 1
        while (candidate.exists()) {
            candidate = if (ext.isNotEmpty() && base != fileName) {
                File(dir, "$base ($idx).$ext")
            } else {
                File(dir, "$base ($idx)")
            }
            idx++
        }
        return candidate
    }
}

fun formatDownloadBytes(bytes: Long): String = when {
    bytes <= 0L -> "0 B"
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> "${(bytes / 1024L).coerceAtLeast(1L)} KB"
    bytes < 1024L * 1024L * 1024L -> String.format("%.1f MB", bytes / (1024f * 1024f))
    else -> String.format("%.2f GB", bytes / (1024f * 1024f * 1024f))
}

fun formatDownloadSpeed(bytesPerSec: Long): String = when {
    bytesPerSec <= 0L -> "0 KB/s"
    bytesPerSec < 1024L * 1024L -> "${(bytesPerSec / 1024L).coerceAtLeast(1L)} KB/s"
    else -> String.format("%.2f MB/s", bytesPerSec / (1024f * 1024f))
}

fun formatDownloadEta(seconds: Long): String = when {
    seconds < 0L -> ""
    seconds < 60L -> "${seconds}s left"
    seconds < 3600L -> "${seconds / 60L}m ${seconds % 60L}s left"
    else -> "${seconds / 3600L}h ${(seconds % 3600L) / 60L}m left"
}
