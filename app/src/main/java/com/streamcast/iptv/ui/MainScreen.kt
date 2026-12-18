package com.streamcast.iptv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.streamcast.iptv.cast.CastController
import com.streamcast.iptv.data.ChannelItem
import com.streamcast.iptv.data.FootballCurator
import com.streamcast.iptv.data.FootballLeague
import com.streamcast.iptv.data.FootballPicksSnapshot
import com.streamcast.iptv.data.GroupSummary
import com.streamcast.iptv.data.QualityBadge
import com.streamcast.iptv.player.PlayerManager

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    viewModel: MainViewModel,
    playerManager: PlayerManager,
    castController: CastController,
    isFullscreen: Boolean,
    isInPipMode: Boolean,
    canEnterPip: Boolean,
    onSetFullscreen: (Boolean) -> Unit,
    onEnterPip: () -> Unit,
    onVideoBoundsChanged: (android.graphics.Rect) -> Unit,
    onStopPlayback: () -> Unit
) {
    val settings by viewModel.settings.collectAsState()
    val totalChannels by viewModel.totalChannels.collectAsState()
    val selectedTab by viewModel.selectedTab.collectAsState()
    val selectedLeague by viewModel.selectedLeague.collectAsState()
    val footballPicks by viewModel.footballPicks.collectAsState()
    val filteredFootballPicks by viewModel.filteredFootballPicks.collectAsState()
    val packActionMessage by viewModel.packActionMessage.collectAsState()
    val contentTypeFilter by viewModel.contentTypeFilter.collectAsState()
    val onlyStarredGroups by viewModel.onlyStarredGroups.collectAsState()
    val onlyRecommendedGroups by viewModel.onlyRecommendedGroups.collectAsState()
    val groupQuery by viewModel.groupQuery.collectAsState()
    val selectedGroup by viewModel.selectedGroup.collectAsState()
    val channelInGroupQuery by viewModel.channelInGroupQuery.collectAsState()
    val globalSearchQuery by viewModel.globalSearchQuery.collectAsState()
    val groups by viewModel.groups.collectAsState()
    val starredGroupNames by viewModel.starredGroupNames.collectAsState()
    val starredChannelUrls by viewModel.starredChannelUrls.collectAsState()
    val starredGroups by viewModel.starredGroups.collectAsState()
    val starredChannels by viewModel.starredChannels.collectAsState()
    val channelsInGroupState by viewModel.channelsInSelectedGroupState.collectAsState()
    val globalSearchResults by viewModel.globalSearchResults.collectAsState()
    val activeChannel by viewModel.activeChannel.collectAsState()
    val activeStreamUrlOverride by viewModel.activeStreamUrlOverride.collectAsState()
    val syncState by viewModel.syncState.collectAsState()
    val castState by castController.state.collectAsState()

    var showSettings by remember { mutableStateOf(false) }

    // Hoist all list scroll states above fullscreen and tab/group switches so browsing
    // never resets scroll position when clicking a group, playing a channel, or toggling fullscreen.
    val picksListState = remember {
        LazyListState(
            firstVisibleItemIndex = viewModel.picksScrollPosition.index,
            firstVisibleItemScrollOffset = viewModel.picksScrollPosition.offset
        )
    }
    val groupsListState = remember {
        LazyListState(
            firstVisibleItemIndex = viewModel.groupsScrollPosition.index,
            firstVisibleItemScrollOffset = viewModel.groupsScrollPosition.offset
        )
    }
    val starredListState = remember {
        LazyListState(
            firstVisibleItemIndex = viewModel.starredScrollPosition.index,
            firstVisibleItemScrollOffset = viewModel.starredScrollPosition.offset
        )
    }
    val searchListState = remember {
        LazyListState(
            firstVisibleItemIndex = viewModel.searchScrollPosition.index,
            firstVisibleItemScrollOffset = viewModel.searchScrollPosition.offset
        )
    }
    val groupChannelListStates = remember { mutableMapOf<String, LazyListState>() }
    val filteredGroupChannelListState = remember { KeyedLazyListState() }

    var lastSelectedLeague by remember { mutableStateOf(selectedLeague) }
    LaunchedEffect(selectedLeague) {
        if (selectedLeague != lastSelectedLeague) {
            lastSelectedLeague = selectedLeague
            picksListState.scrollToItem(0, 0)
            viewModel.savePicksScrollPosition(0, 0)
        }
    }

    val currentGroupFilter = listOf(contentTypeFilter, onlyStarredGroups, onlyRecommendedGroups, groupQuery.trim())
    var lastGroupFilter by remember { mutableStateOf(currentGroupFilter) }
    LaunchedEffect(currentGroupFilter) {
        if (currentGroupFilter != lastGroupFilter) {
            lastGroupFilter = currentGroupFilter
            groupsListState.scrollToItem(0, 0)
            viewModel.saveGroupsScrollPosition(0, 0)
        }
    }

    val currentSearchFilter = contentTypeFilter to globalSearchQuery.trim()
    var lastSearchFilter by remember { mutableStateOf(currentSearchFilter) }
    LaunchedEffect(currentSearchFilter) {
        if (currentSearchFilter != lastSearchFilter) {
            lastSearchFilter = currentSearchFilter
            searchListState.scrollToItem(0, 0)
            viewModel.saveSearchScrollPosition(0, 0)
        }
    }

    LaunchedEffect(picksListState) {
        snapshotFlow {
            picksListState.firstVisibleItemIndex to picksListState.firstVisibleItemScrollOffset
        }.collect { (index, offset) ->
            val snap = viewModel.filteredFootballPicks.value
            if (snap.channels.isNotEmpty() || snap.groups.isNotEmpty()) {
                viewModel.savePicksScrollPosition(index, offset)
            }
        }
    }

    LaunchedEffect(groupsListState) {
        snapshotFlow {
            groupsListState.firstVisibleItemIndex to groupsListState.firstVisibleItemScrollOffset
        }.collect { (index, offset) ->
            if (viewModel.groups.value.isNotEmpty()) {
                viewModel.saveGroupsScrollPosition(index, offset)
            }
        }
    }

    LaunchedEffect(starredListState) {
        snapshotFlow {
            starredListState.firstVisibleItemIndex to starredListState.firstVisibleItemScrollOffset
        }.collect { (index, offset) ->
            if (viewModel.starredGroups.value.isNotEmpty() || viewModel.starredChannels.value.isNotEmpty()) {
                viewModel.saveStarredScrollPosition(index, offset)
            }
        }
    }

    LaunchedEffect(searchListState) {
        snapshotFlow {
            searchListState.firstVisibleItemIndex to searchListState.firstVisibleItemScrollOffset
        }.collect { (index, offset) ->
            if (viewModel.globalSearchResults.value.isNotEmpty()) {
                viewModel.saveSearchScrollPosition(index, offset)
            }
        }
    }

    val activeUnfilteredGroup = if (selectedGroup != null && channelInGroupQuery.isBlank()) {
        selectedGroup
    } else {
        null
    }
    LaunchedEffect(activeUnfilteredGroup) {
        val grp = activeUnfilteredGroup ?: return@LaunchedEffect
        val listState = groupChannelListStates.getOrPut(grp) {
            val saved = viewModel.getGroupChannelScrollPosition(grp)
            LazyListState(saved.index, saved.offset)
        }
        snapshotFlow {
            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        }.collect { (index, offset) ->
            val currentState = viewModel.channelsInSelectedGroupState.value
            if (currentState.groupName == grp && currentState.query.isEmpty() && currentState.channels.isNotEmpty()) {
                viewModel.saveGroupChannelScrollPosition(grp, index, offset)
            }
        }
    }

    // Keep CastController aware of the currently playing channel so connecting Cast mid-playback casts immediately
    LaunchedEffect(activeChannel, activeStreamUrlOverride, settings) {
        castController.updateActiveChannel(activeChannel, settings, activeStreamUrlOverride)
    }

    BackHandler(enabled = !isInPipMode && (isFullscreen || activeChannel != null || selectedGroup != null)) {
        when {
            isFullscreen -> onSetFullscreen(false)
            selectedGroup != null -> viewModel.closeGroup()
            activeChannel != null -> onStopPlayback()
        }
    }

    val playChannelAction: (ChannelItem) -> Unit = { channel ->
        viewModel.playChannel(channel)
        if (castState.isConnected) {
            castController.castChannel(channel, settings)
        }
    }

    val toggleFormatAction: (ChannelItem) -> Unit = { ch ->
        val newUrl = viewModel.toggleActiveStreamFormat(
            isCasting = castState.isConnected,
            preferHlsForCast = settings.preferHlsForCast
        )
        if (castState.isConnected && newUrl != null) {
            castController.castChannel(ch, settings, newUrl)
        }
    }

    // Picture-in-Picture mini floating window mode: full-bleed video with zero chrome
    if (isInPipMode && activeChannel != null) {
        val ch = activeChannel!!.let { it.copy(isStarred = it.streamUrl in starredChannelUrls) }
        val effectiveUrl = if (castState.isConnected) {
            castController.resolveCastTarget(ch, settings, activeStreamUrlOverride).url
        } else {
            activeStreamUrlOverride ?: ch.streamUrl
        }
        VideoPlayerPanel(
            channel = ch,
            streamUrl = effectiveUrl,
            userAgent = settings.userAgent,
            bufferPreset = settings.bufferPreset,
            playerManager = playerManager,
            castState = castState,
            isFullscreen = false,
            isInPipMode = true,
            canEnterPip = canEnterPip,
            onToggleFullscreen = {},
            onEnterPip = {},
            onVideoBoundsChanged = {},
            onToggleStarChannel = { viewModel.toggleStarChannel(ch) },
            onToggleFormat = { toggleFormatAction(ch) },
            onCastTogglePlayPause = { castController.togglePlayPause() },
            onCastDisconnect = { castController.stopCasting() },
            onRecast = { castController.castChannel(ch, settings, activeStreamUrlOverride) },
            onClose = onStopPlayback
        )
        return
    }

    // Fullscreen video mode
    if (isFullscreen && activeChannel != null) {
        val ch = activeChannel!!.let { it.copy(isStarred = it.streamUrl in starredChannelUrls) }
        val effectiveUrl = if (castState.isConnected) {
            castController.resolveCastTarget(ch, settings, activeStreamUrlOverride).url
        } else {
            activeStreamUrlOverride ?: ch.streamUrl
        }
        VideoPlayerPanel(
            channel = ch,
            streamUrl = effectiveUrl,
            userAgent = settings.userAgent,
            bufferPreset = settings.bufferPreset,
            playerManager = playerManager,
            castState = castState,
            isFullscreen = true,
            isInPipMode = false,
            canEnterPip = canEnterPip,
            onToggleFullscreen = { onSetFullscreen(false) },
            onEnterPip = onEnterPip,
            onVideoBoundsChanged = onVideoBoundsChanged,
            onToggleStarChannel = { viewModel.toggleStarChannel(ch) },
            onToggleFormat = { toggleFormatAction(ch) },
            onCastTogglePlayPause = { castController.togglePlayPause() },
            onCastDisconnect = { castController.stopCasting() },
            onRecast = { castController.castChannel(ch, settings, activeStreamUrlOverride) },
            onClose = onStopPlayback
        )
        return
    }

    Scaffold(
        containerColor = BgDark,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = SurfaceDark,
                    titleContentColor = TextPrimary
                ),
                navigationIcon = {
                    if (selectedGroup != null) {
                        IconButton(onClick = { viewModel.closeGroup() }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = TextPrimary
                            )
                        }
                    }
                },
                title = {
                    if (selectedGroup != null) {
                        val isGroupLoaded = channelsInGroupState.groupName == selectedGroup
                        Column {
                            Text(
                                text = selectedGroup!!,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isGroupLoaded) "${channelsInGroupState.channels.size} channels" else "Loading...",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.foundation.Image(
                                painter = androidx.compose.ui.res.painterResource(
                                    id = com.streamcast.iptv.R.drawable.ic_brand_logo
                                ),
                                contentDescription = "FreeCast IPTV logo",
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "FreeCast IPTV",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                if (totalChannels > 0) {
                                    Text(
                                        text = "%,d channels loaded".format(totalChannels),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                }
                            }
                        }
                    }
                },
                actions = {
                    if (selectedGroup != null) {
                        val grpName = selectedGroup!!
                        val isGrpStarred = grpName in starredGroupNames
                        IconButton(onClick = { viewModel.toggleStarGroup(grpName) }) {
                            Icon(
                                imageVector = if (isGrpStarred) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                contentDescription = "Star this group",
                                tint = if (isGrpStarred) StarGold else TextSecondary
                            )
                        }
                    }
                    CastMediaRouteButton()
                    IconButton(onClick = {
                        viewModel.clearSyncMessages()
                        showSettings = true
                    }) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Playlist & Settings",
                            tint = TextPrimary
                        )
                    }
                }
            )
        },
        bottomBar = {
            if (selectedGroup == null && totalChannels > 0) {
                NavigationBar(containerColor = SurfaceDark) {
                    NavigationBarItem(
                        selected = selectedTab == MainTab.PICKS,
                        onClick = { viewModel.selectTab(MainTab.PICKS) },
                        icon = { Icon(Icons.Default.SportsSoccer, contentDescription = null) },
                        label = { Text("Picks") },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = SuccessGreen,
                            selectedTextColor = SuccessGreen,
                            indicatorColor = SurfaceElevated,
                            unselectedIconColor = TextSecondary,
                            unselectedTextColor = TextSecondary
                        )
                    )
                    NavigationBarItem(
                        selected = selectedTab == MainTab.STARRED,
                        onClick = { viewModel.selectTab(MainTab.STARRED) },
                        icon = { Icon(Icons.Default.Star, contentDescription = null) },
                        label = { Text("Starred") },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = StarGold,
                            selectedTextColor = StarGold,
                            indicatorColor = SurfaceElevated,
                            unselectedIconColor = TextSecondary,
                            unselectedTextColor = TextSecondary
                        )
                    )
                    NavigationBarItem(
                        selected = selectedTab == MainTab.GROUPS,
                        onClick = { viewModel.selectTab(MainTab.GROUPS) },
                        icon = { Icon(Icons.Default.Folder, contentDescription = null) },
                        label = { Text("Groups") },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = AccentBlue,
                            selectedTextColor = AccentBlue,
                            indicatorColor = SurfaceElevated,
                            unselectedIconColor = TextSecondary,
                            unselectedTextColor = TextSecondary
                        )
                    )
                    NavigationBarItem(
                        selected = selectedTab == MainTab.SEARCH,
                        onClick = { viewModel.selectTab(MainTab.SEARCH) },
                        icon = { Icon(Icons.Default.Search, contentDescription = null) },
                        label = { Text("Search") },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = AccentBlue,
                            selectedTextColor = AccentBlue,
                            indicatorColor = SurfaceElevated,
                            unselectedIconColor = TextSecondary,
                            unselectedTextColor = TextSecondary
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Inline Player at top when a channel is active
            if (activeChannel != null) {
                val ch = activeChannel!!.let { it.copy(isStarred = it.streamUrl in starredChannelUrls) }
                val effectiveUrl = if (castState.isConnected) {
                    castController.resolveCastTarget(ch, settings, activeStreamUrlOverride).url
                } else {
                    activeStreamUrlOverride ?: ch.streamUrl
                }
                VideoPlayerPanel(
                    channel = ch,
                    streamUrl = effectiveUrl,
                    userAgent = settings.userAgent,
                    bufferPreset = settings.bufferPreset,
                    playerManager = playerManager,
                    castState = castState,
                    isFullscreen = false,
                    isInPipMode = false,
                    canEnterPip = canEnterPip,
                    onToggleFullscreen = { onSetFullscreen(true) },
                    onEnterPip = onEnterPip,
                    onVideoBoundsChanged = onVideoBoundsChanged,
                    onToggleStarChannel = { viewModel.toggleStarChannel(ch) },
                    onToggleFormat = { toggleFormatAction(ch) },
                    onCastTogglePlayPause = { castController.togglePlayPause() },
                    onCastDisconnect = { castController.stopCasting() },
                    onRecast = { castController.castChannel(ch, settings, activeStreamUrlOverride) },
                    onClose = onStopPlayback
                )
            }

            // Main Body
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (totalChannels == 0) {
                    WelcomeSetupView(
                        initialUrl = settings.playlistUrl,
                        syncState = syncState,
                        onLoadPlaylist = { url -> viewModel.syncPlaylist(url) }
                    )
                } else if (selectedGroup != null) {
                    val grpName = selectedGroup!!
                    val trimmedQuery = channelInGroupQuery.trim()
                    val isGroupLoaded = channelsInGroupState.groupName == grpName &&
                        channelsInGroupState.query == trimmedQuery
                    val groupListState = if (trimmedQuery.isEmpty()) {
                        groupChannelListStates.getOrPut(grpName) {
                            val saved = viewModel.getGroupChannelScrollPosition(grpName)
                            LazyListState(saved.index, saved.offset)
                        }
                    } else {
                        filteredGroupChannelListState.getFor(grpName, trimmedQuery)
                    }
                    ChannelListInGroupView(
                        channels = if (isGroupLoaded) channelsInGroupState.channels else emptyList(),
                        isLoaded = isGroupLoaded,
                        query = channelInGroupQuery,
                        activeStreamUrl = activeChannel?.streamUrl,
                        listState = groupListState,
                        onQueryChange = { viewModel.setChannelInGroupQuery(it) },
                        onPlayChannel = playChannelAction,
                        onToggleStarChannel = { viewModel.toggleStarChannel(it) }
                    )
                } else {
                    when (selectedTab) {
                        MainTab.PICKS -> FootballPicksTabView(
                            picks = filteredFootballPicks,
                            selectedLeague = selectedLeague,
                            activeStreamUrl = activeChannel?.streamUrl,
                            packActionMessage = packActionMessage,
                            listState = picksListState,
                            onSelectLeague = { viewModel.selectLeague(it) },
                            onStarPack = { viewModel.starFootballPack(it) },
                            onDismissPackMessage = { viewModel.clearPackActionMessage() },
                            onOpenGroup = { viewModel.openGroup(it) },
                            onToggleStarGroup = { viewModel.toggleStarGroup(it) },
                            onPlayChannel = playChannelAction,
                            onToggleStarChannel = { viewModel.toggleStarChannel(it) },
                            onBrowseAllGroups = { viewModel.selectTab(MainTab.GROUPS) }
                        )

                        MainTab.GROUPS -> GroupsTabView(
                            groups = groups,
                            query = groupQuery,
                            contentTypeFilter = contentTypeFilter,
                            onlyStarredGroups = onlyStarredGroups,
                            onlyRecommendedGroups = onlyRecommendedGroups,
                            listState = groupsListState,
                            onQueryChange = { viewModel.setGroupQuery(it) },
                            onContentTypeChange = { viewModel.setContentTypeFilter(it) },
                            onToggleOnlyStarred = { viewModel.toggleOnlyStarredGroups() },
                            onToggleOnlyRecommended = { viewModel.toggleOnlyRecommendedGroups() },
                            onOpenGroup = { viewModel.openGroup(it) },
                            onToggleStarGroup = { viewModel.toggleStarGroup(it) }
                        )

                        MainTab.STARRED -> StarredTabView(
                            starredGroups = starredGroups,
                            starredChannels = starredChannels,
                            footballPicks = footballPicks,
                            packActionMessage = packActionMessage,
                            activeStreamUrl = activeChannel?.streamUrl,
                            listState = starredListState,
                            onOpenGroup = { viewModel.openGroup(it) },
                            onToggleStarGroup = { viewModel.toggleStarGroup(it) },
                            onPlayChannel = playChannelAction,
                            onToggleStarChannel = { viewModel.toggleStarChannel(it) },
                            onStarPack = { viewModel.starFootballPack(it) },
                            onDismissPackMessage = { viewModel.clearPackActionMessage() }
                        )

                        MainTab.SEARCH -> GlobalSearchTabView(
                            query = globalSearchQuery,
                            contentTypeFilter = contentTypeFilter,
                            results = globalSearchResults,
                            activeStreamUrl = activeChannel?.streamUrl,
                            listState = searchListState,
                            onQueryChange = { viewModel.setGlobalSearchQuery(it) },
                            onContentTypeChange = { viewModel.setContentTypeFilter(it) },
                            onPlayChannel = playChannelAction,
                            onToggleStarChannel = { viewModel.toggleStarChannel(it) }
                        )
                    }
                }
            }
        }
    }

    if (showSettings) {
        SettingsDialog(
            settings = settings,
            syncState = syncState,
            onDismiss = { showSettings = false },
            onSyncPlaylist = { url, ua -> viewModel.syncPlaylist(url, ua) },
            onSaveCastSettings = { hls, proxy, ua, preset, pip, bgAudio ->
                viewModel.updateCastSettings(hls, proxy, ua, preset, pip, bgAudio)
            }
        )
    }
}

@Composable
private fun WelcomeSetupView(
    initialUrl: String,
    syncState: SyncState,
    onLoadPlaylist: (String) -> Unit
) {
    var urlText by remember(initialUrl) { mutableStateOf(initialUrl) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(
                id = com.streamcast.iptv.R.drawable.ic_brand_logo
            ),
            contentDescription = "FreeCast IPTV logo",
            modifier = Modifier
                .size(88.dp)
                .clip(RoundedCornerShape(22.dp))
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = "Welcome to FreeCast IPTV",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = TextPrimary
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Paste your M3U / M3U_PLUS playlist link below. Zero ads, fast search across thousands of channels, starred groups, and TV casting.",
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary
        )
        Spacer(Modifier.height(20.dp))

        OutlinedTextField(
            value = urlText,
            onValueChange = { urlText = it },
            label = { Text("Playlist URL (M3U / M3U_PLUS)") },
            placeholder = { Text("http://.../get.php?username=...&type=m3u_plus") },
            maxLines = 4,
            enabled = !syncState.isSyncing,
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = AccentBlue,
                unfocusedBorderColor = SurfaceElevated
            )
        )
        Spacer(Modifier.height(16.dp))

        Button(
            onClick = { onLoadPlaylist(urlText) },
            enabled = !syncState.isSyncing && urlText.isNotBlank(),
            colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
        ) {
            if (syncState.isSyncing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = BgDark
                )
                Spacer(Modifier.width(10.dp))
                Text("Loading... %,d channels".format(syncState.loadedCount))
            } else {
                Text("Load Playlist", fontWeight = FontWeight.SemiBold)
            }
        }

        if (syncState.error != null) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = syncState.error,
                style = MaterialTheme.typography.bodySmall,
                color = DangerRed
            )
        }
    }
}

@Composable
private fun FootballPicksTabView(
    picks: FootballPicksSnapshot,
    selectedLeague: FootballLeague,
    activeStreamUrl: String?,
    packActionMessage: String?,
    listState: LazyListState,
    onSelectLeague: (FootballLeague) -> Unit,
    onStarPack: (FootballLeague) -> Unit,
    onDismissPackMessage: () -> Unit,
    onOpenGroup: (String) -> Unit,
    onToggleStarGroup: (String) -> Unit,
    onPlayChannel: (ChannelItem) -> Unit,
    onToggleStarChannel: (ChannelItem) -> Unit,
    onBrowseAllGroups: () -> Unit
) {
    val allAlreadyStarred = (picks.channels.isNotEmpty() || picks.groups.isNotEmpty()) &&
        picks.channels.all { it.channel.isStarred } &&
        picks.groups.all { it.group.isStarred }

    Column(modifier = Modifier.fillMaxSize()) {
        // League filter chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FootballLeague.entries.forEach { league ->
                FilterChip(
                    selected = selectedLeague == league,
                    onClick = { onSelectLeague(league) },
                    label = { Text(league.label) },
                    leadingIcon = if (league == FootballLeague.ALL) {
                        {
                            Icon(
                                imageVector = Icons.Default.SportsSoccer,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = if (selectedLeague == league) SuccessGreen else TextSecondary
                            )
                        }
                    } else null,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = SuccessGreen.copy(alpha = 0.18f),
                        selectedLabelColor = SuccessGreen
                    )
                )
            }
        }

        if (picks.channels.isEmpty() && picks.groups.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.SportsSoccer,
                        contentDescription = null,
                        tint = AccentBlue,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "No matching ${selectedLeague.label} UHD feeds found",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Your provider may use different group names. Browse Groups or Search to star your favorites.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = onBrowseAllGroups,
                        colors = ButtonDefaults.buttonColors(containerColor = AccentBlue)
                    ) {
                        Text("Browse All Groups")
                    }
                }
            }
            return
        }

        // One-tap Star Pack bar
        Surface(
            color = SurfaceDark,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 2.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${selectedLeague.label} Starter Pack",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                        Text(
                            text = "${picks.channels.size} UHD/RAW channels • ${picks.groups.size} top groups",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    if (allAlreadyStarred) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = SuccessGreen,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "All Starred",
                                style = MaterialTheme.typography.labelMedium,
                                color = SuccessGreen,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    } else {
                        FilledTonalButton(
                            onClick = { onStarPack(selectedLeague) },
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = StarGold.copy(alpha = 0.18f),
                                contentColor = StarGold
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Star All", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                if (packActionMessage != null) {
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = packActionMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = SuccessGreen,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onDismissPackMessage,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                        ) {
                            Text("OK", color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (picks.channels.isNotEmpty()) {
                item {
                    Text(
                        text = "TOP UHD & RAW CHANNELS (${picks.channels.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = SuccessGreen,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
                items(picks.channels, key = { "pick_ch_${it.channel.streamUrl}" }) { pick ->
                    ChannelRowCard(
                        channel = pick.channel,
                        isPlaying = pick.channel.streamUrl == activeStreamUrl,
                        showGroupSubtitle = true,
                        customBadge = pick.badge,
                        customSubtitle = "${pick.note} • ${pick.channel.groupName}",
                        onClick = { onPlayChannel(pick.channel) },
                        onToggleStar = { onToggleStarChannel(pick.channel) }
                    )
                }
            }

            if (picks.groups.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "RECOMMENDED GROUPS (${picks.groups.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = AccentBlue,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                }
                items(picks.groups, key = { "pick_grp_${it.group.name}" }) { pick ->
                    GroupRowCard(
                        group = pick.group,
                        customBadge = pick.badge,
                        customNote = pick.note,
                        onClick = { onOpenGroup(pick.group.name) },
                        onToggleStar = { onToggleStarGroup(pick.group.name) }
                    )
                }
            }
        }
    }
}

@Composable
private fun GroupsTabView(
    groups: List<GroupSummary>,
    query: String,
    contentTypeFilter: String,
    onlyStarredGroups: Boolean,
    onlyRecommendedGroups: Boolean,
    listState: LazyListState,
    onQueryChange: (String) -> Unit,
    onContentTypeChange: (String) -> Unit,
    onToggleOnlyStarred: () -> Unit,
    onToggleOnlyRecommended: () -> Unit,
    onOpenGroup: (String) -> Unit,
    onToggleStarGroup: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        SearchField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = "Filter groups (e.g. DE|, 4K, Sports)..."
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = onlyRecommendedGroups,
                onClick = onToggleOnlyRecommended,
                label = { Text("Recommended") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.SportsSoccer,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = if (onlyRecommendedGroups) SuccessGreen else TextSecondary
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = SuccessGreen.copy(alpha = 0.18f),
                    selectedLabelColor = SuccessGreen
                )
            )
            FilterChip(
                selected = onlyStarredGroups,
                onClick = onToggleOnlyStarred,
                label = { Text("Starred") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Star,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = if (onlyStarredGroups) StarGold else TextSecondary
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = SurfaceElevated,
                    selectedLabelColor = StarGold
                )
            )
            listOf("ALL" to "All", "LIVE" to "Live TV", "MOVIE" to "Movies", "SERIES" to "Series")
                .forEach { (key, label) ->
                    FilterChip(
                        selected = contentTypeFilter == key,
                        onClick = { onContentTypeChange(key) },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AccentBlue.copy(alpha = 0.2f),
                            selectedLabelColor = AccentBlue
                        )
                    )
                }
        }

        if (groups.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = when {
                        onlyRecommendedGroups -> "No recommended football groups match your filter"
                        onlyStarredGroups -> "No starred groups yet. Tap ★ on any group!"
                        else -> "No matching groups"
                    },
                    color = TextSecondary
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(groups, key = { it.name }) { group ->
                    GroupRowCard(
                        group = group,
                        onClick = { onOpenGroup(group.name) },
                        onToggleStar = { onToggleStarGroup(group.name) }
                    )
                }
            }
        }
    }
}

@Composable
private fun StarredTabView(
    starredGroups: List<GroupSummary>,
    starredChannels: List<ChannelItem>,
    footballPicks: FootballPicksSnapshot,
    packActionMessage: String?,
    activeStreamUrl: String?,
    listState: LazyListState,
    onOpenGroup: (String) -> Unit,
    onToggleStarGroup: (String) -> Unit,
    onPlayChannel: (ChannelItem) -> Unit,
    onToggleStarChannel: (ChannelItem) -> Unit,
    onStarPack: (FootballLeague) -> Unit,
    onDismissPackMessage: () -> Unit
) {
    val hasPicksAvailable = footballPicks.groups.isNotEmpty() || footballPicks.channels.isNotEmpty()

    if (starredGroups.isEmpty() && starredChannels.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Outlined.StarBorder,
                    contentDescription = null,
                    tint = StarGold,
                    modifier = Modifier.size(48.dp)
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Nothing starred yet",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Tap ★ on your favorite groups or channels, or load a one-tap UHD Football starter pack below.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                if (hasPicksAvailable) {
                    Spacer(Modifier.height(20.dp))
                    Button(
                        onClick = { onStarPack(FootballLeague.ALL) },
                        colors = ButtonDefaults.buttonColors(containerColor = StarGold, contentColor = BgDark),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Star, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Star Full UHD Football Pack", fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                    ) {
                        listOf(
                            FootballLeague.PREMIER_LEAGUE,
                            FootballLeague.BUNDESLIGA,
                            FootballLeague.EREDIVISIE
                        ).forEach { league ->
                            FilledTonalButton(
                                onClick = { onStarPack(league) },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = SurfaceElevated,
                                    contentColor = TextPrimary
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text("+ ${league.label}", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
        return
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (packActionMessage != null) {
            item {
                Surface(
                    color = SuccessGreen.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = packActionMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = SuccessGreen,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onDismissPackMessage,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                        ) {
                            Text("OK", color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }

        if (starredGroups.isNotEmpty()) {
            item(key = "header_starred_groups") {
                Text(
                    text = "STARRED GROUPS (${starredGroups.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = StarGold,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            }
            items(starredGroups, key = { "sg_${it.name}" }) { group ->
                GroupRowCard(
                    group = group,
                    onClick = { onOpenGroup(group.name) },
                    onToggleStar = { onToggleStarGroup(group.name) }
                )
            }
        }

        if (starredChannels.isNotEmpty()) {
            item(key = "header_starred_channels") {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "STARRED CHANNELS (${starredChannels.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = AccentBlue,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            }
            items(starredChannels, key = { "sc_${it.streamUrl}" }) { channel ->
                ChannelRowCard(
                    channel = channel,
                    isPlaying = channel.streamUrl == activeStreamUrl,
                    showGroupSubtitle = true,
                    onClick = { onPlayChannel(channel) },
                    onToggleStar = { onToggleStarChannel(channel) }
                )
            }
        }

        val hasUnstarredPicks = footballPicks.groups.any { !it.group.isStarred } ||
            footballPicks.channels.any { !it.channel.isStarred }
        if (hasPicksAvailable && hasUnstarredPicks) {
            item {
                Spacer(Modifier.height(8.dp))
                Surface(
                    color = SurfaceDark,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "QUICK-ADD UHD FOOTBALL PACKS",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FootballLeague.entries.forEach { league ->
                                FilledTonalButton(
                                    onClick = { onStarPack(league) },
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = SurfaceElevated,
                                        contentColor = if (league == FootballLeague.ALL) StarGold else TextPrimary
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text("+ ${league.label}", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelListInGroupView(
    channels: List<ChannelItem>,
    isLoaded: Boolean,
    query: String,
    activeStreamUrl: String?,
    listState: LazyListState,
    onQueryChange: (String) -> Unit,
    onPlayChannel: (ChannelItem) -> Unit,
    onToggleStarChannel: (ChannelItem) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        SearchField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = "Filter channels in this group..."
        )
        if (!isLoaded) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = AccentBlue)
            }
        } else if (channels.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (query.isNotBlank()) "No channels matching \"$query\"" else "No channels in this group",
                    color = TextSecondary
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(channels, key = { "${it.id}_${it.streamUrl}" }) { channel ->
                    ChannelRowCard(
                        channel = channel,
                        isPlaying = channel.streamUrl == activeStreamUrl,
                        showGroupSubtitle = false,
                        onClick = { onPlayChannel(channel) },
                        onToggleStar = { onToggleStarChannel(channel) }
                    )
                }
            }
        }
    }
}

@Composable
private fun GlobalSearchTabView(
    query: String,
    contentTypeFilter: String,
    results: List<ChannelItem>,
    activeStreamUrl: String?,
    listState: LazyListState,
    onQueryChange: (String) -> Unit,
    onContentTypeChange: (String) -> Unit,
    onPlayChannel: (ChannelItem) -> Unit,
    onToggleStarChannel: (ChannelItem) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        SearchField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = "Search all channels (min 2 letters)..."
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("ALL" to "All", "LIVE" to "Live TV", "MOVIE" to "Movies", "SERIES" to "Series")
                .forEach { (key, label) ->
                    FilterChip(
                        selected = contentTypeFilter == key,
                        onClick = { onContentTypeChange(key) },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AccentBlue.copy(alpha = 0.2f),
                            selectedLabelColor = AccentBlue
                        )
                    )
                }
        }

        if (query.trim().length < 2) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Text("Type at least 2 characters to search all channels", color = TextSecondary)
            }
        } else if (results.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Text("No channels found for \"$query\"", color = TextSecondary)
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(results, key = { "${it.id}_${it.streamUrl}" }) { channel ->
                    ChannelRowCard(
                        channel = channel,
                        isPlaying = channel.streamUrl == activeStreamUrl,
                        showGroupSubtitle = true,
                        onClick = { onPlayChannel(channel) },
                        onToggleStar = { onToggleStarChannel(channel) }
                    )
                }
            }
        }
    }
}

private class KeyedLazyListState {
    private var currentKey: Pair<String, String>? = null
    private var currentState: LazyListState = LazyListState()

    fun getFor(groupName: String, query: String): LazyListState {
        val targetKey = groupName to query
        if (currentKey != targetKey) {
            currentKey = targetKey
            currentState = LazyListState()
        }
        return currentState
    }
}

@Composable
private fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(placeholder, color = TextSecondary) },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary) },
        trailingIcon = {
            if (value.isNotEmpty()) {
                IconButton(onClick = { onValueChange("") }) {
                    Icon(Icons.Default.Close, contentDescription = "Clear", tint = TextSecondary)
                }
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = AccentBlue,
            unfocusedBorderColor = SurfaceElevated,
            focusedContainerColor = SurfaceDark,
            unfocusedContainerColor = SurfaceDark
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    )
}

@Composable
private fun GroupRowCard(
    group: GroupSummary,
    customBadge: String? = null,
    customNote: String? = null,
    onClick: () -> Unit,
    onToggleStar: () -> Unit
) {
    val qualityInfo = remember(group.name) { FootballCurator.inspectGroupQuality(group.name) }
    val badgeText = customBadge ?: qualityInfo.badge
    val badgeColor = when {
        qualityInfo.isStaleOrLowQuality -> DangerRed
        badgeText?.contains("UHD", ignoreCase = true) == true || badgeText?.contains("4K", ignoreCase = true) == true -> AccentBlue
        badgeText != null -> SuccessGreen
        else -> AccentBlue
    }

    Surface(
        color = SurfaceDark,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Folder,
                contentDescription = null,
                tint = when {
                    group.isStarred -> StarGold
                    qualityInfo.isRecommended -> SuccessGreen
                    qualityInfo.isStaleOrLowQuality -> TextSecondary
                    else -> AccentBlue
                },
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = group.name,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = if (qualityInfo.isStaleOrLowQuality) TextSecondary else TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (badgeText != null) {
                        QualityPillBadge(text = badgeText, color = badgeColor)
                    }
                }
                Text(
                    text = if (customNote != null) "${group.channelCount} ch • $customNote" else "${group.channelCount} channels",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onToggleStar) {
                Icon(
                    imageVector = if (group.isStarred) Icons.Filled.Star else Icons.Outlined.StarBorder,
                    contentDescription = if (group.isStarred) "Unstar group" else "Star group",
                    tint = if (group.isStarred) StarGold else TextSecondary
                )
            }
        }
    }
}

@Composable
private fun ChannelRowCard(
    channel: ChannelItem,
    isPlaying: Boolean,
    showGroupSubtitle: Boolean,
    customBadge: String? = null,
    customSubtitle: String? = null,
    onClick: () -> Unit,
    onToggleStar: () -> Unit
) {
    val autoBadge = remember(channel.name) { FootballCurator.detectChannelBadge(channel.name) }
    val badgeText = customBadge ?: autoBadge?.label
    val badgeColor = when {
        customBadge != null && (customBadge.contains("UHD", ignoreCase = true) || customBadge.contains("3840")) -> AccentBlue
        customBadge != null -> SuccessGreen
        autoBadge == QualityBadge.UHD_3840P -> AccentBlue
        autoBadge == QualityBadge.RAW -> SuccessGreen
        autoBadge == QualityBadge.HEVC -> BadgePurple
        autoBadge == QualityBadge.LOW_RES -> TextSecondary
        else -> AccentBlue
    }
    val subtitleText = customSubtitle ?: if (showGroupSubtitle) channel.groupName else null

    Surface(
        color = if (isPlaying) SurfaceElevated else SurfaceDark,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(BgDark),
                contentAlignment = Alignment.Center
            ) {
                if (channel.logoUrl.startsWith("http", ignoreCase = true)) {
                    AsyncImage(
                        model = channel.logoUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(4.dp)
                    )
                } else {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.PlayArrow else Icons.Default.LiveTv,
                        contentDescription = null,
                        tint = if (isPlaying) AccentBlue else TextSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = channel.name,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.Medium,
                        color = when {
                            isPlaying -> AccentBlue
                            autoBadge == QualityBadge.LOW_RES -> TextSecondary
                            else -> TextPrimary
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (badgeText != null) {
                        QualityPillBadge(text = badgeText, color = badgeColor)
                    }
                }
                if (subtitleText != null) {
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            IconButton(onClick = onToggleStar) {
                Icon(
                    imageVector = if (channel.isStarred) Icons.Filled.Star else Icons.Outlined.StarBorder,
                    contentDescription = if (channel.isStarred) "Unstar channel" else "Star channel",
                    tint = if (channel.isStarred) StarGold else TextSecondary
                )
            }
        }
    }
}

@Composable
private fun QualityPillBadge(text: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.16f),
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}
