package com.streamcast.iptv.ui

import android.content.Intent
import android.graphics.Rect
import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.streamcast.iptv.cast.CastUiState
import com.streamcast.iptv.data.BufferPreset
import com.streamcast.iptv.data.ChannelItem
import com.streamcast.iptv.player.PlayerManager
import kotlinx.coroutines.delay

@kotlin.OptIn(ExperimentalMaterial3Api::class)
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
    var fitBannerLabel by remember { mutableStateOf<String?>(null) }

    // YouTube-style tap-to-toggle overlay state (hidden by default in fullscreen for clean edge-to-edge video)
    var controlsVisible by remember { mutableStateOf(false) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var showPlayerOptions by remember { mutableStateOf(false) }

    BackHandler(enabled = showPlayerOptions && isFullscreen && !isInPipMode) {
        showPlayerOptions = false
    }

    // Live VOD position tracking when overlay is visible
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var isVodSeekable by remember { mutableStateOf(false) }

    val exoPlayer = remember(userAgent, bufferPreset) {
        playerManager.getOrCreatePlayer(userAgent, bufferPreset)
    }

    // Briefly reveal controls when selecting a new channel in portrait, then auto-hide;
    // when switching into fullscreen, hide controls immediately so fullscreen opens clean.
    LaunchedEffect(channel.streamUrl) {
        if (!isFullscreen && !isInPipMode) {
            controlsVisible = true
            interactionTick++
        }
    }
    LaunchedEffect(isFullscreen) {
        showPlayerOptions = false
        if (isFullscreen) {
            controlsVisible = false
        }
    }
    LaunchedEffect(isInPipMode) {
        if (isInPipMode) {
            controlsVisible = false
            showPlayerOptions = false
        }
    }

    // Auto-hide controls after 3.5 seconds while actively playing (stays visible when paused or menu open)
    LaunchedEffect(
        controlsVisible,
        interactionTick,
        playbackSnapshot.playWhenReady,
        showPlayerOptions,
        castState.isConnected,
        isInPipMode
    ) {
        if (controlsVisible &&
            playbackSnapshot.playWhenReady &&
            !showPlayerOptions &&
            !castState.isConnected &&
            !isInPipMode
        ) {
            delay(3_500L)
            controlsVisible = false
        }
    }

    // Transient banner when cycling aspect ratio / zoom
    LaunchedEffect(fitBannerLabel) {
        if (fitBannerLabel != null) {
            delay(1_400L)
            fitBannerLabel = null
        }
    }

    // Poll position/duration only while controls are visible and playback is local
    LaunchedEffect(controlsVisible, exoPlayer, castState.isConnected, isInPipMode) {
        while (controlsVisible && !castState.isConnected && !isInPipMode) {
            val dur = exoPlayer.duration
            val live = exoPlayer.isCurrentMediaItemLive || channel.contentType == "LIVE"
            if (!live && dur > 0L && dur != C.TIME_UNSET) {
                isVodSeekable = true
                durationMs = dur
                positionMs = exoPlayer.currentPosition.coerceIn(0L, dur)
            } else {
                isVodSeekable = false
                durationMs = 0L
                positionMs = 0L
            }
            delay(500L)
        }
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

    val resolutionTag = remember(playbackSnapshot.videoWidth, playbackSnapshot.videoHeight) {
        val h = playbackSnapshot.videoHeight
        val w = playbackSnapshot.videoWidth
        when {
            h >= 2000 || w >= 3600 -> "4K"
            h >= 1000 -> "1080p"
            h >= 680 -> "720p"
            h > 0 -> "${h}p"
            else -> null
        }
    }

    val resizeModeLabel = when (resizeMode) {
        AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Zoom (Fill)"
        AspectRatioFrameLayout.RESIZE_MODE_FILL -> "Stretch"
        else -> "Fit"
    }

    val cycleResizeMode = {
        resizeMode = when (resizeMode) {
            AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
        fitBannerLabel = when (resizeMode) {
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Zoomed to fill"
            AspectRatioFrameLayout.RESIZE_MODE_FILL -> "Stretched to fill"
            else -> "Original fit"
        }
        interactionTick++
    }

    val openExternalPlayer = {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(streamUrl), "video/*")
            putExtra("title", channel.name)
        }
        try {
            context.startActivity(Intent.createChooser(intent, "Open stream with..."))
        } catch (_: Exception) {
        }
    }

    val videoBoxModifier = when {
        isInPipMode || isFullscreen -> modifier.fillMaxSize().background(Color.Black)
        else -> modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)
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
            CastingOverlayPanel(
                channel = channel,
                deviceName = castState.deviceName,
                formatTag = formatTag,
                onToggleStarChannel = onToggleStarChannel,
                onOpenOptions = { showPlayerOptions = true },
                onCastTogglePlayPause = onCastTogglePlayPause,
                onRecast = onRecast,
                onCastDisconnect = onCastDisconnect,
                onClose = onClose
            )
        } else {
            // Pure edge-to-edge video surface with Media3's legacy XML controller disabled
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        player = exoPlayer
                        useController = false
                        keepScreenOn = true
                        this.resizeMode = resizeMode
                    }
                },
                update = { view ->
                    if (view.player !== exoPlayer) view.player = exoPlayer
                    view.resizeMode = resizeMode
                    view.useController = false
                    view.keepScreenOn = playbackSnapshot.isPlaying || playbackSnapshot.isBuffering
                },
                onRelease = { view ->
                    if (view.player === exoPlayer) {
                        view.player = null
                    }
                }
            )

            // Instant tap-to-toggle gesture layer (disabled in PiP)
            if (!isInPipMode) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = {
                                    if (showPlayerOptions) {
                                        showPlayerOptions = false
                                    } else {
                                        controlsVisible = !controlsVisible
                                        if (controlsVisible) interactionTick++
                                    }
                                }
                            )
                        }
                )
            }

            // Buffering indicator (centered over video even when controls are hidden)
            if (isBuffering && errorMessage == null) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 3.dp,
                    modifier = Modifier
                        .size(42.dp)
                        .align(Alignment.Center)
                )
            }

            // Transient YouTube-style zoom/fit pill
            AnimatedVisibility(
                visible = fitBannerLabel != null && !isInPipMode,
                enter = fadeIn(tween(120)),
                exit = fadeOut(tween(200)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .then(if (isFullscreen) Modifier.displayCutoutPadding() else Modifier)
                    .padding(top = 14.dp)
            ) {
                Surface(
                    color = Color.Black.copy(alpha = 0.72f),
                    shape = CircleShape
                ) {
                    Text(
                        text = fitBannerLabel.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }

            // YouTube-style tap-to-show Controls Overlay (never shown in PiP or error screen)
            if (!isInPipMode && errorMessage == null) {
                val showOverlay = controlsVisible && !showPlayerOptions
                val overlayAlpha by animateFloatAsState(
                    targetValue = if (showOverlay) 1f else 0f,
                    animationSpec = tween(durationMillis = 180),
                    label = "playerOverlayAlpha"
                )

                val overlayModifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = overlayAlpha }
                    .then(
                        if (showOverlay) {
                            Modifier.background(
                                Brush.verticalGradient(
                                    0.0f to Color.Black.copy(alpha = 0.72f),
                                    0.32f to Color.Black.copy(alpha = 0.22f),
                                    0.68f to Color.Black.copy(alpha = 0.22f),
                                    1.0f to Color.Black.copy(alpha = 0.78f)
                                )
                            )
                        } else {
                            Modifier
                        }
                    )
                    .then(if (isFullscreen) Modifier.displayCutoutPadding() else Modifier)

                Box(modifier = overlayModifier) {
                    // Top Bar: Minimize (fullscreen) + Channel Title + Star + Cast + Settings + Close
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .padding(
                                horizontal = if (isFullscreen) 14.dp else 8.dp,
                                vertical = if (isFullscreen) 10.dp else 4.dp
                            ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isFullscreen) {
                            IconButton(
                                onClick = {
                                    if (!showOverlay) return@IconButton
                                    onToggleFullscreen()
                                },
                                enabled = showOverlay,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = "Exit fullscreen",
                                    tint = Color.White,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 4.dp)
                        ) {
                            Text(
                                text = channel.name,
                                style = if (isFullscreen) {
                                    MaterialTheme.typography.titleMedium
                                } else {
                                    MaterialTheme.typography.titleSmall
                                },
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (isFullscreen) {
                                Text(
                                    text = channel.groupName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.78f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        IconButton(
                            onClick = {
                                if (!showOverlay) return@IconButton
                                interactionTick++
                                onToggleStarChannel()
                            },
                            enabled = showOverlay,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                imageVector = if (channel.isStarred) Icons.Filled.Star else Icons.Outlined.StarOutline,
                                contentDescription = if (channel.isStarred) "Unstar channel" else "Star channel",
                                tint = if (channel.isStarred) colors.tertiary else Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        CastMediaRouteButton(interactive = showOverlay)

                        IconButton(
                            onClick = {
                                if (!showOverlay) return@IconButton
                                interactionTick++
                                showPlayerOptions = true
                            },
                            enabled = showOverlay,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = "Player options",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                if (!showOverlay) return@IconButton
                                onClose()
                            },
                            enabled = showOverlay,
                            modifier = Modifier.size(38.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close player",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    // Center Transport Controls (Play / Pause + optional VOD +/-10s)
                    if (!isBuffering) {
                        Row(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalArrangement = Arrangement.spacedBy(if (isFullscreen) 36.dp else 24.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isVodSeekable) {
                                IconButton(
                                    onClick = {
                                        if (!showOverlay) return@IconButton
                                        interactionTick++
                                        val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                                        exoPlayer.seekTo(target)
                                        positionMs = target
                                    },
                                    enabled = showOverlay,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.42f))
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Replay10,
                                        contentDescription = "Rewind 10 seconds",
                                        tint = Color.White,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }

                            IconButton(
                                onClick = {
                                    if (!showOverlay) return@IconButton
                                    interactionTick++
                                    playerManager.togglePlayPause()
                                },
                                enabled = showOverlay,
                                modifier = Modifier
                                    .size(if (isFullscreen) 62.dp else 52.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.52f))
                            ) {
                                Icon(
                                    imageVector = if (playbackSnapshot.playWhenReady) {
                                        Icons.Rounded.Pause
                                    } else {
                                        Icons.Rounded.PlayArrow
                                    },
                                    contentDescription = if (playbackSnapshot.playWhenReady) "Pause" else "Play",
                                    tint = Color.White,
                                    modifier = Modifier.size(if (isFullscreen) 36.dp else 30.dp)
                                )
                            }

                            if (isVodSeekable) {
                                IconButton(
                                    onClick = {
                                        if (!showOverlay) return@IconButton
                                        interactionTick++
                                        val target = (exoPlayer.currentPosition + 10_000L)
                                            .coerceAtMost(durationMs)
                                        exoPlayer.seekTo(target)
                                        positionMs = target
                                    },
                                    enabled = showOverlay,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.42f))
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Forward10,
                                        contentDescription = "Forward 10 seconds",
                                        tint = Color.White,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Bottom Bar: LIVE / VOD progress + PiP + Screen Fit (fullscreen) + Fullscreen Toggle
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .padding(
                                horizontal = if (isFullscreen) 16.dp else 10.dp,
                                vertical = if (isFullscreen) 10.dp else 4.dp
                            )
                    ) {
                        if (isVodSeekable && durationMs > 0L) {
                            Slider(
                                value = (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f),
                                onValueChange = { fraction ->
                                    if (!showOverlay) return@Slider
                                    interactionTick++
                                    val target = (fraction * durationMs).toLong()
                                    positionMs = target
                                    exoPlayer.seekTo(target)
                                },
                                enabled = showOverlay,
                                colors = SliderDefaults.colors(
                                    thumbColor = Color(0xFFFF3B30),
                                    activeTrackColor = Color(0xFFFF3B30),
                                    inactiveTrackColor = Color.White.copy(alpha = 0.35f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(24.dp)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isVodSeekable && durationMs > 0L) {
                                Text(
                                    text = "${formatDurationMs(positionMs)} / ${formatDurationMs(durationMs)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White
                                )
                            } else {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.45f))
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFFFF3B30))
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = "LIVE",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                            }

                            Spacer(Modifier.width(8.dp))

                            val badgeText = listOfNotNull(resolutionTag, formatTag).joinToString(" • ")
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.82f),
                                maxLines = 1
                            )

                            Spacer(Modifier.weight(1f))

                            if (canEnterPip) {
                                IconButton(
                                    onClick = {
                                        if (!showOverlay) return@IconButton
                                        onEnterPip()
                                    },
                                    enabled = showOverlay,
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PictureInPictureAlt,
                                        contentDescription = "Picture-in-Picture",
                                        tint = Color.White,
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                            }

                            if (isFullscreen) {
                                IconButton(
                                    onClick = {
                                        if (!showOverlay) return@IconButton
                                        cycleResizeMode()
                                    },
                                    enabled = showOverlay,
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AspectRatio,
                                        contentDescription = "Change video fit",
                                        tint = Color.White,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }

                            IconButton(
                                onClick = {
                                    if (!showOverlay) return@IconButton
                                    onToggleFullscreen()
                                },
                                enabled = showOverlay,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = if (isFullscreen) {
                                        Icons.Rounded.FullscreenExit
                                    } else {
                                        Icons.Rounded.Fullscreen
                                    },
                                    contentDescription = if (isFullscreen) "Exit fullscreen" else "Enter fullscreen",
                                    tint = Color.White,
                                    modifier = Modifier.size(25.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Stream error overlay (always includes Close X & Exit Fullscreen so user is never trapped)
            if (errorMessage != null && !isInPipMode) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(colors.scrim.copy(alpha = 0.86f))
                        .then(if (isFullscreen) Modifier.displayCutoutPadding() else Modifier)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopEnd)
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.End
                    ) {
                        if (isFullscreen) {
                            IconButton(onClick = onToggleFullscreen) {
                                Icon(
                                    imageVector = Icons.Rounded.FullscreenExit,
                                    contentDescription = "Exit fullscreen",
                                    tint = Color.White
                                )
                            }
                        }
                        IconButton(onClick = onClose) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close player",
                                tint = Color.White
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 20.dp),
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
                                Icon(
                                    Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Retry")
                            }
                            FilledTonalButton(onClick = onToggleFormat) {
                                Icon(
                                    Icons.Rounded.SwapHoriz,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Try ${if (formatTag == "TS") "HLS" else "TS"}")
                            }
                        }
                    }
                }
            }

            // Fullscreen In-Player YouTube-style Options Panel (stays inside immersive window with zero system-bar flicker)
            AnimatedVisibility(
                visible = showPlayerOptions && isFullscreen && !isInPipMode,
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(150)),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.56f))
                        .clickable { showPlayerOptions = false }
                        .displayCutoutPadding()
                        .padding(16.dp),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Surface(
                        color = colors.surfaceContainerHigh,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .widthIn(min = 280.dp, max = 340.dp)
                            .fillMaxHeight(0.92f)
                            .clickable(enabled = false) {}
                    ) {
                        PlayerOptionsList(
                            channel = channel,
                            formatTag = formatTag,
                            resizeModeLabel = resizeModeLabel,
                            isCasting = castState.isConnected,
                            canEnterPip = canEnterPip,
                            onToggleFormat = {
                                showPlayerOptions = false
                                onToggleFormat()
                            },
                            onCycleResizeMode = {
                                showPlayerOptions = false
                                cycleResizeMode()
                            },
                            onReload = {
                                showPlayerOptions = false
                                retryNonce++
                            },
                            onOpenExternal = {
                                showPlayerOptions = false
                                openExternalPlayer()
                            },
                            onEnterPip = {
                                showPlayerOptions = false
                                onEnterPip()
                            },
                            onToggleStar = {
                                showPlayerOptions = false
                                onToggleStarChannel()
                            },
                            onClosePlayer = {
                                showPlayerOptions = false
                                onClose()
                            },
                            onDismiss = { showPlayerOptions = false }
                        )
                    }
                }
            }
        }
    }

    // Portrait YouTube-style Bottom Sheet for Player Options (triggered by gear icon on the video)
    if (showPlayerOptions && !isFullscreen && !isInPipMode) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showPlayerOptions = false },
            sheetState = sheetState,
            containerColor = colors.surfaceContainerHigh
        ) {
            PlayerOptionsList(
                channel = channel,
                formatTag = formatTag,
                resizeModeLabel = resizeModeLabel,
                isCasting = castState.isConnected,
                canEnterPip = canEnterPip,
                onToggleFormat = {
                    showPlayerOptions = false
                    onToggleFormat()
                },
                onCycleResizeMode = {
                    showPlayerOptions = false
                    cycleResizeMode()
                },
                onReload = {
                    showPlayerOptions = false
                    if (castState.isConnected) onRecast() else retryNonce++
                },
                onOpenExternal = {
                    showPlayerOptions = false
                    openExternalPlayer()
                },
                onEnterPip = {
                    showPlayerOptions = false
                    onEnterPip()
                },
                onToggleStar = {
                    showPlayerOptions = false
                    onToggleStarChannel()
                },
                onClosePlayer = {
                    showPlayerOptions = false
                    onClose()
                },
                onDismiss = { showPlayerOptions = false }
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun CastingOverlayPanel(
    channel: ChannelItem,
    deviceName: String,
    formatTag: String,
    onToggleStarChannel: () -> Unit,
    onOpenOptions: () -> Unit,
    onCastTogglePlayPause: () -> Unit,
    onRecast: () -> Unit,
    onCastDisconnect: () -> Unit,
    onClose: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.surfaceContainerLow)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopEnd)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onToggleStarChannel, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = if (channel.isStarred) Icons.Filled.Star else Icons.Outlined.StarOutline,
                    contentDescription = "Star channel",
                    tint = if (channel.isStarred) colors.tertiary else colors.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            CastMediaRouteButton(interactive = true)
            IconButton(onClick = onOpenOptions, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = "Player options",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close player",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Default.CastConnected,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(32.dp)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Casting to $deviceName",
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface
            )
            Text(
                text = "${channel.name} • $formatTag",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onCastTogglePlayPause) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Play / Pause")
                }
                FilledTonalButton(onClick = onRecast) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Reload")
                }
                OutlinedButton(onClick = onCastDisconnect) {
                    Text("Stop", color = colors.error)
                }
            }
        }
    }
}

@Composable
private fun PlayerOptionsList(
    channel: ChannelItem,
    formatTag: String,
    resizeModeLabel: String,
    isCasting: Boolean,
    canEnterPip: Boolean,
    onToggleFormat: () -> Unit,
    onCycleResizeMode: () -> Unit,
    onReload: () -> Unit,
    onOpenExternal: () -> Unit,
    onEnterPip: () -> Unit,
    onToggleStar: () -> Unit,
    onClosePlayer: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 6.dp),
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
                    text = channel.groupName,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Dismiss",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        HorizontalDivider(
            color = colors.outlineVariant.copy(alpha = 0.5f),
            modifier = Modifier.padding(vertical = 4.dp)
        )

        PlayerOptionRow(
            icon = Icons.Rounded.SwapHoriz,
            title = "Stream format",
            value = "$formatTag (tap to switch)",
            onClick = onToggleFormat
        )
        if (!isCasting) {
            PlayerOptionRow(
                icon = Icons.Rounded.AspectRatio,
                title = "Screen fit",
                value = resizeModeLabel,
                onClick = onCycleResizeMode
            )
        }
        PlayerOptionRow(
            icon = Icons.Rounded.Refresh,
            title = "Reload stream",
            value = null,
            onClick = onReload
        )
        if (canEnterPip && !isCasting) {
            PlayerOptionRow(
                icon = Icons.Rounded.PictureInPictureAlt,
                title = "Picture-in-Picture",
                value = null,
                onClick = onEnterPip
            )
        }
        PlayerOptionRow(
            icon = if (channel.isStarred) Icons.Filled.Star else Icons.Outlined.StarOutline,
            title = if (channel.isStarred) "Remove from Starred" else "Add to Starred",
            value = null,
            iconTint = if (channel.isStarred) colors.tertiary else colors.onSurface,
            onClick = onToggleStar
        )
        PlayerOptionRow(
            icon = Icons.AutoMirrored.Rounded.OpenInNew,
            title = "Open in external player",
            value = null,
            onClick = onOpenExternal
        )
        PlayerOptionRow(
            icon = Icons.Rounded.Close,
            title = "Close player",
            value = null,
            iconTint = colors.error,
            titleColor = colors.error,
            onClick = onClosePlayer
        )
    }
}

@Composable
private fun PlayerOptionRow(
    icon: ImageVector,
    title: String,
    value: String?,
    onClick: () -> Unit,
    iconTint: Color = MaterialTheme.colorScheme.onSurface,
    titleColor: Color = MaterialTheme.colorScheme.onSurface
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(14.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = titleColor,
            modifier = Modifier.weight(1f)
        )
        if (value != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
        }
    }
}

private fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSec / 3600L
    val minutes = (totalSec % 3600L) / 60L
    val seconds = totalSec % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}
