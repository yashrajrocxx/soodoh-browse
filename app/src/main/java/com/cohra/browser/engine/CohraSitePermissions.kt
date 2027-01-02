package com.cohra.browser.engine

import android.content.Context
import com.cefrium.CefriumContentSetting
import com.cefrium.CefriumPermission
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.net.URI

/**
 * Web permissions verified as supported by both Cefrium 0.24.1 (`CefriumPermission`) and
 * Cohra's `AndroidManifest.xml` runtime declarations.
 */
enum class SitePermissionType(
    val key: String,
    val label: String,
    val cefriumPermission: CefriumPermission,
    val cdpPermissionName: String,
) {
    CAMERA("camera", "Camera", CefriumPermission.CAMERA, "videoCapture"),
    MICROPHONE("microphone", "Microphone", CefriumPermission.MICROPHONE, "audioCapture"),
    LOCATION("location", "Location", CefriumPermission.GEOLOCATION, "geolocation"),
    NOTIFICATIONS("notifications", "Notifications", CefriumPermission.NOTIFICATIONS, "notifications");

    companion object {
        fun fromKey(key: String?): SitePermissionType? =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) }

        fun fromCefrium(permission: CefriumPermission): SitePermissionType? = when (permission) {
            CefriumPermission.CAMERA -> CAMERA
            CefriumPermission.MICROPHONE -> MICROPHONE
            CefriumPermission.GEOLOCATION -> LOCATION
            CefriumPermission.NOTIFICATIONS -> NOTIFICATIONS
            else -> null
        }
    }
}

enum class PermissionDecision(
    val code: Int,
    val label: String,
    val cefriumSetting: CefriumContentSetting,
    val cdpSetting: String,
) {
    ASK(0, "Ask", CefriumContentSetting.ASK, "prompt"),
    ALLOW(1, "Allow", CefriumContentSetting.ALLOW, "granted"),
    BLOCK(2, "Block", CefriumContentSetting.BLOCK, "denied");

    companion object {
        fun fromCode(code: Int): PermissionDecision =
            entries.firstOrNull { it.code == code } ?: ASK
    }
}

/**
 * Pure JVM-testable per-origin permission store.
 *
 * - Normal-tab overrides are stored in [persistentOverrides] (serialized to `CohraPreferences`
 *   and `.cohrabackup`).
 * - Private-tab overrides live strictly in [privateOverrides] in memory and are NEVER written
 *   to disk or backups; they are cleared automatically when the last Private tab closes.
 */
class SitePermissionStore(
    initialPersistent: Map<String, Map<SitePermissionType, PermissionDecision>> = emptyMap(),
) {
    private val persistentOverrides = LinkedHashMap<String, LinkedHashMap<SitePermissionType, PermissionDecision>>()
    private val privateOverrides = LinkedHashMap<String, LinkedHashMap<SitePermissionType, PermissionDecision>>()

    init {
        replacePersistent(initialPersistent)
    }

    @Synchronized
    fun snapshotPersistent(): Map<String, Map<SitePermissionType, PermissionDecision>> =
        persistentOverrides.mapValues { (_, inner) -> inner.toMap() }

    @Synchronized
    fun replacePersistent(overrides: Map<String, Map<SitePermissionType, PermissionDecision>>) {
        persistentOverrides.clear()
        overrides.forEach { (rawOrigin, perms) ->
            val origin = normalizeOrigin(rawOrigin)
            if (origin.isEmpty()) return@forEach
            val cleaned = LinkedHashMap<SitePermissionType, PermissionDecision>()
            perms.forEach { (type, decision) ->
                if (decision != PermissionDecision.ASK) {
                    cleaned[type] = decision
                }
            }
            if (cleaned.isNotEmpty()) {
                persistentOverrides[origin] = cleaned
            }
        }
    }

    @Synchronized
    fun mergePersistent(overrides: Map<String, Map<SitePermissionType, PermissionDecision>>) {
        overrides.forEach { (rawOrigin, perms) ->
            val origin = normalizeOrigin(rawOrigin)
            if (origin.isEmpty()) return@forEach
            val bucket = persistentOverrides.getOrPut(origin) { LinkedHashMap() }
            perms.forEach { (type, decision) ->
                if (decision == PermissionDecision.ASK) {
                    bucket.remove(type)
                } else {
                    bucket[type] = decision
                }
            }
            if (bucket.isEmpty()) {
                persistentOverrides.remove(origin)
            }
        }
    }

    @Synchronized
    fun getDecision(originOrUrl: String, type: SitePermissionType, isPrivate: Boolean): PermissionDecision {
        val origin = normalizeOrigin(originOrUrl)
        if (origin.isEmpty()) return PermissionDecision.ASK
        val map = if (isPrivate) privateOverrides else persistentOverrides
        return map[origin]?.get(type) ?: PermissionDecision.ASK
    }

    @Synchronized
    fun getOriginPermissions(originOrUrl: String, isPrivate: Boolean): Map<SitePermissionType, PermissionDecision> {
        val origin = normalizeOrigin(originOrUrl)
        val stored = if (origin.isEmpty()) {
            null
        } else {
            (if (isPrivate) privateOverrides else persistentOverrides)[origin]
        }
        return SitePermissionType.entries.associateWith { type ->
            stored?.get(type) ?: PermissionDecision.ASK
        }
    }

    @Synchronized
    fun hasAnyOverride(originOrUrl: String, isPrivate: Boolean): Boolean {
        val origin = normalizeOrigin(originOrUrl)
        if (origin.isEmpty()) return false
        val map = if (isPrivate) privateOverrides else persistentOverrides
        return !map[origin].isNullOrEmpty()
    }

    @Synchronized
    fun setDecision(
        originOrUrl: String,
        type: SitePermissionType,
        decision: PermissionDecision,
        isPrivate: Boolean,
    ): Boolean {
        val origin = normalizeOrigin(originOrUrl)
        if (origin.isEmpty()) return false
        val map = if (isPrivate) privateOverrides else persistentOverrides
        val current = map[origin]?.get(type) ?: PermissionDecision.ASK
        if (current == decision) return false
        if (decision == PermissionDecision.ASK) {
            val bucket = map[origin]
            bucket?.remove(type)
            if (bucket != null && bucket.isEmpty()) {
                map.remove(origin)
            }
        } else {
            val bucket = map.getOrPut(origin) { LinkedHashMap() }
            bucket[type] = decision
        }
        return true
    }

    @Synchronized
    fun resetOrigin(originOrUrl: String, isPrivate: Boolean): Boolean {
        val origin = normalizeOrigin(originOrUrl)
        if (origin.isEmpty()) return false
        val map = if (isPrivate) privateOverrides else persistentOverrides
        return map.remove(origin) != null
    }

    @Synchronized
    fun clearPrivateSession() {
        privateOverrides.clear()
    }

    @Synchronized
    fun evaluateRequest(
        originOrUrl: String,
        requestedTypes: Collection<SitePermissionType>,
        isPrivate: Boolean,
    ): PermissionDecision {
        if (requestedTypes.isEmpty()) return PermissionDecision.ASK
        val decisions = requestedTypes.map { getDecision(originOrUrl, it, isPrivate) }
        return when {
            decisions.any { it == PermissionDecision.BLOCK } -> PermissionDecision.BLOCK
            decisions.all { it == PermissionDecision.ALLOW } -> PermissionDecision.ALLOW
            else -> PermissionDecision.ASK
        }
    }

    companion object {
        /**
         * Normalizes any `http`/`https` URL or origin to `scheme://host[:port]` (lowercase,
         * default ports `:80` and `:443` stripped). Returns `""` for non-web schemes or invalid inputs.
         */
        fun normalizeOrigin(rawUrlOrOrigin: String): String {
            val trimmed = rawUrlOrOrigin.trim()
            if (trimmed.isEmpty()) return ""
            val uri = runCatching { URI(trimmed) }.getOrNull() ?: return ""
            val scheme = uri.scheme?.lowercase() ?: return ""
            if (scheme != "http" && scheme != "https") return ""
            val host = uri.host?.lowercase()?.trimEnd('.')?.takeIf { it.isNotBlank() } ?: return ""
            val port = uri.port
            val includePort = port > 0 &&
                !((scheme == "http" && port == 80) || (scheme == "https" && port == 443))
            return if (includePort) "$scheme://$host:$port" else "$scheme://$host"
        }

        fun encodeToJson(map: Map<String, Map<SitePermissionType, PermissionDecision>>): String {
            val root = JSONObject()
            map.forEach { (rawOrigin, perms) ->
                val origin = normalizeOrigin(rawOrigin)
                if (origin.isEmpty()) return@forEach
                val inner = JSONObject()
                perms.forEach { (type, decision) ->
                    if (decision != PermissionDecision.ASK) {
                        inner.put(type.key, decision.code)
                    }
                }
                if (inner.length() > 0) {
                    root.put(origin, inner)
                }
            }
            return root.toString()
        }

        fun decodeFromJson(raw: String?): Map<String, Map<SitePermissionType, PermissionDecision>> {
            if (raw.isNullOrBlank()) return emptyMap()
            return runCatching {
                val root = JSONObject(raw)
                buildMap<String, Map<SitePermissionType, PermissionDecision>> {
                    val origins = root.keys()
                    while (origins.hasNext()) {
                        val rawOrigin = origins.next()
                        val origin = normalizeOrigin(rawOrigin)
                        if (origin.isEmpty()) continue
                        val inner = root.optJSONObject(rawOrigin) ?: continue
                        val parsed = LinkedHashMap<SitePermissionType, PermissionDecision>()
                        val permKeys = inner.keys()
                        while (permKeys.hasNext()) {
                            val k = permKeys.next()
                            val type = SitePermissionType.fromKey(k) ?: continue
                            val decision = PermissionDecision.fromCode(inner.optInt(k, PermissionDecision.ASK.code))
                            if (decision != PermissionDecision.ASK) {
                                parsed[type] = decision
                            }
                        }
                        if (parsed.isNotEmpty()) {
                            put(origin, parsed)
                        }
                    }
                }
            }.getOrDefault(emptyMap())
        }
    }
}

/**
 * Process-wide coordinator for per-origin web permissions.
 * Backed by [SitePermissionStore] with reactive revision ticks for Compose sheets.
 */
object CohraSitePermissions {
    private val store = SitePermissionStore()

    private val _revision = MutableStateFlow(0L)
    val revision: StateFlow<Long> = _revision.asStateFlow()

    fun normalizeOrigin(rawUrlOrOrigin: String): String = SitePermissionStore.normalizeOrigin(rawUrlOrOrigin)

    fun loadPersisted(rawJson: String?) {
        store.replacePersistent(SitePermissionStore.decodeFromJson(rawJson))
        bumpRevision()
    }

    fun exportPersistentMap(): Map<String, Map<SitePermissionType, PermissionDecision>> =
        store.snapshotPersistent()

    fun exportPersistentJson(): String = SitePermissionStore.encodeToJson(store.snapshotPersistent())

    fun applyBackupOverrides(
        context: Context,
        overrides: Map<String, Map<SitePermissionType, PermissionDecision>>,
        replaceExisting: Boolean,
    ) {
        if (replaceExisting) {
            store.replacePersistent(overrides)
        } else {
            store.mergePersistent(overrides)
        }
        CohraPreferences.persistSitePermissionsJson(context, exportPersistentJson())
        bumpRevision()
    }

    fun getDecision(originOrUrl: String, type: SitePermissionType, isPrivate: Boolean): PermissionDecision =
        store.getDecision(originOrUrl, type, isPrivate)

    fun getOriginPermissions(originOrUrl: String, isPrivate: Boolean): Map<SitePermissionType, PermissionDecision> =
        store.getOriginPermissions(originOrUrl, isPrivate)

    fun hasAnyOverride(originOrUrl: String, isPrivate: Boolean): Boolean =
        store.hasAnyOverride(originOrUrl, isPrivate)

    fun evaluateRequest(
        originOrUrl: String,
        requestedTypes: Collection<SitePermissionType>,
        isPrivate: Boolean,
    ): PermissionDecision = store.evaluateRequest(originOrUrl, requestedTypes, isPrivate)

    fun setDecision(
        context: Context,
        originOrUrl: String,
        type: SitePermissionType,
        decision: PermissionDecision,
        isPrivate: Boolean,
    ) {
        val changed = store.setDecision(originOrUrl, type, decision, isPrivate)
        if (!changed) return
        if (!isPrivate) {
            CohraPreferences.persistSitePermissionsJson(context, exportPersistentJson())
        }
        bumpRevision()
    }

    fun resetOrigin(context: Context, originOrUrl: String, isPrivate: Boolean) {
        val changed = store.resetOrigin(originOrUrl, isPrivate)
        if (!changed) return
        if (!isPrivate) {
            CohraPreferences.persistSitePermissionsJson(context, exportPersistentJson())
        }
        bumpRevision()
    }

    fun clearPrivateSession() {
        store.clearPrivateSession()
        bumpRevision()
    }

    private fun bumpRevision() {
        _revision.value = _revision.value + 1L
    }
}
