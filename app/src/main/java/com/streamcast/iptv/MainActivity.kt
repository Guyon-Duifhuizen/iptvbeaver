package com.streamcast.iptv

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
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
import com.streamcast.iptv.cast.CastController
import com.streamcast.iptv.player.PipHelper
import com.streamcast.iptv.player.PlaybackService
import com.streamcast.iptv.player.PlayerManager
import com.streamcast.iptv.ui.MainScreen
import com.streamcast.iptv.ui.MainViewModel
import com.streamcast.iptv.ui.StreamCastTheme
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private val playerManager: PlayerManager by lazy {
        (application as StreamCastApp).playerManager
    }

    private val viewModel: MainViewModel by viewModels {
        MainViewModel.Factory((application as StreamCastApp).repository, playerManager)
    }

    private lateinit var castController: CastController
    private var isFullscreen by mutableStateOf(false)
    private var isInPipMode by mutableStateOf(false)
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

        setContent {
            StreamCastTheme {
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
                        setFullscreenMode(false)
                        videoSourceRect = null
                        playerManager.stopAndClear()
                        stopPlaybackService()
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

                // Never leave Activity stuck in landscape fullscreen if playback stopped
                // (e.g. from background notification Stop button or Cast disconnect).
                if (!hasActiveChannel && isFullscreen) {
                    setFullscreenMode(false)
                }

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

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipMode = isInPictureInPictureMode

        if (!isInPictureInPictureMode) {
            if (lifecycle.currentState == Lifecycle.State.CREATED) {
                // User dismissed/closed the PiP floating window (X or drag-to-close).
                // Reset fullscreen orientation so reopening the app always starts cleanly in normal mode.
                if (isFullscreen) {
                    setFullscreenMode(false)
                }
                val keepListening = viewModel.settings.value.backgroundAudioEnabled &&
                    playerManager.isActivelyPlayingOrBuffering() &&
                    !castController.state.value.isConnected
                if (!keepListening) {
                    playerManager.pause()
                    stopPlaybackService()
                }
            } else {
                // User expanded/enlarged the PiP window back into the app!
                val hasActive = playerManager.playbackState.value.activeChannel != null
                if (!hasActive && isFullscreen) {
                    setFullscreenMode(false)
                } else {
                    applySystemBars(hidden = isFullscreen && hasActive)
                }
                updatePipParams()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            isInPipMode = isInPictureInPictureMode
        }
        val hasActive = playerManager.playbackState.value.activeChannel != null
        if (!hasActive && isFullscreen) {
            setFullscreenMode(false)
        } else if (!isInPipMode) {
            applySystemBars(hidden = isFullscreen && hasActive)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            isInPipMode = isInPictureInPictureMode
        }
        val hasActive = playerManager.playbackState.value.activeChannel != null
        if (!hasActive && isFullscreen) {
            setFullscreenMode(false)
        } else if (!isInPipMode) {
            applySystemBars(hidden = isFullscreen && hasActive)
        }
    }

    private fun setFullscreenMode(fullscreen: Boolean) {
        isFullscreen = fullscreen
        if (fullscreen) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            applySystemBars(hidden = true)
        } else {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            applySystemBars(hidden = false)
        }
    }

    private fun applySystemBars(hidden: Boolean) {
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

        // Reset fullscreen when leaving to background (covers Android 8-11 PiP dismissal
        // where onPictureInPictureModeChanged(false) fires before onStop) so reopening
        // never gets stuck in forced landscape.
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
