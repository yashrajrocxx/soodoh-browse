package com.cohra.browser.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CohraHttpsOnlyTest {

    @Test
    fun maybeUpgradeUrl_upgradesPublicHttpAndSkipsLocalOrPrivateHosts() {
        val policy = HttpsOnlyPolicy()
        assertEquals(
            "https://example.com/page?a=1",
            policy.maybeUpgradeUrl("http://example.com/page?a=1", enabled = true, isPrivate = false),
        )
        assertNull(policy.maybeUpgradeUrl("http://example.com/page", enabled = false, isPrivate = false))
        assertNull(policy.maybeUpgradeUrl("https://example.com/page", enabled = true, isPrivate = false))

        // Excluded loopback / LAN / local hosts
        assertNull(policy.maybeUpgradeUrl("http://localhost:3000", enabled = true, isPrivate = false))
        assertNull(policy.maybeUpgradeUrl("http://127.0.0.1:8080/test", enabled = true, isPrivate = false))
        assertNull(policy.maybeUpgradeUrl("http://[::1]:8000/", enabled = true, isPrivate = false))
        assertNull(policy.maybeUpgradeUrl("http://192.168.1.1/admin", enabled = true, isPrivate = false))
        assertNull(policy.maybeUpgradeUrl("http://10.0.0.5/", enabled = true, isPrivate = false))
        assertNull(policy.maybeUpgradeUrl("http://172.16.4.2/", enabled = true, isPrivate = false))
        assertNull(policy.maybeUpgradeUrl("http://169.254.10.20/", enabled = true, isPrivate = false))
        assertNull(policy.maybeUpgradeUrl("http://nas.local/files", enabled = true, isPrivate = false))
        assertNull(policy.maybeUpgradeUrl("http://printer.lan/", enabled = true, isPrivate = false))
        assertNull(policy.maybeUpgradeUrl("http://intranet.internal/", enabled = true, isPrivate = false))
    }

    @Test
    fun fallbackAndSessionBypass_areIsolatedBetweenNormalAndPrivate() {
        val policy = HttpsOnlyPolicy()
        policy.recordPendingUpgrade("t1", "http://neverssl.com/", "https://neverssl.com/", isPrivate = true)

        val failed = policy.consumePendingIfMatches("t1", "https://neverssl.com/")
        assertNotNull(failed)
        assertEquals("http://neverssl.com/", failed!!.originalHttpUrl)

        policy.bypassHost(failed.host, isPrivate = true)
        assertTrue(policy.isHostBypassed("http://neverssl.com/", isPrivate = true))
        assertFalse(policy.isHostBypassed("http://neverssl.com/", isPrivate = false))

        // Private bypass skips upgrade for private tabs, but normal tabs still upgrade
        assertNull(policy.maybeUpgradeUrl("http://neverssl.com/", enabled = true, isPrivate = true))
        assertEquals(
            "https://neverssl.com/",
            policy.maybeUpgradeUrl("http://neverssl.com/", enabled = true, isPrivate = false),
        )

        // Clearing private session wipes private bypass
        policy.clearPrivateSession()
        assertFalse(policy.isHostBypassed("http://neverssl.com/", isPrivate = true))
        assertEquals(
            "https://neverssl.com/",
            policy.maybeUpgradeUrl("http://neverssl.com/", enabled = true, isPrivate = true),
        )
    }
}
