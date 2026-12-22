import Foundation

struct XtreamCredentials: Sendable {
    let baseUrl: String
    let username: String
    let password: String
    let output: String

    func apiUrl(action: String? = nil) -> String {
        let encodedUser = username.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? username
        let encodedPass = password.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? password
        let base = "\(baseUrl)/player_api.php?username=\(encodedUser)&password=\(encodedPass)"
        if let action, !action.isEmpty {
            return "\(base)&action=\(action)"
        }
        return base
    }

    func liveStreamUrl(streamId: String) -> String {
        "\(baseUrl)/live/\(username)/\(password)/\(streamId).\(output)"
    }

    func vodStreamUrl(streamId: String, extension ext: String) -> String {
        let cleanExt = ext.trimmingCharacters(in: CharacterSet(charactersIn: ".")).trimmingCharacters(in: .whitespacesAndNewlines)
        let finalExt = cleanExt.isEmpty ? "mp4" : cleanExt
        return "\(baseUrl)/movie/\(username)/\(password)/\(streamId).\(finalExt)"
    }

    static func fromUrl(_ rawUrl: String) -> XtreamCredentials? {
        let trimmed = rawUrl.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let components = URLComponents(string: trimmed),
              let scheme = components.scheme?.lowercased(),
              scheme == "http" || scheme == "https",
              let host = components.host, !host.isEmpty else {
            return nil
        }

        let path = components.path.lowercased()
        guard path.hasSuffix("/get.php") || path.hasSuffix("/player_api.php") else {
            return nil
        }

        let queryItems = components.queryItems ?? []
        guard let user = queryItems.first(where: { $0.name.lowercased() == "username" })?.value?.trimmingCharacters(in: .whitespacesAndNewlines),
              let pass = queryItems.first(where: { $0.name.lowercased() == "password" })?.value?.trimmingCharacters(in: .whitespacesAndNewlines),
              !user.isEmpty, !pass.isEmpty else {
            return nil
        }

        let portSuffix: String
        if let port = components.port {
            let isDefault = (scheme == "http" && port == 80) || (scheme == "https" && port == 443)
            portSuffix = isDefault ? "" : ":\(port)"
        } else {
            portSuffix = ""
        }
        let baseUrl = "\(scheme)://\(host)\(portSuffix)"

        let rawOutput = queryItems.first(where: { $0.name.lowercased() == "output" })?.value?.lowercased().trimmingCharacters(in: .whitespacesAndNewlines)
        let output = (rawOutput == "m3u8" || rawOutput == "hls") ? "m3u8" : "ts"

        return XtreamCredentials(
            baseUrl: baseUrl,
            username: user,
            password: pass,
            output: output
        )
    }
}

enum XtreamParser {
    static func parseCategories(data: Data) -> [String: String] {
        guard let json = try? JSONSerialization.jsonObject(with: data, options: []),
              let list = json as? [[String: Any]] else {
            return [:]
        }
        var map: [String: String] = [:]
        map.reserveCapacity(list.count)
        for item in list {
            let id = stringValue(item["category_id"])
            let name = stringValue(item["category_name"])
            if !id.isEmpty && !name.isEmpty {
                map[id] = name
            }
        }
        return map
    }

    static func parseStreams(
        data: Data,
        categories: [String: String],
        creds: XtreamCredentials,
        isVod: Bool,
        startingCount: Int,
        batchSize: Int = 2000,
        onBatch: ([ParsedChannelRecord], Int) throws -> Void
    ) throws -> Int {
        guard let json = try? JSONSerialization.jsonObject(with: data, options: []),
              let list = json as? [[String: Any]] else {
            return startingCount
        }

        var batch: [ParsedChannelRecord] = []
        batch.reserveCapacity(batchSize)
        var total = startingCount

        for item in list {
            let streamId = stringValue(item["stream_id"])
            if streamId.isEmpty { continue }

            let name = stringValue(item["name"])
            let logo = stringValue(item["stream_icon"])
            let categoryId = stringValue(item["category_id"])
            let tvgId = stringValue(item["epg_channel_id"])
            let containerExt = stringValue(item["container_extension"])

            let groupName = categories[categoryId] ?? (isVod ? "Movies" : "Live TV")
            let streamUrl = isVod
                ? creds.vodStreamUrl(streamId: streamId, extension: containerExt)
                : creds.liveStreamUrl(streamId: streamId)

            batch.append(
                ParsedChannelRecord(
                    name: name.isEmpty ? "Channel \(streamId)" : name,
                    groupName: groupName,
                    logoUrl: logo,
                    streamUrl: streamUrl,
                    tvgId: tvgId,
                    contentType: isVod ? "MOVIE" : "LIVE"
                )
            )
            total += 1

            if batch.count >= batchSize {
                try onBatch(batch, total)
                batch.removeAll(keepingCapacity: true)
            }
        }

        if !batch.isEmpty {
            try onBatch(batch, total)
        }

        return total
    }

    private static func stringValue(_ any: Any?) -> String {
        guard let any else { return "" }
        if let str = any as? String {
            return str.trimmingCharacters(in: .whitespacesAndNewlines)
        }
        if let num = any as? NSNumber {
            return num.stringValue.trimmingCharacters(in: .whitespacesAndNewlines)
        }
        return ""
    }
}
