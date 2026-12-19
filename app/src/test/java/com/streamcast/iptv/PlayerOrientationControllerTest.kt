package com.streamcast.iptv

import android.content.pm.ActivityInfo
import com.streamcast.iptv.player.OrientationLockMode
import com.streamcast.iptv.player.PhysicalOrientation
import com.streamcast.iptv.player.PlayerOrientationController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerOrientationControllerTest {

    @Test
    fun testTiltToLandscapeAutoEntersAndTiltBackExitsFullscreen() {
        val ctrl = PlayerOrientationController(isTablet = false)

        // Idle browsing on phone stays portrait
        val idle = ctrl.updatePlaybackContext(
            hasLocalVideo = false,
            isInPipMode = false,
            isSettingsOpen = false,
            autoRotateEnabled = true
        )
        assertFalse(idle.isFullscreen)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, idle.requestedOrientation)

        // Start playing a channel -> releases to UNSPECIFIED so physical tilt works
        val playing = ctrl.updatePlaybackContext(
            hasLocalVideo = true,
            isInPipMode = false,
            isSettingsOpen = false,
            autoRotateEnabled = true
        )
        assertFalse(playing.isFullscreen)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, playing.requestedOrientation)

        // User tilts phone sideways -> Android updates config to landscape -> auto fullscreen
        val tiltedLandscape = ctrl.onConfigurationOrientationChanged(
            isLandscape = true,
            autoRotateEnabled = true
        )
        assertTrue(tiltedLandscape.isFullscreen)
        assertTrue(tiltedLandscape.hideSystemBars)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, tiltedLandscape.requestedOrientation)

        // User tilts phone upright -> Android updates config to portrait -> auto exit fullscreen
        val tiltedPortrait = ctrl.onConfigurationOrientationChanged(
            isLandscape = false,
            autoRotateEnabled = true
        )
        assertFalse(tiltedPortrait.isFullscreen)
        assertFalse(tiltedPortrait.hideSystemBars)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, tiltedPortrait.requestedOrientation)
    }

    @Test
    fun testButtonFullscreenUnlocksAfterPhysicalLandscapeSoTiltBackExits() {
        val ctrl = PlayerOrientationController(isTablet = false)
        ctrl.updatePlaybackContext(
            hasLocalVideo = true,
            isInPipMode = false,
            isSettingsOpen = false,
            autoRotateEnabled = true
        )

        // Tap fullscreen while holding phone upright -> forces sensor landscape
        val entered = ctrl.onUserToggleFullscreen(enterFullscreen = true, autoRotateEnabled = true)
        assertTrue(entered.isFullscreen)
        assertTrue(entered.hideSystemBars)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, entered.requestedOrientation)
        assertEquals(OrientationLockMode.WAIT_FOR_LANDSCAPE, ctrl.lockMode)

        // System applies landscape configuration
        ctrl.onConfigurationOrientationChanged(isLandscape = true, autoRotateEnabled = true)
        assertTrue(ctrl.isFullscreen)

        // User physically tilts phone sideways -> lock clears to NONE (UNSPECIFIED)
        val unlocked = ctrl.onPhysicalOrientationChanged(
            physical = PhysicalOrientation.LANDSCAPE,
            autoRotateEnabled = true
        )
        assertNotNull(unlocked)
        assertEquals(OrientationLockMode.NONE, ctrl.lockMode)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, unlocked!!.requestedOrientation)

        // Now tilting upright exits fullscreen cleanly!
        val exitedByTilt = ctrl.onConfigurationOrientationChanged(
            isLandscape = false,
            autoRotateEnabled = true
        )
        assertFalse(exitedByTilt.isFullscreen)
        assertFalse(exitedByTilt.hideSystemBars)
    }

    @Test
    fun testExitFullscreenWhileHoldingSidewaysImmediatelyForcesPortraitAndUnlocksWhenUpright() {
        val ctrl = PlayerOrientationController(isTablet = false)
        ctrl.updatePlaybackContext(
            hasLocalVideo = true,
            isInPipMode = false,
            isSettingsOpen = false,
            autoRotateEnabled = true
        )
        ctrl.onConfigurationOrientationChanged(isLandscape = true, autoRotateEnabled = true)
        assertTrue(ctrl.isFullscreen)

        // User taps Exit Fullscreen / Back while STILL holding phone horizontally -> MUST force PORTRAIT!
        val forcedPortrait = ctrl.onUserToggleFullscreen(enterFullscreen = false, autoRotateEnabled = true)
        assertFalse(forcedPortrait.isFullscreen)
        assertFalse(forcedPortrait.hideSystemBars)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, forcedPortrait.requestedOrientation)
        assertEquals(OrientationLockMode.WAIT_FOR_PORTRAIT, ctrl.lockMode)

        // While phone is still sideways, it stays cleanly in portrait (never snaps back to landscape)
        assertNull(ctrl.onPhysicalOrientationChanged(PhysicalOrientation.LANDSCAPE, autoRotateEnabled = true))
        assertEquals(OrientationLockMode.WAIT_FOR_PORTRAIT, ctrl.lockMode)

        // Once user tilts phone upright, lock releases back to UNSPECIFIED for future tilts
        val unlocked = ctrl.onPhysicalOrientationChanged(PhysicalOrientation.PORTRAIT, autoRotateEnabled = true)
        assertNotNull(unlocked)
        assertEquals(OrientationLockMode.NONE, ctrl.lockMode)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, unlocked!!.requestedOrientation)
    }

    @Test
    fun testAutoRotateOffKeepsManualFullscreenUntilUserExits() {
        val ctrl = PlayerOrientationController(isTablet = false)
        ctrl.updatePlaybackContext(
            hasLocalVideo = true,
            isInPipMode = false,
            isSettingsOpen = false,
            autoRotateEnabled = false
        )

        val entered = ctrl.onUserToggleFullscreen(enterFullscreen = true, autoRotateEnabled = false)
        assertTrue(entered.isFullscreen)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, entered.requestedOrientation)

        // With Auto-Rotate OFF, physical tilt should NOT release SENSOR_LANDSCAPE
        assertNull(ctrl.onPhysicalOrientationChanged(PhysicalOrientation.LANDSCAPE, autoRotateEnabled = false))
        assertEquals(OrientationLockMode.WAIT_FOR_LANDSCAPE, ctrl.lockMode)

        // Tapping Exit Fullscreen still immediately returns to Portrait
        val exited = ctrl.onUserToggleFullscreen(enterFullscreen = false, autoRotateEnabled = false)
        assertFalse(exited.isFullscreen)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, exited.requestedOrientation)
    }

    @Test
    fun testStoppingPlaybackOrOpeningSettingsExitsFullscreenToPortrait() {
        val ctrl = PlayerOrientationController(isTablet = false)
        ctrl.updatePlaybackContext(hasLocalVideo = true, isInPipMode = false, isSettingsOpen = false, autoRotateEnabled = true)
        ctrl.onUserToggleFullscreen(enterFullscreen = true, autoRotateEnabled = true)
        assertTrue(ctrl.isFullscreen)

        val stopped = ctrl.updatePlaybackContext(
            hasLocalVideo = false,
            isInPipMode = false,
            isSettingsOpen = false,
            autoRotateEnabled = true
        )
        assertFalse(stopped.isFullscreen)
        assertFalse(stopped.hideSystemBars)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, stopped.requestedOrientation)
    }

    @Test
    fun testSensorDegreeClassificationWithDeadzone() {
        assertEquals(PhysicalOrientation.PORTRAIT, PlayerOrientationController.classifySensorDegrees(0))
        assertEquals(PhysicalOrientation.PORTRAIT, PlayerOrientationController.classifySensorDegrees(15))
        assertEquals(PhysicalOrientation.PORTRAIT, PlayerOrientationController.classifySensorDegrees(345))
        assertEquals(PhysicalOrientation.LANDSCAPE, PlayerOrientationController.classifySensorDegrees(90))
        assertEquals(PhysicalOrientation.LANDSCAPE, PlayerOrientationController.classifySensorDegrees(270))
        assertNull(PlayerOrientationController.classifySensorDegrees(-1))
        assertNull(PlayerOrientationController.classifySensorDegrees(45))
        assertNull(PlayerOrientationController.classifySensorDegrees(135))
        assertNull(PlayerOrientationController.classifySensorDegrees(180))
    }
}
