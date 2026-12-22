import Foundation
import SQLite3

private let SQLITE_TRANSIENT = unsafeBitCast(-1, to: sqlite3_destructor_type.self)

struct RawGroupRow: Sendable {
    let name: String
    let channelCount: Int
}

enum SQLiteError: LocalizedError {
    case openFailed(String)
    case prepareFailed(String)
    case executeFailed(String)

    var errorDescription: String? {
        switch self {
        case .openFailed(let msg): return "Database open failed: \(msg)"
        case .prepareFailed(let msg): return "Database query failed: \(msg)"
        case .executeFailed(let msg): return "Database error: \(msg)"
        }
    }
}

/// Thread-safe SQLite3 store mirroring Android's Room schema (`channels`, `starred_groups`, `starred_channels`).
/// Uses WAL mode, indexed columns, and batched transactions so 100k+ channels sync and search smoothly.
final class SQLiteStore {
    private let queue = DispatchQueue(label: "com.iptvbeaver.sqlite", qos: .userInitiated)
    private var db: OpaquePointer?

    init() {
        let fm = FileManager.default
        let appSupport = (try? fm.url(
            for: .applicationSupportDirectory,
            in: .userDomainMask,
            appropriateFor: nil,
            create: true
        )) ?? fm.temporaryDirectory
        let dir = appSupport.appendingPathComponent("IPTVBeaver", isDirectory: true)
        try? fm.createDirectory(at: dir, withIntermediateDirectories: true)
        let dbURL = dir.appendingPathComponent("iptvbeaver.sqlite")

        var handle: OpaquePointer?
        if sqlite3_open_v2(dbURL.path, &handle, SQLITE_OPEN_CREATE | SQLITE_OPEN_READWRITE | SQLITE_OPEN_FULLMUTEX, nil) == SQLITE_OK {
            self.db = handle
            try? setupSchemaSync()
        }
    }

    deinit {
        if let db {
            sqlite3_close(db)
        }
    }

    private func setupSchemaSync() throws {
        try execSync("PRAGMA journal_mode = WAL;")
        try execSync("PRAGMA synchronous = NORMAL;")
        try execSync("PRAGMA temp_store = MEMORY;")

        try execSync("""
            CREATE TABLE IF NOT EXISTS channels (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                groupName TEXT NOT NULL,
                logoUrl TEXT NOT NULL,
                streamUrl TEXT NOT NULL,
                tvgId TEXT NOT NULL,
                contentType TEXT NOT NULL
            );
            CREATE INDEX IF NOT EXISTS idx_channels_groupName ON channels(groupName);
            CREATE INDEX IF NOT EXISTS idx_channels_name ON channels(name);
            CREATE INDEX IF NOT EXISTS idx_channels_contentType ON channels(contentType);
            CREATE INDEX IF NOT EXISTS idx_channels_streamUrl ON channels(streamUrl);

            CREATE TABLE IF NOT EXISTS starred_groups (
                groupName TEXT PRIMARY KEY NOT NULL,
                starredAt INTEGER NOT NULL
            );

            CREATE TABLE IF NOT EXISTS starred_channels (
                streamUrl TEXT PRIMARY KEY NOT NULL,
                name TEXT NOT NULL,
                groupName TEXT NOT NULL,
                logoUrl TEXT NOT NULL,
                starredAt INTEGER NOT NULL
            );
            """)
    }

    private func execSync(_ sql: String) throws {
        guard let db else { throw SQLiteError.openFailed("Database not initialized") }
        var errMsg: UnsafeMutablePointer<CChar>?
        let rc = sqlite3_exec(db, sql, nil, nil, &errMsg)
        if rc != SQLITE_OK {
            let message = errMsg.map { String(cString: $0) } ?? "SQLite code \(rc)"
            if let errMsg { sqlite3_free(errMsg) }
            throw SQLiteError.executeFailed(message)
        }
    }

    private func lastErrorMessage() -> String {
        guard let db, let cStr = sqlite3_errmsg(db) else { return "Unknown SQLite error" }
        return String(cString: cStr)
    }

    // MARK: - Writes

    func clearChannels() throws {
        try queue.sync {
            try execSync("DELETE FROM channels;")
        }
    }

    func insertChannels(_ records: [ParsedChannelRecord]) throws {
        if records.isEmpty { return }
        try queue.sync {
            guard let db else { throw SQLiteError.openFailed("Database not initialized") }
            try execSync("BEGIN IMMEDIATE TRANSACTION;")
            do {
                let sql = "INSERT INTO channels (name, groupName, logoUrl, streamUrl, tvgId, contentType) VALUES (?, ?, ?, ?, ?, ?);"
                var stmt: OpaquePointer?
                guard sqlite3_prepare_v2(db, sql, -1, &stmt, nil) == SQLITE_OK else {
                    throw SQLiteError.prepareFailed(lastErrorMessage())
                }
                defer { sqlite3_finalize(stmt) }

                for rec in records {
                    sqlite3_reset(stmt)
                    sqlite3_clear_bindings(stmt)
                    bindText(stmt, index: 1, value: rec.name)
                    bindText(stmt, index: 2, value: rec.groupName)
                    bindText(stmt, index: 3, value: rec.logoUrl)
                    bindText(stmt, index: 4, value: rec.streamUrl)
                    bindText(stmt, index: 5, value: rec.tvgId)
                    bindText(stmt, index: 6, value: rec.contentType)
                    if sqlite3_step(stmt) != SQLITE_DONE {
                        throw SQLiteError.executeFailed(lastErrorMessage())
                    }
                }
                try execSync("COMMIT;")
            } catch {
                try? execSync("ROLLBACK;")
                throw error
            }
        }
    }

    func toggleStarGroup(_ groupName: String) -> Bool {
        queue.sync {
            guard let db else { return false }
            let exists = existsSync(sql: "SELECT 1 FROM starred_groups WHERE groupName = ? LIMIT 1;", arg: groupName)
            if exists {
                var stmt: OpaquePointer?
                if sqlite3_prepare_v2(db, "DELETE FROM starred_groups WHERE groupName = ?;", -1, &stmt, nil) == SQLITE_OK {
                    bindText(stmt, index: 1, value: groupName)
                    sqlite3_step(stmt)
                    sqlite3_finalize(stmt)
                }
                return false
            } else {
                var stmt: OpaquePointer?
                if sqlite3_prepare_v2(db, "INSERT OR REPLACE INTO starred_groups (groupName, starredAt) VALUES (?, ?);", -1, &stmt, nil) == SQLITE_OK {
                    bindText(stmt, index: 1, value: groupName)
                    sqlite3_bind_int64(stmt, 2, Int64(Date().timeIntervalSince1970 * 1000))
                    sqlite3_step(stmt)
                    sqlite3_finalize(stmt)
                }
                return true
            }
        }
    }

    func toggleStarChannel(_ channel: ChannelItem) -> Bool {
        queue.sync {
            guard let db else { return false }
            let exists = existsSync(sql: "SELECT 1 FROM starred_channels WHERE streamUrl = ? LIMIT 1;", arg: channel.streamUrl)
            if exists {
                var stmt: OpaquePointer?
                if sqlite3_prepare_v2(db, "DELETE FROM starred_channels WHERE streamUrl = ?;", -1, &stmt, nil) == SQLITE_OK {
                    bindText(stmt, index: 1, value: channel.streamUrl)
                    sqlite3_step(stmt)
                    sqlite3_finalize(stmt)
                }
                return false
            } else {
                var stmt: OpaquePointer?
                let sql = "INSERT OR REPLACE INTO starred_channels (streamUrl, name, groupName, logoUrl, starredAt) VALUES (?, ?, ?, ?, ?);"
                if sqlite3_prepare_v2(db, sql, -1, &stmt, nil) == SQLITE_OK {
                    bindText(stmt, index: 1, value: channel.streamUrl)
                    bindText(stmt, index: 2, value: channel.name)
                    bindText(stmt, index: 3, value: channel.groupName)
                    bindText(stmt, index: 4, value: channel.logoUrl)
                    sqlite3_bind_int64(stmt, 5, Int64(Date().timeIntervalSince1970 * 1000))
                    sqlite3_step(stmt)
                    sqlite3_finalize(stmt)
                }
                return true
            }
        }
    }

    // MARK: - Reads

    func totalChannelCount() -> Int {
        queue.sync {
            guard let db else { return 0 }
            var stmt: OpaquePointer?
            guard sqlite3_prepare_v2(db, "SELECT COUNT(*) FROM channels;", -1, &stmt, nil) == SQLITE_OK else {
                return 0
            }
            defer { sqlite3_finalize(stmt) }
            if sqlite3_step(stmt) == SQLITE_ROW {
                return Int(sqlite3_column_int64(stmt, 0))
            }
            return 0
        }
    }

    func fetchRawGroups(contentType: String) -> [RawGroupRow] {
        queue.sync {
            guard let db else { return [] }
            let sql = """
                SELECT groupName, COUNT(*)
                FROM channels
                WHERE (? = 'ALL' OR contentType = ?)
                GROUP BY groupName
                ORDER BY groupName COLLATE NOCASE ASC;
                """
            var stmt: OpaquePointer?
            guard sqlite3_prepare_v2(db, sql, -1, &stmt, nil) == SQLITE_OK else { return [] }
            defer { sqlite3_finalize(stmt) }

            bindText(stmt, index: 1, value: contentType)
            bindText(stmt, index: 2, value: contentType)

            var rows: [RawGroupRow] = []
            while sqlite3_step(stmt) == SQLITE_ROW {
                let name = columnText(stmt, index: 0)
                let count = Int(sqlite3_column_int64(stmt, 1))
                rows.append(RawGroupRow(name: name, channelCount: count))
            }
            return rows
        }
    }

    func fetchStarredGroupNames() -> Set<String> {
        queue.sync {
            guard let db else { return [] }
            var stmt: OpaquePointer?
            guard sqlite3_prepare_v2(db, "SELECT groupName FROM starred_groups ORDER BY starredAt DESC;", -1, &stmt, nil) == SQLITE_OK else {
                return []
            }
            defer { sqlite3_finalize(stmt) }
            var set = Set<String>()
            while sqlite3_step(stmt) == SQLITE_ROW {
                set.insert(columnText(stmt, index: 0))
            }
            return set
        }
    }

    func fetchStarredChannelUrls() -> Set<String> {
        queue.sync {
            guard let db else { return [] }
            var stmt: OpaquePointer?
            guard sqlite3_prepare_v2(db, "SELECT streamUrl FROM starred_channels ORDER BY starredAt DESC;", -1, &stmt, nil) == SQLITE_OK else {
                return []
            }
            defer { sqlite3_finalize(stmt) }
            var set = Set<String>()
            while sqlite3_step(stmt) == SQLITE_ROW {
                set.insert(columnText(stmt, index: 0))
            }
            return set
        }
    }

    func fetchStarredChannels() -> [ChannelItem] {
        queue.sync {
            guard let db else { return [] }
            let sql = """
                SELECT COALESCE(c.id, 0) AS id,
                       sc.name AS name,
                       sc.groupName AS groupName,
                       sc.logoUrl AS logoUrl,
                       sc.streamUrl AS streamUrl,
                       COALESCE(c.tvgId, '') AS tvgId,
                       COALESCE(c.contentType, 'LIVE') AS contentType
                FROM starred_channels sc
                LEFT JOIN channels c ON c.streamUrl = sc.streamUrl
                GROUP BY sc.streamUrl
                ORDER BY sc.starredAt DESC;
                """
            var stmt: OpaquePointer?
            guard sqlite3_prepare_v2(db, sql, -1, &stmt, nil) == SQLITE_OK else { return [] }
            defer { sqlite3_finalize(stmt) }

            var items: [ChannelItem] = []
            while sqlite3_step(stmt) == SQLITE_ROW {
                items.append(readChannelRow(stmt, isStarred: true))
            }
            return items
        }
    }

    func fetchRawChannelsInGroup(_ groupName: String) -> [ChannelItem] {
        queue.sync {
            guard let db else { return [] }
            let sql = """
                SELECT id, name, groupName, logoUrl, streamUrl, tvgId, contentType
                FROM channels
                WHERE groupName = ?
                ORDER BY id ASC
                LIMIT 10000;
                """
            var stmt: OpaquePointer?
            guard sqlite3_prepare_v2(db, sql, -1, &stmt, nil) == SQLITE_OK else { return [] }
            defer { sqlite3_finalize(stmt) }

            bindText(stmt, index: 1, value: groupName)

            var items: [ChannelItem] = []
            while sqlite3_step(stmt) == SQLITE_ROW {
                items.append(readChannelRow(stmt, isStarred: false))
            }
            return items
        }
    }

    func searchRawChannelsByAnchors(
        contentType: String,
        matchAll: Bool,
        anchors: [String],
        regions: Set<RegionTag>,
        only4k: Bool,
        leagues: Set<FootballLeague>,
        limit: Int = 1500
    ) -> [ChannelItem] {
        queue.sync {
            guard let db else { return [] }
            var clauses: [String] = []
            var bindings: [String] = []

            if contentType != "ALL" {
                clauses.append("contentType = ?")
                bindings.append(contentType)
            }

            let nonEmptyAnchors = anchors.filter { !$0.isEmpty }.prefix(4)
            if !nonEmptyAnchors.isEmpty {
                let anchorParts = nonEmptyAnchors.map { anchor -> String in
                    let pattern = "%\(anchor)%"
                    bindings.append(pattern)
                    bindings.append(pattern)
                    return "(name LIKE ? OR groupName LIKE ?)"
                }
                let joiner = matchAll ? " AND " : " OR "
                clauses.append("(\(anchorParts.joined(separator: joiner)))")
            }

            if let regionSql = buildRegionSqlClause(regions: regions) {
                clauses.append("(\(regionSql))")
            }
            if only4k {
                clauses.append("(\(Self.only4kSqlClause))")
            }
            if let leagueSql = buildLeagueSqlClause(leagues: leagues) {
                clauses.append("(\(leagueSql))")
            }

            let whereSql = clauses.isEmpty ? "" : "WHERE " + clauses.joined(separator: " AND ")
            let sql = """
                SELECT id, name, groupName, logoUrl, streamUrl, tvgId, contentType
                FROM channels
                \(whereSql)
                ORDER BY name COLLATE NOCASE ASC
                LIMIT \(limit);
                """

            var stmt: OpaquePointer?
            guard sqlite3_prepare_v2(db, sql, -1, &stmt, nil) == SQLITE_OK else { return [] }
            defer { sqlite3_finalize(stmt) }

            for (idx, val) in bindings.enumerated() {
                bindText(stmt, index: Int32(idx + 1), value: val)
            }

            var items: [ChannelItem] = []
            while sqlite3_step(stmt) == SQLITE_ROW {
                items.append(readChannelRow(stmt, isStarred: false))
            }
            return items
        }
    }

    func fetchRawAllChannels(
        contentType: String,
        query: String,
        regions: Set<RegionTag>,
        only4k: Bool,
        leagues: Set<FootballLeague>,
        limit: Int
    ) -> [ChannelItem] {
        queue.sync {
            guard let db else { return [] }
            var clauses: [String] = []
            var bindings: [String] = []

            if contentType != "ALL" {
                clauses.append("contentType = ?")
                bindings.append(contentType)
            }
            if !query.isEmpty {
                let pattern = "%\(query)%"
                clauses.append("(name LIKE ? OR groupName LIKE ?)")
                bindings.append(pattern)
                bindings.append(pattern)
            }
            if let regionSql = buildRegionSqlClause(regions: regions) {
                clauses.append("(\(regionSql))")
            }
            if only4k {
                clauses.append("(\(Self.only4kSqlClause))")
            }
            if let leagueSql = buildLeagueSqlClause(leagues: leagues) {
                clauses.append("(\(leagueSql))")
            }

            let whereSql = clauses.isEmpty ? "" : "WHERE " + clauses.joined(separator: " AND ")
            let sql = """
                SELECT id, name, groupName, logoUrl, streamUrl, tvgId, contentType
                FROM channels
                \(whereSql)
                ORDER BY id ASC
                LIMIT \(limit);
                """

            var stmt: OpaquePointer?
            guard sqlite3_prepare_v2(db, sql, -1, &stmt, nil) == SQLITE_OK else { return [] }
            defer { sqlite3_finalize(stmt) }

            for (idx, val) in bindings.enumerated() {
                bindText(stmt, index: Int32(idx + 1), value: val)
            }

            var items: [ChannelItem] = []
            while sqlite3_step(stmt) == SQLITE_ROW {
                items.append(readChannelRow(stmt, isStarred: false))
            }
            return items
        }
    }

    // MARK: - Helpers

    private func existsSync(sql: String, arg: String) -> Bool {
        guard let db else { return false }
        var stmt: OpaquePointer?
        guard sqlite3_prepare_v2(db, sql, -1, &stmt, nil) == SQLITE_OK else { return false }
        defer { sqlite3_finalize(stmt) }
        bindText(stmt, index: 1, value: arg)
        return sqlite3_step(stmt) == SQLITE_ROW
    }

    private func bindText(_ stmt: OpaquePointer?, index: Int32, value: String) {
        sqlite3_bind_text(stmt, index, value, -1, SQLITE_TRANSIENT)
    }

    private func columnText(_ stmt: OpaquePointer?, index: Int32) -> String {
        guard let ptr = sqlite3_column_text(stmt, index) else { return "" }
        return String(cString: ptr)
    }

    private func readChannelRow(_ stmt: OpaquePointer?, isStarred: Bool) -> ChannelItem {
        ChannelItem(
            id: sqlite3_column_int64(stmt, 0),
            name: columnText(stmt, index: 1),
            groupName: columnText(stmt, index: 2),
            logoUrl: columnText(stmt, index: 3),
            streamUrl: columnText(stmt, index: 4),
            tvgId: columnText(stmt, index: 5),
            contentType: columnText(stmt, index: 6),
            isStarred: isStarred
        )
    }

    private static let only4kSqlClause = """
        name LIKE '%4K%' OR name LIKE '%UHD%' OR name LIKE '%3840%' OR name LIKE '%2160%' OR name LIKE '%HDR%'
        OR name LIKE '%ᵁᴴᴰ%' OR name LIKE '%³⁸⁴⁰%' OR name LIKE '%⁴ᴷ%' OR name LIKE '%⁴ᵏ%' OR name LIKE '%ᴜʜᴅ%'
        OR (name LIKE '%TNT%' AND name LIKE '%ULTIMATE%')
        OR groupName LIKE '4K|%' OR groupName LIKE '%UHD%' OR groupName LIKE '%3840%' OR groupName LIKE '%2160%'
        OR groupName LIKE '%ᵁᴴᴰ%' OR groupName LIKE '%³⁸⁴⁰%' OR groupName LIKE '%⁴ᴷ%' OR groupName LIKE '%ᴜʜᴅ%'
        """

    private func buildRegionSqlClause(regions: Set<RegionTag>) -> String? {
        if regions.isEmpty { return nil }
        var parts: [String] = []
        if regions.contains(.nl) {
            parts.append("""
                (groupName LIKE 'NL|%' OR groupName LIKE 'NL:%' OR groupName LIKE 'NL %' OR groupName LIKE 'NL-%' OR groupName LIKE 'NL_%'
                OR groupName LIKE '%|NL|%' OR groupName LIKE '%|NL:%' OR groupName LIKE '%|NL %' OR groupName LIKE '%| NL%' OR groupName LIKE '%[NL]%' OR groupName LIKE '%(NL)%'
                OR groupName LIKE '%NETHERLAND%' OR groupName LIKE '%NEDERLAND%' OR groupName LIKE '%HOLLAND%' OR groupName LIKE '%DUTCH%'
                OR name LIKE 'NL|%' OR name LIKE 'NL:%' OR name LIKE 'NL %' OR name LIKE 'NL-%' OR name LIKE '%[NL]%' OR name LIKE '%(NL)%' OR name LIKE '%|NL%'
                OR name LIKE '%NETHERLAND%' OR name LIKE '%NEDERLAND%' OR name LIKE '%HOLLAND%' OR name LIKE '%DUTCH%')
                """)
        }
        if regions.contains(.uk) {
            parts.append("""
                (groupName LIKE 'UK|%' OR groupName LIKE 'UK:%' OR groupName LIKE 'UK %' OR groupName LIKE 'UK-%' OR groupName LIKE 'UK_%'
                OR groupName LIKE 'GB|%' OR groupName LIKE 'GB:%' OR groupName LIKE 'GB %' OR groupName LIKE 'GB-%' OR groupName LIKE 'GB_%'
                OR groupName LIKE '%|UK|%' OR groupName LIKE '%|UK:%' OR groupName LIKE '%|UK %' OR groupName LIKE '%| UK%' OR groupName LIKE '%[UK]%' OR groupName LIKE '%(UK)%'
                OR groupName LIKE '%|GB|%' OR groupName LIKE '%|GB:%' OR groupName LIKE '%|GB %' OR groupName LIKE '%| GB%' OR groupName LIKE '%[GB]%' OR groupName LIKE '%(GB)%'
                OR groupName LIKE '%UNITED KINGDOM%' OR groupName LIKE '%BRITISH%'
                OR name LIKE 'UK|%' OR name LIKE 'UK:%' OR name LIKE 'UK %' OR name LIKE 'UK-%' OR name LIKE 'GB|%' OR name LIKE 'GB:%' OR name LIKE 'GB %' OR name LIKE 'GB-%'
                OR name LIKE '%[UK]%' OR name LIKE '%(UK)%' OR name LIKE '%|UK%' OR name LIKE '%[GB]%' OR name LIKE '%(GB)%' OR name LIKE '%|GB%'
                OR name LIKE '%UNITED KINGDOM%' OR name LIKE '%BRITISH%')
                """)
        }
        if regions.contains(.de) {
            parts.append("""
                (groupName LIKE 'DE|%' OR groupName LIKE 'DE:%' OR groupName LIKE 'DE %' OR groupName LIKE 'DE-%' OR groupName LIKE 'DE_%'
                OR groupName LIKE '%|DE|%' OR groupName LIKE '%|DE:%' OR groupName LIKE '%|DE %' OR groupName LIKE '%| DE%' OR groupName LIKE '%[DE]%' OR groupName LIKE '%(DE)%'
                OR groupName LIKE '%GERMAN%' OR groupName LIKE '%DEUTSCH%'
                OR name LIKE 'DE|%' OR name LIKE 'DE:%' OR name LIKE 'DE %' OR name LIKE 'DE-%' OR name LIKE '%[DE]%' OR name LIKE '%(DE)%' OR name LIKE '%|DE%'
                OR name LIKE '%GERMAN%' OR name LIKE '%DEUTSCH%')
                """)
        }
        if regions.contains(.es) {
            parts.append("""
                (groupName LIKE 'ES|%' OR groupName LIKE 'ES:%' OR groupName LIKE 'ES %' OR groupName LIKE 'ES-%' OR groupName LIKE 'ES_%'
                OR groupName LIKE '%|ES|%' OR groupName LIKE '%|ES:%' OR groupName LIKE '%|ES %' OR groupName LIKE '%| ES%' OR groupName LIKE '%[ES]%' OR groupName LIKE '%(ES)%'
                OR groupName LIKE '%SPAIN%' OR groupName LIKE '%SPANISH%' OR groupName LIKE '%ESPANA%' OR groupName LIKE '%ESPAÑA%' OR groupName LIKE '%España%' OR groupName LIKE '%españa%'
                OR name LIKE 'ES|%' OR name LIKE 'ES:%' OR name LIKE 'ES %' OR name LIKE 'ES-%' OR name LIKE '%[ES]%' OR name LIKE '%(ES)%' OR name LIKE '%|ES%'
                OR name LIKE '%SPAIN%' OR name LIKE '%SPANISH%' OR name LIKE '%ESPANA%' OR name LIKE '%ESPAÑA%' OR name LIKE '%España%' OR name LIKE '%españa%')
                """)
        }
        if regions.contains(.pt) {
            parts.append("""
                (groupName LIKE 'PT|%' OR groupName LIKE 'PT:%' OR groupName LIKE 'PT %' OR groupName LIKE 'PT-%' OR groupName LIKE 'PT_%'
                OR groupName LIKE '%|PT|%' OR groupName LIKE '%|PT:%' OR groupName LIKE '%|PT %' OR groupName LIKE '%| PT%' OR groupName LIKE '%[PT]%' OR groupName LIKE '%(PT)%'
                OR groupName LIKE '%PORTUG%'
                OR name LIKE 'PT|%' OR name LIKE 'PT:%' OR name LIKE 'PT %' OR name LIKE 'PT-%' OR name LIKE '%[PT]%' OR name LIKE '%(PT)%' OR name LIKE '%|PT%'
                OR name LIKE '%PORTUG%')
                """)
        }
        return parts.isEmpty ? nil : parts.joined(separator: " OR ")
    }

    private func buildLeagueSqlClause(leagues: Set<FootballLeague>) -> String? {
        if leagues.isEmpty { return nil }
        var parts: [String] = []
        if leagues.contains(.premierLeague) {
            parts.append("""
                (name LIKE '%PREMIER%' OR name LIKE '%EPL%' OR name LIKE '%SKY SPORT%' OR name LIKE '%TNT%'
                OR name LIKE '%BT SPORT%' OR name LIKE '%V SPORT%' OR name LIKE '%VIAPLAY%' OR name LIKE '%OPTUS%' OR name LIKE '%PEACOCK%'
                OR groupName LIKE '%PREMIER%' OR groupName LIKE '%EPL%' OR groupName LIKE '%NOW TV SPORT%'
                OR groupName LIKE '%TNT%' OR groupName LIKE '%VIAPLAY%')
                """)
        }
        if leagues.contains(.bundesliga) {
            parts.append("""
                (name LIKE '%BUNDESLIGA%' OR name LIKE '%SKY SPORT%' OR name LIKE '%DAZN%' OR name LIKE '%BLUE SPORT%'
                OR name LIKE '%V SPORT%' OR name LIKE '%VIAPLAY%' OR name LIKE '%ELEVEN%' OR name LIKE '%PROSIEBEN%' OR name LIKE '%RTL UHD%'
                OR groupName LIKE '%BUNDESLIGA%' OR groupName LIKE '%BLUE SPORT%' OR groupName LIKE '%DAZN%' OR groupName LIKE '%VIAPLAY%')
                """)
        }
        if leagues.contains(.eredivisie) {
            parts.append("""
                (name LIKE '%EREDIVISIE%' OR name LIKE '%ESPN%' OR name LIKE '%ZIGGO%' OR name LIKE '%NPO 1%'
                OR groupName LIKE '%EREDIVISIE%' OR groupName LIKE 'NL| SPORT%' OR groupName LIKE 'NL| TELE2%'
                OR groupName LIKE 'NL| CANAL+%' OR groupName LIKE 'NL| ESPN%' OR groupName LIKE 'NL| ZIGGO%')
                """)
        }
        if leagues.contains(.laLiga) {
            parts.append("""
                (name LIKE '%LALIGA%' OR name LIKE '%LA LIGA%' OR name LIKE '%MOVISTAR%' OR name LIKE '%DAZN%'
                OR name LIKE '%ZIGGO%' OR name LIKE '%ELEVEN%' OR name LIKE '%PREMIER SPORT%' OR name LIKE '%BEIN%'
                OR groupName LIKE '%LALIGA%' OR groupName LIKE '%LA LIGA%' OR groupName LIKE 'ES|%')
                """)
        }
        return parts.isEmpty ? nil : parts.joined(separator: " OR ")
    }
}
