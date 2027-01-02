package com.cohra.browser.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.Immutable
import com.cefrium.Cefrium
import com.cefrium.CefriumProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipInputStream

@Immutable
data class ExtensionUiItem(
    val id: String,
    val name: String,
    val version: String,
    val path: String,
    val enabled: Boolean,
    val iconPath: String? = null,
    val popupUrl: String? = null,
    val optionsUrl: String? = null,
    val pinned: Boolean = false,
    val sourceCwsId: String? = null,
    val badgeText: String? = null,
)

/**
 * Manages Manifest V3 unpacked Chromium extensions via Cefrium 0.24.1's native
 * [CefriumProfile] extension APIs. Supports installing from `.zip`, `.crx` (CRX2/CRX3),
 * or unpacked directories with zip-slip path safety checks.
 */
object ExtensionsManager {
    private val _extensions = MutableStateFlow<List<ExtensionUiItem>>(emptyList())
    val extensions: StateFlow<List<ExtensionUiItem>> = _extensions.asStateFlow()

    private val _supported = MutableStateFlow(false)
    val supported: StateFlow<Boolean> = _supported.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val iconCache = ConcurrentHashMap<String, Bitmap>()

    /** Optional hook invoked when the user clicks the injected "Add to Cohra" button on CWS. */
    @Volatile
    var onOpenExtensionsUi: (() -> Unit)? = null

    private val rawExtIdRegex = Regex("^[a-p]{32}$")
    private val cwsUrlRegex = Regex(
        """https?://(?:chromewebstore\.google\.com|chrome\.google\.com/webstore)/detail/(?:[^/?#]+/)?([a-p]{32})""",
        RegexOption.IGNORE_CASE,
    )

    /** Extracts a 32-char Chrome Web Store extension ID from a CWS URL or raw ID string. */
    fun parseChromeWebStoreExtensionId(urlOrId: String): String? {
        val trimmed = urlOrId.trim()
        if (rawExtIdRegex.matches(trimmed.lowercase())) return trimmed.lowercase()
        val match = cwsUrlRegex.find(trimmed) ?: return null
        return match.groupValues.getOrNull(1)?.lowercase()
    }

    /**
     * Downloads an extension's official `.crx` directly from Google's public Chrome Web Store
     * update endpoint and installs it unpacked via Cefrium 0.24.1.
     */
    fun installFromChromeWebStore(
        context: Context,
        urlOrId: String,
        onComplete: (() -> Unit)? = null,
    ) {
        val extId = parseChromeWebStoreExtensionId(urlOrId)
        if (extId == null) {
            _statusMessage.value = "Paste a valid Chrome Web Store link or ID"
            onComplete?.invoke()
            return
        }
        if (_isBusy.value) {
            _statusMessage.value = "Another extension install is already in progress"
            onComplete?.invoke()
            return
        }
        val appCtx = context.applicationContext
        _isBusy.value = true
        _statusMessage.value = "Downloading extension from Web Store..."
        CohraEngine.ioScope.launch {
            val rawCrx = withContext(Dispatchers.IO) {
                downloadChromeWebStoreCrx(extId)
            }
            if (rawCrx == null || rawCrx.isEmpty()) {
                _isBusy.value = false
                _statusMessage.value = "Could not download extension (.crx)"
                withContext(Dispatchers.Main) { onComplete?.invoke() }
                return@launch
            }
            val unpackedDir = withContext(Dispatchers.IO) {
                extractExtensionBytes(appCtx, rawCrx)?.also { dir ->
                    runCatching { File(dir, ".cohra_cws_id").writeText(extId) }
                }
            }
            if (unpackedDir == null) {
                _isBusy.value = false
                _statusMessage.value = "Downloaded package had no manifest.json"
                withContext(Dispatchers.Main) { onComplete?.invoke() }
                return@launch
            }
            loadUnpackedAndReport(appCtx, unpackedDir, onComplete)
        }
    }

    fun removeByCwsId(context: Context, cwsId: String) {
        val target = _extensions.value.firstOrNull {
            it.sourceCwsId.equals(cwsId, ignoreCase = true) ||
                it.id.equals(cwsId, ignoreCase = true)
        } ?: return
        remove(context, target.id, target.path)
    }

    private fun downloadChromeWebStoreCrx(extId: String): ByteArray? {
        val crVersion = runCatching { Cefrium.getChromiumVersion() }.getOrNull().orEmpty()
        val detectedMajor = crVersion.substringBefore('.').toIntOrNull()?.takeIf { it in 100..250 } ?: 135
        // Try detected Chromium major first, then fall back to stable 136 if CWS returns 204/4xx for bleeding-edge versions.
        val candidateVersions = listOf(detectedMajor, 136).distinct()
        for (major in candidateVersions) {
            for (attempt in 0 until 2) {
                val bytes = runCatching {
                    var currentUrl =
                        "https://clients2.google.com/service/update2/crx?response=redirect&prodversion=$major.0.0.0&acceptformat=crx2,crx3&x=id%3D$extId%26uc"
                    var downloaded: ByteArray? = null
                    repeat(6) {
                        val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                            instanceFollowRedirects = false
                            connectTimeout = 15_000
                            readTimeout = 35_000
                            requestMethod = "GET"
                            setRequestProperty(
                                "User-Agent",
                                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$major.0.0.0 Safari/537.36",
                            )
                        }
                        try {
                            val code = conn.responseCode
                            if (code in 300..399) {
                                val loc = conn.getHeaderField("Location") ?: return@runCatching null
                                currentUrl = URL(URL(currentUrl), loc).toString()
                                return@repeat
                            }
                            if (code != HttpURLConnection.HTTP_OK) return@runCatching null
                            downloaded = conn.inputStream.use { it.readBytes() }.takeIf { it.size > 100 }
                            return@runCatching downloaded
                        } finally {
                            conn.disconnect()
                        }
                    }
                    downloaded
                }.getOrNull()
                if (bytes != null && bytes.size > 100) return bytes
                if (attempt == 0) runCatching { Thread.sleep(750L) }
            }
        }
        return null
    }

    fun refresh(context: Context? = null) {
        if (context != null && !Cefrium.isInitialized()) {
            CohraEngine.ensureInitialized(context.applicationContext)
        }
        if (!Cefrium.isInitialized()) return
        val ok = runCatching { CefriumProfile.areExtensionsSupported() }.getOrDefault(false)
        _supported.value = ok
        if (!ok) {
            _extensions.value = emptyList()
            return
        }
        runCatching {
            val list = CefriumProfile.getDefault().extensions.orEmpty()
            val pinnedIds = CohraPreferences.pinnedExtensionIds.value
            _extensions.value = list.map { ext ->
                val extId = ext.id.orEmpty()
                val extPath = ext.path.orEmpty()
                val meta = readManifestMeta(extId, extPath)
                ExtensionUiItem(
                    id = extId,
                    name = ext.name?.takeIf { it.isNotBlank() } ?: extId,
                    version = ext.version.orEmpty(),
                    path = extPath,
                    enabled = ext.isEnabled,
                    iconPath = meta.iconPath,
                    popupUrl = meta.popupUrl,
                    optionsUrl = meta.optionsUrl,
                    pinned = extId in pinnedIds,
                    sourceCwsId = meta.sourceCwsId,
                )
            }
        }
    }

    fun isInstalled(idOrName: String): Boolean {
        val needle = idOrName.lowercase()
        return _extensions.value.any {
            it.id.equals(needle, ignoreCase = true) ||
                it.sourceCwsId.equals(needle, ignoreCase = true) ||
                it.path.contains(needle, ignoreCase = true)
        }
    }

    fun trimMemory() {
        iconCache.clear()
    }

    fun loadIconBitmap(path: String?): Bitmap? {
        if (path.isNullOrBlank()) return null
        iconCache[path]?.let { if (!it.isRecycled) return it }
        return runCatching {
            val f = File(path)
            if (!f.isFile) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, bounds)
            var sample = 1
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxDim / sample > 160) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeFile(f.absolutePath, opts)?.also { bmp ->
                iconCache[path] = bmp
            }
        }.getOrNull()
    }

    fun togglePinned(context: Context, id: String) {
        CohraPreferences.toggleExtensionPinned(context, id)
        refresh()
    }

    private data class ExtensionManifestMeta(
        val iconPath: String? = null,
        val popupUrl: String? = null,
        val optionsUrl: String? = null,
        val sourceCwsId: String? = null,
    )

    private fun readManifestMeta(extId: String, extPath: String): ExtensionManifestMeta {
        if (extPath.isBlank()) return ExtensionManifestMeta()
        val manifestFile = File(extPath, "manifest.json")
        if (!manifestFile.isFile) return ExtensionManifestMeta()
        val cwsMarker = File(extPath, ".cohra_cws_id")
        val sourceCwsId = runCatching { if (cwsMarker.isFile) cwsMarker.readText().trim().takeIf { it.isNotBlank() } else null }.getOrNull()
        return runCatching {
            val root = JSONObject(manifestFile.readText(Charsets.UTF_8))

            // 1. Largest available icon file from manifest "icons" (or action.default_icon).
            val iconCandidates = mutableListOf<Pair<Int, String>>()
            root.optJSONObject("icons")?.let { icons ->
                val keys = icons.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val size = k.toIntOrNull() ?: 0
                    val rel = icons.optString(k, "").trimStart('/')
                    if (rel.isNotBlank()) iconCandidates.add(size to rel)
                }
            }
            if (iconCandidates.isEmpty()) {
                val actionObj = root.optJSONObject("action") ?: root.optJSONObject("browser_action")
                when (val di = actionObj?.opt("default_icon")) {
                    is String -> if (di.isNotBlank()) iconCandidates.add(64 to di.trimStart('/'))
                    is JSONObject -> {
                        val keys = di.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            val size = k.toIntOrNull() ?: 0
                            val rel = di.optString(k, "").trimStart('/')
                            if (rel.isNotBlank()) iconCandidates.add(size to rel)
                        }
                    }
                }
            }
            val bestIconPath = iconCandidates
                .sortedByDescending { it.first }
                .map { File(extPath, it.second) }
                .firstOrNull { it.isFile }
                ?.absolutePath

            // 2. Popup & Options URLs using standard chrome-extension://<id>/ scheme.
            val base = if (extId.isNotBlank()) "chrome-extension://$extId/" else ""
            val popupRel = (root.optJSONObject("action")?.optString("default_popup", "")
                ?.takeIf { it.isNotBlank() }
                ?: root.optJSONObject("browser_action")?.optString("default_popup", "")
                    ?.takeIf { it.isNotBlank() }
                ?: root.optJSONObject("side_panel")?.optString("default_path", "")
                    ?.takeIf { it.isNotBlank() })
                ?.trimStart('/')
            val optionsRel = (root.optJSONObject("options_ui")?.optString("page", "")
                ?.takeIf { it.isNotBlank() }
                ?: root.optString("options_page", "").takeIf { it.isNotBlank() })
                ?.trimStart('/')

            ExtensionManifestMeta(
                iconPath = bestIconPath,
                popupUrl = if (base.isNotEmpty() && popupRel != null) "$base$popupRel" else null,
                optionsUrl = if (base.isNotEmpty() && optionsRel != null) "$base$optionsRel" else null,
                sourceCwsId = sourceCwsId,
            )
        }.getOrDefault(ExtensionManifestMeta())
    }

    fun setEnabled(id: String, enabled: Boolean) {
        if (!Cefrium.isInitialized() || id.isBlank()) return
        runCatching {
            CefriumProfile.getDefault().setExtensionEnabled(id, enabled)
        }
        refresh()
    }

    fun remove(context: Context, id: String, path: String) {
        if (!Cefrium.isInitialized() || id.isBlank()) return
        runCatching {
            CefriumProfile.getDefault().removeExtension(id)
        }
        CohraPreferences.unpinExtension(context, id)
        if (path.isNotBlank()) {
            CohraEngine.ioScope.launch {
                val appRoot = path.substringBeforeLast('/', "")
                val f = File(path)
                if (appRoot.contains("/extensions") && f.isDirectory) {
                    runCatching { f.deleteRecursively() }
                }
            }
        }
        _statusMessage.value = "Extension removed"
        refresh()
    }

    fun clearStatus() {
        _statusMessage.value = null
    }

    fun installFromArchive(context: Context, uri: Uri) {
        if (_isBusy.value) {
            _statusMessage.value = "Another extension install is already in progress"
            return
        }
        val appCtx = context.applicationContext
        _isBusy.value = true
        _statusMessage.value = "Extracting extension..."
        CohraEngine.ioScope.launch {
            val unpackedDir = withContext(Dispatchers.IO) {
                extractExtensionArchive(appCtx, uri)
            }
            if (unpackedDir == null) {
                _isBusy.value = false
                _statusMessage.value = "Could not find manifest.json in archive"
                return@launch
            }
            loadUnpackedAndReport(appCtx, unpackedDir)
        }
    }

    private suspend fun loadUnpackedAndReport(
        appCtx: Context,
        unpackedDir: File,
        onComplete: (() -> Unit)? = null,
    ) {
        withContext(Dispatchers.Main) {
            if (!Cefrium.isInitialized()) {
                CohraEngine.ensureInitialized(appCtx)
            }
            if (!runCatching { CefriumProfile.areExtensionsSupported() }.getOrDefault(false)) {
                _isBusy.value = false
                _statusMessage.value = "Extensions are unavailable in this engine runtime"
                onComplete?.invoke()
                return@withContext
            }
            runCatching {
                CefriumProfile.getDefault().loadUnpackedExtension(unpackedDir) { extId, error ->
                    _isBusy.value = false
                    if (!extId.isNullOrBlank()) {
                        _statusMessage.value = "Extension installed"
                        refresh()
                    } else {
                        _statusMessage.value = error?.takeIf { it.isNotBlank() } ?: "Failed to load extension"
                        runCatching { unpackedDir.deleteRecursively() }
                    }
                    onComplete?.invoke()
                }
            }.onFailure { t ->
                _isBusy.value = false
                _statusMessage.value = t.message?.ifBlank { "Extension load error" } ?: "Extension load error"
                onComplete?.invoke()
            }
        }
    }

    private fun extractExtensionArchive(context: Context, uri: Uri): File? = runCatching {
        val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@runCatching null
        extractExtensionBytes(context, raw)
    }.getOrNull()

    private fun extractExtensionBytes(context: Context, raw: ByteArray): File? = runCatching {
        val zipBytes = stripCrxHeaderIfNeeded(raw)
        val rootDir = File(context.filesDir, "extensions/ext_${System.currentTimeMillis()}").apply { mkdirs() }
        val rootCanonical = rootDir.canonicalPath + File.separator

        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val entry = zis.nextEntry ?: break
                val target = File(rootDir, entry.name)
                if (!target.canonicalPath.startsWith(rootCanonical)) {
                    zis.closeEntry()
                    continue
                }
                if (entry.isDirectory) {
                    target.mkdirs()
                } else {
                    target.parentFile?.mkdirs()
                    FileOutputStream(target).use { out ->
                        while (true) {
                            val read = zis.read(buf)
                            if (read <= 0) break
                            out.write(buf, 0, read)
                        }
                    }
                }
                zis.closeEntry()
            }
        }

        // Support archives whose manifest.json lives at root or inside a single wrapper folder.
        val directManifest = File(rootDir, "manifest.json")
        if (directManifest.isFile) return@runCatching rootDir
        val nested = rootDir.walkTopDown()
            .maxDepth(3)
            .firstOrNull { it.isFile && it.name == "manifest.json" }
            ?.parentFile
        nested ?: run {
            rootDir.deleteRecursively()
            null
        }
    }.getOrNull()

    /** Strips CRX2/CRX3 magic header so standard ZIP extraction works seamlessly on `.crx` files. */
    private fun stripCrxHeaderIfNeeded(bytes: ByteArray): ByteArray {
        if (bytes.size < 16) return bytes
        val isCr24 = bytes[0] == 'C'.code.toByte() &&
            bytes[1] == 'r'.code.toByte() &&
            bytes[2] == '2'.code.toByte() &&
            bytes[3] == '4'.code.toByte()
        if (!isCr24) return bytes
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val version = bb.getInt(4)
        val offset = when (version) {
            2 -> {
                val pubKeyLen = bb.getInt(8)
                val sigLen = bb.getInt(12)
                16 + pubKeyLen + sigLen
            }
            3 -> {
                val headerSize = bb.getInt(8)
                12 + headerSize
            }
            else -> return bytes
        }
        return if (offset in 1 until bytes.size) bytes.copyOfRange(offset, bytes.size) else bytes
    }
}
