package com.iptvbeaver.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.iptvbeaver.app.BuildConfig
import com.iptvbeaver.app.data.BufferPreset
import com.iptvbeaver.app.data.UserSettings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: UserSettings,
    syncState: SyncState,
    onBack: () -> Unit,
    onSyncPlaylist: (url: String, userAgent: String) -> Unit,
    onSaveSettings: (
        preferHls: Boolean,
        useProxy: Boolean,
        userAgent: String,
        bufferPreset: BufferPreset,
        pipEnabled: Boolean,
        backgroundAudioEnabled: Boolean
    ) -> Unit
) {
    val colors = MaterialTheme.colorScheme

    var playlistUrl by remember(settings.playlistUrl) { mutableStateOf(settings.playlistUrl) }
    var userAgent by remember(settings.userAgent) { mutableStateOf(settings.userAgent) }
    var preferHls by remember(settings.preferHlsForCast) { mutableStateOf(settings.preferHlsForCast) }
    var useProxy by remember(settings.useLocalCastProxy) { mutableStateOf(settings.useLocalCastProxy) }
    var bufferPreset by remember(settings.bufferPreset) { mutableStateOf(settings.bufferPreset) }
    var pipEnabled by remember(settings.pipEnabled) { mutableStateOf(settings.pipEnabled) }
    var backgroundAudioEnabled by remember(settings.backgroundAudioEnabled) {
        mutableStateOf(settings.backgroundAudioEnabled)
    }
    var showAdvanced by remember { mutableStateOf(false) }

    fun persist(
        nextPreferHls: Boolean = preferHls,
        nextUseProxy: Boolean = useProxy,
        nextUserAgent: String = userAgent,
        nextBufferPreset: BufferPreset = bufferPreset,
        nextPipEnabled: Boolean = pipEnabled,
        nextBgAudio: Boolean = backgroundAudioEnabled
    ) {
        onSaveSettings(
            nextPreferHls,
            nextUseProxy,
            nextUserAgent,
            nextBufferPreset,
            nextPipEnabled,
            nextBgAudio
        )
    }

    Scaffold(
        containerColor = colors.surface,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.surface,
                    titleContentColor = colors.onSurface,
                    navigationIconContentColor = colors.onSurface
                ),
                navigationIcon = {
                    IconButton(
                        enabled = !syncState.isSyncing,
                        onClick = {
                            persist()
                            onBack()
                        }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                title = { Text("Settings", style = MaterialTheme.typography.titleLarge) }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Section 1: Playlist
            SettingsSectionHeader("Playlist")
            Surface(
                color = colors.surfaceContainerLow,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = playlistUrl,
                        onValueChange = { playlistUrl = it },
                        label = { Text("M3U / Xtream URL") },
                        placeholder = { Text("http://.../get.php?username=...&type=m3u_plus") },
                        maxLines = 3,
                        enabled = !syncState.isSyncing,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = {
                            persist()
                            onSyncPlaylist(playlistUrl, userAgent)
                        },
                        enabled = !syncState.isSyncing && playlistUrl.isNotBlank(),
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                    ) {
                        if (syncState.isSyncing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = colors.onPrimary
                            )
                            Spacer(Modifier.width(10.dp))
                            Text("Loading… %,d channels".format(syncState.loadedCount))
                        } else {
                            Text(if (settings.playlistUrl.isBlank()) "Load playlist" else "Refresh playlist")
                        }
                    }

                    if (syncState.error != null) {
                        Surface(
                            color = colors.errorContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = syncState.error,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onErrorContainer,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                    if (syncState.successMessage != null) {
                        Surface(
                            color = colors.primaryContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = syncState.successMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onPrimaryContainer,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }

            // Section 2: Playback (clean essentials)
            SettingsSectionHeader("Playback")
            Surface(
                color = colors.surfaceContainerLow,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    SettingsSwitchRow(
                        title = "Picture-in-Picture",
                        subtitle = "Float video when leaving the app",
                        checked = pipEnabled,
                        onCheckedChange = {
                            pipEnabled = it
                            persist(nextPipEnabled = it)
                        }
                    )

                    HorizontalDivider(
                        color = colors.outlineVariant.copy(alpha = 0.45f),
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )

                    SettingsSwitchRow(
                        title = "Background audio",
                        subtitle = "Keep listening with the screen off",
                        checked = backgroundAudioEnabled,
                        onCheckedChange = {
                            backgroundAudioEnabled = it
                            persist(nextBgAudio = it)
                        }
                    )

                    HorizontalDivider(
                        color = colors.outlineVariant.copy(alpha = 0.45f),
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Buffer mode",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.onSurface
                        )
                        val presets = BufferPreset.entries
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            presets.forEachIndexed { index, preset ->
                                val shortLabel = when (preset) {
                                    BufferPreset.FAST_ZAP -> "Fast"
                                    BufferPreset.BALANCED -> "Balanced"
                                    BufferPreset.SMOOTH_4K -> "Smooth 4K"
                                }
                                SegmentedButton(
                                    selected = bufferPreset == preset,
                                    onClick = {
                                        bufferPreset = preset
                                        persist(nextBufferPreset = preset)
                                    },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = index,
                                        count = presets.size
                                    ),
                                    label = {
                                        Text(
                                            text = shortLabel,
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1
                                        )
                                    }
                                )
                            }
                        }
                        Text(
                            text = bufferPreset.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
            }

            // Section 3: Advanced (collapsed by default to keep Settings clean)
            Surface(
                color = colors.surfaceContainerLow,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .clickable { showAdvanced = !showAdvanced }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Advanced",
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.onSurface
                            )
                            Text(
                                text = "TV casting & User-Agent",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = if (showAdvanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = if (showAdvanced) "Collapse advanced" else "Expand advanced",
                            tint = colors.onSurfaceVariant
                        )
                    }

                    AnimatedVisibility(visible = showAdvanced) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            HorizontalDivider(
                                color = colors.outlineVariant.copy(alpha = 0.45f),
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )

                            SettingsSwitchRow(
                                title = "Convert TS to HLS for Cast",
                                subtitle = "Improves Chromecast compatibility",
                                checked = preferHls,
                                onCheckedChange = {
                                    preferHls = it
                                    persist(nextPreferHls = it)
                                }
                            )

                            HorizontalDivider(
                                color = colors.outlineVariant.copy(alpha = 0.45f),
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )

                            SettingsSwitchRow(
                                title = "Local Cast proxy",
                                subtitle = "Enable only if a stream fails to cast directly",
                                checked = useProxy,
                                onCheckedChange = {
                                    useProxy = it
                                    persist(nextUseProxy = it)
                                }
                            )

                            HorizontalDivider(
                                color = colors.outlineVariant.copy(alpha = 0.45f),
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )

                            OutlinedTextField(
                                value = userAgent,
                                onValueChange = {
                                    userAgent = it
                                    persist(nextUserAgent = it)
                                },
                                label = { Text("HTTP User-Agent") },
                                singleLine = true,
                                enabled = !syncState.isSyncing,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp)
                            )
                        }
                    }
                }
            }

            // Section 4: About / Version
            SettingsSectionHeader("About")
            Surface(
                color = colors.surfaceContainerLow,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "IPTVBeaver",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            color = colors.onSurface
                        )
                        Text(
                            text = "Build ${BuildConfig.VERSION_CODE}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                    Surface(
                        color = colors.secondaryContainer,
                        shape = CircleShape
                    ) {
                        Text(
                            text = "v${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 6.dp)
    )
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}
