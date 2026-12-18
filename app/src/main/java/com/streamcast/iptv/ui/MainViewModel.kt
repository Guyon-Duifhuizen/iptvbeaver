package com.streamcast.iptv.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.streamcast.iptv.cast.StreamUrlHelper
import com.streamcast.iptv.data.BufferPreset
import com.streamcast.iptv.data.ChannelItem
import com.streamcast.iptv.data.FootballCurator
import com.streamcast.iptv.data.FootballLeague
import com.streamcast.iptv.data.FootballPicksSnapshot
import com.streamcast.iptv.data.GroupSummary
import com.streamcast.iptv.data.IptvRepository
import com.streamcast.iptv.data.UserSettings
import com.streamcast.iptv.player.PlayerManager
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class MainTab { PICKS, STARRED, GROUPS, SEARCH }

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

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(
    private val repo: IptvRepository,
    private val playerManager: PlayerManager
) : ViewModel() {

    val settings: StateFlow<UserSettings> = repo.settings.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        UserSettings()
    )

    val totalChannels: StateFlow<Int> = repo.totalChannelCount.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        0
    )

    private val _selectedTab = MutableStateFlow(MainTab.PICKS)
    val selectedTab: StateFlow<MainTab> = _selectedTab.asStateFlow()

    private val _selectedLeague = MutableStateFlow(FootballLeague.ALL)
    val selectedLeague: StateFlow<FootballLeague> = _selectedLeague.asStateFlow()

    private val _packActionMessage = MutableStateFlow<String?>(null)
    val packActionMessage: StateFlow<String?> = _packActionMessage.asStateFlow()

    private val _contentTypeFilter = MutableStateFlow("ALL") // ALL, LIVE, MOVIE, SERIES
    val contentTypeFilter: StateFlow<String> = _contentTypeFilter.asStateFlow()

    private val _onlyStarredGroups = MutableStateFlow(false)
    val onlyStarredGroups: StateFlow<Boolean> = _onlyStarredGroups.asStateFlow()

    private val _onlyRecommendedGroups = MutableStateFlow(false)
    val onlyRecommendedGroups: StateFlow<Boolean> = _onlyRecommendedGroups.asStateFlow()

    private val _groupQuery = MutableStateFlow("")
    val groupQuery: StateFlow<String> = _groupQuery.asStateFlow()

    private val _selectedGroup = MutableStateFlow<String?>(null)
    val selectedGroup: StateFlow<String?> = _selectedGroup.asStateFlow()

    private val _channelInGroupQuery = MutableStateFlow("")
    val channelInGroupQuery: StateFlow<String> = _channelInGroupQuery.asStateFlow()

    private val _globalSearchQuery = MutableStateFlow("")
    val globalSearchQuery: StateFlow<String> = _globalSearchQuery.asStateFlow()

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

    val footballPicks: StateFlow<FootballPicksSnapshot> = repo.observeFootballPicks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FootballPicksSnapshot())

    val filteredFootballPicks: StateFlow<FootballPicksSnapshot> = combine(
        footballPicks,
        _selectedLeague
    ) { snapshot, league ->
        FootballCurator.filterByLeague(snapshot, league)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FootballPicksSnapshot())

    val groups: StateFlow<List<GroupSummary>> = combine(
        _contentTypeFilter,
        _onlyStarredGroups,
        _onlyRecommendedGroups,
        _groupQuery
    ) { type, onlyStarred, onlyRecommended, query ->
        listOf(type, onlyStarred, onlyRecommended, query.trim())
    }.flatMapLatest { args ->
        val type = args[0] as String
        val onlyStarred = args[1] as Boolean
        val onlyRecommended = args[2] as Boolean
        val query = args[3] as String
        combine(repo.observeGroups(type, onlyStarred, query)) { arr ->
            val list = arr[0]
            if (!onlyRecommended) list
            else FootballCurator.curateGroups(list).map { it.group }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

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

    var picksScrollPosition: ScrollPosition = ScrollPosition()
        private set
    var groupsScrollPosition: ScrollPosition = ScrollPosition()
        private set
    var starredScrollPosition: ScrollPosition = ScrollPosition()
        private set
    var searchScrollPosition: ScrollPosition = ScrollPosition()
        private set
    private val groupChannelScrollPositions = mutableMapOf<String, ScrollPosition>()

    fun savePicksScrollPosition(index: Int, offset: Int) {
        picksScrollPosition = ScrollPosition(index.coerceAtLeast(0), offset.coerceAtLeast(0))
    }

    fun saveGroupsScrollPosition(index: Int, offset: Int) {
        groupsScrollPosition = ScrollPosition(index.coerceAtLeast(0), offset.coerceAtLeast(0))
    }

    fun saveStarredScrollPosition(index: Int, offset: Int) {
        starredScrollPosition = ScrollPosition(index.coerceAtLeast(0), offset.coerceAtLeast(0))
    }

    fun saveSearchScrollPosition(index: Int, offset: Int) {
        searchScrollPosition = ScrollPosition(index.coerceAtLeast(0), offset.coerceAtLeast(0))
    }

    fun getGroupChannelScrollPosition(groupName: String): ScrollPosition {
        return groupChannelScrollPositions[groupName] ?: ScrollPosition()
    }

    fun saveGroupChannelScrollPosition(groupName: String, index: Int, offset: Int) {
        groupChannelScrollPositions[groupName] =
            ScrollPosition(index.coerceAtLeast(0), offset.coerceAtLeast(0))
    }

    val globalSearchResults: StateFlow<List<ChannelItem>> = combine(
        _contentTypeFilter,
        _globalSearchQuery
    ) { type, query ->
        type to query.trim()
    }.flatMapLatest { (type, query) ->
        if (query.length < 2) flowOf(emptyList())
        else repo.searchChannelsGlobal(type, query)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun selectTab(tab: MainTab) {
        _selectedTab.value = tab
    }

    fun selectLeague(league: FootballLeague) {
        _selectedLeague.value = league
        _packActionMessage.value = null
    }

    fun starFootballPack(league: FootballLeague) {
        viewModelScope.launch {
            val snapshot = footballPicks.value
            val (groupsCount, channelsCount) = repo.starFootballPack(snapshot, league)
            _packActionMessage.value = if (groupsCount == 0 && channelsCount == 0) {
                "No matching ${league.label} channels found in this playlist"
            } else {
                "Starred $groupsCount groups & $channelsCount UHD channels (${league.label})"
            }
        }
    }

    fun clearPackActionMessage() {
        _packActionMessage.value = null
    }

    fun setContentTypeFilter(type: String) {
        _contentTypeFilter.value = type
    }

    fun toggleOnlyStarredGroups() {
        _onlyStarredGroups.value = !_onlyStarredGroups.value
    }

    fun toggleOnlyRecommendedGroups() {
        _onlyRecommendedGroups.value = !_onlyRecommendedGroups.value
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

    fun setGlobalSearchQuery(query: String) {
        _globalSearchQuery.value = query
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
        private val playerManager: PlayerManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(repo, playerManager) as T
        }
    }
}
