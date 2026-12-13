package com.streamcast.iptv.data

import com.streamcast.iptv.parser.M3uParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

class IptvRepository(
    private val dao: IptvDao,
    private val preferences: PlaylistPreferences
) {
    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS) // Large M3U files can take time to stream
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    val settings: Flow<UserSettings> = preferences.settings
    val totalChannelCount: Flow<Int> = dao.observeTotalChannelCount()

    fun observeGroups(
        contentType: String,
        onlyStarred: Boolean,
        query: String
    ): Flow<List<GroupSummary>> = dao.observeGroups(contentType, onlyStarred, query)

    fun observeChannelsInGroup(groupName: String, query: String): Flow<List<ChannelItem>> =
        dao.observeChannelsInGroup(groupName, query)

    fun searchChannelsGlobal(contentType: String, query: String): Flow<List<ChannelItem>> =
        dao.searchChannelsGlobal(contentType, query)

    fun observeStarredChannels(query: String): Flow<List<ChannelItem>> =
        dao.observeStarredChannels(query)

    suspend fun toggleStarGroup(groupName: String) {
        if (dao.isGroupStarred(groupName)) {
            dao.unstarGroup(groupName)
        } else {
            dao.starGroup(StarredGroupEntity(groupName = groupName))
        }
    }

    suspend fun toggleStarChannel(channel: ChannelItem) {
        if (dao.isChannelStarred(channel.streamUrl)) {
            dao.unstarChannel(channel.streamUrl)
        } else {
            dao.starChannel(
                StarredChannelEntity(
                    streamUrl = channel.streamUrl,
                    name = channel.name,
                    groupName = channel.groupName,
                    logoUrl = channel.logoUrl
                )
            )
        }
    }

    suspend fun saveSettings(
        playlistUrl: String? = null,
        userAgent: String? = null,
        preferHlsForCast: Boolean? = null,
        useLocalCastProxy: Boolean? = null
    ) {
        playlistUrl?.let { preferences.savePlaylistUrl(it) }
        userAgent?.let { preferences.saveUserAgent(it) }
        preferHlsForCast?.let { preferences.setPreferHlsForCast(it) }
        useLocalCastProxy?.let { preferences.setUseLocalCastProxy(it) }
    }

    /**
     * Streams the M3U URL from the network and writes channels in batches into Room.
     * Starred groups and starred channels live in separate tables and are preserved across syncs.
     */
    suspend fun syncPlaylist(
        url: String,
        userAgent: String,
        onProgress: (Int) -> Unit
    ): Int = withContext(Dispatchers.IO) {
        val cleanUrl = url.trim()
        if (cleanUrl.isEmpty()) throw IllegalArgumentException("Playlist URL cannot be empty")

        val request = Request.Builder()
            .url(cleanUrl)
            .header("User-Agent", userAgent.ifBlank { UserSettings.DEFAULT_USER_AGENT })
            .header("Accept", "*/*")
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Server returned HTTP ${response.code}: ${response.message}")
            }
            val body = response.body ?: throw IOException("Empty response body from server")

            dao.clearChannels()
            val total = M3uParser.parseStream(body.byteStream()) { batch, totalSoFar ->
                dao.insertChannels(batch)
                onProgress(totalSoFar)
            }

            if (total == 0) {
                throw IOException("No channels found in playlist. Check that the URL is a valid M3U link.")
            }

            preferences.savePlaylistUrl(cleanUrl)
            preferences.setLastSyncedAt(System.currentTimeMillis())
            total
        }
    }
}
