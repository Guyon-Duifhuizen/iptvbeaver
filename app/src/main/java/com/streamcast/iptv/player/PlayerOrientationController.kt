package com.streamcast.iptv.player

import android.content.pm.ActivityInfo

enum class PhysicalOrientation {
    PORTRAIT,
    LANDSCAPE
}

enum class OrientationLockMode {
    NONE,
    WAIT_FOR_LANDSCAPE,
    WAIT_FOR_PORTRAIT
}

data class OrientationDecision(
    val isFullscreen: Boolean,
    val requestedOrientation: Int,
    val hideSystemBars: Boolean
)

/**
 * Pure state machine implementing YouTube-like orientation & fullscreen behavior:
 * - Tilting phone to landscape while playing video automatically enters fullscreen.
 * - Tilting phone back to portrait automatically exits fullscreen.
 * - Tapping Fullscreen button forces sensor-landscape immediately, and once the physical
 *   device matches landscape (with Auto-Rotate on), unlocks so tilting upright exits fullscreen.
 * - Tapping Exit Fullscreen / Back forces portrait immediately even while holding the phone
 *   sideways, and unlocks once the user tilts the phone upright so future tilts work again.
 * - When no local video is playing (or Settings is open) on phones, stays cleanly in portrait.
 */
class PlayerOrientationController(
    private val isTablet: Boolean
) {
    var isFullscreen: Boolean = false
        private set

    var lockMode: OrientationLockMode = OrientationLockMode.NONE
        private set

    private var canPlayLocalVideo: Boolean = false
    private var currentConfigIsLandscape: Boolean = false

    fun updatePlaybackContext(
        hasLocalVideo: Boolean,
        isInPipMode: Boolean,
        isSettingsOpen: Boolean,
        autoRotateEnabled: Boolean
    ): OrientationDecision {
        val eligible = hasLocalVideo && !isInPipMode && !isSettingsOpen
        canPlayLocalVideo = eligible

        if (!eligible) {
            isFullscreen = false
            lockMode = OrientationLockMode.NONE
            val orientation = if (isInPipMode || isTablet) {
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            } else {
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
            return OrientationDecision(
                isFullscreen = false,
                requestedOrientation = orientation,
                hideSystemBars = false
            )
        }

        // Video is active locally
        val orientation = resolveOrientation(autoRotateEnabled)
        return OrientationDecision(
            isFullscreen = isFullscreen,
            requestedOrientation = orientation,
            hideSystemBars = isFullscreen
        )
    }

    fun syncConfigOrientation(isLandscape: Boolean) {
        currentConfigIsLandscape = isLandscape
    }

    fun onUserToggleFullscreen(
        enterFullscreen: Boolean,
        autoRotateEnabled: Boolean
    ): OrientationDecision {
        if (!canPlayLocalVideo) {
            isFullscreen = false
            lockMode = OrientationLockMode.NONE
            return OrientationDecision(
                isFullscreen = false,
                requestedOrientation = if (isTablet) {
                    ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                } else {
                    ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                },
                hideSystemBars = false
            )
        }

        val wasFullscreen = isFullscreen
        return if (enterFullscreen) {
            isFullscreen = true
            lockMode = if (currentConfigIsLandscape && autoRotateEnabled) {
                OrientationLockMode.NONE
            } else {
                OrientationLockMode.WAIT_FOR_LANDSCAPE
            }
            OrientationDecision(
                isFullscreen = true,
                requestedOrientation = resolveOrientation(autoRotateEnabled),
                hideSystemBars = true
            )
        } else {
            isFullscreen = false
            // Force portrait immediately so user is NEVER stuck in horizontal even if phone is tilted!
            lockMode = if (currentConfigIsLandscape || wasFullscreen) {
                OrientationLockMode.WAIT_FOR_PORTRAIT
            } else {
                OrientationLockMode.NONE
            }
            OrientationDecision(
                isFullscreen = false,
                requestedOrientation = resolveOrientation(autoRotateEnabled),
                hideSystemBars = false
            )
        }
    }

    fun onConfigurationOrientationChanged(
        isLandscape: Boolean,
        autoRotateEnabled: Boolean
    ): OrientationDecision {
        currentConfigIsLandscape = isLandscape

        if (!canPlayLocalVideo) {
            isFullscreen = false
            lockMode = OrientationLockMode.NONE
            return OrientationDecision(
                isFullscreen = false,
                requestedOrientation = if (isTablet) {
                    ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                } else {
                    ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                },
                hideSystemBars = false
            )
        }

        when (lockMode) {
            OrientationLockMode.NONE -> {
                isFullscreen = isLandscape
            }
            OrientationLockMode.WAIT_FOR_LANDSCAPE -> {
                // Keep fullscreen active while waiting for device to physically rotate
                isFullscreen = true
            }
            OrientationLockMode.WAIT_FOR_PORTRAIT -> {
                // Keep portrait active while waiting for device to physically tilt upright
                isFullscreen = false
            }
        }

        return OrientationDecision(
            isFullscreen = isFullscreen,
            requestedOrientation = resolveOrientation(autoRotateEnabled),
            hideSystemBars = isFullscreen
        )
    }

    fun onPhysicalOrientationChanged(
        physical: PhysicalOrientation,
        autoRotateEnabled: Boolean
    ): OrientationDecision? {
        if (!canPlayLocalVideo) return null

        when (lockMode) {
            OrientationLockMode.WAIT_FOR_LANDSCAPE -> {
                // Once user physically rotates to landscape (with Auto-Rotate ON), release lock
                // so tilting back upright later naturally returns to portrait!
                if (physical == PhysicalOrientation.LANDSCAPE && autoRotateEnabled) {
                    lockMode = OrientationLockMode.NONE
                    return OrientationDecision(
                        isFullscreen = isFullscreen,
                        requestedOrientation = resolveOrientation(autoRotateEnabled),
                        hideSystemBars = isFullscreen
                    )
                }
            }
            OrientationLockMode.WAIT_FOR_PORTRAIT -> {
                // Once user tilts phone back upright to portrait, release lock so tilting sideways
                // later smoothly enters fullscreen again!
                if (physical == PhysicalOrientation.PORTRAIT) {
                    lockMode = OrientationLockMode.NONE
                    return OrientationDecision(
                        isFullscreen = false,
                        requestedOrientation = resolveOrientation(autoRotateEnabled),
                        hideSystemBars = false
                    )
                }
            }
            OrientationLockMode.NONE -> Unit
        }
        return null
    }

    private fun resolveOrientation(autoRotateEnabled: Boolean): Int {
        return when (lockMode) {
            OrientationLockMode.WAIT_FOR_LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            OrientationLockMode.WAIT_FOR_PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            OrientationLockMode.NONE -> {
                if (isFullscreen && !autoRotateEnabled) {
                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                } else {
                    ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
            }
        }
    }

    companion object {
        /**
         * Maps raw Android OrientationEventListener degrees [0..359] into a stable portrait/landscape
         * bucket with a generous deadzone (30 deg tolerance) so diagonal holds don't jitter.
         * Returns null when lying flat (ORIENTATION_UNKNOWN = -1) or in the diagonal deadzone.
         */
        fun classifySensorDegrees(degrees: Int): PhysicalOrientation? {
            if (degrees < 0) return null
            val normalized = ((degrees % 360) + 360) % 360
            return when {
                normalized <= 30 || normalized >= 330 -> PhysicalOrientation.PORTRAIT
                normalized in 60..120 || normalized in 240..300 -> PhysicalOrientation.LANDSCAPE
                else -> null
            }
        }
    }
}
