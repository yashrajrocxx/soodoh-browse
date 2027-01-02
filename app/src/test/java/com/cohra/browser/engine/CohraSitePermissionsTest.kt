package com.cohra.browser.engine

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CohraSitePermissionsTest {

    @Test
    fun originNormalization_stripsDefaultPortsAndPaths() {
        assertEquals("https://meet.jit.si", SitePermissionStore.normalizeOrigin("https://MEET.JIT.SI:443/room?a=1#top"))
        assertEquals("http://example.com", SitePermissionStore.normalizeOrigin("http://Example.com:80/login"))
        assertEquals("http://localhost:8080", SitePermissionStore.normalizeOrigin("http://LOCALHOST:8080/api"))
        assertEquals("https://sub.domain.org:8443", SitePermissionStore.normalizeOrigin("https://sub.domain.org:8443/"))
        assertEquals("", SitePermissionStore.normalizeOrigin("about:blank"))
        assertEquals("", SitePermissionStore.normalizeOrigin("chrome://settings"))
        assertEquals("", SitePermissionStore.normalizeOrigin("not a url"))
    }

    @Test
    fun decisionResolution_evaluatesAskAllowBlockProperly() {
        val store = SitePermissionStore()
        val url = "https://meet.jit.si/standup"

        // Default is ASK
        assertEquals(
            PermissionDecision.ASK,
            store.evaluateRequest(url, listOf(SitePermissionType.CAMERA, SitePermissionType.MICROPHONE), isPrivate = false),
        )

        // Partial ALLOW still returns ASK
        store.setDecision(url, SitePermissionType.CAMERA, PermissionDecision.ALLOW, isPrivate = false)
        assertEquals(
            PermissionDecision.ASK,
            store.evaluateRequest(url, listOf(SitePermissionType.CAMERA, SitePermissionType.MICROPHONE), isPrivate = false),
        )

        // All ALLOW returns ALLOW
        store.setDecision(url, SitePermissionType.MICROPHONE, PermissionDecision.ALLOW, isPrivate = false)
        assertEquals(
            PermissionDecision.ALLOW,
            store.evaluateRequest(url, listOf(SitePermissionType.CAMERA, SitePermissionType.MICROPHONE), isPrivate = false),
        )

        // Any BLOCK overrides ALLOW
        store.setDecision(url, SitePermissionType.MICROPHONE, PermissionDecision.BLOCK, isPrivate = false)
        assertEquals(
            PermissionDecision.BLOCK,
            store.evaluateRequest(url, listOf(SitePermissionType.CAMERA, SitePermissionType.MICROPHONE), isPrivate = false),
        )
    }

    @Test
    fun privateTabOverrides_neverPersistToDiskOrBackup() {
        val store = SitePermissionStore()
        val normalOrigin = "https://maps.google.com"
        val privateOrigin = "https://secret.example.org"

        store.setDecision(normalOrigin, SitePermissionType.LOCATION, PermissionDecision.ALLOW, isPrivate = false)
        store.setDecision(privateOrigin, SitePermissionType.CAMERA, PermissionDecision.ALLOW, isPrivate = true)

        assertEquals(PermissionDecision.ALLOW, store.getDecision(privateOrigin, SitePermissionType.CAMERA, isPrivate = true))
        assertEquals(PermissionDecision.ASK, store.getDecision(privateOrigin, SitePermissionType.CAMERA, isPrivate = false))

        val persistent = store.snapshotPersistent()
        assertTrue(normalOrigin in persistent)
        assertFalse(privateOrigin in persistent)

        val encoded = SitePermissionStore.encodeToJson(persistent)
        assertFalse(encoded.contains("secret.example.org"))

        store.clearPrivateSession()
        assertEquals(PermissionDecision.ASK, store.getDecision(privateOrigin, SitePermissionType.CAMERA, isPrivate = true))
        assertEquals(PermissionDecision.ALLOW, store.getDecision(normalOrigin, SitePermissionType.LOCATION, isPrivate = false))
    }

    @Test
    fun resetOrigin_clearsOnlyTargetOrigin() {
        val store = SitePermissionStore()
        store.setDecision("https://a.example", SitePermissionType.CAMERA, PermissionDecision.ALLOW, isPrivate = false)
        store.setDecision("https://a.example", SitePermissionType.NOTIFICATIONS, PermissionDecision.BLOCK, isPrivate = false)
        store.setDecision("https://b.example", SitePermissionType.LOCATION, PermissionDecision.ALLOW, isPrivate = false)

        assertTrue(store.hasAnyOverride("https://a.example", isPrivate = false))
        assertTrue(store.resetOrigin("https://a.example/page", isPrivate = false))
        assertFalse(store.hasAnyOverride("https://a.example", isPrivate = false))
        assertEquals(PermissionDecision.ASK, store.getDecision("https://a.example", SitePermissionType.CAMERA, isPrivate = false))
        assertEquals(PermissionDecision.ALLOW, store.getDecision("https://b.example", SitePermissionType.LOCATION, isPrivate = false))
    }

    @Test
    fun backupSerialization_roundTripsAndDefaultsEmptyOnOlderBackups() {
        val store = SitePermissionStore()
        store.setDecision("https://meet.jit.si", SitePermissionType.CAMERA, PermissionDecision.ALLOW, isPrivate = false)
        store.setDecision("https://meet.jit.si", SitePermissionType.NOTIFICATIONS, PermissionDecision.BLOCK, isPrivate = false)
        store.setDecision("https://news.example", SitePermissionType.NOTIFICATIONS, PermissionDecision.BLOCK, isPrivate = false)

        val json = SitePermissionStore.encodeToJson(store.snapshotPersistent())
        val decoded = SitePermissionStore.decodeFromJson(json)
        val restored = SitePermissionStore(decoded)

        assertEquals(PermissionDecision.ALLOW, restored.getDecision("https://meet.jit.si", SitePermissionType.CAMERA, isPrivate = false))
        assertEquals(PermissionDecision.BLOCK, restored.getDecision("https://meet.jit.si", SitePermissionType.NOTIFICATIONS, isPrivate = false))
        assertEquals(PermissionDecision.ASK, restored.getDecision("https://meet.jit.si", SitePermissionType.LOCATION, isPrivate = false))
        assertEquals(PermissionDecision.BLOCK, restored.getDecision("https://news.example", SitePermissionType.NOTIFICATIONS, isPrivate = false))

        // Older backup without `sitePermissions` key decodes cleanly to empty map
        val legacyEnginePrefs = JSONObject().put("adBlockEnabled", true)
        val legacyDecoded = legacyEnginePrefs.optJSONObject("sitePermissions")?.let {
            SitePermissionStore.decodeFromJson(it.toString())
        }.orEmpty()
        assertTrue(legacyDecoded.isEmpty())
    }
}
