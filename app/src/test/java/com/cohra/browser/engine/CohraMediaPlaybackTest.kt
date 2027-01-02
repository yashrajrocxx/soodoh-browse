package com.cohra.browser.engine

import android.app.Notification
import com.cefrium.CefriumMediaAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CohraMediaPlaybackTest {

    @Test
    fun privateTabMetadataIsStrictlyMasked() {
        val model = CohraMediaNotificationModel.from(
            rawTitle = "Secret Video Title",
            rawArtist = "Private Channel",
            pageTitle = "Secret Page - Example",
            domain = "www.secret-site.example",
            artwork = null,
            isPrivate = true,
            isPlaying = true,
            supportedActions = setOf(
                CefriumMediaAction.PLAY,
                CefriumMediaAction.PAUSE,
                CefriumMediaAction.NEXT_TRACK,
            ),
            durationMs = 120_000L,
            positionMs = 15_000L,
            playbackRate = 1.25f,
            tabId = "tab-private-1",
        )

        assertEquals("Private tab", model.title)
        assertEquals("Playing media", model.subtitle)
        assertNull(model.artwork)
        assertEquals(Notification.VISIBILITY_SECRET, model.visibility)
        assertTrue(model.isPrivate)
        assertTrue(model.isPlaying)
        assertTrue(model.canNext)
        assertFalse(model.canPrevious)
        assertEquals(1.25f, model.playbackRate, 0.001f)
    }

    @Test
    fun normalTabFallsBackToPageTitleAndCleanDomain() {
        val model = CohraMediaNotificationModel.from(
            rawTitle = "   ",
            rawArtist = "",
            pageTitle = "Lo-Fi Beats Radio",
            domain = "www.youtube.com",
            artwork = null,
            isPrivate = false,
            isPlaying = false,
            supportedActions = setOf(CefriumMediaAction.PREVIOUS_TRACK, CefriumMediaAction.SEEK_TO),
            durationMs = -50L,
            positionMs = -10L,
            playbackRate = 1.5f,
            tabId = "tab-normal-1",
        )

        assertEquals("Lo-Fi Beats Radio", model.title)
        assertEquals("youtube.com", model.subtitle)
        assertEquals(Notification.VISIBILITY_PUBLIC, model.visibility)
        assertFalse(model.isPlaying)
        assertEquals(0f, model.playbackRate, 0.001f)
        assertEquals(0L, model.durationMs)
        assertEquals(0L, model.positionMs)
        assertTrue(model.canPrevious)
        assertTrue(model.canSeek)
    }

    @Test
    fun foregroundRaceGuardDefersStopUntilStartCommandRuns() {
        val guard = CohraMediaServicePolicy.ForegroundRaceGuard()

        guard.onStartRequested()
        assertFalse(guard.foregroundEntered)
        // Stop arrives before Android delivers onStartCommand() — must defer to avoid Android 12+ FGS crash.
        assertFalse(guard.onStopRequested())
        assertTrue(guard.stopDeferred)

        // When onStartCommand() arrives, it sees deferredStop == true so it enters foreground then stops.
        assertTrue(guard.onStartCommandReceived())
        guard.onForegroundEntered()
        assertTrue(guard.foregroundEntered)

        guard.onServiceStopped()
        assertFalse(guard.foregroundEntered)
        assertFalse(guard.stopDeferred)
        assertEquals(0, guard.pendingStartCount)
    }

    @Test
    fun foregroundRaceGuardAllowsImmediateStopAfterForegroundEntered() {
        val guard = CohraMediaServicePolicy.ForegroundRaceGuard()

        guard.onStartRequested()
        assertFalse(guard.onStartCommandReceived())
        guard.onForegroundEntered()

        assertTrue(guard.onStopRequested())
        assertFalse(guard.stopDeferred)
    }

    @Test
    fun hibernationProtectionRequiresBothPlayingAudioAndSettingEnabled() {
        assertTrue(CohraMediaServicePolicy.shouldProtectFromHibernation(isPlayingAudio = true, backgroundAudioEnabled = true))
        assertFalse(CohraMediaServicePolicy.shouldProtectFromHibernation(isPlayingAudio = true, backgroundAudioEnabled = false))
        assertFalse(CohraMediaServicePolicy.shouldProtectFromHibernation(isPlayingAudio = false, backgroundAudioEnabled = true))
        assertFalse(CohraMediaServicePolicy.shouldProtectFromHibernation(isPlayingAudio = false, backgroundAudioEnabled = false))
        assertEquals(30_000L, CohraMediaServicePolicy.PAUSE_AUTO_STOP_DELAY_MS)
    }
}
