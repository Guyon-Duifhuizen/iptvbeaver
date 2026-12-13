package com.streamcast.iptv.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.streamcast.iptv.data.UserSettings
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

@OptIn(UnstableApi::class)
class PlayerManager(private val context: Context) {

    private var exoPlayer: ExoPlayer? = null
    private var currentUserAgent: String = UserSettings.DEFAULT_USER_AGENT

    fun getOrCreatePlayer(userAgent: String): ExoPlayer {
        val ua = userAgent.ifBlank { UserSettings.DEFAULT_USER_AGENT }
        if (exoPlayer != null && currentUserAgent == ua) {
            return exoPlayer!!
        }
        release()
        currentUserAgent = ua

        val okHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        val dataSourceFactory = OkHttpDataSource.Factory(okHttpClient)
            .setUserAgent(ua)

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 3_000,
                /* maxBufferMs = */ 30_000,
                /* bufferForPlaybackMs = */ 1_500,
                /* bufferForPlaybackAfterRebufferMs = */ 3_000
            )
            .build()

        val player = ExoPlayer.Builder(context.applicationContext)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setLoadControl(loadControl)
            .build()

        exoPlayer = player
        return player
    }

    fun playUrl(url: String, userAgent: String): ExoPlayer {
        val player = getOrCreatePlayer(userAgent)
        val mediaItem = MediaItem.fromUri(url)
        player.setMediaItem(mediaItem)
        player.prepare()
        player.playWhenReady = true
        return player
    }

    fun pause() {
        exoPlayer?.playWhenReady = false
    }

    fun release() {
        exoPlayer?.release()
        exoPlayer = null
    }
}
