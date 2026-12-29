package com.iptvbeaver.app.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.iptvbeaver.app.cast.StreamUrlHelper
import com.iptvbeaver.app.data.BackupManager
import com.iptvbeaver.app.data.BufferPreset
import com.iptvbeaver.app.data.ChannelItem
import com.iptvbeaver.app.data.FootballLeague
import com.iptvbeaver.app.data.GroupSummary
import com.iptvbeaver.app.data.IptvRepository
import com.iptvbeaver.app.data.RegionTag
import com.iptvbeaver.app.data.UserSettings
import com.iptvbeaver.app.player.PlayerManager
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class MainTab { GROUPS, CHANNELS, STARRED }

data class SyncState(
    val isSyncing: Boolean = false,
    val loadedCount: Int = 0,
    val error: String? = null,
    val successMessage: String? = null
)

data class ScrollPosition(
    val index: Int = 0,
    val offset: Int = 0
)

data class GroupChannelsState(
    val groupName: String? = null,
    val query: String = "",
    val channels: List<ChannelItem> = emptyList()
)

data class AllChannelsUiState(
    val isLoading: Boolean = true,
    val channels: List<ChannelItem> = emptyList(),
    val hasMore: Boolean = false
)

private data class GroupFilterArgs(
    val type: String,
    val query: String,
    val regions: Set<RegionTag>,
    val only4k: Boolean,
    val leagues: Set<FootballLeague>
)

private data class ChannelFilterArgs(
    val type: String,
    val query: String,
    val regions: Set<RegionTag>,
    val only4k: Boolean,
    val leagues: Set<FootballLeague>,
    val limit: Int
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class MainViewModel(
    private val repo: IptvRepository,
    private val playerManager: PlayerManager,
    private val backupManager: BackupManager? = null
) : ViewModel() {

    val settings: StateFlow<UserSettings> = repo.settings.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        UserSettings()
    )

    val selectedRegions: StateFlow<Set<RegionTag>> = settings
        .map { it.selectedRegions }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    // Null until Room emits the first count so cold launch never flashes WelcomeSetupView
    val totalChannels: StateFlow<Int?> = repo.totalChannelCount.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        null
    )

    private val _selectedTab = MutableStateFlow(MainTab.GROUPS)
    val selectedTab: StateFlow<MainTab> = _selectedTab.asStateFlow()

    private val _contentTypeFilter = MutableStateFlow("ALL") // ALL, LIVE, MOVIE, SERIES
    val contentTypeFilter: StateFlow<String> = _contentTypeFilter.asStateFlow()

    private val _only4kFilter = MutableStateFlow(false)
    val only4kFilter: StateFlow<Boolean> = _only4kFilter.asStateFlow()

    private val _selectedLeagues = MutableStateFlow<Set<FootballLeague>>(emptySet())
    val selectedLeagues: StateFlow<Set<FootballLeague>> = _selectedLeagues.asStateFlow()

    private val _groupQuery = MutableStateFlow("")
    val groupQuery: StateFlow<String> = _groupQuery.asStateFlow()

    private val _selectedGroup = MutableStateFlow<String?>(null)
    val selectedGroup: StateFlow<String?> = _selectedGroup.asStateFlow()

    private val _channelInGroupQuery = MutableStateFlow("")
    val channelInGroupQuery: StateFlow<String> = _channelInGroupQuery.asStateFlow()

    private val _channelsQuery = MutableStateFlow("")
    val channelsQuery: StateFlow<String> = _channelsQuery.asStateFlow()

    private val _channelsBrowseLimit = MutableStateFlow(INITIAL_CHANNELS_LIMIT)
    val channelsBrowseLimit: StateFlow<Int> = _channelsBrowseLimit.asStateFlow()

    // Backed by application-scoped PlayerManager so returning from background audio
    // or Activity recreation restores the playing channel immediately.
    val activeChannel: StateFlow<ChannelItem?> = playerManager.playbackState
        .map { it.activeChannel }
        .stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            playerManager.playbackState.value.activeChannel
        )

    val activeStreamUrlOverride: StateFlow<String?> = playerManager.playbackState
        .map { it.streamUrlOverride }
        .stateIn(
            viewModelScope,
            SharingStarted.Eagerly,
            playerManager.playbackState.value.streamUrlOverride
        )

    private val _syncState = MutableStateFlow(SyncState())
    val syncState: StateFlow<SyncState> = _syncState.asStateFlow()

    val groups: StateFlow<List<GroupSummary>> = combine(
        _contentTypeFilter,
        _groupQuery,
        selectedRegions,
        _only4kFilter,
        _selectedLeagues
    ) { type, query, regions, only4k, leagues ->
        GroupFilterArgs(type, query.trim(), regions, only4k, leagues)
    }.flatMapLatest { args ->
        repo.observeGroups(
            contentType = args.type,
            onlyStarred = false,
            query = args.query,
            regions = args.regions,
            only4k = args.only4k,
            leagues = args.leagues
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val allChannelsState: StateFlow<AllChannelsUiState> = combine(
        combine(
            _contentTypeFilter,
            _channelsQuery.debounce { if (it.isBlank()) 0L else 120L },
            selectedRegions
        ) { type, query, regions -> Triple(type, query.trim(), regions) },
        combine(
            _only4kFilter,
            _selectedLeagues,
            _channelsBrowseLimit
        ) { only4k, leagues, limit -> Triple(only4k, leagues, limit) }
    ) { (type, query, regions), (only4k, leagues, limit) ->
        ChannelFilterArgs(type, query, regions, only4k, leagues, limit)
    }.flatMapLatest { args ->
        repo.observeAllChannelsPage(
            contentType = args.type,
            query = args.query,
            regions = args.regions,
            only4k = args.only4k,
            leagues = args.leagues,
            limit = args.limit
        ).map { page ->
            AllChannelsUiState(
                isLoading = false,
                channels = page.channels,
                hasMore = page.hasMore
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AllChannelsUiState())

    val allChannels: StateFlow<List<ChannelItem>> = allChannelsState
        .map { it.channels }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val starredGroupNames: StateFlow<Set<String>> = repo.observeStarredGroupNames()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val starredChannelUrls: StateFlow<Set<String>> = repo.observeStarredChannelUrls()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val starredGroups: StateFlow<List<GroupSummary>> = repo.observeGroups(
        contentType = "ALL",
        onlyStarred = true,
        query = ""
    ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val starredChannels: StateFlow<List<ChannelItem>> = repo.observeStarredChannels("")
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val channelsInSelectedGroupState: StateFlow<GroupChannelsState> = combine(
        _selectedGroup,
        _channelInGroupQuery
    ) { group, query ->
        group to query.trim()
    }.flatMapLatest { (group, query) ->
        if (group == null) {
            flowOf(GroupChannelsState())
        } else {
            repo.observeChannelsInGroup(group, query).map { channels ->
                GroupChannelsState(
                    groupName = group,
                    query = query,
                    channels = channels
                )
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GroupChannelsState())

    val channelsInSelectedGroup: StateFlow<List<ChannelItem>> = channelsInSelectedGroupState
        .map { it.channels }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    var groupsScrollPosition: ScrollPosition = ScrollPosition()
        private set
    var channelsScrollPosition: ScrollPosition = ScrollPosition()
        private set
    var starredScrollPosition: ScrollPosition = ScrollPosition()
        private set
    private val groupChannelScrollPositions = mutableMapOf<String, ScrollPosition>()

    fun saveGroupsScrollPosition(index: Int, offset: Int) {
        groupsScrollPosition = ScrollPosition(index.coerceAtLeast(0), offset.coerceAtLeast(0))
    }

    fun saveChannelsScrollPosition(index: Int, offset: Int) {
        channelsScrollPosition = ScrollPosition(index.coerceAtLeast(0), offset.coerceAtLeast(0))
    }

    fun saveStarredScrollPosition(index: Int, offset: Int) {
        starredScrollPosition = ScrollPosition(index.coerceAtLeast(0), offset.coerceAtLeast(0))
    }

    fun getGroupChannelScrollPosition(groupName: String): ScrollPosition {
        return groupChannelScrollPositions[groupName] ?: ScrollPosition()
    }

    fun saveGroupChannelScrollPosition(groupName: String, index: Int, offset: Int) {
        groupChannelScrollPositions[groupName] =
            ScrollPosition(index.coerceAtLeast(0), offset.coerceAtLeast(0))
    }

    fun selectTab(tab: MainTab) {
        _selectedTab.value = tab
    }

    fun toggleRegion(region: RegionTag) {
        _channelsBrowseLimit.value = INITIAL_CHANNELS_LIMIT
        viewModelScope.launch {
            val current = selectedRegions.value
            val updated = if (region in current) current - region else current + region
            repo.setSelectedRegions(updated)
        }
    }

    fun clearRegions() {
        _channelsBrowseLimit.value = INITIAL_CHANNELS_LIMIT
        viewModelScope.launch {
            repo.setSelectedRegions(emptySet())
        }
    }

    fun setContentTypeFilter(type: String) {
        _contentTypeFilter.value = type
        _channelsBrowseLimit.value = INITIAL_CHANNELS_LIMIT
    }

    fun toggleContentTypeFilter(type: String) {
        _contentTypeFilter.value = if (_contentTypeFilter.value == type) "ALL" else type
        _channelsBrowseLimit.value = INITIAL_CHANNELS_LIMIT
    }

    fun toggle4kFilter() {
        _only4kFilter.value = !_only4kFilter.value
        _channelsBrowseLimit.value = INITIAL_CHANNELS_LIMIT
    }

    fun toggleLeague(league: FootballLeague) {
        val current = _selectedLeagues.value
        _selectedLeagues.value = if (league in current) current - league else current + league
        _channelsBrowseLimit.value = INITIAL_CHANNELS_LIMIT
    }

    fun clearLeagues() {
        _selectedLeagues.value = emptySet()
        _channelsBrowseLimit.value = INITIAL_CHANNELS_LIMIT
    }

    fun clearQuickFilters() {
        _only4kFilter.value = false
        _selectedLeagues.value = emptySet()
        _channelsBrowseLimit.value = INITIAL_CHANNELS_LIMIT
    }

    fun clearAllFilters() {
        _contentTypeFilter.value = "ALL"
        _only4kFilter.value = false
        _selectedLeagues.value = emptySet()
        _channelsBrowseLimit.value = INITIAL_CHANNELS_LIMIT
        viewModelScope.launch {
            repo.setSelectedRegions(emptySet())
        }
    }

    fun setGroupQuery(query: String) {
        _groupQuery.value = query
    }

    fun openGroup(groupName: String) {
        _selectedGroup.value = groupName
        _channelInGroupQuery.value = ""
    }

    fun closeGroup() {
        _selectedGroup.value = null
        _channelInGroupQuery.value = ""
    }

    fun setChannelInGroupQuery(query: String) {
        _channelInGroupQuery.value = query
    }

    fun setChannelsQuery(query: String) {
        _channelsQuery.value = query
        _channelsBrowseLimit.value = INITIAL_CHANNELS_LIMIT
    }

    fun loadMoreChannels() {
        val current = _channelsBrowseLimit.value
        if (current < MAX_CHANNELS_LIMIT) {
            _channelsBrowseLimit.value = (current + CHANNELS_PAGE_STEP).coerceAtMost(MAX_CHANNELS_LIMIT)
        }
    }

    fun playChannel(channel: ChannelItem) {
        playerManager.setActiveChannel(channel, streamUrlOverride = null)
    }

    fun closePlayer() {
        playerManager.stopAndClear()
    }

    fun toggleActiveStreamFormat(
        isCasting: Boolean = false,
        preferHlsForCast: Boolean = true
    ): String? {
        val snapshot = playerManager.playbackState.value
        val channel = snapshot.activeChannel ?: return null
        val currentEffectiveUrl = snapshot.streamUrlOverride ?: if (isCasting) {
            StreamUrlHelper.prepareForCast(
                originalUrl = channel.streamUrl,
                contentType = channel.contentType,
                preferHls = preferHlsForCast
            ).url
        } else {
            channel.streamUrl
        }
        val toggled = StreamUrlHelper.toggleTsHls(currentEffectiveUrl)
        playerManager.setActiveChannel(channel, streamUrlOverride = toggled)
        return toggled
    }

    fun toggleStarGroup(groupName: String) {
        viewModelScope.launch {
            repo.toggleStarGroup(groupName)
        }
    }

    fun toggleStarChannel(channel: ChannelItem) {
        viewModelScope.launch {
            repo.toggleStarChannel(channel)
            // Keep activeChannel's star icon in sync immediately
            playerManager.updateActiveChannelStarred(channel.streamUrl, !channel.isStarred)
        }
    }

    fun syncPlaylist(url: String, userAgent: String = settings.value.userAgent) {
        if (_syncState.value.isSyncing) return
        viewModelScope.launch {
            _syncState.value = SyncState(isSyncing = true, loadedCount = 0)
            try {
                val total = repo.syncPlaylist(url, userAgent) { count ->
                    _syncState.value = _syncState.value.copy(loadedCount = count)
                }
                _syncState.value = SyncState(
                    isSyncing = false,
                    loadedCount = total,
                    successMessage = "Loaded %,d channels".format(total)
                )
            } catch (e: Exception) {
                _syncState.value = SyncState(
                    isSyncing = false,
                    error = e.message ?: "Failed to load playlist"
                )
            }
        }
    }

    /** Restores link, settings and stars from a picked backup file, then reloads the playlist. */
    fun restoreFromBackup(uri: Uri) {
        val manager = backupManager ?: return
        if (_syncState.value.isSyncing) return
        viewModelScope.launch {
            try {
                val backup = manager.restoreFromUri(uri)
                if (backup.playlistUrl.isNotBlank()) {
                    syncPlaylist(backup.playlistUrl, backup.userAgent)
                } else {
                    _syncState.value = SyncState(successMessage = "Backup restored")
                }
            } catch (e: Exception) {
                _syncState.value = SyncState(error = e.message ?: "Could not restore backup")
            }
        }
    }

    fun clearSyncMessages() {
        _syncState.value = _syncState.value.copy(error = null, successMessage = null)
    }

    fun updateCastSettings(
        preferHls: Boolean,
        useProxy: Boolean,
        userAgent: String,
        bufferPreset: BufferPreset,
        pipEnabled: Boolean = settings.value.pipEnabled,
        backgroundAudioEnabled: Boolean = settings.value.backgroundAudioEnabled
    ) {
        viewModelScope.launch {
            repo.saveSettings(
                userAgent = userAgent,
                preferHlsForCast = preferHls,
                useLocalCastProxy = useProxy,
                bufferPreset = bufferPreset,
                pipEnabled = pipEnabled,
                backgroundAudioEnabled = backgroundAudioEnabled
            )
        }
    }

    class Factory(
        private val repo: IptvRepository,
        private val playerManager: PlayerManager,
        private val backupManager: BackupManager? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(repo, playerManager, backupManager) as T
        }
    }

    companion object {
        const val INITIAL_CHANNELS_LIMIT = 200
        const val CHANNELS_PAGE_STEP = 200
        const val MAX_CHANNELS_LIMIT = 5_000
    }
}
