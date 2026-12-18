package com.streamcast.iptv.player

import android.content.Context
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.streamcast.iptv.data.BufferPreset
import com.streamcast.iptv.data.UserSettings
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

@OptIn(UnstableApi::class)
class PlayerManager(private val context: Context) {

    // Shared OkHttp client with connection pooling for faster channel switching
    private val sharedOkHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(5, 5, TimeUnit.MINUTES))
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private var exoPlayer: ExoPlayer? = null
    private var currentUserAgent: String = UserSettings.DEFAULT_USER_AGENT
    private var currentBufferPreset: BufferPreset = BufferPreset.BALANCED

    fun getOrCreatePlayer(
        userAgent: String,
        bufferPreset: BufferPreset = BufferPreset.BALANCED
    ): ExoPlayer {
        val ua = userAgent.ifBlank { UserSettings.DEFAULT_USER_AGENT }
        if (exoPlayer != null && currentUserAgent == ua && currentBufferPreset == bufferPreset) {
            return exoPlayer!!
        }
        release()
        currentUserAgent = ua
        currentBufferPreset = bufferPreset

        val dataSourceFactory = OkHttpDataSource.Factory(sharedOkHttpClient)
            .setUserAgent(ua)

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ bufferPreset.minBufferMs,
                /* maxBufferMs = */ bufferPreset.maxBufferMs,
                /* bufferForPlaybackMs = */ bufferPreset.playbackStartMs,
                /* bufferForPlaybackAfterRebufferMs = */ bufferPreset.rebufferMs
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        // Hardware MediaCodec decoder fallback; only force async queueing on Android 12+ (API 31+)
        // where platform async MediaCodec is stable and avoids A/V sync quirks on older decoders.
        val renderersFactory = DefaultRenderersFactory(context.applicationContext)
            .setEnableDecoderFallback(true)
            .apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    forceEnableMediaCodecAsynchronousQueueing()
                }
            }

        val player = ExoPlayer.Builder(context.applicationContext, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setLoadControl(loadControl)
            .build()

        exoPlayer = player
        return player
    }

    fun playUrl(
        url: String,
        userAgent: String,
        bufferPreset: BufferPreset = BufferPreset.BALANCED
    ): ExoPlayer {
        val player = getOrCreatePlayer(userAgent, bufferPreset)
        val mediaItem = MediaItem.fromUri(url)
        player.setMediaItem(mediaItem)
        player.prepare()
        player.playWhenReady = true
        return player
    }

    fun pause() {
        exoPlayer?.playWhenReady = false
    }

    /**
     * Fully stops playback, clears media items, and closes the upstream IPTV HTTP connection.
     * Essential before casting (many IPTV accounts enforce a strict 1-connection limit) and
     * prevents background UHD buffering while the TV is streaming.
     */
    fun stop() {
        exoPlayer?.apply {
            playWhenReady = false
            stop()
            clearMediaItems()
        }
    }

    fun release() {
        exoPlayer?.release()
        exoPlayer = null
    }
}
