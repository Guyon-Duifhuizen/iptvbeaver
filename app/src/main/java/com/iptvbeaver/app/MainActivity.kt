package com.iptvbeaver.app

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Rect
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.OrientationEventListener
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.iptvbeaver.app.cast.CastController
import com.iptvbeaver.app.player.OrientationDecision
import com.iptvbeaver.app.player.PhysicalOrientation
import com.iptvbeaver.app.player.PipHelper
import com.iptvbeaver.app.player.PlaybackService
import com.iptvbeaver.app.player.PlayerManager
import com.iptvbeaver.app.player.PlayerOrientationController
import com.iptvbeaver.app.ui.IptvBeaverTheme
import com.iptvbeaver.app.ui.MainScreen
import com.iptvbeaver.app.ui.MainViewModel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private val playerManager: PlayerManager by lazy {
        (application as IptvBeaverApp).playerManager
    }

    private val viewModel: MainViewModel by viewModels {
        MainViewModel.Factory(
            (application as IptvBeaverApp).repository,
            playerManager,
            (application as IptvBeaverApp).backupManager
        )
    }

    private lateinit var castController: CastController
    private lateinit var orientationController: PlayerOrientationController
    private var orientationEventListener: OrientationEventListener? = null
    private var pendingPhysicalOrientation: PhysicalOrientation? = null
    private var pendingPhysicalSinceMs: Long = 0L

    private var isFullscreen by mutableStateOf(false)
    private var isInPipMode by mutableStateOf(false)
    private var isSettingsOpen: Boolean = false
    private var videoSourceRect: Rect? = null
    private var requestedNotificationPermission = false
    private var isPlaybackServiceActive = false
    private var lastPipConfig: PipConfig? = null

    private data class PipConfig(
        val videoWidth: Int,
        val videoHeight: Int,
        val sourceRect: Rect?,
        val isPlaying: Boolean,
        val autoEnterEnabled: Boolean,
        val backgroundAudioEnabled: Boolean
    )

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Service still runs cleanly even if notification permission is declined */ }

    private val pipActionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                PipHelper.ACTION_PIP_TOGGLE_PLAY_PAUSE -> {
                    playerManager.togglePlayPause()
                    updatePipParams()
                }

                PipHelper.ACTION_PIP_BACKGROUND_AUDIO -> {
                    // Close the floating video window while keeping audio playing in the background
                    if (playerManager.playbackState.value.activeChannel != null &&
                        !castController.state.value.isConnected
                    ) {
                        ensurePlaybackServiceStarted()
                    }
                    if (isFullscreen) {
                        setFullscreenMode(false)
                    }
                    moveTaskToBack(true)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val isTablet = resources.configuration.smallestScreenWidthDp >= 600
        orientationController = PlayerOrientationController(isTablet = isTablet)
        orientationController.syncConfigOrientation(
            resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        )
        setupOrientationListener()

        castController = CastController(
            this,
            onBeforeCast = {
                playerManager.stop()
                stopPlaybackService()
            }
        )
        castController.initialize()

        registerPipActionReceiver()
        observePlaybackAndPipState()
        syncOrientationContext()

        setContent {
            IptvBeaverTheme {
                MainScreen(
                    viewModel = viewModel,
                    playerManager = playerManager,
                    castController = castController,
                    isFullscreen = isFullscreen,
                    isInPipMode = isInPipMode,
                    canEnterPip = isPipSupportedOnDevice(),
                    onSetFullscreen = { fullscreen ->
                        setFullscreenMode(fullscreen)
                    },
                    onSettingsVisibleChanged = { visible ->
                        if (isSettingsOpen != visible) {
                            isSettingsOpen = visible
                            syncOrientationContext()
                        }
                    },
                    onEnterPip = {
                        enterPipMode()
                    },
                    onVideoBoundsChanged = { rect ->
                        if (videoSourceRect != rect) {
                            videoSourceRect = rect
                            if (playerManager.playbackState.value.activeChannel != null) {
                                updatePipParams()
                            }
                        }
                    },
                    onStopPlayback = {
                        videoSourceRect = null
                        playerManager.stopAndClear()
                        stopPlaybackService()
                        syncOrientationContext()
                        updatePipParams()
                    }
                )
            }
        }
    }

    private fun ensurePlaybackServiceStarted() {
        if (!isPlaybackServiceActive) {
            isPlaybackServiceActive = true
            PlaybackService.startOrUpdate(this)
        }
    }

    private fun stopPlaybackService() {
        if (isPlaybackServiceActive) {
            isPlaybackServiceActive = false
            PlaybackService.stop(this)
        }
    }

    private fun registerPipActionReceiver() {
        val filter = IntentFilter().apply {
            addAction(PipHelper.ACTION_PIP_TOGGLE_PLAY_PAUSE)
            addAction(PipHelper.ACTION_PIP_BACKGROUND_AUDIO)
        }
        ContextCompat.registerReceiver(
            this,
            pipActionReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    private fun setupOrientationListener() {
        orientationEventListener = object : OrientationEventListener(this, SensorManager.SENSOR_DELAY_UI) {
            override fun onOrientationChanged(orientation: Int) {
                if (isInPipMode) return
                val classified = PlayerOrientationController.classifySensorDegrees(orientation) ?: return
                val now = SystemClock.elapsedRealtime()
                if (classified != pendingPhysicalOrientation) {
                    pendingPhysicalOrientation = classified
                    pendingPhysicalSinceMs = now
                    return
                }
                if (now - pendingPhysicalSinceMs < 250L) return

                val decision = orientationController.onPhysicalOrientationChanged(
                    physical = classified,
                    autoRotateEnabled = isSystemAutoRotateEnabled()
                )
                if (decision != null) {
                    applyOrientationDecision(decision)
                }
            }
        }
    }

    private fun isSystemAutoRotateEnabled(): Boolean {
        return try {
            Settings.System.getInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
        } catch (_: Exception) {
            true
        }
    }

    private fun syncOrientationContext() {
        val playback = playerManager.playbackState.value
        val hasLocalVideo = playback.activeChannel != null && !castController.state.value.isConnected
        val decision = orientationController.updatePlaybackContext(
            hasLocalVideo = hasLocalVideo,
            isInPipMode = isInPipMode,
            isSettingsOpen = isSettingsOpen,
            autoRotateEnabled = isSystemAutoRotateEnabled()
        )
        applyOrientationDecision(decision)
    }

    private fun applyOrientationDecision(decision: OrientationDecision) {
        isFullscreen = decision.isFullscreen
        if (!isInPipMode && requestedOrientation != decision.requestedOrientation) {
            requestedOrientation = decision.requestedOrientation
        }
        if (!isInPipMode) {
            applySystemBars(hidden = decision.hideSystemBars)
        }
    }

    private fun observePlaybackAndPipState() {
        lifecycleScope.launch {
            combine(
                playerManager.playbackState,
                viewModel.settings,
                castController.state
            ) { playback, settings, cast ->
                Triple(playback, settings, cast)
            }.collect { (playback, settings, cast) ->
                val hasActiveChannel = playback.activeChannel != null
                val localPlaying = hasActiveChannel && !cast.isConnected

                syncOrientationContext()

                if (localPlaying && settings.backgroundAudioEnabled && playback.playWhenReady) {
                    maybeRequestNotificationPermission()
                    // Start foreground media service once while in foreground so closing PiP
                    // or locking screen keeps audio playing reliably on Android 12-15.
                    if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                        ensurePlaybackServiceStarted()
                    }
                } else if (!localPlaying || !settings.backgroundAudioEnabled) {
                    stopPlaybackService()
                }

                // Avoid redundant setPictureInPictureParams IPC during cold launch when idle;
                // always update while a channel is active or to clear a previously enabled auto-PiP state.
                if (hasActiveChannel || lastPipConfig?.autoEnterEnabled == true) {
                    updatePipParams()
                }
            }
        }
    }

    private fun maybeRequestNotificationPermission() {
        if (requestedNotificationPermission) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                requestedNotificationPermission = true
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun isPipSupportedOnDevice(): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }

    private fun isCurrentlyEligibleForAutoPip(): Boolean {
        val playback = playerManager.playbackState.value
        val settings = viewModel.settings.value
        val isCasting = castController.state.value.isConnected
        return PipHelper.isPipEligible(
            hasActiveChannel = playback.activeChannel != null,
            isCasting = isCasting,
            isPlayingOrBuffering = playback.isActiveForPipOrBackground,
            pipEnabled = settings.pipEnabled
        )
    }

    private fun updatePipParams() {
        if (!isPipSupportedOnDevice()) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (isFinishing || isDestroyed) return

        val playback = playerManager.playbackState.value
        val settings = viewModel.settings.value
        val autoEnter = isCurrentlyEligibleForAutoPip()
        val rectCopy = videoSourceRect?.let { Rect(it) }

        val nextConfig = PipConfig(
            videoWidth = playback.videoWidth,
            videoHeight = playback.videoHeight,
            sourceRect = rectCopy,
            isPlaying = playback.playWhenReady,
            autoEnterEnabled = autoEnter,
            backgroundAudioEnabled = settings.backgroundAudioEnabled
        )
        if (nextConfig == lastPipConfig) return

        try {
            val params = PipHelper.buildPipParams(
                context = this,
                videoWidth = nextConfig.videoWidth,
                videoHeight = nextConfig.videoHeight,
                sourceRectHint = nextConfig.sourceRect,
                isPlaying = nextConfig.isPlaying,
                autoEnterEnabled = nextConfig.autoEnterEnabled,
                backgroundAudioEnabled = nextConfig.backgroundAudioEnabled
            )
            setPictureInPictureParams(params)
            lastPipConfig = nextConfig
        } catch (_: IllegalStateException) {
            // Activity might be finishing or in a transient window state
        }
    }

    private fun enterPipMode() {
        if (!isPipSupportedOnDevice()) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val playback = playerManager.playbackState.value
        if (playback.activeChannel == null || castController.state.value.isConnected) return

        val settings = viewModel.settings.value
        if (settings.backgroundAudioEnabled && playback.playWhenReady) {
            ensurePlaybackServiceStarted()
        }

        try {
            val params = PipHelper.buildPipParams(
                context = this,
                videoWidth = playback.videoWidth,
                videoHeight = playback.videoHeight,
                sourceRectHint = videoSourceRect,
                isPlaying = playback.playWhenReady,
                autoEnterEnabled = isCurrentlyEligibleForAutoPip(),
                backgroundAudioEnabled = settings.backgroundAudioEnabled
            )
            enterPictureInPictureMode(params)
        } catch (_: Exception) {
            // Device policy or windowing mode denied PiP
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // On Android 12+ (API 31+), setAutoEnterEnabled(true) handles leaving the app with
        // a smooth system transition. On Android 8.0-11, trigger PiP here.
        if (Build.VERSION.SDK_INT in Build.VERSION_CODES.O until Build.VERSION_CODES.S) {
            if (isCurrentlyEligibleForAutoPip()) {
                enterPipMode()
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (isInPipMode) return
        val isLandscape = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
        val decision = orientationController.onConfigurationOrientationChanged(
            isLandscape = isLandscape,
            autoRotateEnabled = isSystemAutoRotateEnabled()
        )
        applyOrientationDecision(decision)
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipMode = isInPictureInPictureMode

        if (!isInPictureInPictureMode) {
            orientationController.syncConfigOrientation(
                newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
            )
            if (lifecycle.currentState == Lifecycle.State.CREATED) {
                // User dismissed/closed the PiP floating window (X or drag-to-close).
                // Reset fullscreen orientation so reopening the app always starts cleanly in portrait.
                setFullscreenMode(false)
                val keepListening = viewModel.settings.value.backgroundAudioEnabled &&
                    playerManager.isActivelyPlayingOrBuffering() &&
                    !castController.state.value.isConnected
                if (!keepListening) {
                    playerManager.pause()
                    stopPlaybackService()
                }
            } else {
                // User expanded/enlarged the PiP window back into the app!
                syncOrientationContext()
                updatePipParams()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            isInPipMode = isInPictureInPictureMode
        }
        orientationController.syncConfigOrientation(
            resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        )
        syncOrientationContext()
        orientationEventListener?.let { listener ->
            if (listener.canDetectOrientation()) {
                listener.enable()
            }
        }
    }

    override fun onPause() {
        orientationEventListener?.disable()
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            isInPipMode = isInPictureInPictureMode
        }
        syncOrientationContext()
    }

    private fun setFullscreenMode(fullscreen: Boolean) {
        val decision = orientationController.onUserToggleFullscreen(
            enterFullscreen = fullscreen,
            autoRotateEnabled = isSystemAutoRotateEnabled()
        )
        applyOrientationDecision(decision)
    }

    private fun applySystemBars(hidden: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val targetCutoutMode = if (hidden) {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            } else {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
            }
            if (window.attributes.layoutInDisplayCutoutMode != targetCutoutMode) {
                window.attributes = window.attributes.apply {
                    layoutInDisplayCutoutMode = targetCutoutMode
                }
            }
        }
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
        if (hidden) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && isInPictureInPictureMode) return

        // Reset fullscreen when leaving to background so reopening never gets stuck in landscape.
        if (isFullscreen) {
            setFullscreenMode(false)
        }

        val settings = viewModel.settings.value
        val isLocalPlayback = playerManager.playbackState.value.activeChannel != null &&
            !castController.state.value.isConnected

        if (isLocalPlayback && playerManager.isActivelyPlayingOrBuffering()) {
            if (!settings.backgroundAudioEnabled) {
                playerManager.pause()
                stopPlaybackService()
            }
            // When backgroundAudioEnabled is true, PlaybackService continues playing audio
            // seamlessly with notification + lock-screen controls!
        }
    }

    override fun onDestroy() {
        orientationEventListener?.disable()
        orientationEventListener = null
        try {
            unregisterReceiver(pipActionReceiver)
        } catch (_: IllegalArgumentException) {
        }
        castController.release()
        val hasChannel = playerManager.playbackState.value.activeChannel != null
        val keepBg = viewModel.settings.value.backgroundAudioEnabled && hasChannel
        if (!isChangingConfigurations && !keepBg) {
            stopPlaybackService()
        }
        super.onDestroy()
    }
}
