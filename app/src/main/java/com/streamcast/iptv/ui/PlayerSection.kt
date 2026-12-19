package com.streamcast.iptv.ui

import android.content.Intent
import android.graphics.Rect
import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.streamcast.iptv.cast.CastUiState
import com.streamcast.iptv.data.BufferPreset
import com.streamcast.iptv.data.ChannelItem
import com.streamcast.iptv.player.PlayerManager

@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerPanel(
    channel: ChannelItem,
    streamUrl: String,
    userAgent: String,
    bufferPreset: BufferPreset,
    playerManager: PlayerManager,
    castState: CastUiState,
    isFullscreen: Boolean,
    isInPipMode: Boolean,
    canEnterPip: Boolean,
    onToggleFullscreen: () -> Unit,
    onEnterPip: () -> Unit,
    onVideoBoundsChanged: (Rect) -> Unit,
    onToggleStarChannel: () -> Unit,
    onToggleFormat: () -> Unit,
    onCastTogglePlayPause: () -> Unit,
    onCastDisconnect: () -> Unit,
    onRecast: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val playbackSnapshot by playerManager.playbackState.collectAsState()
    var retryNonce by remember { mutableIntStateOf(0) }
    var lastHandledRetryNonce by remember { mutableIntStateOf(0) }
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }

    val exoPlayer = remember(userAgent, bufferPreset) {
        playerManager.getOrCreatePlayer(userAgent, bufferPreset)
    }

    LaunchedEffect(channel.streamUrl, streamUrl, userAgent, bufferPreset, castState.isConnected, retryNonce) {
        val forceReload = retryNonce != lastHandledRetryNonce
        lastHandledRetryNonce = retryNonce
        if (castState.isConnected) {
            playerManager.stop()
        } else {
            playerManager.playChannel(
                channel = channel,
                streamUrl = streamUrl,
                userAgent = userAgent,
                bufferPreset = bufferPreset,
                forceReload = forceReload
            )
        }
    }

    val isBuffering = !castState.isConnected && playbackSnapshot.isBuffering
    val errorMessage = if (castState.isConnected) null else playbackSnapshot.errorMessage

    val formatTag = if (streamUrl.lowercase().contains(".m3u8") ||
        streamUrl.lowercase().contains("output=m3u8")
    ) "HLS" else "TS"

    val containerModifier = if (isInPipMode || isFullscreen) {
        modifier.fillMaxSize().background(Color.Black)
    } else {
        modifier.fillMaxWidth().background(Color.Black)
    }

    Column(modifier = containerModifier) {
        val videoBoxModifier = when {
            isInPipMode -> Modifier.fillMaxSize()
            isFullscreen -> Modifier.fillMaxWidth().weight(1f)
            else -> Modifier.fillMaxWidth().aspectRatio(16f / 9f)
        }.onGloballyPositioned { coordinates ->
            if (!isInPipMode && !castState.isConnected) {
                val bounds = coordinates.boundsInWindow()
                val rect = Rect(
                    bounds.left.toInt(),
                    bounds.top.toInt(),
                    bounds.right.toInt(),
                    bounds.bottom.toInt()
                )
                if (!rect.isEmpty) {
                    onVideoBoundsChanged(rect)
                }
            }
        }

        Box(modifier = videoBoxModifier) {
            if (castState.isConnected) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(colors.surfaceContainerLow)
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.CastConnected,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(40.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Casting to ${castState.deviceName}",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onSurface
                    )
                    Text(
                        text = "${channel.name} • $formatTag",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = onCastTogglePlayPause) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Play / Pause")
                        }
                        FilledTonalButton(onClick = onRecast) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Reload")
                        }
                        OutlinedButton(onClick = onCastDisconnect) {
                            Text("Stop", color = colors.error)
                        }
                    }
                }
            } else {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            layoutParams = FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            player = exoPlayer
                            useController = !isInPipMode
                            keepScreenOn = true
                            this.resizeMode = resizeMode
                        }
                    },
                    update = { view ->
                        if (view.player !== exoPlayer) view.player = exoPlayer
                        view.resizeMode = resizeMode
                        view.useController = !isInPipMode
                        view.keepScreenOn = playbackSnapshot.isPlaying || playbackSnapshot.isBuffering
                        if (isInPipMode) {
                            view.hideController()
                        }
                    },
                    onRelease = { view ->
                        if (view.player === exoPlayer) {
                            view.player = null
                        }
                    }
                )

                if (isBuffering && errorMessage == null) {
                    CircularProgressIndicator(
                        color = colors.primary,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                if (errorMessage != null && !isInPipMode) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(colors.scrim.copy(alpha = 0.82f))
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "Stream couldn't play",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.error,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { retryNonce++ }) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Retry")
                            }
                            FilledTonalButton(onClick = onToggleFormat) {
                                Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Try TS / HLS")
                            }
                        }
                    }
                }
            }
        }

        // Compact Player Control Strip (hidden while in floating PiP mini-window)
        if (!isInPipMode) {
            Surface(color = colors.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = channel.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${channel.groupName} • $formatTag",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    IconButton(
                        onClick = onToggleStarChannel,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = if (channel.isStarred) Icons.Filled.Star else Icons.Outlined.StarOutline,
                            contentDescription = "Star channel",
                            tint = if (channel.isStarred) colors.tertiary else colors.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    IconButton(
                        onClick = onToggleFormat,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwapHoriz,
                            contentDescription = "Switch TS / HLS",
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            val intent = Intent(Intent.ACTION_VIEW).apply {
                                setDataAndType(Uri.parse(streamUrl), "video/*")
                                putExtra("title", channel.name)
                            }
                            try {
                                context.startActivity(Intent.createChooser(intent, "Open stream with..."))
                            } catch (_: Exception) {
                            }
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = "Open in external player",
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    CastMediaRouteButton()

                    if (canEnterPip && !castState.isConnected) {
                        IconButton(
                            onClick = onEnterPip,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PictureInPictureAlt,
                                contentDescription = "Picture-in-Picture",
                                tint = colors.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = onToggleFullscreen,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                            contentDescription = "Fullscreen",
                            tint = colors.onSurface,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close player",
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}
