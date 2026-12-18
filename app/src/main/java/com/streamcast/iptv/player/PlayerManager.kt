package com.streamcast.iptv.player

import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.streamcast.iptv.data.BufferPreset
import com.streamcast.iptv.data.ChannelItem
import com.streamcast.iptv.data.UserSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

data class PlaybackSnapshot(
    val activeChannel: ChannelItem? = null,
    val streamUrlOverride: String? = null,
    val isPlaying: Boolean = false,
    val playWhenReady: Boolean = false,
    val playbackState: Int = Player.STATE_IDLE,
    val isBuffering: Boolean = false,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val errorMessage: String? = null
) {
    val effectiveStreamUrl: String?
        get() = streamUrlOverride ?: activeChannel?.streamUrl

    val isActiveForPipOrBackground: Boolean
        get() = activeChannel != null &&
            playWhenReady &&
            playbackState != Player.STATE_IDLE &&
            playbackState != Player.STATE_ENDED
}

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
    private var currentLoadedUrl: String? = null

    private val _playbackState = MutableStateFlow(PlaybackSnapshot())
    val playbackState: StateFlow<PlaybackSnapshot> = _playbackState.asStateFlow()

    private val _playerVersion = MutableStateFlow(0)
    val playerVersion: StateFlow<Int> = _playerVersion.asStateFlow()

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _playbackState.update { it.copy(isPlaying = isPlaying) }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            _playbackState.update { it.copy(playWhenReady = playWhenReady) }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            _playbackState.update {
                it.copy(
                    playbackState = playbackState,
                    isBuffering = playbackState == Player.STATE_BUFFERING,
                    errorMessage = if (playbackState == Player.STATE_READY) null else it.errorMessage
                )
            }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) {
                _playbackState.update {
                    it.copy(
                        videoWidth = videoSize.width,
                        videoHeight = videoSize.height
                    )
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            _playbackState.update {
                it.copy(
                    isBuffering = false,
                    errorMessage = error.localizedMessage ?: "Playback error (${error.errorCodeName})"
                )
            }
        }
    }

    fun currentPlayerOrNull(): ExoPlayer? = exoPlayer

    fun getOrCreatePlayer(
        userAgent: String,
        bufferPreset: BufferPreset = BufferPreset.BALANCED
    ): ExoPlayer {
        val ua = userAgent.ifBlank { UserSettings.DEFAULT_USER_AGENT }
        if (exoPlayer != null && currentUserAgent == ua && currentBufferPreset == bufferPreset) {
            return exoPlayer!!
        }
        releasePlayerOnly()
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

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        val player = ExoPlayer.Builder(context.applicationContext, renderersFactory)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        player.addListener(playerListener)
        exoPlayer = player
        _playerVersion.update { it + 1 }
        return player
    }

    fun setActiveChannel(channel: ChannelItem?, streamUrlOverride: String? = null) {
        _playbackState.update {
            it.copy(
                activeChannel = channel,
                streamUrlOverride = streamUrlOverride
            )
        }
    }

    fun updateActiveChannelStarred(streamUrl: String, isStarred: Boolean) {
        _playbackState.update { state ->
            val current = state.activeChannel
            if (current != null && current.streamUrl == streamUrl) {
                state.copy(activeChannel = current.copy(isStarred = isStarred))
            } else {
                state
            }
        }
    }

    fun playChannel(
        channel: ChannelItem,
        streamUrl: String,
        userAgent: String,
        bufferPreset: BufferPreset = BufferPreset.BALANCED,
        forceReload: Boolean = false
    ): ExoPlayer {
        val player = getOrCreatePlayer(userAgent, bufferPreset)
        val overrideUrl = if (streamUrl == channel.streamUrl) null else streamUrl

        // Seamless continuity: avoid reloading when transitioning PiP / Fullscreen / Background Audio
        val alreadyLoadedSameStream = !forceReload &&
            currentLoadedUrl == streamUrl &&
            player.playbackState != Player.STATE_IDLE &&
            player.playbackState != Player.STATE_ENDED &&
            _playbackState.value.errorMessage == null

        if (alreadyLoadedSameStream) {
            _playbackState.update {
                it.copy(
                    activeChannel = channel,
                    streamUrlOverride = overrideUrl,
                    isBuffering = player.playbackState == Player.STATE_BUFFERING,
                    isPlaying = player.isPlaying,
                    playWhenReady = player.playWhenReady,
                    playbackState = player.playbackState
                )
            }
            return player
        }

        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(channel.name)
            .setArtist(channel.groupName)
            .setDisplayTitle(channel.name)
            .setSubtitle(channel.groupName)
        if (channel.logoUrl.startsWith("http", ignoreCase = true)) {
            metadataBuilder.setArtworkUri(Uri.parse(channel.logoUrl))
        }

        val mediaItem = MediaItem.Builder()
            .setUri(streamUrl)
            .setMediaMetadata(metadataBuilder.build())
            .build()

        currentLoadedUrl = streamUrl
        _playbackState.update {
            it.copy(
                activeChannel = channel,
                streamUrlOverride = overrideUrl,
                isBuffering = true,
                errorMessage = null,
                playWhenReady = true
            )
        }

        player.setMediaItem(mediaItem)
        player.prepare()
        player.playWhenReady = true
        return player
    }

    fun playUrl(
        url: String,
        userAgent: String,
        bufferPreset: BufferPreset = BufferPreset.BALANCED
    ): ExoPlayer {
        val player = getOrCreatePlayer(userAgent, bufferPreset)
        currentLoadedUrl = url
        val mediaItem = MediaItem.fromUri(url)
        player.setMediaItem(mediaItem)
        player.prepare()
        player.playWhenReady = true
        return player
    }

    fun play() {
        val player = exoPlayer ?: return
        if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) {
            player.prepare()
        }
        player.playWhenReady = true
    }

    fun pause() {
        exoPlayer?.playWhenReady = false
    }

    /**
     * Fully stops local playback, clears media items, and closes the upstream IPTV HTTP connection
     * while keeping activeChannel metadata intact (essential before casting on 1-connection accounts).
     */
    fun stop() {
        currentLoadedUrl = null
        exoPlayer?.apply {
            playWhenReady = false
            stop()
            clearMediaItems()
        }
        _playbackState.update {
            it.copy(
                isPlaying = false,
                playWhenReady = false,
                playbackState = Player.STATE_IDLE,
                isBuffering = false,
                errorMessage = null
            )
        }
    }

    fun togglePlayPause() {
        val player = exoPlayer ?: return
        if (player.playWhenReady) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) {
                player.prepare()
            }
            player.play()
        }
    }

    fun stopAndClear() {
        currentLoadedUrl = null
        exoPlayer?.let { player ->
            player.playWhenReady = false
            player.stop()
            player.clearMediaItems()
        }
        _playbackState.value = PlaybackSnapshot()
    }

    fun isActivelyPlayingOrBuffering(): Boolean = _playbackState.value.isActiveForPipOrBackground

    private fun releasePlayerOnly() {
        currentLoadedUrl = null
        exoPlayer?.let { player ->
            player.removeListener(playerListener)
            player.release()
        }
        exoPlayer = null
    }

    fun release() {
        releasePlayerOnly()
        _playbackState.value = PlaybackSnapshot()
    }
}
