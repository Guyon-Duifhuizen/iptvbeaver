package com.streamcast.iptv

import androidx.media3.common.Player
import com.streamcast.iptv.data.ChannelItem
import com.streamcast.iptv.data.UserSettings
import com.streamcast.iptv.player.PipHelper
import com.streamcast.iptv.player.PlaybackSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PipAndBackgroundPlaybackTest {

    private val sampleChannel = ChannelItem(
        id = 1L,
        name = "4K Sport UHD",
        groupName = "Sports",
        logoUrl = "https://example.com/logo.png",
        streamUrl = "http://example-iptv.xyz/live/u/p/100.ts",
        tvgId = "sport.uhd",
        contentType = "LIVE",
        isStarred = false
    )

    @Test
    fun testDefaultUserSettingsEnablePipAndBackgroundAudio() {
        val defaults = UserSettings()
        assertTrue("PiP should be enabled by default", defaults.pipEnabled)
        assertTrue("Background audio should be enabled by default", defaults.backgroundAudioEnabled)
    }

    @Test
    fun testPipEligibilityMatrix() {
        // Eligible when channel active, local playback active, not casting, and PiP enabled
        assertTrue(
            PipHelper.isPipEligible(
                hasActiveChannel = true,
                isCasting = false,
                isPlayingOrBuffering = true,
                pipEnabled = true
            )
        )

        // Not eligible when casting to TV
        assertFalse(
            PipHelper.isPipEligible(
                hasActiveChannel = true,
                isCasting = true,
                isPlayingOrBuffering = true,
                pipEnabled = true
            )
        )

        // Not eligible when paused
        assertFalse(
            PipHelper.isPipEligible(
                hasActiveChannel = true,
                isCasting = false,
                isPlayingOrBuffering = false,
                pipEnabled = true
            )
        )

        // Not eligible when user disabled PiP in settings
        assertFalse(
            PipHelper.isPipEligible(
                hasActiveChannel = true,
                isCasting = false,
                isPlayingOrBuffering = true,
                pipEnabled = false
            )
        )

        // Not eligible when no channel is active
        assertFalse(
            PipHelper.isPipEligible(
                hasActiveChannel = false,
                isCasting = false,
                isPlayingOrBuffering = true,
                pipEnabled = true
            )
        )
    }

    @Test
    fun testPlaybackSnapshotActiveForPipOrBackground() {
        // Playing channel is active for PiP and background audio
        val playing = PlaybackSnapshot(
            activeChannel = sampleChannel,
            isPlaying = true,
            playWhenReady = true,
            playbackState = Player.STATE_READY
        )
        assertTrue(playing.isActiveForPipOrBackground)
        assertEquals(sampleChannel.streamUrl, playing.effectiveStreamUrl)

        // Buffering channel with playWhenReady=true is also active
        val buffering = playing.copy(isPlaying = false, playbackState = Player.STATE_BUFFERING)
        assertTrue(buffering.isActiveForPipOrBackground)

        // Paused channel is NOT active for auto-PiP or background audio
        val paused = playing.copy(isPlaying = false, playWhenReady = false)
        assertFalse(paused.isActiveForPipOrBackground)

        // Idle or ended stream is NOT active
        assertFalse(playing.copy(playbackState = Player.STATE_IDLE).isActiveForPipOrBackground)
        assertFalse(playing.copy(playbackState = Player.STATE_ENDED).isActiveForPipOrBackground)

        // Override URL takes precedence for effectiveStreamUrl
        val hlsOverride = playing.copy(streamUrlOverride = "http://example-iptv.xyz/live/u/p/100.m3u8")
        assertEquals("http://example-iptv.xyz/live/u/p/100.m3u8", hlsOverride.effectiveStreamUrl)
    }
}
