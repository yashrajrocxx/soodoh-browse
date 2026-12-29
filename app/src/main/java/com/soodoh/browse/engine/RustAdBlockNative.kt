package com.soodoh.browse.engine

/**
 * JNI bridge to the native Rust `adblock-rust` (`0.14.0`) engine (`libsoodoh_adblock.so`).
 * All native calls are thread-safe (`Engine: Send + Sync` guarded by an `RwLock<Option<Arc<Engine>>>`).
 */
internal object RustAdBlockNative {
    val isLibraryLoaded: Boolean = runCatching {
        System.loadLibrary("soodoh_adblock")
        true
    }.getOrDefault(false)

    val version: String
        get() = if (isLibraryLoaded) {
            runCatching { nativeVersion() }.getOrDefault("0.14.0")
        } else {
            "unavailable"
        }

    @Volatile
    private var cachedReady: Boolean = false

    fun isReady(): Boolean {
        if (!isLibraryLoaded) return false
        if (cachedReady) return true
        val ready = runCatching { nativeIsReady() }.getOrDefault(false)
        if (ready) cachedReady = true
        return ready
    }

    fun loadFromFile(datPath: String): Boolean {
        if (!isLibraryLoaded) return false
        val ok = runCatching { nativeLoadFromFile(datPath) }.getOrDefault(false)
        if (ok) cachedReady = true
        return ok
    }

    fun installFromText(rulesText: String): Boolean {
        if (!isLibraryLoaded) return false
        val ok = runCatching { nativeInstallFromText(rulesText) }.getOrDefault(false)
        if (ok) cachedReady = true
        return ok
    }

    fun compileListsJson(listsJson: String, outPath: String): Int =
        if (isLibraryLoaded) {
            runCatching { nativeCompileListsJson(listsJson, outPath) }.getOrDefault(-99).also { bytes ->
                if (bytes > 0 || bytes == -3) cachedReady = true
            }
        } else {
            -100
        }

    fun checkNetwork(
        url: String,
        sourceUrl: String,
        requestType: String,
        method: String,
    ): String? {
        if (!isLibraryLoaded) return null
        return runCatching { nativeCheckNetwork(url, sourceUrl, requestType, method) }.getOrNull()
    }

    fun urlCosmeticResources(url: String): String? {
        if (!isLibraryLoaded) return null
        return runCatching { nativeUrlCosmeticResources(url) }.getOrNull()
    }

    fun hiddenClassIdSelectors(
        classesJson: String,
        idsJson: String,
        exceptionsJson: String,
    ): String? {
        if (!isLibraryLoaded) return null
        return runCatching {
            nativeHiddenClassIdSelectors(classesJson, idsJson, exceptionsJson)
        }.getOrNull()
    }

    @JvmStatic
    private external fun nativeVersion(): String

    @JvmStatic
    private external fun nativeIsReady(): Boolean

    @JvmStatic
    private external fun nativeLoadFromFile(datPath: String): Boolean

    @JvmStatic
    private external fun nativeInstallFromText(rulesText: String): Boolean

    @JvmStatic
    private external fun nativeCompileListsJson(listsJson: String, outPath: String): Int

    @JvmStatic
    private external fun nativeCheckNetwork(
        url: String,
        sourceUrl: String,
        requestType: String,
        method: String,
    ): String?

    @JvmStatic
    private external fun nativeUrlCosmeticResources(url: String): String?

    @JvmStatic
    private external fun nativeHiddenClassIdSelectors(
        classesJson: String,
        idsJson: String,
        exceptionsJson: String,
    ): String?
}
