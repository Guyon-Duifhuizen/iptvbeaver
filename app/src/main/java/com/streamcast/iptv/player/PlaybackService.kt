package com.streamcast.iptv.player

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaStyleNotificationHelper
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.streamcast.iptv.MainActivity
import com.streamcast.iptv.R
import com.streamcast.iptv.StreamCastApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Foreground media playback service that keeps IPTV audio playing when the user closes
 * the Picture-in-Picture window or turns off the screen, and provides native lock-screen
 * & notification shade controls (Play/Pause, Stop, and tap-to-enlarge back to video).
 */
@OptIn(UnstableApi::class)
class PlaybackService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var playerManager: PlayerManager
    private var mediaSession: MediaSession? = null
    private var boundPlayerVersion: Int = -1
    private var isForeground: Boolean = false

    override fun onCreate() {
        super.onCreate()
        playerManager = (application as StreamCastApp).playerManager
        createNotificationChannel()

        serviceScope.launch {
            combine(
                playerManager.playbackState,
                playerManager.playerVersion
            ) { snapshot, version ->
                snapshot to version
            }.collect { (snapshot, version) ->
                if (snapshot.activeChannel == null) {
                    if (isForeground || mediaSession != null) {
                        shutdownService()
                    }
                    return@collect
                }
                ensureMediaSession(version)
                updateNotificationForState(snapshot)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE_PLAY_PAUSE -> {
                playerManager.togglePlayPause()
                val snapshot = playerManager.playbackState.value
                if (snapshot.activeChannel != null) {
                    ensureMediaSession(playerManager.playerVersion.value)
                    updateNotificationForState(snapshot)
                } else {
                    shutdownService()
                }
            }

            ACTION_STOP -> {
                playerManager.stopAndClear()
                shutdownService()
            }

            else -> {
                val snapshot = playerManager.playbackState.value
                if (snapshot.activeChannel != null) {
                    ensureMediaSession(playerManager.playerVersion.value)
                    updateNotificationForState(snapshot, forceForeground = true)
                } else {
                    // Must satisfy startForegroundService contract before stopping
                    val fallback = buildFallbackNotification()
                    promoteToForeground(fallback)
                    shutdownService()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        // If playback is paused/idle when user swipes app from recents, clean up immediately.
        if (!playerManager.isActivelyPlayingOrBuffering()) {
            playerManager.stopAndClear()
            shutdownService()
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        releaseMediaSession()
        super.onDestroy()
    }

    private fun ensureMediaSession(playerVersion: Int) {
        val player = playerManager.currentPlayerOrNull() ?: return
        if (mediaSession != null && boundPlayerVersion == playerVersion) return

        releaseMediaSession()

        val stopCommand = SessionCommand(CUSTOM_COMMAND_STOP, Bundle.EMPTY)
        val stopButton = CommandButton.Builder()
            .setDisplayName("Stop")
            .setIconResId(R.drawable.ic_notif_stop)
            .setSessionCommand(stopCommand)
            .build()

        val callback = object : MediaSession.Callback {
            override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo
            ): MediaSession.ConnectionResult {
                val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                    .buildUpon()
                    .add(stopCommand)
                    .build()
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(sessionCommands)
                    .setCustomLayout(listOf(stopButton))
                    .build()
            }

            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle
            ): ListenableFuture<SessionResult> {
                if (customCommand.customAction == CUSTOM_COMMAND_STOP) {
                    playerManager.stopAndClear()
                    shutdownService()
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                return super.onCustomCommand(session, controller, customCommand, args)
            }
        }

        mediaSession = MediaSession.Builder(this, player)
            .setId("freecast_iptv_session_$playerVersion")
            .setSessionActivity(buildOpenAppPendingIntent())
            .setCallback(callback)
            .build()
            .also { session ->
                session.setCustomLayout(listOf(stopButton))
            }
        boundPlayerVersion = playerVersion
    }

    private fun releaseMediaSession() {
        mediaSession?.release()
        mediaSession = null
        boundPlayerVersion = -1
    }

    private fun updateNotificationForState(
        snapshot: PlaybackSnapshot,
        forceForeground: Boolean = false
    ) {
        val channel = snapshot.activeChannel ?: return
        val notification = buildPlaybackNotification(
            title = channel.name,
            subtitle = channel.groupName.ifBlank { "Playing in background" },
            isPlaying = snapshot.playWhenReady
        )

        if (snapshot.playWhenReady || forceForeground) {
            promoteToForeground(notification)
        } else {
            // Detach from foreground while paused so the user can either tap Play,
            // tap the card to enlarge video, or swipe the notification away to stop.
            if (isForeground) {
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
                isForeground = false
            }
            postNotificationIfPermitted(notification)
        }
    }

    private fun promoteToForeground(notification: Notification) {
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
            isForeground = true
        } catch (_: Exception) {
            postNotificationIfPermitted(notification)
        }
    }

    private fun postNotificationIfPermitted(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        try {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
        }
    }

    private fun buildPlaybackNotification(
        title: String,
        subtitle: String,
        isPlaying: Boolean
    ): Notification {
        val toggleIntent = Intent(this, PlaybackService::class.java).apply {
            action = ACTION_TOGGLE_PLAY_PAUSE
        }
        val togglePending = PendingIntent.getService(
            this,
            REQUEST_CODE_TOGGLE,
            toggleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, PlaybackService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            REQUEST_CODE_STOP,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val playPauseIcon = if (isPlaying) R.drawable.ic_pip_pause else R.drawable.ic_pip_play
        val playPauseLabel = if (isPlaying) "Pause" else "Play"

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_tv)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setSubText("Tap to open video")
            .setContentIntent(buildOpenAppPendingIntent())
            .setDeleteIntent(stopPending)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(isPlaying)
            .setShowWhen(false)
            .addAction(NotificationCompat.Action(playPauseIcon, playPauseLabel, togglePending))
            .addAction(NotificationCompat.Action(R.drawable.ic_notif_stop, "Stop", stopPending))

        mediaSession?.let { session ->
            builder.setStyle(
                MediaStyleNotificationHelper.MediaStyle(session)
                    .setShowActionsInCompactView(0, 1)
            )
        }

        return builder.build()
    }

    private fun buildFallbackNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_tv)
            .setContentTitle("FreeCast IPTV")
            .setContentText("Preparing playback...")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setShowWhen(false)
            .build()
    }

    private fun buildOpenAppPendingIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_FROM_NOTIFICATION, true)
        }
        return PendingIntent.getActivity(
            this,
            REQUEST_CODE_OPEN_APP,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun shutdownService() {
        releaseMediaSession()
        if (isForeground) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            isForeground = false
        }
        NotificationManagerCompat.from(this).cancel(NOTIFICATION_ID)
        stopSelf()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Media Playback",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Controls for background audio and mini-window playback"
                setShowBadge(false)
                setSound(null, null)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_ID = "freecast_playback"
        const val NOTIFICATION_ID = 4001
        const val ACTION_START_OR_UPDATE = "com.streamcast.iptv.service.START_OR_UPDATE"
        const val ACTION_TOGGLE_PLAY_PAUSE = "com.streamcast.iptv.service.TOGGLE_PLAY_PAUSE"
        const val ACTION_STOP = "com.streamcast.iptv.service.STOP"
        const val CUSTOM_COMMAND_STOP = "com.streamcast.iptv.command.STOP"
        const val EXTRA_FROM_NOTIFICATION = "extra_from_notification"

        private const val REQUEST_CODE_OPEN_APP = 2001
        private const val REQUEST_CODE_TOGGLE = 2002
        private const val REQUEST_CODE_STOP = 2003

        fun startOrUpdate(context: Context) {
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, PlaybackService::class.java).apply {
                action = ACTION_START_OR_UPDATE
            }
            try {
                ContextCompat.startForegroundService(appCtx, intent)
            } catch (_: Exception) {
                // Ignore if OS blocks background FGS start; service is normally already running from foreground.
            }
        }

        fun stop(context: Context) {
            val appCtx = context.applicationContext
            appCtx.stopService(Intent(appCtx, PlaybackService::class.java))
        }
    }
}
