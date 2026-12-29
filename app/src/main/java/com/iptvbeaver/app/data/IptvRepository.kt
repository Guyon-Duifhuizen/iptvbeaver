package com.iptvbeaver.app.data

import com.iptvbeaver.app.parser.M3uParser
import com.iptvbeaver.app.parser.XtreamCredentials
import com.iptvbeaver.app.parser.XtreamParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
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
        query: String,
        regions: Set<RegionTag> = emptySet(),
        only4k: Boolean = false,
        leagues: Set<FootballLeague> = emptySet()
    ): Flow<List<GroupSummary>> = combine(
        dao.observeRawGroups(contentType, ""),
        dao.observeStarredGroupNames()
    ) { rawGroups, starredNames ->
        val starredSet = starredNames.toHashSet()
        val trimmedQuery = query.trim()
        val candidates = rawGroups.mapNotNull { row ->
            val starred = row.name in starredSet
            if (onlyStarred && !starred) return@mapNotNull null
            if (!RegionFilter.matchesGroup(row.name, regions)) return@mapNotNull null
            if (!QuickFilter.matchesGroup(row.name, only4k, leagues)) return@mapNotNull null
            GroupSummary(name = row.name, channelCount = row.channelCount, isStarred = starred)
        }
        if (trimmedQuery.isEmpty()) {
            if (only4k || leagues.isNotEmpty()) {
                candidates.sortedWith(
                    compareByDescending<GroupSummary> { QuickFilter.groupPriority(it.name) }
                        .thenBy { it.name.lowercase() }
                )
            } else {
                candidates
            }
        } else {
            candidates.mapNotNull { group ->
                val score = FuzzyMatcher.score(trimmedQuery, group.name) ?: return@mapNotNull null
                group to score
            }.sortedWith(
                compareByDescending<Pair<GroupSummary, Int>> { it.second }
                    .thenBy { it.first.name.lowercase() }
            ).map { it.first }
        }
    }.flowOn(Dispatchers.Default)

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
            dao.observeRawChannelsInGroup(groupName, ""),
            dao.observeStarredChannelUrls()
        ) { channels, starredUrls ->
            val starredSet = starredUrls.toHashSet()
            val trimmedQuery = query.trim()
            val hydrated = channels.map { it.copy(isStarred = it.streamUrl in starredSet) }
            if (trimmedQuery.isEmpty()) {
                hydrated
            } else {
                hydrated.mapNotNull { ch ->
                    val score = FuzzyMatcher.score(trimmedQuery, ch.name) ?: return@mapNotNull null
                    ch to score
                }.sortedWith(
                    compareByDescending<Pair<ChannelItem, Int>> { it.second }
                        .thenBy { it.first.id }
                ).map { it.first }
            }
        }.flowOn(Dispatchers.Default)

    @OptIn(ExperimentalCoroutinesApi::class)
    fun searchChannelsGlobal(
        contentType: String,
        query: String,
        regions: Set<RegionTag> = emptySet(),
        only4k: Boolean = false,
        leagues: Set<FootballLeague> = emptySet()
    ): Flow<List<ChannelItem>> {
        val trimmedQuery = query.trim()
        val primaryAnchors = FuzzyMatcher.buildSqlAnchors(trimmedQuery)
        if (primaryAnchors.isEmpty()) return flowOf(emptyList())
        val fallbackAnchors = FuzzyMatcher.buildFallbackSqlAnchors(trimmedQuery)

        val filterByRegion = regions.isNotEmpty()
        val matchNl = RegionTag.NL in regions
        val matchUk = RegionTag.UK in regions
        val matchDe = RegionTag.DE in regions
        val matchEs = RegionTag.ES in regions
        val matchPt = RegionTag.PT in regions

        val filterByLeague = leagues.isNotEmpty()
        val matchPl = FootballLeague.PREMIER_LEAGUE in leagues
        val matchBl = FootballLeague.BUNDESLIGA in leagues
        val matchEd = FootballLeague.EREDIVISIE in leagues
        val matchLl = FootballLeague.LA_LIGA in leagues

        val primaryFlow = dao.searchRawChannelsByAnchors(
            contentType = contentType,
            matchAll = true,
            a1 = primaryAnchors.getOrElse(0) { "" },
            a2 = primaryAnchors.getOrElse(1) { "" },
            a3 = primaryAnchors.getOrElse(2) { "" },
            a4 = primaryAnchors.getOrElse(3) { "" },
            filterByRegion = filterByRegion,
            matchNl = matchNl,
            matchUk = matchUk,
            matchDe = matchDe,
            matchEs = matchEs,
            matchPt = matchPt,
            only4k = only4k,
            filterByLeague = filterByLeague,
            matchPl = matchPl,
            matchBl = matchBl,
            matchEd = matchEd,
            matchLl = matchLl
        )

        val combinedCandidatesFlow: Flow<List<ChannelItem>> = primaryFlow.flatMapLatest { primaryRows ->
            val needFallback = primaryRows.size < 40 && fallbackAnchors.isNotEmpty()
            if (!needFallback) {
                flowOf(primaryRows)
            } else {
                dao.searchRawChannelsByAnchors(
                    contentType = contentType,
                    matchAll = false,
                    a1 = fallbackAnchors.getOrElse(0) { "" },
                    a2 = fallbackAnchors.getOrElse(1) { "" },
                    a3 = fallbackAnchors.getOrElse(2) { "" },
                    a4 = fallbackAnchors.getOrElse(3) { "" },
                    filterByRegion = filterByRegion,
                    matchNl = matchNl,
                    matchUk = matchUk,
                    matchDe = matchDe,
                    matchEs = matchEs,
                    matchPt = matchPt,
                    only4k = only4k,
                    filterByLeague = filterByLeague,
                    matchPl = matchPl,
                    matchBl = matchBl,
                    matchEd = matchEd,
                    matchLl = matchLl
                ).let { fallbackFlow ->
                    combine(flowOf(primaryRows), fallbackFlow) { p, f ->
                        val merged = ArrayList<ChannelItem>(p.size + f.size)
                        val seen = HashSet<String>(p.size + f.size)
                        for (item in p) {
                            if (seen.add("${item.id}_${item.streamUrl}")) merged.add(item)
                        }
                        for (item in f) {
                            if (seen.add("${item.id}_${item.streamUrl}")) merged.add(item)
                        }
                        merged
                    }
                }
            }
        }

        return combine(
            combinedCandidatesFlow,
            dao.observeStarredChannelUrls()
        ) { candidates, starredUrls ->
            val starredSet = starredUrls.toHashSet()
            candidates.mapNotNull { ch ->
                if (!RegionFilter.matchesChannel(ch.name, ch.groupName, regions)) return@mapNotNull null
                if (!QuickFilter.matchesChannel(ch.name, ch.groupName, only4k, leagues)) return@mapNotNull null
                val score = FuzzyMatcher.scoreChannel(trimmedQuery, ch.name, ch.groupName)
                    ?: return@mapNotNull null
                ch.copy(isStarred = ch.streamUrl in starredSet) to score
            }.sortedWith(
                compareByDescending<Pair<ChannelItem, Int>> { it.second }
                    .thenByDescending { QuickFilter.channelQualityPriority(it.first.name, it.first.groupName) }
                    .thenBy { it.first.name.lowercase() }
            ).take(250).map { it.first }
        }.flowOn(Dispatchers.Default)
    }

    data class AllChannelsPage(
        val channels: List<ChannelItem>,
        val hasMore: Boolean
    )

    fun observeAllChannelsPage(
        contentType: String,
        query: String,
        regions: Set<RegionTag> = emptySet(),
        only4k: Boolean = false,
        leagues: Set<FootballLeague> = emptySet(),
        limit: Int = 250
    ): Flow<AllChannelsPage> {
        val trimmedQuery = query.trim()
        if (FuzzyMatcher.normalizeForSearch(trimmedQuery).length >= 2) {
            return combine(searchChannelsGlobal(contentType, trimmedQuery, regions, only4k, leagues)) { arr ->
                AllChannelsPage(channels = arr[0], hasMore = false)
            }
        }
        val filterByRegion = regions.isNotEmpty()
        val filterByLeague = leagues.isNotEmpty()
        val hasQuickFilter = only4k || filterByLeague
        val fetchLimit = when {
            hasQuickFilter -> maxOf(limit + 400, 1_500)
            filterByRegion -> limit + 150
            else -> limit
        }
        return combine(
            dao.observeRawAllChannels(
                contentType = contentType,
                query = trimmedQuery,
                limit = fetchLimit,
                filterByRegion = filterByRegion,
                matchNl = RegionTag.NL in regions,
                matchUk = RegionTag.UK in regions,
                matchDe = RegionTag.DE in regions,
                matchEs = RegionTag.ES in regions,
                matchPt = RegionTag.PT in regions,
                only4k = only4k,
                filterByLeague = filterByLeague,
                matchPl = FootballLeague.PREMIER_LEAGUE in leagues,
                matchBl = FootballLeague.BUNDESLIGA in leagues,
                matchEd = FootballLeague.EREDIVISIE in leagues,
                matchLl = FootballLeague.LA_LIGA in leagues
            ),
            dao.observeStarredChannelUrls()
        ) { rows, starredUrls ->
            val starredSet = starredUrls.toHashSet()
            val matched = rows.asSequence()
                .filter { RegionFilter.matchesChannel(it.name, it.groupName, regions) }
                .filter { QuickFilter.matchesChannel(it.name, it.groupName, only4k, leagues) }
                .map { it.copy(isStarred = it.streamUrl in starredSet) }
                .toList()
            val ordered = if (hasQuickFilter) {
                matched.sortedWith(
                    compareByDescending<ChannelItem> {
                        QuickFilter.channelQualityPriority(it.name, it.groupName)
                    }.thenBy { it.id }
                )
            } else {
                matched
            }
            val page = ordered.take(limit)
            val hasMore = rows.size >= fetchLimit || ordered.size > limit
            AllChannelsPage(channels = page, hasMore = hasMore)
        }.flowOn(Dispatchers.Default)
    }

    fun observeAllChannels(
        contentType: String,
        query: String,
        regions: Set<RegionTag> = emptySet(),
        only4k: Boolean = false,
        leagues: Set<FootballLeague> = emptySet(),
        limit: Int = 250
    ): Flow<List<ChannelItem>> = combine(
        observeAllChannelsPage(contentType, query, regions, only4k, leagues, limit)
    ) { arr -> arr[0].channels }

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
        }.flowOn(Dispatchers.Default)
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

    suspend fun setSelectedRegions(regions: Set<RegionTag>) {
        preferences.setSelectedRegions(regions)
    }

    /** Live view of everything worth backing up (link, settings, stars). */
    fun observeBackupSnapshot(): Flow<AppBackup> = combine(
        preferences.settings,
        dao.observeStarredGroupEntities(),
        dao.observeStarredChannelEntities()
    ) { settings, groups, channels -> AppBackup.from(settings, groups, channels) }
        .distinctUntilChanged()

    /** Restores settings (overwrite) and stars (merged into existing ones). */
    suspend fun restoreBackup(backup: AppBackup) {
        preferences.restore(backup.toUserSettings())
        if (backup.starredGroups.isNotEmpty()) dao.starGroups(backup.starredGroups)
        if (backup.starredChannels.isNotEmpty()) dao.starChannels(backup.starredChannels)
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
