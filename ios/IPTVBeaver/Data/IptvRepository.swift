import Foundation

enum PlaylistSyncError: LocalizedError {
    case emptyUrl
    case invalidUrl
    case httpError(Int)
    case noChannelsFound

    var errorDescription: String? {
        switch self {
        case .emptyUrl:
            return "Playlist URL cannot be empty"
        case .invalidUrl:
            return "Please enter a valid http:// or https:// playlist URL"
        case .httpError(let code):
            return "Server returned HTTP \(code)"
        case .noChannelsFound:
            return "No channels found. Check that your URL and account are active."
        }
    }
}

final class IptvRepository {
    let db: SQLiteStore
    let preferences: PreferencesStore

    private let urlSession: URLSession = {
        let config = URLSessionConfiguration.default
        config.timeoutIntervalForRequest = 45
        config.timeoutIntervalForResource = 240
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        return URLSession(configuration: config)
    }()

    init(db: SQLiteStore = SQLiteStore(), preferences: PreferencesStore = PreferencesStore()) {
        self.db = db
        self.preferences = preferences
    }

    func loadSettings() -> UserSettings {
        preferences.load()
    }

    func saveSettings(_ settings: UserSettings) {
        preferences.save(settings)
    }

    func totalChannelCount() -> Int {
        db.totalChannelCount()
    }

    func starredGroupNames() -> Set<String> {
        db.fetchStarredGroupNames()
    }

    func starredChannelUrls() -> Set<String> {
        db.fetchStarredChannelUrls()
    }

    func toggleStarGroup(_ groupName: String) -> Bool {
        db.toggleStarGroup(groupName)
    }

    func toggleStarChannel(_ channel: ChannelItem) -> Bool {
        db.toggleStarChannel(channel)
    }

    func queryGroups(
        contentType: String,
        onlyStarred: Bool,
        query: String,
        regions: Set<RegionTag>,
        only4k: Bool,
        leagues: Set<FootballLeague>
    ) -> [GroupSummary] {
        let rawGroups = db.fetchRawGroups(contentType: contentType)
        let starredSet = db.fetchStarredGroupNames()
        let trimmedQuery = query.trimmingCharacters(in: .whitespacesAndNewlines)

        let candidates: [GroupSummary] = rawGroups.compactMap { row in
            let starred = starredSet.contains(row.name)
            if onlyStarred && !starred { return nil }
            if !RegionFilter.matchesGroup(row.name, selectedRegions: regions) { return nil }
            if !QuickFilter.matchesGroup(row.name, only4k: only4k, selectedLeagues: leagues) { return nil }
            return GroupSummary(name: row.name, channelCount: row.channelCount, isStarred: starred)
        }

        if trimmedQuery.isEmpty {
            if only4k || !leagues.isEmpty {
                return candidates.sorted { lhs, rhs in
                    let lp = QuickFilter.groupPriority(lhs.name)
                    let rp = QuickFilter.groupPriority(rhs.name)
                    if lp != rp { return lp > rp }
                    return lhs.name.localizedCaseInsensitiveCompare(rhs.name) == .orderedAscending
                }
            }
            return candidates
        }

        return candidates.compactMap { group -> (GroupSummary, Int)? in
            guard let score = FuzzyMatcher.score(query: trimmedQuery, candidate: group.name) else { return nil }
            return (group, score)
        }
        .sorted { lhs, rhs in
            if lhs.1 != rhs.1 { return lhs.1 > rhs.1 }
            return lhs.0.name.localizedCaseInsensitiveCompare(rhs.0.name) == .orderedAscending
        }
        .map(\.0)
    }

    func queryChannelsInGroup(groupName: String, query: String) -> [ChannelItem] {
        let raw = db.fetchRawChannelsInGroup(groupName)
        let starredSet = db.fetchStarredChannelUrls()
        let trimmedQuery = query.trimmingCharacters(in: .whitespacesAndNewlines)

        let hydrated = raw.map { ch -> ChannelItem in
            var copy = ch
            copy.isStarred = starredSet.contains(ch.streamUrl)
            return copy
        }

        if trimmedQuery.isEmpty {
            return hydrated
        }

        return hydrated.compactMap { ch -> (ChannelItem, Int)? in
            guard let score = FuzzyMatcher.score(query: trimmedQuery, candidate: ch.name) else { return nil }
            return (ch, score)
        }
        .sorted { lhs, rhs in
            if lhs.1 != rhs.1 { return lhs.1 > rhs.1 }
            return lhs.0.id < rhs.0.id
        }
        .map(\.0)
    }

    func queryStarredChannels() -> [ChannelItem] {
        db.fetchStarredChannels()
    }

    func queryAllChannelsPage(
        contentType: String,
        query: String,
        regions: Set<RegionTag>,
        only4k: Bool,
        leagues: Set<FootballLeague>,
        limit: Int
    ) -> AllChannelsPage {
        let trimmedQuery = query.trimmingCharacters(in: .whitespacesAndNewlines)
        if FuzzyMatcher.normalizeForSearch(trimmedQuery).count >= 2 {
            let results = searchChannelsGlobal(
                contentType: contentType,
                query: trimmedQuery,
                regions: regions,
                only4k: only4k,
                leagues: leagues
            )
            return AllChannelsPage(channels: results, hasMore: false)
        }

        let hasQuickFilter = only4k || !leagues.isEmpty
        let fetchLimit: Int
        if hasQuickFilter {
            fetchLimit = max(limit + 400, 1_500)
        } else if !regions.isEmpty {
            fetchLimit = limit + 150
        } else {
            fetchLimit = limit
        }

        let rows = db.fetchRawAllChannels(
            contentType: contentType,
            query: trimmedQuery,
            regions: regions,
            only4k: only4k,
            leagues: leagues,
            limit: fetchLimit
        )
        let starredSet = db.fetchStarredChannelUrls()

        var matched = rows.compactMap { row -> ChannelItem? in
            guard RegionFilter.matchesChannel(channelName: row.name, groupName: row.groupName, selectedRegions: regions) else {
                return nil
            }
            guard QuickFilter.matchesChannel(channelName: row.name, groupName: row.groupName, only4k: only4k, selectedLeagues: leagues) else {
                return nil
            }
            var copy = row
            copy.isStarred = starredSet.contains(row.streamUrl)
            return copy
        }

        if hasQuickFilter {
            matched.sort { lhs, rhs in
                let lp = QuickFilter.channelQualityPriority(channelName: lhs.name, groupName: lhs.groupName)
                let rp = QuickFilter.channelQualityPriority(channelName: rhs.name, groupName: rhs.groupName)
                if lp != rp { return lp > rp }
                return lhs.id < rhs.id
            }
        }

        let page = Array(matched.prefix(limit))
        let hasMore = rows.count >= fetchLimit || matched.count > limit
        return AllChannelsPage(channels: page, hasMore: hasMore)
    }

    private func searchChannelsGlobal(
        contentType: String,
        query: String,
        regions: Set<RegionTag>,
        only4k: Bool,
        leagues: Set<FootballLeague>
    ) -> [ChannelItem] {
        let primaryAnchors = FuzzyMatcher.buildSqlAnchors(query)
        if primaryAnchors.isEmpty { return [] }

        var candidates = db.searchRawChannelsByAnchors(
            contentType: contentType,
            matchAll: true,
            anchors: primaryAnchors,
            regions: regions,
            only4k: only4k,
            leagues: leagues
        )

        if candidates.count < 40 {
            let fallbackAnchors = FuzzyMatcher.buildFallbackSqlAnchors(query)
            if !fallbackAnchors.isEmpty {
                let fallbackRows = db.searchRawChannelsByAnchors(
                    contentType: contentType,
                    matchAll: false,
                    anchors: fallbackAnchors,
                    regions: regions,
                    only4k: only4k,
                    leagues: leagues
                )
                var seen = Set(candidates.map(\.uniqueKey))
                for item in fallbackRows where seen.insert(item.uniqueKey).inserted {
                    candidates.append(item)
                }
            }
        }

        let starredSet = db.fetchStarredChannelUrls()
        return candidates.compactMap { ch -> (ChannelItem, Int)? in
            guard RegionFilter.matchesChannel(channelName: ch.name, groupName: ch.groupName, selectedRegions: regions) else {
                return nil
            }
            guard QuickFilter.matchesChannel(channelName: ch.name, groupName: ch.groupName, only4k: only4k, selectedLeagues: leagues) else {
                return nil
            }
            guard let score = FuzzyMatcher.scoreChannel(query: query, channelName: ch.name, groupName: ch.groupName) else {
                return nil
            }
            var copy = ch
            copy.isStarred = starredSet.contains(ch.streamUrl)
            return (copy, score)
        }
        .sorted { lhs, rhs in
            if lhs.1 != rhs.1 { return lhs.1 > rhs.1 }
            let lq = QuickFilter.channelQualityPriority(channelName: lhs.0.name, groupName: lhs.0.groupName)
            let rq = QuickFilter.channelQualityPriority(channelName: rhs.0.name, groupName: rhs.0.groupName)
            if lq != rq { return lq > rq }
            return lhs.0.name.localizedCaseInsensitiveCompare(rhs.0.name) == .orderedAscending
        }
        .prefix(250)
        .map(\.0)
    }

    // MARK: - Playlist Sync

    func syncPlaylist(
        url: String,
        userAgent: String,
        onProgress: @escaping @Sendable (Int) -> Void
    ) async throws -> Int {
        let cleanUrl = url.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleanUrl.isEmpty else { throw PlaylistSyncError.emptyUrl }
        guard URL(string: cleanUrl) != nil else { throw PlaylistSyncError.invalidUrl }
        let ua = userAgent.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            ? UserSettings.defaultUserAgent
            : userAgent.trimmingCharacters(in: .whitespacesAndNewlines)

        let total: Int
        if let creds = XtreamCredentials.fromUrl(cleanUrl) {
            do {
                total = try await syncViaXtreamApi(creds: creds, userAgent: ua, onProgress: onProgress)
            } catch let xtreamError {
                do {
                    total = try await syncViaM3u(url: cleanUrl, userAgent: ua, onProgress: onProgress)
                } catch {
                    throw xtreamError
                }
            }
        } else {
            total = try await syncViaM3u(url: cleanUrl, userAgent: ua, onProgress: onProgress)
        }

        if total == 0 {
            throw PlaylistSyncError.noChannelsFound
        }

        var updated = preferences.load()
        updated.playlistUrl = cleanUrl
        updated.userAgent = ua
        updated.lastSyncedAt = Int64(Date().timeIntervalSince1970 * 1000)
        preferences.save(updated)

        return total
    }

    private func syncViaXtreamApi(
        creds: XtreamCredentials,
        userAgent: String,
        onProgress: @escaping @Sendable (Int) -> Void
    ) async throws -> Int {
        let liveCatData = try await fetchData(urlString: creds.apiUrl(action: "get_live_categories"), userAgent: userAgent, accept: "application/json, */*")
        let liveCategories = XtreamParser.parseCategories(data: liveCatData)

        let liveStreamsData = try await fetchData(urlString: creds.apiUrl(action: "get_live_streams"), userAgent: userAgent, accept: "application/json, */*")

        try db.clearChannels()

        var total = try XtreamParser.parseStreams(
            data: liveStreamsData,
            categories: liveCategories,
            creds: creds,
            isVod: false,
            startingCount: 0
        ) { batch, count in
            try db.insertChannels(batch)
            onProgress(count)
        }

        // Optional VOD (Movies) — keep live channels even if VOD fails
        do {
            let vodCatData = try await fetchData(urlString: creds.apiUrl(action: "get_vod_categories"), userAgent: userAgent, accept: "application/json, */*")
            let vodCategories = XtreamParser.parseCategories(data: vodCatData)
            let vodStreamsData = try await fetchData(urlString: creds.apiUrl(action: "get_vod_streams"), userAgent: userAgent, accept: "application/json, */*")
            total = try XtreamParser.parseStreams(
                data: vodStreamsData,
                categories: vodCategories,
                creds: creds,
                isVod: true,
                startingCount: total
            ) { batch, count in
                try db.insertChannels(batch)
                onProgress(count)
            }
        } catch {
            // Ignore VOD failures so live channels remain intact
        }

        return total
    }

    private func syncViaM3u(
        url: String,
        userAgent: String,
        onProgress: @escaping @Sendable (Int) -> Void
    ) async throws -> Int {
        guard let requestUrl = URL(string: url) else { throw PlaylistSyncError.invalidUrl }
        var request = URLRequest(url: requestUrl)
        request.setValue(userAgent, forHTTPHeaderField: "User-Agent")
        request.setValue("*/*", forHTTPHeaderField: "Accept")

        let (tempFileURL, response) = try await urlSession.download(for: request)
        defer { try? FileManager.default.removeItem(at: tempFileURL) }

        if let http = response as? HTTPURLResponse, !(200...299).contains(http.statusCode) {
            throw PlaylistSyncError.httpError(http.statusCode)
        }

        try db.clearChannels()
        return try M3uParser.parseFile(at: tempFileURL) { batch, totalSoFar in
            try db.insertChannels(batch)
            onProgress(totalSoFar)
        }
    }

    private func fetchData(urlString: String, userAgent: String, accept: String) async throws -> Data {
        guard let url = URL(string: urlString) else { throw PlaylistSyncError.invalidUrl }
        var request = URLRequest(url: url)
        request.setValue(userAgent, forHTTPHeaderField: "User-Agent")
        request.setValue(accept, forHTTPHeaderField: "Accept")

        let (data, response) = try await urlSession.data(for: request)
        if let http = response as? HTTPURLResponse, !(200...299).contains(http.statusCode) {
            throw PlaylistSyncError.httpError(http.statusCode)
        }
        return data
    }
}
