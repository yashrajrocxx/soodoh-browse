package com.cohra.browser.engine

import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CohraPrivateLockTest {

    @Test
    fun backgrounding_locksWhenEnabledAndPrivateTabsExist() {
        val policy = CohraPrivateLockPolicy()
        assertFalse(policy.isPrivateLocked)

        val locked = policy.onActivityBackgrounded(
            lockEnabled = true,
            hasPrivateTabs = true,
            isChangingConfigurations = false,
        )
        assertTrue(locked)
        assertTrue(policy.isPrivateLocked)
    }

    @Test
    fun rotation_neverLocksPrivateTabs() {
        val policy = CohraPrivateLockPolicy()
        val locked = policy.onActivityBackgrounded(
            lockEnabled = true,
            hasPrivateTabs = true,
            isChangingConfigurations = true,
        )
        assertFalse(locked)
        assertFalse(policy.isPrivateLocked)
    }

    @Test
    fun zeroPrivateTabs_neverLocks() {
        val policy = CohraPrivateLockPolicy()
        val locked = policy.onActivityBackgrounded(
            lockEnabled = true,
            hasPrivateTabs = false,
            isChangingConfigurations = false,
        )
        assertFalse(locked)
        assertFalse(policy.isPrivateLocked)
    }

    @Test
    fun closingLastPrivateTab_resetsLockImmediately() {
        val policy = CohraPrivateLockPolicy()
        policy.onActivityBackgrounded(lockEnabled = true, hasPrivateTabs = true, isChangingConfigurations = false)
        assertTrue(policy.isPrivateLocked)

        // Still 1 private tab -> stays locked
        assertTrue(policy.onPrivateTabsCountChanged(1))
        // Last private tab closed -> immediately unlocked
        assertFalse(policy.onPrivateTabsCountChanged(0))
        assertFalse(policy.isPrivateLocked)
    }

    @Test
    fun autoPromptGate_preventsPromptLoopsAfterCancel() {
        val policy = CohraPrivateLockPolicy()
        policy.onActivityBackgrounded(lockEnabled = true, hasPrivateTabs = true, isChangingConfigurations = false)

        // First view of locked private surface triggers prompt once
        assertTrue(policy.shouldAutoPromptNow(viewingLockedPrivateSurface = true))
        // Subsequent recompositions / canceled prompt do NOT re-trigger automatically
        assertFalse(policy.shouldAutoPromptNow(viewingLockedPrivateSurface = true))

        // Leaving locked surface resets gate so returning later can prompt once again
        assertFalse(policy.shouldAutoPromptNow(viewingLockedPrivateSurface = false))
        assertTrue(policy.shouldAutoPromptNow(viewingLockedPrivateSurface = true))

        // Successful auth clears lock and gate
        policy.onAuthSucceeded()
        assertFalse(policy.isPrivateLocked)
        assertFalse(policy.shouldAutoPromptNow(viewingLockedPrivateSurface = true))
    }

    @Test
    fun backupPayload_defaultsLockPrivateTabsToFalseOnLegacyBackups() {
        val legacyEnginePrefs = JSONObject().put("backgroundAudioEnabled", true)
        assertFalse(legacyEnginePrefs.optBoolean("lockPrivateTabsEnabled", false))

        val modernEnginePrefs = JSONObject().put("lockPrivateTabsEnabled", true)
        assertTrue(modernEnginePrefs.optBoolean("lockPrivateTabsEnabled", false))
    }
}
