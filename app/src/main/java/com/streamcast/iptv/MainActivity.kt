package com.streamcast.iptv

import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.streamcast.iptv.cast.CastController
import com.streamcast.iptv.player.PlayerManager
import com.streamcast.iptv.ui.MainScreen
import com.streamcast.iptv.ui.MainViewModel
import com.streamcast.iptv.ui.StreamCastTheme

class MainActivity : AppCompatActivity() {

    private val viewModel: MainViewModel by viewModels {
        MainViewModel.Factory((application as StreamCastApp).repository)
    }

    private lateinit var playerManager: PlayerManager
    private lateinit var castController: CastController
    private var isFullscreen by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        playerManager = PlayerManager(this)
        castController = CastController(this, onBeforeCast = { playerManager.stop() })
        castController.initialize()

        setContent {
            StreamCastTheme {
                MainScreen(
                    viewModel = viewModel,
                    playerManager = playerManager,
                    castController = castController,
                    isFullscreen = isFullscreen,
                    onSetFullscreen = { fullscreen ->
                        setFullscreenMode(fullscreen)
                    }
                )
            }
        }
    }

    private fun setFullscreenMode(fullscreen: Boolean) {
        isFullscreen = fullscreen
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (fullscreen) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            playerManager.pause()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        playerManager.release()
        castController.release()
    }
}
