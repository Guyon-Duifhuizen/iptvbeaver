package com.streamcast.iptv.player

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.os.Build
import android.util.Rational
import androidx.annotation.RequiresApi
import com.streamcast.iptv.R

object PipHelper {
    const val ACTION_PIP_TOGGLE_PLAY_PAUSE = "com.streamcast.iptv.action.PIP_TOGGLE_PLAY_PAUSE"
    const val ACTION_PIP_BACKGROUND_AUDIO = "com.streamcast.iptv.action.PIP_BACKGROUND_AUDIO"

    private const val REQUEST_CODE_PLAY_PAUSE = 1001
    private const val REQUEST_CODE_BACKGROUND_AUDIO = 1002

    // Android PictureInPictureParams strictly requires aspect ratio inside [1/2.39, 2.39].
    const val MIN_ASPECT_RATIO = 0.42f
    const val MAX_ASPECT_RATIO = 2.38f

    fun clampAspectRatio(width: Int, height: Int): Rational {
        if (width <= 0 || height <= 0) return Rational(16, 9)
        val ratio = width.toFloat() / height.toFloat()
        return when {
            ratio < MIN_ASPECT_RATIO -> Rational(42, 100)
            ratio > MAX_ASPECT_RATIO -> Rational(238, 100)
            else -> Rational(width, height)
        }
    }

    fun isPipEligible(
        hasActiveChannel: Boolean,
        isCasting: Boolean,
        isPlayingOrBuffering: Boolean,
        pipEnabled: Boolean
    ): Boolean {
        return pipEnabled && hasActiveChannel && !isCasting && isPlayingOrBuffering
    }

    @RequiresApi(Build.VERSION_CODES.O)
    fun buildPipParams(
        context: Context,
        videoWidth: Int,
        videoHeight: Int,
        sourceRectHint: Rect?,
        isPlaying: Boolean,
        autoEnterEnabled: Boolean,
        backgroundAudioEnabled: Boolean
    ): PictureInPictureParams {
        val actions = buildList {
            // 1. Play / Pause action inside the floating PiP window
            val toggleIntent = Intent(ACTION_PIP_TOGGLE_PLAY_PAUSE).setPackage(context.packageName)
            val togglePending = PendingIntent.getBroadcast(
                context,
                REQUEST_CODE_PLAY_PAUSE,
                toggleIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val iconRes = if (isPlaying) R.drawable.ic_pip_pause else R.drawable.ic_pip_play
            val label = if (isPlaying) "Pause" else "Play"
            add(
                RemoteAction(
                    Icon.createWithResource(context, iconRes),
                    label,
                    label,
                    togglePending
                )
            )

            // 2. Headphones / Audio-Only action (closes mini video window and keeps listening)
            if (backgroundAudioEnabled) {
                val audioIntent = Intent(ACTION_PIP_BACKGROUND_AUDIO).setPackage(context.packageName)
                val audioPending = PendingIntent.getBroadcast(
                    context,
                    REQUEST_CODE_BACKGROUND_AUDIO,
                    audioIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                add(
                    RemoteAction(
                        Icon.createWithResource(context, R.drawable.ic_pip_headphones),
                        "Listen in background",
                        "Close mini video and keep listening",
                        audioPending
                    )
                )
            }
        }

        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(clampAspectRatio(videoWidth, videoHeight))
            .setActions(actions)

        if (sourceRectHint != null && !sourceRectHint.isEmpty) {
            builder.setSourceRectHint(sourceRectHint)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnterEnabled)
            builder.setSeamlessResizeEnabled(true)
        }

        return builder.build()
    }
}
