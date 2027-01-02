package com.cohra.browser.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

enum class EngineSuggestionProvider(val endpointPrefix: String) {
    GOOGLE("https://suggestqueries.google.com/complete/search?client=firefox&q="),
    DUCKDUCKGO("https://duckduckgo.com/ac/?q="),
    BRAVE("https://search.brave.com/api/suggest?q="),
}

/**
 * Fetches live autocomplete suggestions strictly from the selected search engine
 * using HttpURLConnection on Dispatchers.IO. Gracefully returns empty list if offline.
 */
suspend fun fetchLiveSuggestions(
    query: String,
    provider: EngineSuggestionProvider,
): List<String> = withContext(Dispatchers.IO) {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return@withContext emptyList()
    val encoded = encodeQueryParam(trimmed)
    val urlStr = when (provider) {
        EngineSuggestionProvider.GOOGLE -> "${provider.endpointPrefix}$encoded"
        EngineSuggestionProvider.DUCKDUCKGO -> "${provider.endpointPrefix}$encoded&type=list"
        EngineSuggestionProvider.BRAVE -> "${provider.endpointPrefix}$encoded"
    }
    var conn: HttpURLConnection? = null
    runCatching {
        conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 2800
            readTimeout = 2800
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) CohraBrowse/1.0")
            setRequestProperty("Accept", "application/json")
        }
        val code = conn.responseCode
        if (code !in 200..299) return@runCatching emptyList()
        val body = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
        parseOpenSearchSuggestions(body)
    }.getOrDefault(emptyList()).also {
        conn?.disconnect()
    }
}

private fun parseOpenSearchSuggestions(jsonBody: String): List<String> {
    val root = JSONArray(jsonBody)
    if (root.length() < 2) return emptyList()
    val arr = root.optJSONArray(1) ?: return emptyList()
    val out = ArrayList<String>(minOf(arr.length(), 6))
    for (i in 0 until minOf(arr.length(), 6)) {
        val item = arr.optString(i).trim()
        if (item.isNotEmpty()) out.add(item)
    }
    return out
}

/**
 * Two-tier (RAM LRU + disk PNG) favicon cache so Speed Dial shortcuts and tabs render
 * instantly across restarts without re-fetching icons from the network.
 */
object FaviconCache {
    private const val MAX_BYTES = 4 * 1024 * 1024 // 4 MB RAM LRU
    private const val DISK_DIR_NAME = "favicons"

    @Volatile
    private var diskDir: File? = null

    private val cache = object : LruCache<String, Bitmap>(MAX_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount.coerceAtLeast(1)
    }
    private val inFlight = ConcurrentHashMap.newKeySet<String>()
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    /**
     * Zero-I/O initialization storing only the cache directory path.
     * Directory creation and file reads/writes happen strictly on [Dispatchers.IO].
     */
    fun init(context: Context) {
        if (diskDir != null) return
        diskDir = File(context.applicationContext.cacheDir, DISK_DIR_NAME)
    }

    /** Fast synchronous RAM lookup (zero disk I/O on UI thread). */
    fun get(domain: String): Bitmap? {
        val clean = extractCleanHost(domain).lowercase()
        if (clean.isEmpty()) return null
        val bmp = synchronized(cache) { cache.get(clean) }
        return bmp?.takeIf { !it.isRecycled }
    }

    /** Inserts into RAM LRU and persists PNG to disk asynchronously. */
    fun put(domain: String, bitmap: Bitmap) {
        val clean = extractCleanHost(domain).lowercase()
        if (clean.isEmpty() || bitmap.isRecycled) return
        synchronized(cache) { cache.put(clean, bitmap) }
        _version.update { it + 1 }
        CohraEngine.ioScope.launch {
            saveToDisk(clean, bitmap)
        }
    }

    /** Preloads saved favicons (e.g. Speed Dial domains) from disk into RAM off the main thread. */
    fun warmUpDomains(domains: Collection<String>) {
        if (domains.isEmpty()) return
        CohraEngine.ioScope.launch {
            var loadedAny = false
            domains.forEach { raw ->
                val clean = extractCleanHost(raw).lowercase()
                if (clean.isEmpty() || get(clean) != null) return@forEach
                val bmp = readFromDisk(clean)
                if (bmp != null) {
                    synchronized(cache) { cache.put(clean, bmp) }
                    loadedAny = true
                }
            }
            if (loadedAny) {
                _version.update { it + 1 }
            }
        }
    }

    fun trim() {
        synchronized(cache) { cache.trimToSize(MAX_BYTES / 4) }
    }

    fun clearAll() {
        synchronized(cache) { cache.evictAll() }
        _version.update { it + 1 }
        CohraEngine.ioScope.launch {
            runCatching {
                diskDir?.listFiles()?.forEach { it.delete() }
            }
        }
    }

    /**
     * Lookup order: RAM LRU → persistent disk PNG cache → S2 network fallback (saved to disk).
     * Never hits the network if the icon is already cached on disk.
     */
    suspend fun fetchIfMissing(domain: String): Bitmap? {
        val clean = extractCleanHost(domain).lowercase()
        if (clean.isEmpty() || !clean.contains(".")) return null
        get(clean)?.let { return it }
        if (!inFlight.add(clean)) return null
        return try {
            withContext(Dispatchers.IO) {
                // 1. Check disk cache first (instant across app restarts).
                readFromDisk(clean)?.let { cachedBmp ->
                    synchronized(cache) { cache.put(clean, cachedBmp) }
                    _version.update { it + 1 }
                    return@withContext cachedBmp
                }

                // 2. Fetch high-res 96px icon only when absent from both RAM and disk.
                var conn: HttpURLConnection? = null
                runCatching {
                    val url = URL("https://www.google.com/s2/favicons?domain=$clean&sz=96")
                    conn = (url.openConnection() as HttpURLConnection).apply {
                        connectTimeout = 3000
                        readTimeout = 3000
                    }
                    if (conn.responseCode in 200..299) {
                        val bmp = conn.inputStream.use { BitmapFactory.decodeStream(it) }
                        if (bmp != null) {
                            synchronized(cache) { cache.put(clean, bmp) }
                            saveToDisk(clean, bmp)
                            _version.update { it + 1 }
                            bmp
                        } else null
                    } else null
                }.getOrNull().also {
                    conn?.disconnect()
                }
            }
        } finally {
            inFlight.remove(clean)
        }
    }

    private fun fileFor(cleanHost: String): File? {
        val dir = diskDir ?: return null
        val digest = MessageDigest.getInstance("SHA-256").digest(cleanHost.toByteArray())
        val hex = buildString(16) {
            for (i in 0 until 8) {
                append(((digest[i].toInt() and 0xFF) or 0x100).toString(16).substring(1))
            }
        }
        return File(dir, "$hex.png")
    }

    private fun readFromDisk(cleanHost: String): Bitmap? {
        val f = fileFor(cleanHost) ?: return null
        if (!f.isFile || f.length() == 0L) return null
        return runCatching { BitmapFactory.decodeFile(f.absolutePath) }.getOrNull()
    }

    /** Releases favicon bitmaps under memory pressure (keeps half warm on non-critical trims). */
    fun trimMemory(isCritical: Boolean) {
        synchronized(cache) {
            if (isCritical) {
                cache.evictAll()
            } else {
                cache.trimToSize(MAX_BYTES / 2)
            }
        }
    }

    private fun saveToDisk(cleanHost: String, bitmap: Bitmap) {
        if (bitmap.isRecycled) return
        val dir = diskDir ?: return
        val f = fileFor(cleanHost) ?: return
        runCatching {
            if (!dir.exists()) dir.mkdirs()
            val tmp = File(dir, "${f.name}.tmp")
            FileOutputStream(tmp).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            if (!tmp.renameTo(f)) {
                tmp.copyTo(f, overwrite = true)
                tmp.delete()
            }
        }
    }
}
