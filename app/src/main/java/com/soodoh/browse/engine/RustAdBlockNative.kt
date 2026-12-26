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

    fun isReady(): Boolean = isLibraryLoaded && runCatching { nativeIsReady() }.getOrDefault(false)

    fun loadFromFile(datPath: String): Boolean =
        isLibraryLoaded && runCatching { nativeLoadFromFile(datPath) }.getOrDefault(false)

    fun installFromText(rulesText: String): Boolean =
        isLibraryLoaded && runCatching { nativeInstallFromText(rulesText) }.getOrDefault(false)

    fun compileListsJson(listsJson: String, outPath: String): Int =
        if (isLibraryLoaded) {
            runCatching { nativeCompileListsJson(listsJson, outPath) }.getOrDefault(-99)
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
