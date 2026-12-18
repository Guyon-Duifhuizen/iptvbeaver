package com.streamcast.iptv.data

import com.streamcast.iptv.parser.M3uParser
import com.streamcast.iptv.parser.XtreamCredentials
import com.streamcast.iptv.parser.XtreamParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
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
        .readTimeout(180, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    val settings: Flow<UserSettings> = preferences.settings
    val totalChannelCount: Flow<Int> = dao.observeTotalChannelCount()

    fun observeGroups(
        contentType: String,
        onlyStarred: Boolean,
        query: String
    ): Flow<List<GroupSummary>> = combine(
        dao.observeRawGroups(contentType, query),
        dao.observeStarredGroupNames()
    ) { rawGroups, starredNames ->
        val starredSet = starredNames.toHashSet()
        rawGroups.mapNotNull { row ->
            val starred = row.name in starredSet
            if (onlyStarred && !starred) null
            else GroupSummary(name = row.name, channelCount = row.channelCount, isStarred = starred)
        }
    }

    fun observeStarredGroupNames(): Flow<Set<String>> =
        combine(dao.observeStarredGroupNames()) { arr ->
            arr[0].toHashSet()
        }

    fun observeStarredChannelUrls(): Flow<Set<String>> =
        combine(dao.observeStarredChannelUrls()) { arr ->
            arr[0].toHashSet()
        }

    fun observeChannelsInGroup(groupName: String, query: String): Flow<List<ChannelItem>> =
        combine(
            dao.observeRawChannelsInGroup(groupName, query),
            dao.observeStarredChannelUrls()
        ) { channels, starredUrls ->
            val starredSet = starredUrls.toHashSet()
            channels.map { it.copy(isStarred = it.streamUrl in starredSet) }
        }

    fun searchChannelsGlobal(contentType: String, query: String): Flow<List<ChannelItem>> =
        combine(
            dao.searchRawChannelsGlobal(contentType, query),
            dao.observeStarredChannelUrls()
        ) { channels, starredUrls ->
            val starredSet = starredUrls.toHashSet()
            channels.map { it.copy(isStarred = it.streamUrl in starredSet) }
        }

    fun observeStarredChannels(query: String): Flow<List<ChannelItem>> =
        dao.observeStarredChannels(query)

    suspend fun toggleStarGroup(groupName: String) {
        if (dao.isGroupStarred(groupName)) {
            dao.unstarGroup(groupName)
        } else {
            dao.starGroup(StarredGroupEntity(groupName = groupName))
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeFootballPicks(): Flow<FootballPicksSnapshot> {
        val allLiveGroupsFlow = observeGroups(contentType = "LIVE", onlyStarred = false, query = "")
        return allLiveGroupsFlow.flatMapLatest { liveGroups ->
            val curatedGroups = FootballCurator.curateGroups(liveGroups)
            val sourceGroupNames = FootballCurator.channelSourceGroupNames(liveGroups, curatedGroups)
            if (sourceGroupNames.isEmpty()) {
                flowOf(FootballPicksSnapshot(emptyList(), curatedGroups))
            } else {
                combine(
                    dao.observeRawChannelsInGroups(sourceGroupNames),
                    dao.observeStarredChannelUrls()
                ) { rawChannels, starredUrls ->
                    val starredSet = starredUrls.toHashSet()
                    val hydrated = rawChannels.map { it.copy(isStarred = it.streamUrl in starredSet) }
                    val curatedChannels = FootballCurator.curateChannels(hydrated)
                    FootballPicksSnapshot(
                        channels = curatedChannels,
                        groups = curatedGroups
                    )
                }
            }
        }
    }

    suspend fun starFootballPack(snapshot: FootballPicksSnapshot, league: FootballLeague): Pair<Int, Int> {
        val filtered = FootballCurator.filterByLeague(snapshot, league)
        val now = System.currentTimeMillis()
        val groupEntities = filtered.groups.mapIndexed { idx, item ->
            StarredGroupEntity(groupName = item.group.name, starredAt = now - idx)
        }
        val channelEntities = filtered.channels.mapIndexed { idx, item ->
            StarredChannelEntity(
                streamUrl = item.channel.streamUrl,
                name = item.channel.name,
                groupName = item.channel.groupName,
                logoUrl = item.channel.logoUrl,
                starredAt = now - idx
            )
        }
        if (groupEntities.isNotEmpty()) dao.starGroups(groupEntities)
        if (channelEntities.isNotEmpty()) dao.starChannels(channelEntities)
        return groupEntities.size to channelEntities.size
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
        useLocalCastProxy: Boolean? = null,
        bufferPreset: BufferPreset? = null,
        pipEnabled: Boolean? = null,
        backgroundAudioEnabled: Boolean? = null
    ) {
        playlistUrl?.let { preferences.savePlaylistUrl(it) }
        userAgent?.let { preferences.saveUserAgent(it) }
        preferHlsForCast?.let { preferences.setPreferHlsForCast(it) }
        useLocalCastProxy?.let { preferences.setUseLocalCastProxy(it) }
        bufferPreset?.let { preferences.setBufferPreset(it) }
        pipEnabled?.let { preferences.setPipEnabled(it) }
        backgroundAudioEnabled?.let { preferences.setBackgroundAudioEnabled(it) }
    }

    /**
     * Syncs either via Xtream Codes JSON API (player_api.php) when an Xtream URL (get.php or
     * player_api.php) is detected, or falls back to streaming M3U parsing for standard M3U URLs.
     * Starred groups and starred channels live in separate tables and are preserved across syncs.
     */
    suspend fun syncPlaylist(
        url: String,
        userAgent: String,
        onProgress: (Int) -> Unit
    ): Int = withContext(Dispatchers.IO) {
        val cleanUrl = url.trim()
        if (cleanUrl.isEmpty()) throw IllegalArgumentException("Playlist URL cannot be empty")
        val ua = userAgent.ifBlank { UserSettings.DEFAULT_USER_AGENT }

        val xtreamCreds = XtreamCredentials.fromUrl(cleanUrl)
        val total = if (xtreamCreds != null) {
            try {
                syncViaXtreamApi(xtreamCreds, ua, onProgress)
            } catch (xtreamError: Exception) {
                // If player_api.php isn't supported on this server, fall back to direct M3U download
                try {
                    syncViaM3u(cleanUrl, ua, onProgress)
                } catch (_: Exception) {
                    throw xtreamError
                }
            }
        } else {
            syncViaM3u(cleanUrl, ua, onProgress)
        }

        if (total == 0) {
            throw IOException("No channels found. Check that your URL and account are active.")
        }

        preferences.savePlaylistUrl(cleanUrl)
        preferences.setLastSyncedAt(System.currentTimeMillis())
        total
    }

    private suspend fun syncViaXtreamApi(
        creds: XtreamCredentials,
        userAgent: String,
        onProgress: (Int) -> Unit
    ): Int {
        // 1) Fetch live categories
        val liveCategories = fetchJsonStream(creds.apiUrl("get_live_categories"), userAgent) { stream ->
            XtreamParser.parseCategories(stream)
        }

        // Clear existing channels only after we confirmed the server responded cleanly
        dao.clearChannels()

        // 2) Stream live channels
        var total = fetchJsonStream(creds.apiUrl("get_live_streams"), userAgent) { stream ->
            XtreamParser.parseStreams(
                inputStream = stream,
                categories = liveCategories,
                creds = creds,
                isVod = false,
                startingCount = 0
            ) { batch, count ->
                dao.insertChannels(batch)
                onProgress(count)
            }
        }

        // 3) Optionally load VOD (Movies) — don't fail the whole sync if VOD is unavailable
        try {
            val vodCategories = fetchJsonStream(creds.apiUrl("get_vod_categories"), userAgent) { stream ->
                XtreamParser.parseCategories(stream)
            }
            total = fetchJsonStream(creds.apiUrl("get_vod_streams"), userAgent) { stream ->
                XtreamParser.parseStreams(
                    inputStream = stream,
                    categories = vodCategories,
                    creds = creds,
                    isVod = true,
                    startingCount = total
                ) { batch, count ->
                    dao.insertChannels(batch)
                    onProgress(count)
                }
            }
        } catch (_: Exception) {
            // Keep live channels even if VOD endpoint fails or times out
        }

        return total
    }

    private suspend fun <T> fetchJsonStream(
        url: String,
        userAgent: String,
        block: suspend (java.io.InputStream) -> T
    ): T {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Accept", "application/json, */*")
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Server returned HTTP ${response.code}: ${response.message}")
            }
            val body = response.body ?: throw IOException("Empty response body from server")
            return block(body.byteStream())
        }
    }

    private suspend fun syncViaM3u(
        url: String,
        userAgent: String,
        onProgress: (Int) -> Unit
    ): Int {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Accept", "*/*")
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Server returned HTTP ${response.code}: ${response.message}")
            }
            val body = response.body ?: throw IOException("Empty response body from server")

            dao.clearChannels()
            return M3uParser.parseStream(body.byteStream()) { batch, totalSoFar ->
                dao.insertChannels(batch)
                onProgress(totalSoFar)
            }
        }
    }
}
