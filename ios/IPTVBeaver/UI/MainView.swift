import SwiftUI

struct MainView: View {
    @ObservedObject var viewModel: MainViewModel
    @ObservedObject var playerManager: PlayerManager

    @State private var showSettings: Bool = false
    @State private var isFullscreen: Bool = false

    private var activeChannelHydrated: ChannelItem? {
        guard var ch = playerManager.activeChannel else { return nil }
        ch.isStarred = viewModel.starredChannelUrls.contains(ch.streamUrl)
        return ch
    }

    var body: some View {
        ZStack {
            BeaverTheme.surface.ignoresSafeArea()

            if isFullscreen, let ch = activeChannelHydrated {
                VideoPlayerPanelView(
                    channel: ch,
                    settings: viewModel.settings,
                    playerManager: playerManager,
                    isFullscreen: true,
                    onToggleFullscreen: { setFullscreen(false) },
                    onToggleStarChannel: { viewModel.toggleStarChannel(ch) },
                    onClose: {
                        setFullscreen(false)
                        playerManager.stopAndClear()
                    }
                )
                .ignoresSafeArea()
                .statusBar(hidden: true)
            } else if showSettings {
                SettingsView(
                    settings: viewModel.settings,
                    syncState: viewModel.syncState,
                    onBack: {
                        if !viewModel.syncState.isSyncing {
                            showSettings = false
                        }
                    },
                    onSyncPlaylist: { url, ua in
                        viewModel.syncPlaylist(url: url, userAgent: ua)
                    },
                    onSaveSettings: { updated in
                        viewModel.updateSettings(updated)
                    }
                )
            } else {
                mainScaffold
            }
        }
    }

    // MARK: - Main Scaffold

    private var mainScaffold: some View {
        VStack(spacing: 0) {
            topBar

            // Inline 16:9 docked player when a channel is active
            if let ch = activeChannelHydrated {
                GeometryReader { geo in
                    let isWide = geo.size.width > 680
                    let targetHeight = isWide ? min(geo.size.width * 9.0 / 16.0, 360) : (geo.size.width * 9.0 / 16.0)
                    VideoPlayerPanelView(
                        channel: ch,
                        settings: viewModel.settings,
                        playerManager: playerManager,
                        isFullscreen: false,
                        onToggleFullscreen: { setFullscreen(true) },
                        onToggleStarChannel: { viewModel.toggleStarChannel(ch) },
                        onClose: { playerManager.stopAndClear() }
                    )
                    .frame(width: geo.size.width, height: targetHeight)
                }
                .frame(height: inlinePlayerHeight)
            }

            // Main Content
            Group {
                if viewModel.totalChannels == nil {
                    VStack {
                        Spacer()
                        ProgressView()
                            .progressViewStyle(CircularProgressViewStyle(tint: BeaverTheme.primary))
                        Spacer()
                    }
                } else if viewModel.totalChannels == 0 {
                    WelcomeView(
                        initialUrl: viewModel.settings.playlistUrl,
                        syncState: viewModel.syncState,
                        onLoadPlaylist: { url in
                            viewModel.syncPlaylist(url: url)
                        }
                    )
                } else if let selectedGroup = viewModel.selectedGroup {
                    channelListInGroupView(groupName: selectedGroup)
                } else {
                    switch viewModel.selectedTab {
                    case .groups:
                        groupsTabView
                    case .channels:
                        channelsTabView
                    case .starred:
                        starredTabView
                    }
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)

            // Bottom Navigation Bar
            if viewModel.selectedGroup == nil && (viewModel.totalChannels ?? 0) > 0 {
                bottomNavigationBar
            }
        }
    }

    private var inlinePlayerHeight: CGFloat {
        let screenWidth = UIScreen.main.bounds.width
        let raw = screenWidth * 9.0 / 16.0
        return UIDevice.current.userInterfaceIdiom == .pad ? min(raw, 360) : raw
    }

    // MARK: - Top Bar

    private var topBar: some View {
        HStack(spacing: 8) {
            if let grpName = viewModel.selectedGroup {
                Button {
                    viewModel.closeGroup()
                } label: {
                    Image(systemName: "chevron.left")
                        .font(.system(size: 18, weight: .semibold))
                        .foregroundColor(BeaverTheme.onSurface)
                        .frame(width: 36, height: 36)
                }

                VStack(alignment: .leading, spacing: 1) {
                    Text(grpName)
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundColor(BeaverTheme.onSurface)
                        .lineLimit(1)
                    Text(viewModel.channelsInSelectedGroupLoading ? "Loading…" : "\(viewModel.channelsInSelectedGroup.count) channels")
                        .font(.system(size: 12))
                        .foregroundColor(BeaverTheme.onSurfaceVariant)
                }
            } else {
                HStack(spacing: 10) {
                    Image("BrandLogo")
                        .resizable()
                        .scaledToFit()
                        .frame(width: 32, height: 32)
                        .clipShape(RoundedRectangle(cornerRadius: 9, style: .continuous))

                    VStack(alignment: .leading, spacing: 0) {
                        (Text("IPTV").foregroundColor(BeaverTheme.onSurface) +
                         Text("Beaver").foregroundColor(BeaverTheme.brandBlue))
                            .font(.system(size: 17, weight: .semibold))

                        if let count = viewModel.totalChannels, count > 0 {
                            Text("\(formatCount(count)) channels")
                                .font(.system(size: 12))
                                .foregroundColor(BeaverTheme.onSurfaceVariant)
                        }
                    }
                }
                .padding(.leading, 4)
            }

            Spacer(minLength: 4)

            if let grpName = viewModel.selectedGroup {
                let isStarred = viewModel.starredGroupNames.contains(grpName)
                Button {
                    viewModel.toggleStarGroup(grpName)
                } label: {
                    Image(systemName: isStarred ? "star.fill" : "star")
                        .font(.system(size: 19))
                        .foregroundColor(isStarred ? BeaverTheme.tertiary : BeaverTheme.onSurfaceVariant)
                        .frame(width: 38, height: 38)
                }
            }

            AirPlayRoutePickerButton(
                tintColor: UIColor(red: 0.773, green: 0.776, blue: 0.816, alpha: 1.0)
            )
            .frame(width: 38, height: 38)

            Button {
                viewModel.clearSyncMessages()
                showSettings = true
            } label: {
                Image(systemName: "gearshape")
                    .font(.system(size: 19))
                    .foregroundColor(BeaverTheme.onSurfaceVariant)
                    .frame(width: 38, height: 38)
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .background(BeaverTheme.surface)
    }

    // MARK: - Bottom Bar

    private var bottomNavigationBar: some View {
        HStack(spacing: 0) {
            bottomTabButton(
                tab: .groups,
                label: "Groups",
                icon: "folder",
                selectedIcon: "folder.fill"
            )
            bottomTabButton(
                tab: .channels,
                label: "Channels",
                icon: "tv",
                selectedIcon: "tv.fill"
            )
            bottomTabButton(
                tab: .starred,
                label: "Starred",
                icon: "star",
                selectedIcon: "star.fill"
            )
        }
        .padding(.top, 8)
        .padding(.bottom, 6)
        .background(BeaverTheme.surfaceContainer.ignoresSafeArea(edges: .bottom))
    }

    private func bottomTabButton(tab: MainTab, label: String, icon: String, selectedIcon: String) -> some View {
        let selected = viewModel.selectedTab == tab
        return Button {
            viewModel.selectTab(tab)
        } label: {
            VStack(spacing: 4) {
                ZStack {
                    if selected {
                        Capsule()
                            .fill(BeaverTheme.secondaryContainer)
                            .frame(width: 60, height: 30)
                    }
                    Image(systemName: selected ? selectedIcon : icon)
                        .font(.system(size: 16, weight: selected ? .semibold : .regular))
                        .foregroundColor(selected ? BeaverTheme.onSecondaryContainer : BeaverTheme.onSurfaceVariant)
                }
                .frame(height: 30)

                Text(label)
                    .font(.system(size: 11, weight: selected ? .semibold : .medium))
                    .foregroundColor(selected ? BeaverTheme.onSurface : BeaverTheme.onSurfaceVariant)
            }
            .frame(maxWidth: .infinity)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    // MARK: - Groups Tab

    private var groupsTabView: some View {
        VStack(spacing: 0) {
            CompactSearchBar(
                text: Binding(
                    get: { viewModel.groupQuery },
                    set: { viewModel.setGroupQuery($0) }
                ),
                placeholder: "Search groups"
            )

            filterChipsRow

            if viewModel.groups.isEmpty {
                emptyFilterView(
                    message: "No matching groups",
                    hasActiveFilter: hasAnyFilter || !viewModel.groupQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
                    onReset: {
                        viewModel.clearAllFilters()
                        if !viewModel.groupQuery.isEmpty { viewModel.setGroupQuery("") }
                    }
                )
            } else {
                ScrollView {
                    LazyVStack(spacing: 8) {
                        ForEach(viewModel.groups) { group in
                            GroupRowCard(
                                group: group,
                                onTap: { viewModel.openGroup(group.name) },
                                onToggleStar: { viewModel.toggleStarGroup(group.name) }
                            )
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.vertical, 8)
                }
            }
        }
    }

    // MARK: - Channels Tab

    private var channelsTabView: some View {
        VStack(spacing: 0) {
            CompactSearchBar(
                text: Binding(
                    get: { viewModel.channelsQuery },
                    set: { viewModel.setChannelsQuery($0) }
                ),
                placeholder: "Search channels"
            )

            filterChipsRow

            if viewModel.allChannelsLoading && viewModel.allChannels.isEmpty {
                VStack {
                    Spacer()
                    ProgressView()
                        .progressViewStyle(CircularProgressViewStyle(tint: BeaverTheme.primary))
                    Spacer()
                }
            } else if viewModel.allChannels.isEmpty {
                let q = viewModel.channelsQuery.trimmingCharacters(in: .whitespacesAndNewlines)
                emptyFilterView(
                    message: q.isEmpty ? "No matching channels" : "No channels found for \"\(q)\"",
                    hasActiveFilter: hasAnyFilter || !q.isEmpty,
                    onReset: {
                        viewModel.clearAllFilters()
                        if !viewModel.channelsQuery.isEmpty { viewModel.setChannelsQuery("") }
                    }
                )
            } else {
                ScrollView {
                    LazyVStack(spacing: 8) {
                        ForEach(Array(viewModel.allChannels.enumerated()), id: \.element.uniqueKey) { index, channel in
                            ChannelRowCard(
                                channel: channel,
                                isPlaying: channel.streamUrl == playerManager.activeChannel?.streamUrl,
                                showGroupSubtitle: true,
                                onTap: { viewModel.playChannel(channel) },
                                onToggleStar: { viewModel.toggleStarChannel(channel) }
                            )
                            .onAppear {
                                if viewModel.allChannelsHasMore && index >= viewModel.allChannels.count - 30 {
                                    viewModel.loadMoreChannels()
                                }
                            }
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.vertical, 8)
                }
            }
        }
    }

    // MARK: - Starred Tab

    private var starredTabView: some View {
        Group {
            if viewModel.starredGroups.isEmpty && viewModel.starredChannels.isEmpty {
                VStack(spacing: 14) {
                    Spacer()
                    ZStack {
                        Circle()
                            .fill(BeaverTheme.surfaceContainerHigh)
                            .frame(width: 64, height: 64)
                        Image(systemName: "star")
                            .font(.system(size: 28))
                            .foregroundColor(BeaverTheme.tertiary)
                    }
                    Text("No favorites yet")
                        .font(.system(size: 17, weight: .semibold))
                        .foregroundColor(BeaverTheme.onSurface)
                    Text("Tap the star on any group or channel to keep it here for quick access.")
                        .font(.system(size: 14))
                        .foregroundColor(BeaverTheme.onSurfaceVariant)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 32)
                    Spacer()
                }
            } else {
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 8) {
                        if !viewModel.starredGroups.isEmpty {
                            Text("Groups (\(viewModel.starredGroups.count))")
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundColor(BeaverTheme.primary)
                                .padding(.leading, 4)
                                .padding(.top, 4)

                            ForEach(viewModel.starredGroups) { group in
                                GroupRowCard(
                                    group: group,
                                    onTap: { viewModel.openGroup(group.name) },
                                    onToggleStar: { viewModel.toggleStarGroup(group.name) }
                                )
                            }
                        }

                        if !viewModel.starredChannels.isEmpty {
                            Text("Channels (\(viewModel.starredChannels.count))")
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundColor(BeaverTheme.primary)
                                .padding(.leading, 4)
                                .padding(.top, viewModel.starredGroups.isEmpty ? 4 : 12)

                            ForEach(viewModel.starredChannels, id: \.streamUrl) { channel in
                                ChannelRowCard(
                                    channel: channel,
                                    isPlaying: channel.streamUrl == playerManager.activeChannel?.streamUrl,
                                    showGroupSubtitle: true,
                                    onTap: { viewModel.playChannel(channel) },
                                    onToggleStar: { viewModel.toggleStarChannel(channel) }
                                )
                            }
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.vertical, 12)
                }
            }
        }
    }

    // MARK: - Channels Inside Group

    private func channelListInGroupView(groupName: String) -> some View {
        VStack(spacing: 0) {
            CompactSearchBar(
                text: Binding(
                    get: { viewModel.channelInGroupQuery },
                    set: { viewModel.setChannelInGroupQuery($0) }
                ),
                placeholder: "Search in group"
            )

            if viewModel.channelsInSelectedGroupLoading {
                VStack {
                    Spacer()
                    ProgressView()
                        .progressViewStyle(CircularProgressViewStyle(tint: BeaverTheme.primary))
                    Spacer()
                }
            } else if viewModel.channelsInSelectedGroup.isEmpty {
                let q = viewModel.channelInGroupQuery.trimmingCharacters(in: .whitespacesAndNewlines)
                VStack {
                    Spacer()
                    Text(q.isEmpty ? "No channels in this group" : "No channels matching \"\(q)\"")
                        .font(.system(size: 14))
                        .foregroundColor(BeaverTheme.onSurfaceVariant)
                    Spacer()
                }
            } else {
                ScrollView {
                    LazyVStack(spacing: 8) {
                        ForEach(viewModel.channelsInSelectedGroup, id: \.uniqueKey) { channel in
                            ChannelRowCard(
                                channel: channel,
                                isPlaying: channel.streamUrl == playerManager.activeChannel?.streamUrl,
                                showGroupSubtitle: false,
                                onTap: { viewModel.playChannel(channel) },
                                onToggleStar: { viewModel.toggleStarChannel(channel) }
                            )
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.vertical, 8)
                }
            }
        }
    }

    // MARK: - Single-row Gmail-style Quick Filter Pills

    private var activeCategoryCount: Int {
        (viewModel.only4kFilter ? 1 : 0) +
        (viewModel.selectedLeagues.isEmpty ? 0 : 1) +
        (viewModel.selectedRegions.isEmpty ? 0 : 1) +
        (viewModel.contentTypeFilter != "ALL" ? 1 : 0)
    }

    private var hasAnyFilter: Bool {
        activeCategoryCount > 0
    }

    private var filterChipsRow: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                if activeCategoryCount >= 2 {
                    Button {
                        viewModel.clearAllFilters()
                    } label: {
                        HStack(spacing: 4) {
                            Image(systemName: "xmark")
                                .font(.system(size: 11, weight: .semibold))
                            Text("Clear")
                                .font(.system(size: 13, weight: .medium))
                        }
                        .foregroundColor(BeaverTheme.onSurfaceVariant)
                        .padding(.horizontal, 12)
                        .frame(height: 34)
                        .background(Capsule().fill(BeaverTheme.surfaceContainerHigh))
                    }
                    .buttonStyle(.plain)
                }

                // 1) 4K one-tap pill
                Button {
                    viewModel.toggle4kFilter()
                } label: {
                    HStack(spacing: 5) {
                        if viewModel.only4kFilter {
                            Image(systemName: "checkmark")
                                .font(.system(size: 11, weight: .bold))
                        }
                        Text("4K")
                            .font(.system(size: 13, weight: .semibold))
                    }
                    .foregroundColor(viewModel.only4kFilter ? BeaverTheme.onTertiaryContainer : BeaverTheme.onSurface)
                    .padding(.horizontal, 13)
                    .frame(height: 34)
                    .background(
                        Capsule()
                            .fill(viewModel.only4kFilter ? BeaverTheme.tertiaryContainer : BeaverTheme.surfaceContainerLow)
                    )
                    .overlay(
                        Capsule()
                            .stroke(viewModel.only4kFilter ? Color.clear : BeaverTheme.outlineVariant.opacity(0.7), lineWidth: 1)
                    )
                }
                .buttonStyle(.plain)

                // 2) League dropdown menu pill
                Menu {
                    if !viewModel.selectedLeagues.isEmpty {
                        Button(role: .destructive) {
                            viewModel.clearLeagues()
                        } label: {
                            Label("Clear leagues", systemImage: "xmark.circle")
                        }
                        Divider()
                    }
                    ForEach(QuickFilter.quickLeagues) { league in
                        let checked = viewModel.selectedLeagues.contains(league)
                        Button {
                            viewModel.toggleLeague(league)
                        } label: {
                            Label(league.label, systemImage: checked ? "checkmark.square.fill" : "square")
                        }
                    }
                } label: {
                    dropdownPillLabel(
                        title: formatLeagueLabel(viewModel.selectedLeagues),
                        isSelected: !viewModel.selectedLeagues.isEmpty
                    )
                }

                // 3) Region dropdown menu pill
                Menu {
                    if !viewModel.selectedRegions.isEmpty {
                        Button(role: .destructive) {
                            viewModel.clearRegions()
                        } label: {
                            Label("Clear regions", systemImage: "xmark.circle")
                        }
                        Divider()
                    }
                    ForEach(RegionTag.allCases) { region in
                        let checked = viewModel.selectedRegions.contains(region)
                        Button {
                            viewModel.toggleRegion(region)
                        } label: {
                            Label("\(region.displayName) (\(region.label))", systemImage: checked ? "checkmark.square.fill" : "square")
                        }
                    }
                } label: {
                    dropdownPillLabel(
                        title: formatRegionLabel(viewModel.selectedRegions),
                        isSelected: !viewModel.selectedRegions.isEmpty
                    )
                }

                // 4) Content-type toggle pills
                ForEach([("LIVE", "Live TV"), ("MOVIE", "Movies"), ("SERIES", "Series")], id: \.0) { key, label in
                    let selected = viewModel.contentTypeFilter == key
                    Button {
                        viewModel.toggleContentTypeFilter(key)
                    } label: {
                        HStack(spacing: 5) {
                            if selected {
                                Image(systemName: "checkmark")
                                    .font(.system(size: 11, weight: .bold))
                            }
                            Text(label)
                                .font(.system(size: 13, weight: selected ? .semibold : .medium))
                        }
                        .foregroundColor(selected ? BeaverTheme.onPrimaryContainer : BeaverTheme.onSurface.opacity(0.88))
                        .padding(.horizontal, 13)
                        .frame(height: 34)
                        .background(
                            Capsule()
                                .fill(selected ? BeaverTheme.primaryContainer : BeaverTheme.surfaceContainerLow)
                        )
                        .overlay(
                            Capsule()
                                .stroke(selected ? Color.clear : BeaverTheme.outlineVariant.opacity(0.7), lineWidth: 1)
                        )
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 4)
        }
    }

    private func dropdownPillLabel(title: String, isSelected: Bool) -> some View {
        HStack(spacing: 4) {
            if isSelected {
                Image(systemName: "checkmark")
                    .font(.system(size: 11, weight: .bold))
            }
            Text(title)
                .font(.system(size: 13, weight: isSelected ? .semibold : .medium))
                .lineLimit(1)
            Image(systemName: "chevron.down")
                .font(.system(size: 10, weight: .semibold))
        }
        .foregroundColor(isSelected ? BeaverTheme.onPrimaryContainer : BeaverTheme.onSurface.opacity(0.88))
        .padding(.horizontal, 12)
        .frame(height: 34)
        .background(
            Capsule()
                .fill(isSelected ? BeaverTheme.primaryContainer : BeaverTheme.surfaceContainerLow)
        )
        .overlay(
            Capsule()
                .stroke(isSelected ? Color.clear : BeaverTheme.outlineVariant.opacity(0.7), lineWidth: 1)
        )
    }

    // MARK: - Helpers

    private func emptyFilterView(message: String, hasActiveFilter: Bool, onReset: @escaping () -> Void) -> some View {
        VStack(spacing: 12) {
            Spacer()
            Text(message)
                .font(.system(size: 15))
                .foregroundColor(BeaverTheme.onSurfaceVariant)
                .multilineTextAlignment(.center)
                .padding(.horizontal, 24)
            if hasActiveFilter {
                Button(action: onReset) {
                    Text("Reset filters")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundColor(BeaverTheme.onSecondaryContainer)
                        .padding(.horizontal, 18)
                        .padding(.vertical, 9)
                        .background(Capsule().fill(BeaverTheme.secondaryContainer))
                }
                .buttonStyle(.plain)
            }
            Spacer()
        }
    }

    private func setFullscreen(_ fullscreen: Bool) {
        withAnimation(.easeInOut(duration: 0.2)) {
            isFullscreen = fullscreen
        }
        AppDelegate.setFullscreenOrientation(fullscreen)
    }

    private func formatLeagueLabel(_ selected: Set<FootballLeague>) -> String {
        let ordered = QuickFilter.quickLeagues.filter { selected.contains($0) }
        switch ordered.count {
        case 0: return "League"
        case 1: return ordered[0].label
        default: return "Leagues (\(ordered.count))"
        }
    }

    private func formatRegionLabel(_ selected: Set<RegionTag>) -> String {
        let ordered = RegionTag.allCases.filter { selected.contains($0) }
        switch ordered.count {
        case 0: return "Region"
        case 1: return ordered[0].label
        case 2: return "\(ordered[0].label), \(ordered[1].label)"
        default: return "\(ordered[0].label), \(ordered[1].label) +\(ordered.count - 2)"
        }
    }

    private func formatCount(_ count: Int) -> String {
        NumberFormatter.localizedString(from: NSNumber(value: count), number: .decimal)
    }
}

// MARK: - Reusable Components

private struct CompactSearchBar: View {
    @Binding var text: String
    let placeholder: String

    var body: some View {
        HStack(spacing: 10) {
            Image(systemName: "magnifyingglass")
                .font(.system(size: 16))
                .foregroundColor(BeaverTheme.onSurfaceVariant)

            TextField(placeholder, text: $text)
                .textInputAutocapitalization(.never)
                .disableAutocorrection(true)
                .font(.system(size: 14))
                .foregroundColor(BeaverTheme.onSurface)

            if !text.isEmpty {
                Button {
                    text = ""
                } label: {
                    Image(systemName: "xmark.circle.fill")
                        .font(.system(size: 16))
                        .foregroundColor(BeaverTheme.onSurfaceVariant)
                }
                .buttonStyle(.plain)
            }
        }
        .padding(.horizontal, 14)
        .frame(height: 44)
        .background(Capsule().fill(BeaverTheme.surfaceContainerHigh))
        .padding(.horizontal, 16)
        .padding(.vertical, 6)
    }
}

private struct GroupRowCard: View {
    let group: GroupSummary
    let onTap: () -> Void
    let onToggleStar: () -> Void

    var body: some View {
        HStack(spacing: 12) {
            Button(action: onTap) {
                HStack(spacing: 12) {
                    ZStack {
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .fill(group.isStarred ? BeaverTheme.tertiaryContainer : BeaverTheme.surfaceContainerHigh)
                        Image(systemName: "folder.fill")
                            .font(.system(size: 17))
                            .foregroundColor(group.isStarred ? BeaverTheme.onTertiaryContainer : BeaverTheme.primary)
                    }
                    .frame(width: 40, height: 40)

                    VStack(alignment: .leading, spacing: 2) {
                        Text(group.name)
                            .font(.system(size: 15, weight: .medium))
                            .foregroundColor(BeaverTheme.onSurface)
                            .lineLimit(1)
                        Text("\(group.channelCount) channels")
                            .font(.system(size: 12))
                            .foregroundColor(BeaverTheme.onSurfaceVariant)
                            .lineLimit(1)
                    }

                    Spacer(minLength: 4)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)

            Button(action: onToggleStar) {
                Image(systemName: group.isStarred ? "star.fill" : "star")
                    .font(.system(size: 18))
                    .foregroundColor(group.isStarred ? BeaverTheme.tertiary : BeaverTheme.onSurfaceVariant)
                    .frame(width: 40, height: 40)
            }
            .buttonStyle(.plain)
        }
        .padding(.leading, 12)
        .padding(.trailing, 6)
        .padding(.vertical, 10)
        .background(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .fill(BeaverTheme.surfaceContainerLow)
        )
    }
}

private struct ChannelRowCard: View {
    let channel: ChannelItem
    let isPlaying: Bool
    let showGroupSubtitle: Bool
    let onTap: () -> Void
    let onToggleStar: () -> Void

    var body: some View {
        HStack(spacing: 12) {
            Button(action: onTap) {
                HStack(spacing: 12) {
                    CachedLogoView(urlString: channel.logoUrl, isPlaying: isPlaying)

                    VStack(alignment: .leading, spacing: 2) {
                        Text(channel.name)
                            .font(.system(size: 15, weight: isPlaying ? .semibold : .medium))
                            .foregroundColor(isPlaying ? BeaverTheme.onSecondaryContainer : BeaverTheme.onSurface)
                            .lineLimit(1)
                        if showGroupSubtitle {
                            Text(channel.groupName)
                                .font(.system(size: 12))
                                .foregroundColor(isPlaying ? BeaverTheme.onSecondaryContainer.opacity(0.78) : BeaverTheme.onSurfaceVariant)
                                .lineLimit(1)
                        }
                    }

                    Spacer(minLength: 4)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)

            Button(action: onToggleStar) {
                Image(systemName: channel.isStarred ? "star.fill" : "star")
                    .font(.system(size: 18))
                    .foregroundColor(channel.isStarred ? BeaverTheme.tertiary : BeaverTheme.onSurfaceVariant)
                    .frame(width: 40, height: 40)
            }
            .buttonStyle(.plain)
        }
        .padding(.leading, 12)
        .padding(.trailing, 6)
        .padding(.vertical, 9)
        .background(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .fill(isPlaying ? BeaverTheme.secondaryContainer : BeaverTheme.surfaceContainerLow)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .stroke(isPlaying ? BeaverTheme.primary.opacity(0.45) : Color.clear, lineWidth: 1)
        )
    }
}
