package com.streamcast.iptv.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.streamcast.iptv.data.BufferPreset
import com.streamcast.iptv.data.UserSettings

@Composable
fun SettingsDialog(
    settings: UserSettings,
    syncState: SyncState,
    onDismiss: () -> Unit,
    onSyncPlaylist: (url: String, userAgent: String) -> Unit,
    onSaveCastSettings: (
        preferHls: Boolean,
        useProxy: Boolean,
        userAgent: String,
        bufferPreset: BufferPreset,
        pipEnabled: Boolean,
        backgroundAudioEnabled: Boolean
    ) -> Unit
) {
    var playlistUrl by remember(settings.playlistUrl) { mutableStateOf(settings.playlistUrl) }
    var userAgent by remember(settings.userAgent) { mutableStateOf(settings.userAgent) }
    var preferHls by remember(settings.preferHlsForCast) { mutableStateOf(settings.preferHlsForCast) }
    var useProxy by remember(settings.useLocalCastProxy) { mutableStateOf(settings.useLocalCastProxy) }
    var bufferPreset by remember(settings.bufferPreset) { mutableStateOf(settings.bufferPreset) }
    var pipEnabled by remember(settings.pipEnabled) { mutableStateOf(settings.pipEnabled) }
    var backgroundAudioEnabled by remember(settings.backgroundAudioEnabled) {
        mutableStateOf(settings.backgroundAudioEnabled)
    }

    AlertDialog(
        onDismissRequest = { if (!syncState.isSyncing) onDismiss() },
        containerColor = SurfaceDark,
        title = {
            Text(
                text = "Playlist & Playback Settings",
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = playlistUrl,
                    onValueChange = { playlistUrl = it },
                    label = { Text("M3U / M3U_PLUS URL") },
                    placeholder = { Text("http://.../get.php?username=...&type=m3u_plus") },
                    maxLines = 4,
                    enabled = !syncState.isSyncing,
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = {
                        onSaveCastSettings(
                            preferHls,
                            useProxy,
                            userAgent,
                            bufferPreset,
                            pipEnabled,
                            backgroundAudioEnabled
                        )
                        onSyncPlaylist(playlistUrl, userAgent)
                    },
                    enabled = !syncState.isSyncing && playlistUrl.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (syncState.isSyncing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = BgDark
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Loading... %,d channels".format(syncState.loadedCount))
                    } else {
                        Text("Load / Refresh Playlist")
                    }
                }

                if (syncState.error != null) {
                    Text(
                        text = syncState.error,
                        style = MaterialTheme.typography.bodySmall,
                        color = DangerRed
                    )
                }
                if (syncState.successMessage != null) {
                    Text(
                        text = syncState.successMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = AccentBlue
                    )
                }

                Text(
                    text = "Refreshing your playlist keeps all your starred groups and starred channels.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                HorizontalDivider(color = SurfaceElevated)

                Text(
                    text = "Mini Window & Background Play",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            "Picture-in-Picture (Mini Window)",
                            color = TextPrimary,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            "Float video in a small window when you leave the app. Tap expand to enlarge.",
                            color = TextSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Switch(
                        checked = pipEnabled,
                        onCheckedChange = {
                            pipEnabled = it
                            onSaveCastSettings(
                                preferHls,
                                useProxy,
                                userAgent,
                                bufferPreset,
                                it,
                                backgroundAudioEnabled
                            )
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            "Background Audio",
                            color = TextPrimary,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            "Keep listening when you close the mini window or turn off the screen.",
                            color = TextSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Switch(
                        checked = backgroundAudioEnabled,
                        onCheckedChange = {
                            backgroundAudioEnabled = it
                            onSaveCastSettings(
                                preferHls,
                                useProxy,
                                userAgent,
                                bufferPreset,
                                pipEnabled,
                                it
                            )
                        }
                    )
                }

                HorizontalDivider(color = SurfaceElevated)

                Text(
                    text = "Playback Smoothness (Phone)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BufferPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = bufferPreset == preset,
                            onClick = {
                                bufferPreset = preset
                                onSaveCastSettings(
                                    preferHls,
                                    useProxy,
                                    userAgent,
                                    preset,
                                    pipEnabled,
                                    backgroundAudioEnabled
                                )
                            },
                            label = { Text(preset.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AccentBlue.copy(alpha = 0.22f),
                                selectedLabelColor = AccentBlue
                            )
                        )
                    }
                }

                Text(
                    text = bufferPreset.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                HorizontalDivider(color = SurfaceElevated)

                Text(
                    text = "TV Casting Options",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("Auto-convert TS to HLS for Cast", color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Chromecast plays .m3u8 much more reliably than raw .ts",
                            color = TextSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Switch(
                        checked = preferHls,
                        onCheckedChange = {
                            preferHls = it
                            onSaveCastSettings(
                                it,
                                useProxy,
                                userAgent,
                                bufferPreset,
                                pipEnabled,
                                backgroundAudioEnabled
                            )
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("Local Cast Proxy", color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Keep OFF for direct 4K TV streaming. Turn ON only if a channel refuses to cast.",
                            color = TextSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Switch(
                        checked = useProxy,
                        onCheckedChange = {
                            useProxy = it
                            onSaveCastSettings(
                                preferHls,
                                it,
                                userAgent,
                                bufferPreset,
                                pipEnabled,
                                backgroundAudioEnabled
                            )
                        }
                    )
                }

                OutlinedTextField(
                    value = userAgent,
                    onValueChange = { userAgent = it },
                    label = { Text("HTTP User-Agent") },
                    singleLine = true,
                    enabled = !syncState.isSyncing,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "FreeCast IPTV v1.6.0 • Ad-free",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !syncState.isSyncing,
                onClick = {
                    onSaveCastSettings(
                        preferHls,
                        useProxy,
                        userAgent,
                        bufferPreset,
                        pipEnabled,
                        backgroundAudioEnabled
                    )
                    onDismiss()
                }
            ) {
                Text("Done", color = AccentBlue)
            }
        }
    )
}
