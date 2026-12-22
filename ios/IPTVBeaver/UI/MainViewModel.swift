import Combine
import Foundation

@MainActor
final class MainViewModel: ObservableObject {
    static let initialChannelsLimit = 200
    static let channelsPageStep = 200
    static let maxChannelsLimit = 5_000

    private let repository: IptvRepository
    private let playerManager: PlayerManager

    @Published var settings: UserSettings
    @Published var totalChannels: Int? = nil
    @Published var selectedTab: MainTab = .groups
    @Published var contentTypeFilter: String = "ALL" // ALL, LIVE, MOVIE, SERIES
    @Published var only4kFilter: Bool = false
    @Published var selectedLeagues: Set<FootballLeague> = []

    @Published var groupQuery: String = ""
    @Published var selectedGroup: String? = nil
    @Published var channelInGroupQuery: String = ""
    @Published var channelsQuery: String = ""
    @Published var channelsBrowseLimit: Int = MainViewModel.initialChannelsLimit

    @Published var groups: [GroupSummary] = []
    @Published var allChannels: [ChannelItem] = []
    @Published var allChannelsLoading: Bool = false
    @Published var allChannelsHasMore: Bool = false

    @Published var starredGroupNames: Set<String> = []
    @Published var starredChannelUrls: Set<String> = []
    @Published var starredGroups: [GroupSummary] = []
    @Published var starredChannels: [ChannelItem] = []

    @Published var channelsInSelectedGroup: [ChannelItem] = []
    @Published var channelsInSelectedGroupLoading: Bool = false

    @Published var syncState: SyncState = SyncState()

    private var groupsTask: Task<Void, Never>?
    private var channelsTask: Task<Void, Never>?
    private var groupChannelsTask: Task<Void, Never>?
    private var starredTask: Task<Void, Never>?
    private var syncTask: Task<Void, Never>?

    init(repository: IptvRepository, playerManager: PlayerManager) {
        self.repository = repository
        self.playerManager = playerManager
        let loaded = repository.loadSettings()
        self.settings = loaded
        playerManager.applySettings(loaded)
        reloadAllInitialData()
    }

    var selectedRegions: Set<RegionTag> {
        settings.selectedRegions
    }

    func reloadAllInitialData() {
        let repo = repository
        Task {
            let count = await Task.detached(priority: .userInitiated) {
                repo.totalChannelCount()
            }.value
            self.totalChannels = count
            if count > 0 {
                self.refreshGroups()
                self.refreshAllChannels(debounceMs: 0)
                self.refreshStarred()
            }
        }
    }

    // MARK: - Filters & Navigation

    func selectTab(_ tab: MainTab) {
        selectedTab = tab
    }

    func toggleRegion(_ region: RegionTag) {
        var updated = settings
        if updated.selectedRegions.contains(region) {
            updated.selectedRegions.remove(region)
        } else {
            updated.selectedRegions.insert(region)
        }
        settings = updated
        repository.saveSettings(updated)
        channelsBrowseLimit = Self.initialChannelsLimit
        refreshGroups()
        refreshAllChannels(debounceMs: 0)
    }

    func clearRegions() {
        var updated = settings
        updated.selectedRegions = []
        settings = updated
        repository.saveSettings(updated)
        channelsBrowseLimit = Self.initialChannelsLimit
        refreshGroups()
        refreshAllChannels(debounceMs: 0)
    }

    func toggleContentTypeFilter(_ type: String) {
        contentTypeFilter = (contentTypeFilter == type) ? "ALL" : type
        channelsBrowseLimit = Self.initialChannelsLimit
        refreshGroups()
        refreshAllChannels(debounceMs: 0)
    }

    func toggle4kFilter() {
        only4kFilter.toggle()
        channelsBrowseLimit = Self.initialChannelsLimit
        refreshGroups()
        refreshAllChannels(debounceMs: 0)
    }

    func toggleLeague(_ league: FootballLeague) {
        if selectedLeagues.contains(league) {
            selectedLeagues.remove(league)
        } else {
            selectedLeagues.insert(league)
        }
        channelsBrowseLimit = Self.initialChannelsLimit
        refreshGroups()
        refreshAllChannels(debounceMs: 0)
    }

    func clearLeagues() {
        selectedLeagues = []
        channelsBrowseLimit = Self.initialChannelsLimit
        refreshGroups()
        refreshAllChannels(debounceMs: 0)
    }

    func clearAllFilters() {
        contentTypeFilter = "ALL"
        only4kFilter = false
        selectedLeagues = []
        var updated = settings
        updated.selectedRegions = []
        settings = updated
        repository.saveSettings(updated)
        channelsBrowseLimit = Self.initialChannelsLimit
        refreshGroups()
        refreshAllChannels(debounceMs: 0)
    }

    func setGroupQuery(_ query: String) {
        groupQuery = query
        refreshGroups()
    }

    func openGroup(_ groupName: String) {
        selectedGroup = groupName
        channelInGroupQuery = ""
        refreshChannelsInSelectedGroup()
    }

    func closeGroup() {
        selectedGroup = nil
        channelInGroupQuery = ""
        channelsInSelectedGroup = []
    }

    func setChannelInGroupQuery(_ query: String) {
        channelInGroupQuery = query
        refreshChannelsInSelectedGroup()
    }

    func setChannelsQuery(_ query: String) {
        channelsQuery = query
        channelsBrowseLimit = Self.initialChannelsLimit
        refreshAllChannels(debounceMs: query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? 0 : 120)
    }

    func loadMoreChannels() {
        guard allChannelsHasMore, !allChannelsLoading else { return }
        if channelsBrowseLimit < Self.maxChannelsLimit {
            channelsBrowseLimit = min(channelsBrowseLimit + Self.channelsPageStep, Self.maxChannelsLimit)
            refreshAllChannels(debounceMs: 0, showSpinner: false)
        }
    }

    // MARK: - Playback & Favorites

    func playChannel(_ channel: ChannelItem) {
        var ch = channel
        ch.isStarred = starredChannelUrls.contains(channel.streamUrl)
        playerManager.playChannel(ch, settings: settings)
    }

    func toggleStarGroup(_ groupName: String) {
        let repo = repository
        Task {
            let nowStarred = await Task.detached(priority: .userInitiated) {
                repo.toggleStarGroup(groupName)
            }.value
            if nowStarred {
                starredGroupNames.insert(groupName)
            } else {
                starredGroupNames.remove(groupName)
            }
            groups = groups.map { grp in
                guard grp.name == groupName else { return grp }
                var copy = grp
                copy.isStarred = nowStarred
                return copy
            }
            refreshStarred()
        }
    }

    func toggleStarChannel(_ channel: ChannelItem) {
        let repo = repository
        Task {
            let nowStarred = await Task.detached(priority: .userInitiated) {
                repo.toggleStarChannel(channel)
            }.value
            if nowStarred {
                starredChannelUrls.insert(channel.streamUrl)
            } else {
                starredChannelUrls.remove(channel.streamUrl)
            }
            playerManager.updateActiveChannelStarred(streamUrl: channel.streamUrl, isStarred: nowStarred)
            allChannels = allChannels.map { item in
                guard item.streamUrl == channel.streamUrl else { return item }
                var copy = item
                copy.isStarred = nowStarred
                return copy
            }
            channelsInSelectedGroup = channelsInSelectedGroup.map { item in
                guard item.streamUrl == channel.streamUrl else { return item }
                var copy = item
                copy.isStarred = nowStarred
                return copy
            }
            refreshStarred()
        }
    }

    // MARK: - Settings & Sync

    func updateSettings(_ updated: UserSettings) {
        var normalized = updated
        let trimmedUa = normalized.userAgent.trimmingCharacters(in: .whitespacesAndNewlines)
        normalized.userAgent = trimmedUa.isEmpty ? UserSettings.defaultUserAgent : trimmedUa
        settings = normalized
        repository.saveSettings(normalized)
        playerManager.applySettings(normalized)
    }

    func clearSyncMessages() {
        syncState.error = nil
        syncState.successMessage = nil
    }

    func syncPlaylist(url: String, userAgent: String? = nil) {
        guard !syncState.isSyncing else { return }
        let ua = userAgent ?? settings.userAgent
        let repo = repository

        syncState = SyncState(isSyncing: true, loadedCount: 0, error: nil, successMessage: nil)

        syncTask?.cancel()
        syncTask = Task {
            do {
                let total = try await repo.syncPlaylist(url: url, userAgent: ua) { [weak self] count in
                    Task { @MainActor [weak self] in
                        self?.syncState.loadedCount = count
                    }
                }
                let formatted = NumberFormatter.localizedString(from: NSNumber(value: total), number: .decimal)
                self.settings = repo.loadSettings()
                self.totalChannels = total
                self.syncState = SyncState(
                    isSyncing: false,
                    loadedCount: total,
                    error: nil,
                    successMessage: "Loaded \(formatted) channels"
                )
                self.refreshGroups()
                self.refreshAllChannels(debounceMs: 0)
                self.refreshStarred()
                if self.selectedGroup != nil {
                    self.refreshChannelsInSelectedGroup()
                }
            } catch {
                self.syncState = SyncState(
                    isSyncing: false,
                    loadedCount: 0,
                    error: error.localizedDescription,
                    successMessage: nil
                )
            }
        }
    }

    // MARK: - Async Queries

    private func refreshGroups() {
        groupsTask?.cancel()
        let repo = repository
        let type = contentTypeFilter
        let query = groupQuery
        let regions = selectedRegions
        let only4k = only4kFilter
        let leagues = selectedLeagues

        groupsTask = Task {
            let result = await Task.detached(priority: .userInitiated) {
                repo.queryGroups(
                    contentType: type,
                    onlyStarred: false,
                    query: query,
                    regions: regions,
                    only4k: only4k,
                    leagues: leagues
                )
            }.value
            guard !Task.isCancelled else { return }
            self.groups = result
        }
    }

    private func refreshAllChannels(debounceMs: UInt64, showSpinner: Bool = true) {
        channelsTask?.cancel()
        let repo = repository
        let type = contentTypeFilter
        let query = channelsQuery
        let regions = selectedRegions
        let only4k = only4kFilter
        let leagues = selectedLeagues
        let limit = channelsBrowseLimit

        if showSpinner && allChannels.isEmpty {
            allChannelsLoading = true
        }

        channelsTask = Task {
            if debounceMs > 0 {
                try? await Task.sleep(nanoseconds: debounceMs * 1_000_000)
                guard !Task.isCancelled else { return }
            }
            let page = await Task.detached(priority: .userInitiated) {
                repo.queryAllChannelsPage(
                    contentType: type,
                    query: query,
                    regions: regions,
                    only4k: only4k,
                    leagues: leagues,
                    limit: limit
                )
            }.value
            guard !Task.isCancelled else { return }
            self.allChannels = page.channels
            self.allChannelsHasMore = page.hasMore
            self.allChannelsLoading = false
        }
    }

    private func refreshChannelsInSelectedGroup() {
        groupChannelsTask?.cancel()
        guard let groupName = selectedGroup else {
            channelsInSelectedGroup = []
            channelsInSelectedGroupLoading = false
            return
        }
        let repo = repository
        let query = channelInGroupQuery
        channelsInSelectedGroupLoading = channelsInSelectedGroup.isEmpty

        groupChannelsTask = Task {
            let result = await Task.detached(priority: .userInitiated) {
                repo.queryChannelsInGroup(groupName: groupName, query: query)
            }.value
            guard !Task.isCancelled else { return }
            self.channelsInSelectedGroup = result
            self.channelsInSelectedGroupLoading = false
        }
    }

    private func refreshStarred() {
        starredTask?.cancel()
        let repo = repository
        starredTask = Task {
            let result = await Task.detached(priority: .userInitiated) {
                let sGroupNames = repo.starredGroupNames()
                let sChannelUrls = repo.starredChannelUrls()
                let sGroups = repo.queryGroups(
                    contentType: "ALL",
                    onlyStarred: true,
                    query: "",
                    regions: [],
                    only4k: false,
                    leagues: []
                )
                let sChannels = repo.queryStarredChannels()
                return (sGroupNames, sChannelUrls, sGroups, sChannels)
            }.value
            guard !Task.isCancelled else { return }
            self.starredGroupNames = result.0
            self.starredChannelUrls = result.1
            self.starredGroups = result.2
            self.starredChannels = result.3
        }
    }
}
