package com.streamcast.iptv.cast

import android.content.Context
import android.net.Uri
import com.google.android.gms.cast.HlsSegmentFormat
import com.google.android.gms.cast.HlsVideoSegmentFormat
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.common.images.WebImage
import com.streamcast.iptv.data.ChannelItem
import com.streamcast.iptv.data.UserSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class CastUiState(
    val isConnected: Boolean = false,
    val deviceName: String = "",
    val statusMessage: String? = null
)

class CastController(
    context: Context,
    private val onBeforeCast: () -> Unit = {}
) {
    private val appContext = context.applicationContext
    private val proxy = LocalCastProxy(UserSettings.DEFAULT_USER_AGENT)

    private val _state = MutableStateFlow(CastUiState())
    val state: StateFlow<CastUiState> = _state.asStateFlow()

    private var castContext: CastContext? = null
    private var lastChannel: ChannelItem? = null
    private var lastStreamUrlOverride: String? = null
    private var lastSettings: UserSettings = UserSettings()

    private val sessionListener = object : SessionManagerListener<CastSession> {
        override fun onSessionStarting(session: CastSession) {
            _state.value = _state.value.copy(statusMessage = "Connecting to TV...")
        }

        override fun onSessionStarted(session: CastSession, sessionId: String) {
            onBeforeCast()
            val name = session.castDevice?.friendlyName ?: "TV"
            _state.value = CastUiState(isConnected = true, deviceName = name, statusMessage = "Connected to $name")
            lastChannel?.let { castChannel(it, lastSettings, lastStreamUrlOverride) }
        }

        override fun onSessionStartFailed(session: CastSession, error: Int) {
            _state.value = CastUiState(isConnected = false, statusMessage = "Cast connection failed (code $error)")
        }

        override fun onSessionEnding(session: CastSession) {}

        override fun onSessionEnded(session: CastSession, error: Int) {
            proxy.stop()
            _state.value = CastUiState(isConnected = false)
        }

        override fun onSessionResuming(session: CastSession, sessionId: String) {}

        override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) {
            onBeforeCast()
            val name = session.castDevice?.friendlyName ?: "TV"
            _state.value = CastUiState(isConnected = true, deviceName = name)
            lastChannel?.let { castChannel(it, lastSettings, lastStreamUrlOverride) }
        }

        override fun onSessionResumeFailed(session: CastSession, error: Int) {
            _state.value = CastUiState(isConnected = false)
        }

        override fun onSessionSuspended(session: CastSession, reason: Int) {}
    }

    fun initialize() {
        try {
            val ctx = CastContext.getSharedInstance(appContext)
            castContext = ctx
            ctx.sessionManager.addSessionManagerListener(sessionListener, CastSession::class.java)
            val current = ctx.sessionManager.currentCastSession
            if (current != null && current.isConnected) {
                val name = current.castDevice?.friendlyName ?: "TV"
                _state.value = CastUiState(isConnected = true, deviceName = name)
            }
        } catch (_: Exception) {
            // Device without Google Play Services
        }
    }

    fun release() {
        try {
            castContext?.sessionManager?.removeSessionManagerListener(sessionListener, CastSession::class.java)
        } catch (_: Exception) {
        }
        proxy.stop()
    }

    /**
     * Remembers the currently playing channel so that if the user taps the Cast button
     * mid-playback, the channel automatically starts casting the moment the TV connects.
     */
    fun updateActiveChannel(channel: ChannelItem?, settings: UserSettings, streamUrlOverride: String? = null) {
        lastChannel = channel
        lastStreamUrlOverride = streamUrlOverride
        lastSettings = settings
    }

    /**
     * Resolves the exact target URL and MIME type that will be cast, honoring an explicit
     * manual TS/HLS override when provided.
     */
    fun resolveCastTarget(
        channel: ChannelItem,
        settings: UserSettings,
        streamUrlOverride: String? = null
    ): StreamUrlHelper.CastStreamTarget {
        val effectiveUrl = streamUrlOverride ?: channel.streamUrl
        // If the user explicitly toggled TS/HLS manually, don't force preferHlsForCast back over it
        val effectivePreferHls = if (streamUrlOverride != null) false else settings.preferHlsForCast
        return StreamUrlHelper.prepareForCast(
            originalUrl = effectiveUrl,
            contentType = channel.contentType,
            preferHls = effectivePreferHls
        )
    }

    fun castChannel(
        channel: ChannelItem,
        settings: UserSettings,
        streamUrlOverride: String? = null
    ): Boolean {
        lastChannel = channel
        lastStreamUrlOverride = streamUrlOverride
        lastSettings = settings
        val session = castContext?.sessionManager?.currentCastSession ?: return false
        if (!session.isConnected) return false

        // Ensure phone ExoPlayer closes its upstream IPTV connection BEFORE the TV connects
        onBeforeCast()

        val target = resolveCastTarget(channel, settings, streamUrlOverride)
        val isHls = target.mimeType.contains("mpegurl", ignoreCase = true)

        proxy.updateUserAgent(settings.userAgent)
        val castUrl = if (settings.useLocalCastProxy) {
            proxy.buildProxyUrl(target.url, isHls) ?: target.url
        } else {
            target.url
        }

        val metadata = MediaMetadata(MediaMetadata.MEDIA_TYPE_MOVIE).apply {
            putString(MediaMetadata.KEY_TITLE, channel.name)
            putString(MediaMetadata.KEY_SUBTITLE, channel.groupName)
            if (channel.logoUrl.startsWith("http", ignoreCase = true)) {
                addImage(WebImage(Uri.parse(channel.logoUrl)))
            }
        }

        val mediaInfoBuilder = MediaInfo.Builder(castUrl)
            .setStreamType(if (target.isLive) MediaInfo.STREAM_TYPE_LIVE else MediaInfo.STREAM_TYPE_BUFFERED)
            .setContentType(target.mimeType)
            .setMetadata(metadata)

        if (isHls) {
            // Explicitly declare MPEG-TS HLS segment format so Chromecast/Shaka initializes
            // the proper TS demuxer pipeline immediately for live UHD/HD IPTV streams.
            mediaInfoBuilder
                .setHlsSegmentFormat(HlsSegmentFormat.TS)
                .setHlsVideoSegmentFormat(HlsVideoSegmentFormat.MPEG2_TS)
        }

        val loadRequest = MediaLoadRequestData.Builder()
            .setMediaInfo(mediaInfoBuilder.build())
            .setAutoplay(true)
            .build()

        session.remoteMediaClient?.load(loadRequest)
        val deviceName = session.castDevice?.friendlyName ?: "TV"
        _state.value = CastUiState(
            isConnected = true,
            deviceName = deviceName,
            statusMessage = "Casting ${channel.name} to $deviceName"
        )
        return true
    }

    fun togglePlayPause() {
        val client = castContext?.sessionManager?.currentCastSession?.remoteMediaClient ?: return
        if (client.isPlaying) client.pause() else client.play()
    }

    fun stopCasting() {
        castContext?.sessionManager?.endCurrentSession(true)
        proxy.stop()
        _state.value = CastUiState(isConnected = false)
    }
}
