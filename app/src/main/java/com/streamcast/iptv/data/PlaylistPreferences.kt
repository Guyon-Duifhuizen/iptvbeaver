package com.streamcast.iptv.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "streamcast_prefs")

data class UserSettings(
    val playlistUrl: String = "",
    val userAgent: String = DEFAULT_USER_AGENT,
    val preferHlsForCast: Boolean = true,
    val useLocalCastProxy: Boolean = true,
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
        val LAST_SYNCED_AT = longPreferencesKey("last_synced_at")
    }

    val settings: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            playlistUrl = prefs[Keys.PLAYLIST_URL] ?: "",
            userAgent = prefs[Keys.USER_AGENT] ?: UserSettings.DEFAULT_USER_AGENT,
            preferHlsForCast = prefs[Keys.PREFER_HLS_FOR_CAST] ?: true,
            useLocalCastProxy = prefs[Keys.USE_LOCAL_CAST_PROXY] ?: true,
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

    suspend fun setLastSyncedAt(timestamp: Long) {
        context.dataStore.edit { it[Keys.LAST_SYNCED_AT] = timestamp }
    }
}
