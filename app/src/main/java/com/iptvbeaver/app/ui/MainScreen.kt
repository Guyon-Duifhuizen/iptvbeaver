package com.iptvbeaver.app.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.iptvbeaver.app.R
import com.iptvbeaver.app.cast.CastController
import com.iptvbeaver.app.data.ChannelItem
import com.iptvbeaver.app.data.FootballLeague
import com.iptvbeaver.app.data.GroupSummary
import com.iptvbeaver.app.data.QuickFilter
import com.iptvbeaver.app.data.RegionTag
import com.iptvbeaver.app.player.PlayerManager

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
    onSettingsVisibleChanged: (Boolean) -> Unit = {},
    onEnterPip: () -> Unit,
    onVideoBoundsChanged: (android.graphics.Rect) -> Unit,
    onStopPlayback: () -> Unit
) {
    val settings by viewModel.settings.collectAsState()
    val selectedRegions by viewModel.selectedRegions.collectAsState()
    val only4kFilter by viewModel.only4kFilter.collectAsState()
    val selectedLeagues by viewModel.selectedLeagues.collectAsState()
    val totalChannels by viewModel.totalChannels.collectAsState()
    val selectedTab by viewModel.selectedTab.collectAsState()
    val contentTypeFilter by viewModel.contentTypeFilter.collectAsState()
    val groupQuery by viewModel.groupQuery.collectAsState()
    val selectedGroup by viewModel.selectedGroup.collectAsState()
    val channelInGroupQuery by viewModel.channelInGroupQuery.collectAsState()
    val channelsQuery by viewModel.channelsQuery.collectAsState()
    val groups by viewModel.groups.collectAsState()
    val allChannelsState by viewModel.allChannelsState.collectAsState()
    val starredGroupNames by viewModel.starredGroupNames.collectAsState()
    val starredChannelUrls by viewModel.starredChannelUrls.collectAsState()
    val starredGroups by viewModel.starredGroups.collectAsState()
    val starredChannels by viewModel.starredChannels.collectAsState()
    val channelsInGroupState by viewModel.channelsInSelectedGroupState.collectAsState()
    val activeChannel by viewModel.activeChannel.collectAsState()
    val activeStreamUrlOverride by viewModel.activeStreamUrlOverride.collectAsState()
    val syncState by viewModel.syncState.collectAsState()
    val castState by castController.state.collectAsState()

    var showSettings by remember { mutableStateOf(false) }

    LaunchedEffect(showSettings) {
        onSettingsVisibleChanged(showSettings)
    }

    val groupsListState = remember {
        LazyListState(
            firstVisibleItemIndex = viewModel.groupsScrollPosition.index,
            firstVisibleItemScrollOffset = viewModel.groupsScrollPosition.offset
        )
    }
    val channelsListState = remember {
        LazyListState(
            firstVisibleItemIndex = viewModel.channelsScrollPosition.index,
            firstVisibleItemScrollOffset = viewModel.channelsScrollPosition.offset
        )
    }
    val starredListState = remember {
        LazyListState(
            firstVisibleItemIndex = viewModel.starredScrollPosition.index,
            firstVisibleItemScrollOffset = viewModel.starredScrollPosition.offset
        )
    }
    val groupChannelListStates = remember { mutableMapOf<String, LazyListState>() }
    val filteredGroupChannelListState = remember { KeyedLazyListState() }

    val currentGroupFilter = listOf(contentTypeFilter, groupQuery.trim(), selectedRegions, only4kFilter, selectedLeagues)
    var lastGroupFilter by remember { mutableStateOf(currentGroupFilter) }
    LaunchedEffect(currentGroupFilter) {
        if (currentGroupFilter != lastGroupFilter) {
            lastGroupFilter = currentGroupFilter
            groupsListState.scrollToItem(0, 0)
            viewModel.saveGroupsScrollPosition(0, 0)
        }
    }

    val currentChannelsFilter = listOf(contentTypeFilter, channelsQuery.trim(), selectedRegions, only4kFilter, selectedLeagues)
    var lastChannelsFilter by remember { mutableStateOf(currentChannelsFilter) }
    LaunchedEffect(currentChannelsFilter) {
        if (currentChannelsFilter != lastChannelsFilter) {
            lastChannelsFilter = currentChannelsFilter
            channelsListState.scrollToItem(0, 0)
            viewModel.saveChannelsScrollPosition(0, 0)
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

    LaunchedEffect(channelsListState) {
        snapshotFlow {
            channelsListState.firstVisibleItemIndex to channelsListState.firstVisibleItemScrollOffset
        }.collect { (index, offset) ->
            if (viewModel.allChannels.value.isNotEmpty()) {
                viewModel.saveChannelsScrollPosition(index, offset)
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

    LaunchedEffect(activeChannel, activeStreamUrlOverride, settings) {
        castController.updateActiveChannel(activeChannel, settings, activeStreamUrlOverride)
    }

    BackHandler(enabled = !isInPipMode && (showSettings || isFullscreen || activeChannel != null || selectedGroup != null)) {
        when {
            showSettings -> if (!syncState.isSyncing) showSettings = false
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

    // Full-screen M3 Settings view
    if (showSettings) {
        SettingsScreen(
            settings = settings,
            syncState = syncState,
            onBack = { if (!syncState.isSyncing) showSettings = false },
            onSyncPlaylist = { url, ua -> viewModel.syncPlaylist(url, ua) },
            onSaveSettings = { hls, proxy, ua, preset, pip, bgAudio ->
                viewModel.updateCastSettings(hls, proxy, ua, preset, pip, bgAudio)
            }
        )
        return
    }

    val colors = MaterialTheme.colorScheme

    Scaffold(
        containerColor = colors.surface,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.surface,
                    titleContentColor = colors.onSurface,
                    navigationIconContentColor = colors.onSurface,
                    actionIconContentColor = colors.onSurfaceVariant
                ),
                navigationIcon = {
                    if (selectedGroup != null) {
                        IconButton(onClick = { viewModel.closeGroup() }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back"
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
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isGroupLoaded) "${channelsInGroupState.channels.size} channels" else "Loading…",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_brand_logo),
                                contentDescription = "IPTVBeaver",
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(RoundedCornerShape(9.dp))
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = buildAnnotatedString {
                                        append("IPTV")
                                        withStyle(SpanStyle(color = Color(0xFF4C90F0))) {
                                            append("Beaver")
                                        }
                                    },
                                    style = MaterialTheme.typography.titleMedium
                                )
                                val loadedCount = totalChannels ?: 0
                                if (loadedCount > 0) {
                                    Text(
                                        text = "%,d channels".format(loadedCount),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant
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
                                imageVector = if (isGrpStarred) Icons.Filled.Star else Icons.Outlined.StarOutline,
                                contentDescription = if (isGrpStarred) "Unstar group" else "Star group",
                                tint = if (isGrpStarred) colors.tertiary else colors.onSurfaceVariant
                            )
                        }
                    }
                    CastMediaRouteButton()
                    IconButton(onClick = {
                        viewModel.clearSyncMessages()
                        showSettings = true
                    }) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = "Settings",
                            tint = colors.onSurfaceVariant
                        )
                    }
                }
            )
        },
        bottomBar = {
            if (selectedGroup == null && (totalChannels ?: 0) > 0) {
                val navItemColors = NavigationBarItemDefaults.colors(
                    selectedIconColor = colors.onSecondaryContainer,
                    selectedTextColor = colors.onSurface,
                    indicatorColor = colors.secondaryContainer,
                    unselectedIconColor = colors.onSurfaceVariant,
                    unselectedTextColor = colors.onSurfaceVariant
                )
                NavigationBar(
                    containerColor = colors.surfaceContainer,
                    tonalElevation = 0.dp
                ) {
                    NavigationBarItem(
                        selected = selectedTab == MainTab.GROUPS,
                        onClick = { viewModel.selectTab(MainTab.GROUPS) },
                        icon = {
                            Icon(
                                imageVector = if (selectedTab == MainTab.GROUPS) Icons.Filled.Folder else Icons.Outlined.Folder,
                                contentDescription = null
                            )
                        },
                        label = { Text("Groups") },
                        colors = navItemColors
                    )
                    NavigationBarItem(
                        selected = selectedTab == MainTab.CHANNELS,
                        onClick = { viewModel.selectTab(MainTab.CHANNELS) },
                        icon = {
                            Icon(
                                imageVector = if (selectedTab == MainTab.CHANNELS) Icons.Filled.LiveTv else Icons.Outlined.LiveTv,
                                contentDescription = null
                            )
                        },
                        label = { Text("Channels") },
                        colors = navItemColors
                    )
                    NavigationBarItem(
                        selected = selectedTab == MainTab.STARRED,
                        onClick = { viewModel.selectTab(MainTab.STARRED) },
                        icon = {
                            Icon(
                                imageVector = if (selectedTab == MainTab.STARRED) Icons.Filled.Star else Icons.Outlined.StarOutline,
                                contentDescription = null
                            )
                        },
                        label = { Text("Starred") },
                        colors = navItemColors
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

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (totalChannels == null) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                } else if (totalChannels == 0) {
                    WelcomeSetupView(
                        initialUrl = settings.playlistUrl,
                        syncState = syncState,
                        onLoadPlaylist = { url -> viewModel.syncPlaylist(url) },
                        onRestoreBackup = { uri -> viewModel.restoreFromBackup(uri) }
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
                        MainTab.GROUPS -> GroupsTabView(
                            groups = groups,
                            query = groupQuery,
                            contentTypeFilter = contentTypeFilter,
                            selectedRegions = selectedRegions,
                            only4kFilter = only4kFilter,
                            selectedLeagues = selectedLeagues,
                            listState = groupsListState,
                            onQueryChange = { viewModel.setGroupQuery(it) },
                            onToggleContentType = { viewModel.toggleContentTypeFilter(it) },
                            onToggleRegion = { viewModel.toggleRegion(it) },
                            onToggle4k = { viewModel.toggle4kFilter() },
                            onToggleLeague = { viewModel.toggleLeague(it) },
                            onClearRegions = { viewModel.clearRegions() },
                            onClearLeagues = { viewModel.clearLeagues() },
                            onClearAllFilters = { viewModel.clearAllFilters() },
                            onOpenGroup = { viewModel.openGroup(it) },
                            onToggleStarGroup = { viewModel.toggleStarGroup(it) }
                        )

                        MainTab.CHANNELS -> ChannelsTabView(
                            channelsState = allChannelsState,
                            query = channelsQuery,
                            contentTypeFilter = contentTypeFilter,
                            selectedRegions = selectedRegions,
                            only4kFilter = only4kFilter,
                            selectedLeagues = selectedLeagues,
                            activeStreamUrl = activeChannel?.streamUrl,
                            listState = channelsListState,
                            onQueryChange = { viewModel.setChannelsQuery(it) },
                            onToggleContentType = { viewModel.toggleContentTypeFilter(it) },
                            onToggleRegion = { viewModel.toggleRegion(it) },
                            onToggle4k = { viewModel.toggle4kFilter() },
                            onToggleLeague = { viewModel.toggleLeague(it) },
                            onClearRegions = { viewModel.clearRegions() },
                            onClearLeagues = { viewModel.clearLeagues() },
                            onClearAllFilters = { viewModel.clearAllFilters() },
                            onLoadMore = { viewModel.loadMoreChannels() },
                            onPlayChannel = playChannelAction,
                            onToggleStarChannel = { viewModel.toggleStarChannel(it) }
                        )

                        MainTab.STARRED -> StarredTabView(
                            starredGroups = starredGroups,
                            starredChannels = starredChannels,
                            activeStreamUrl = activeChannel?.streamUrl,
                            listState = starredListState,
                            onOpenGroup = { viewModel.openGroup(it) },
                            onToggleStarGroup = { viewModel.toggleStarGroup(it) },
                            onPlayChannel = playChannelAction,
                            onToggleStarChannel = { viewModel.toggleStarChannel(it) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WelcomeSetupView(
    initialUrl: String,
    syncState: SyncState,
    onLoadPlaylist: (String) -> Unit,
    onRestoreBackup: (Uri) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var urlText by remember(initialUrl) { mutableStateOf(initialUrl) }
    val restorePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onRestoreBackup(uri) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_brand_logo),
            contentDescription = "IPTVBeaver logo",
            modifier = Modifier
                .size(80.dp)
                .clip(RoundedCornerShape(22.dp))
        )
        Spacer(Modifier.height(20.dp))
        Text(
            text = buildAnnotatedString {
                append("Welcome to IPTV")
                withStyle(SpanStyle(color = Color(0xFF4C90F0))) {
                    append("Beaver")
                }
            },
            style = MaterialTheme.typography.headlineSmall,
            color = colors.onSurface,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Paste your M3U or Xtream playlist link to browse groups, channels, favorites, and cast to TV.",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))

        OutlinedTextField(
            value = urlText,
            onValueChange = { urlText = it },
            label = { Text("Playlist URL") },
            placeholder = { Text("http://.../get.php?username=...&type=m3u_plus") },
            maxLines = 3,
            enabled = !syncState.isSyncing,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(16.dp))

        Button(
            onClick = { onLoadPlaylist(urlText) },
            enabled = !syncState.isSyncing && urlText.isNotBlank(),
            shape = CircleShape,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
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
                Text("Load playlist")
            }
        }
        Spacer(Modifier.height(8.dp))
        TextButton(
            onClick = { restorePicker.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
            enabled = !syncState.isSyncing,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Restore backup")
        }
        Text(
            text = "Your link and stars are saved automatically to Download/IPTVBeaver.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        if (syncState.error != null) {
            Spacer(Modifier.height(12.dp))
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
    }
}

internal fun formatLeagueFilterLabel(selectedLeagues: Set<FootballLeague>): String {
    val ordered = QuickFilter.QUICK_LEAGUES.filter { it in selectedLeagues }
    return when (ordered.size) {
        0 -> "League"
        1 -> ordered.first().label
        else -> "Leagues (${ordered.size})"
    }
}

internal fun formatRegionFilterLabel(selectedRegions: Set<RegionTag>): String {
    val ordered = RegionTag.entries.filter { it in selectedRegions }
    return when (ordered.size) {
        0 -> "Region"
        1 -> ordered.first().label
        2 -> "${ordered[0].label}, ${ordered[1].label}"
        else -> "${ordered[0].label}, ${ordered[1].label} +${ordered.size - 2}"
    }
}

/**
 * Single-row Gmail-style Material 3 quick filter bar directly beneath the search pill.
 * No "All" pill: unselected state means All; tapping an active pill deselects it.
 * Grouped multi-select filters (League, Region) use Gmail-style dropdown pills so everything
 * stays compact on 1 row without long horizontal scrolling.
 */
@Composable
private fun UnifiedFilterChipsRow(
    contentTypeFilter: String,
    selectedRegions: Set<RegionTag>,
    only4kFilter: Boolean,
    selectedLeagues: Set<FootballLeague>,
    onToggleContentType: (String) -> Unit,
    onToggleRegion: (RegionTag) -> Unit,
    onToggle4k: () -> Unit,
    onToggleLeague: (FootballLeague) -> Unit,
    onClearRegions: () -> Unit,
    onClearLeagues: () -> Unit,
    onClearAllFilters: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val pillShape = CircleShape

    val gmailPillColors = FilterChipDefaults.filterChipColors(
        containerColor = colors.surfaceContainerLow,
        labelColor = colors.onSurface.copy(alpha = 0.88f),
        iconColor = colors.onSurfaceVariant,
        selectedContainerColor = colors.primaryContainer,
        selectedLabelColor = colors.onPrimaryContainer,
        selectedLeadingIconColor = colors.onPrimaryContainer,
        selectedTrailingIconColor = colors.onPrimaryContainer
    )
    val fourKPillColors = FilterChipDefaults.filterChipColors(
        containerColor = colors.surfaceContainerLow,
        labelColor = colors.onSurface,
        iconColor = colors.tertiary,
        selectedContainerColor = colors.tertiaryContainer,
        selectedLabelColor = colors.onTertiaryContainer,
        selectedLeadingIconColor = colors.onTertiaryContainer,
        selectedTrailingIconColor = colors.onTertiaryContainer
    )
    val clearPillColors = FilterChipDefaults.filterChipColors(
        containerColor = colors.surfaceContainerHigh,
        labelColor = colors.onSurfaceVariant,
        iconColor = colors.onSurfaceVariant
    )
    val unselectedBorder = FilterChipDefaults.filterChipBorder(
        enabled = true,
        selected = false,
        borderColor = colors.outlineVariant.copy(alpha = 0.7f),
        selectedBorderColor = Color.Transparent,
        borderWidth = 1.dp
    )

    val activeCategoryCount =
        (if (only4kFilter) 1 else 0) +
            (if (selectedLeagues.isNotEmpty()) 1 else 0) +
            (if (selectedRegions.isNotEmpty()) 1 else 0) +
            (if (contentTypeFilter != "ALL") 1 else 0)

    var leagueMenuExpanded by remember { mutableStateOf(false) }
    var regionMenuExpanded by remember { mutableStateOf(false) }
    val leagueArrowRotation by animateFloatAsState(
        targetValue = if (leagueMenuExpanded) 180f else 0f,
        label = "leagueArrowRotation"
    )
    val regionArrowRotation by animateFloatAsState(
        targetValue = if (regionMenuExpanded) 180f else 0f,
        label = "regionArrowRotation"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Compact Clear pill appears smoothly only when 2+ filter categories are active
        AnimatedVisibility(
            visible = activeCategoryCount >= 2,
            enter = fadeIn() + expandHorizontally(),
            exit = fadeOut() + shrinkHorizontally()
        ) {
            FilterChip(
                selected = false,
                onClick = onClearAllFilters,
                label = {
                    Text(
                        text = "Clear",
                        style = MaterialTheme.typography.labelLarge
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear all filters",
                        modifier = Modifier.size(16.dp)
                    )
                },
                shape = pillShape,
                colors = clearPillColors,
                border = null,
                modifier = Modifier.height(34.dp)
            )
        }

        // 1) 4K one-tap toggle pill
        FilterChip(
            selected = only4kFilter,
            onClick = onToggle4k,
            label = {
                Text(
                    text = "4K",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
            },
            leadingIcon = if (only4kFilter) {
                {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
            } else null,
            shape = pillShape,
            colors = fourKPillColors,
            border = if (only4kFilter) null else unselectedBorder,
            modifier = Modifier.height(34.dp)
        )

        // 2) League Gmail-style dropdown pill
        Box {
            val hasLeagues = selectedLeagues.isNotEmpty()
            FilterChip(
                selected = hasLeagues,
                onClick = { leagueMenuExpanded = true },
                label = {
                    Text(
                        text = formatLeagueFilterLabel(selectedLeagues),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (hasLeagues) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1
                    )
                },
                leadingIcon = if (hasLeagues) {
                    {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                } else null,
                trailingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.ArrowDropDown,
                        contentDescription = "Select leagues",
                        modifier = Modifier
                            .size(18.dp)
                            .rotate(leagueArrowRotation)
                    )
                },
                shape = pillShape,
                colors = gmailPillColors,
                border = if (hasLeagues) null else unselectedBorder,
                modifier = Modifier.height(34.dp)
            )

            DropdownMenu(
                expanded = leagueMenuExpanded,
                onDismissRequest = { leagueMenuExpanded = false },
                offset = DpOffset(0.dp, 6.dp),
                shape = RoundedCornerShape(16.dp),
                containerColor = colors.surfaceContainerHigh,
                tonalElevation = 3.dp,
                shadowElevation = 8.dp,
                modifier = Modifier.widthIn(min = 216.dp)
            ) {
                FilterDropdownHeader(
                    title = "Football leagues",
                    showClear = hasLeagues,
                    onClear = {
                        onClearLeagues()
                        leagueMenuExpanded = false
                    }
                )
                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                QuickFilter.QUICK_LEAGUES.forEach { league ->
                    val checked = league in selectedLeagues
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = league.label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (checked) colors.onPrimaryContainer else colors.onSurface
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (checked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                                contentDescription = null,
                                tint = if (checked) colors.primary else colors.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        onClick = { onToggleLeague(league) },
                        modifier = Modifier.background(
                            if (checked) colors.primaryContainer.copy(alpha = 0.28f) else Color.Transparent
                        )
                    )
                }
            }
        }

        // 3) Region Gmail-style dropdown pill
        Box {
            val hasRegions = selectedRegions.isNotEmpty()
            FilterChip(
                selected = hasRegions,
                onClick = { regionMenuExpanded = true },
                label = {
                    Text(
                        text = formatRegionFilterLabel(selectedRegions),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (hasRegions) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1
                    )
                },
                leadingIcon = if (hasRegions) {
                    {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                } else null,
                trailingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.ArrowDropDown,
                        contentDescription = "Select regions",
                        modifier = Modifier
                            .size(18.dp)
                            .rotate(regionArrowRotation)
                    )
                },
                shape = pillShape,
                colors = gmailPillColors,
                border = if (hasRegions) null else unselectedBorder,
                modifier = Modifier.height(34.dp)
            )

            DropdownMenu(
                expanded = regionMenuExpanded,
                onDismissRequest = { regionMenuExpanded = false },
                offset = DpOffset(0.dp, 6.dp),
                shape = RoundedCornerShape(16.dp),
                containerColor = colors.surfaceContainerHigh,
                tonalElevation = 3.dp,
                shadowElevation = 8.dp,
                modifier = Modifier.widthIn(min = 224.dp)
            ) {
                FilterDropdownHeader(
                    title = "Regions",
                    showClear = hasRegions,
                    onClear = {
                        onClearRegions()
                        regionMenuExpanded = false
                    }
                )
                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))
                RegionTag.entries.forEach { region ->
                    val checked = region in selectedRegions
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = region.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (checked) colors.onPrimaryContainer else colors.onSurface
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = if (checked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                                contentDescription = null,
                                tint = if (checked) colors.primary else colors.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        trailingIcon = {
                            Surface(
                                color = if (checked) colors.primaryContainer else colors.surfaceContainerHighest,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = region.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (checked) colors.onPrimaryContainer else colors.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        },
                        onClick = { onToggleRegion(region) },
                        modifier = Modifier.background(
                            if (checked) colors.primaryContainer.copy(alpha = 0.28f) else Color.Transparent
                        )
                    )
                }
            }
        }

        // 4) Content-type one-tap toggle pills (no "All" pill; deselecting returns to All)
        listOf("LIVE" to "Live TV", "MOVIE" to "Movies", "SERIES" to "Series")
            .forEach { (key, label) ->
                val selected = contentTypeFilter == key
                FilterChip(
                    selected = selected,
                    onClick = { onToggleContentType(key) },
                    label = {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        )
                    },
                    leadingIcon = if (selected) {
                        {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    } else null,
                    shape = pillShape,
                    colors = gmailPillColors,
                    border = if (selected) null else unselectedBorder,
                    modifier = Modifier.height(34.dp)
                )
            }
    }
}

@Composable
private fun FilterDropdownHeader(
    title: String,
    showClear: Boolean,
    onClear: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant
        )
        if (showClear) {
            Text(
                text = "Clear",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onClear)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun GroupsTabView(
    groups: List<GroupSummary>,
    query: String,
    contentTypeFilter: String,
    selectedRegions: Set<RegionTag>,
    only4kFilter: Boolean,
    selectedLeagues: Set<FootballLeague>,
    listState: LazyListState,
    onQueryChange: (String) -> Unit,
    onToggleContentType: (String) -> Unit,
    onToggleRegion: (RegionTag) -> Unit,
    onToggle4k: () -> Unit,
    onToggleLeague: (FootballLeague) -> Unit,
    onClearRegions: () -> Unit,
    onClearLeagues: () -> Unit,
    onClearAllFilters: () -> Unit,
    onOpenGroup: (String) -> Unit,
    onToggleStarGroup: (String) -> Unit
) {
    val colors = MaterialTheme.colorScheme

    Column(modifier = Modifier.fillMaxSize()) {
        CompactSearchBar(
            value = query,
            onValueChange = onQueryChange,
            placeholder = "Search groups"
        )

        UnifiedFilterChipsRow(
            contentTypeFilter = contentTypeFilter,
            selectedRegions = selectedRegions,
            only4kFilter = only4kFilter,
            selectedLeagues = selectedLeagues,
            onToggleContentType = onToggleContentType,
            onToggleRegion = onToggleRegion,
            onToggle4k = onToggle4k,
            onToggleLeague = onToggleLeague,
            onClearRegions = onClearRegions,
            onClearLeagues = onClearLeagues,
            onClearAllFilters = onClearAllFilters
        )

        if (groups.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "No matching groups",
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurfaceVariant
                    )
                    if (selectedRegions.isNotEmpty() || only4kFilter || selectedLeagues.isNotEmpty() ||
                        query.isNotBlank() || contentTypeFilter != "ALL"
                    ) {
                        Spacer(Modifier.height(12.dp))
                        FilledTonalButton(
                            onClick = {
                                onClearAllFilters()
                                if (query.isNotBlank()) onQueryChange("")
                            }
                        ) {
                            Text("Reset filters")
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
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
private fun ChannelsTabView(
    channelsState: AllChannelsUiState,
    query: String,
    contentTypeFilter: String,
    selectedRegions: Set<RegionTag>,
    only4kFilter: Boolean,
    selectedLeagues: Set<FootballLeague>,
    activeStreamUrl: String?,
    listState: LazyListState,
    onQueryChange: (String) -> Unit,
    onToggleContentType: (String) -> Unit,
    onToggleRegion: (RegionTag) -> Unit,
    onToggle4k: () -> Unit,
    onToggleLeague: (FootballLeague) -> Unit,
    onClearRegions: () -> Unit,
    onClearLeagues: () -> Unit,
    onClearAllFilters: () -> Unit,
    onLoadMore: () -> Unit,
    onPlayChannel: (ChannelItem) -> Unit,
    onToggleStarChannel: (ChannelItem) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val channels = channelsState.channels

    // Seamless infinite scroll when browsing all channels
    LaunchedEffect(listState, channels.size, channelsState.hasMore) {
        if (!channelsState.hasMore) return@LaunchedEffect
        snapshotFlow {
            listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        }.collect { lastVisible ->
            if (channels.isNotEmpty() && lastVisible >= channels.size - 30) {
                onLoadMore()
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        CompactSearchBar(
            value = query,
            onValueChange = onQueryChange,
            placeholder = "Search channels"
        )

        UnifiedFilterChipsRow(
            contentTypeFilter = contentTypeFilter,
            selectedRegions = selectedRegions,
            only4kFilter = only4kFilter,
            selectedLeagues = selectedLeagues,
            onToggleContentType = onToggleContentType,
            onToggleRegion = onToggleRegion,
            onToggle4k = onToggle4k,
            onToggleLeague = onToggleLeague,
            onClearRegions = onClearRegions,
            onClearLeagues = onClearLeagues,
            onClearAllFilters = onClearAllFilters
        )

        if (channelsState.isLoading) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else if (channels.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (query.isNotBlank()) "No channels found for \"$query\"" else "No matching channels",
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    if (selectedRegions.isNotEmpty() || only4kFilter || selectedLeagues.isNotEmpty() ||
                        query.isNotBlank() || contentTypeFilter != "ALL"
                    ) {
                        Spacer(Modifier.height(12.dp))
                        FilledTonalButton(
                            onClick = {
                                onClearAllFilters()
                                if (query.isNotBlank()) onQueryChange("")
                            }
                        ) {
                            Text("Reset filters")
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(channels, key = { "ch_${it.id}_${it.streamUrl}" }) { channel ->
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

@Composable
private fun StarredTabView(
    starredGroups: List<GroupSummary>,
    starredChannels: List<ChannelItem>,
    activeStreamUrl: String?,
    listState: LazyListState,
    onOpenGroup: (String) -> Unit,
    onToggleStarGroup: (String) -> Unit,
    onPlayChannel: (ChannelItem) -> Unit,
    onToggleStarChannel: (ChannelItem) -> Unit
) {
    val colors = MaterialTheme.colorScheme

    if (starredGroups.isEmpty() && starredChannels.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    color = colors.surfaceContainerHigh,
                    shape = CircleShape,
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.StarOutline,
                            contentDescription = null,
                            tint = colors.tertiary,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "No favorites yet",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Tap the star on any group or channel to keep it here for quick access.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
        return
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (starredGroups.isNotEmpty()) {
            item(key = "header_starred_groups") {
                Text(
                    text = "Groups (${starredGroups.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.primary,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 2.dp)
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
                if (starredGroups.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                }
                Text(
                    text = "Channels (${starredChannels.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.primary,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 2.dp)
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
    val colors = MaterialTheme.colorScheme

    Column(modifier = Modifier.fillMaxSize()) {
        CompactSearchBar(
            value = query,
            onValueChange = onQueryChange,
            placeholder = "Search in group"
        )
        if (!isLoaded) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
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
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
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

/**
 * Compact Material 3 pill search bar — fixed 44dp height, single-line placeholder,
 * tonal surfaceContainerHigh fill with no heavy border.
 */
@Composable
private fun CompactSearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String
) {
    val colors = MaterialTheme.colorScheme

    Surface(
        color = colors.surfaceContainerHigh,
        shape = CircleShape,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .height(44.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface),
                    cursorBrush = SolidColor(colors.primary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (value.isNotEmpty()) {
                IconButton(
                    onClick = { onValueChange("") },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear search",
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun GroupRowCard(
    group: GroupSummary,
    onClick: () -> Unit,
    onToggleStar: () -> Unit
) {
    val colors = MaterialTheme.colorScheme

    Surface(
        color = colors.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (group.isStarred) colors.tertiaryContainer else colors.surfaceContainerHigh
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Folder,
                    contentDescription = null,
                    tint = if (group.isStarred) colors.onTertiaryContainer else colors.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = group.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${group.channelCount} channels",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onToggleStar) {
                Icon(
                    imageVector = if (group.isStarred) Icons.Filled.Star else Icons.Outlined.StarOutline,
                    contentDescription = if (group.isStarred) "Unstar group" else "Star group",
                    tint = if (group.isStarred) colors.tertiary else colors.onSurfaceVariant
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
    onClick: () -> Unit,
    onToggleStar: () -> Unit
) {
    val colors = MaterialTheme.colorScheme

    Surface(
        color = if (isPlaying) colors.secondaryContainer else colors.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
        border = if (isPlaying) BorderStroke(1.dp, colors.primary.copy(alpha = 0.45f)) else null,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(
                        if (isPlaying) colors.primaryContainer else colors.surfaceContainerLowest
                    ),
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
                        imageVector = if (isPlaying) Icons.Rounded.PlayArrow else Icons.Outlined.LiveTv,
                        contentDescription = null,
                        tint = if (isPlaying) colors.onPrimaryContainer else colors.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = channel.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isPlaying) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isPlaying) colors.onSecondaryContainer else colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (showGroupSubtitle) {
                    Text(
                        text = channel.groupName,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isPlaying) colors.onSecondaryContainer.copy(alpha = 0.78f) else colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            IconButton(onClick = onToggleStar) {
                Icon(
                    imageVector = if (channel.isStarred) Icons.Filled.Star else Icons.Outlined.StarOutline,
                    contentDescription = if (channel.isStarred) "Unstar channel" else "Star channel",
                    tint = if (channel.isStarred) colors.tertiary else colors.onSurfaceVariant
                )
            }
        }
    }
}
