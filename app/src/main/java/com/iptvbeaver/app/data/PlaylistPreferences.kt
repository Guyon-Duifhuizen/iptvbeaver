package com.iptvbeaver.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "iptvbeaver_prefs")

enum class BufferPreset(
    val key: String,
    val label: String,
    val description: String,
    val minBufferMs: Int,
    val maxBufferMs: Int,
    val playbackStartMs: Int,
    val rebufferMs: Int
) {
    FAST_ZAP(
        key = "FAST_ZAP",
        label = "Fast Zap",
        description = "Fastest channel switching (3s buffer)",
        minBufferMs = 3_000,
        maxBufferMs = 25_000,
        playbackStartMs = 1_000,
        rebufferMs = 2_000
    ),
    BALANCED(
        key = "BALANCED",
        label = "Balanced",
        description = "Smooth HD & 4K playback (8s buffer)",
        minBufferMs = 8_000,
        maxBufferMs = 50_000,
        playbackStartMs = 2_000,
        rebufferMs = 4_000
    ),
    SMOOTH_4K(
        key = "SMOOTH_4K",
        label = "Smooth 4K",
        description = "Extra anti-stutter headroom for 4K 60fps (15s buffer)",
        minBufferMs = 15_000,
        maxBufferMs = 90_000,
        playbackStartMs = 3_500,
        rebufferMs = 6_000
    );

    companion object {
        fun fromKey(key: String?): BufferPreset =
            entries.firstOrNull { it.key == key } ?: BALANCED
    }
}

data class UserSettings(
    val playlistUrl: String = "",
    val userAgent: String = DEFAULT_USER_AGENT,
    val preferHlsForCast: Boolean = true,
    val useLocalCastProxy: Boolean = false,
    val bufferPreset: BufferPreset = BufferPreset.BALANCED,
    val pipEnabled: Boolean = true,
    val backgroundAudioEnabled: Boolean = true,
    val selectedRegions: Set<RegionTag> = emptySet(),
    val lastSyncedAt: Long = 0L
) {
    companion object {
        const val DEFAULT_USER_AGENT = "IPTVSmartersPro"
    }
}

class PlaylistPreferences(private val context: Context) {
    private object Keys {
        val PLAYLIST_URL = stringPreferencesKey("playlist_url")
        val USER_AGENT = stringPreferencesKey("user_agent")
        val PREFER_HLS_FOR_CAST = booleanPreferencesKey("prefer_hls_for_cast")
        val USE_LOCAL_CAST_PROXY = booleanPreferencesKey("use_local_cast_proxy")
        val BUFFER_PRESET = stringPreferencesKey("buffer_preset")
        val PIP_ENABLED = booleanPreferencesKey("pip_enabled")
        val BACKGROUND_AUDIO_ENABLED = booleanPreferencesKey("background_audio_enabled")
        val SELECTED_REGIONS = stringSetPreferencesKey("selected_regions")
        val LAST_SYNCED_AT = longPreferencesKey("last_synced_at")
    }

    val settings: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            playlistUrl = prefs[Keys.PLAYLIST_URL] ?: "",
            userAgent = prefs[Keys.USER_AGENT] ?: UserSettings.DEFAULT_USER_AGENT,
            preferHlsForCast = prefs[Keys.PREFER_HLS_FOR_CAST] ?: true,
            useLocalCastProxy = prefs[Keys.USE_LOCAL_CAST_PROXY] ?: false,
            bufferPreset = BufferPreset.fromKey(prefs[Keys.BUFFER_PRESET]),
            pipEnabled = prefs[Keys.PIP_ENABLED] ?: true,
            backgroundAudioEnabled = prefs[Keys.BACKGROUND_AUDIO_ENABLED] ?: true,
            selectedRegions = RegionTag.parseCodes(prefs[Keys.SELECTED_REGIONS] ?: emptySet()),
            lastSyncedAt = prefs[Keys.LAST_SYNCED_AT] ?: 0L
        )
    }

    suspend fun savePlaylistUrl(url: String) {
        context.dataStore.edit { it[Keys.PLAYLIST_URL] = url.trim() }
    }

    suspend fun saveUserAgent(ua: String) {
        context.dataStore.edit {
            it[Keys.USER_AGENT] = ua.trim().ifEmpty { UserSettings.DEFAULT_USER_AGENT }
        }
    }

    suspend fun setPreferHlsForCast(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PREFER_HLS_FOR_CAST] = enabled }
    }

    suspend fun setUseLocalCastProxy(enabled: Boolean) {
        context.dataStore.edit { it[Keys.USE_LOCAL_CAST_PROXY] = enabled }
    }

    suspend fun setBufferPreset(preset: BufferPreset) {
        context.dataStore.edit { it[Keys.BUFFER_PRESET] = preset.key }
    }

    suspend fun setPipEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PIP_ENABLED] = enabled }
    }

    suspend fun setBackgroundAudioEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BACKGROUND_AUDIO_ENABLED] = enabled }
    }

    suspend fun setSelectedRegions(regions: Set<RegionTag>) {
        context.dataStore.edit { it[Keys.SELECTED_REGIONS] = regions.map { r -> r.code }.toSet() }
    }

    suspend fun setLastSyncedAt(timestamp: Long) {
        context.dataStore.edit { it[Keys.LAST_SYNCED_AT] = timestamp }
    }

    /** Overwrites all settings in one atomic edit (used by backup restore). */
    suspend fun restore(settings: UserSettings) {
        context.dataStore.edit {
            it[Keys.PLAYLIST_URL] = settings.playlistUrl.trim()
            it[Keys.USER_AGENT] = settings.userAgent.trim().ifEmpty { UserSettings.DEFAULT_USER_AGENT }
            it[Keys.PREFER_HLS_FOR_CAST] = settings.preferHlsForCast
            it[Keys.USE_LOCAL_CAST_PROXY] = settings.useLocalCastProxy
            it[Keys.BUFFER_PRESET] = settings.bufferPreset.key
            it[Keys.PIP_ENABLED] = settings.pipEnabled
            it[Keys.BACKGROUND_AUDIO_ENABLED] = settings.backgroundAudioEnabled
            it[Keys.SELECTED_REGIONS] = settings.selectedRegions.map { r -> r.code }.toSet()
            it[Keys.LAST_SYNCED_AT] = settings.lastSyncedAt
        }
    }
}
