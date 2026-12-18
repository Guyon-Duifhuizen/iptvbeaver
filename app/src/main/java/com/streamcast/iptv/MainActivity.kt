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
                        PlaybackService.startOrUpdate(this@MainActivity)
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
                PlaybackService.stop(this)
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
                            updatePipParams()
                        }
                    },
                    onStopPlayback = {
                        setFullscreenMode(false)
                        playerManager.stopAndClear()
                        PlaybackService.stop(this)
                    }
                )
            }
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
                val localPlaying = playback.activeChannel != null && !cast.isConnected
                if (localPlaying && playback.playWhenReady) {
                    maybeRequestNotificationPermission()
                    // Start the foreground media service while in foreground so closing PiP
                    // or locking the screen keeps audio playing reliably on Android 12-15.
                    if (settings.backgroundAudioEnabled &&
                        lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                    ) {
                        PlaybackService.startOrUpdate(this@MainActivity)
                    }
                } else if (!localPlaying) {
                    PlaybackService.stop(this@MainActivity)
                }

                updatePipParams()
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

        val playback = playerManager.playbackState.value
        val settings = viewModel.settings.value
        val autoEnter = isCurrentlyEligibleForAutoPip()

        try {
            val params = PipHelper.buildPipParams(
                context = this,
                videoWidth = playback.videoWidth,
                videoHeight = playback.videoHeight,
                sourceRectHint = videoSourceRect,
                isPlaying = playback.playWhenReady,
                autoEnterEnabled = autoEnter,
                backgroundAudioEnabled = settings.backgroundAudioEnabled
            )
            setPictureInPictureParams(params)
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
            PlaybackService.startOrUpdate(this)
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
                // User dismissed/closed the PiP floating window (X or drag-to-close)
                val keepListening = viewModel.settings.value.backgroundAudioEnabled &&
                    playerManager.isActivelyPlayingOrBuffering() &&
                    !castController.state.value.isConnected
                if (!keepListening) {
                    playerManager.pause()
                    PlaybackService.stop(this)
                }
            } else {
                // User expanded/enlarged the PiP window back into the app!
                if (isFullscreen) {
                    applySystemBars(hidden = true)
                }
                updatePipParams()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (isFullscreen && !isInPipMode) {
            applySystemBars(hidden = true)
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

        val settings = viewModel.settings.value
        val isLocalPlayback = playerManager.playbackState.value.activeChannel != null &&
            !castController.state.value.isConnected

        if (isLocalPlayback && playerManager.isActivelyPlayingOrBuffering()) {
            if (!settings.backgroundAudioEnabled) {
                playerManager.pause()
                PlaybackService.stop(this)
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
        if (!isChangingConfigurations && !playerManager.isActivelyPlayingOrBuffering()) {
            PlaybackService.stop(this)
        }
        super.onDestroy()
    }
}
