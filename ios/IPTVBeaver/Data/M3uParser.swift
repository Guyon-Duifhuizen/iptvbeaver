import Foundation

struct ParsedChannelRecord: Sendable {
    let name: String
    let groupName: String
    let logoUrl: String
    let streamUrl: String
    let tvgId: String
    let contentType: String
}

enum M3uParser {
    private static let attrRegex: NSRegularExpression = {
        try! NSRegularExpression(pattern: #"([a-zA-Z0-9_-]+)\s*=\s*"([^"]*)""#, options: [])
    }()

    /// Streams M3U / m3u_plus text from a local file URL line-by-line so 100k+ playlists use minimal RAM.
    static func parseFile(
        at fileURL: URL,
        batchSize: Int = 2000,
        onBatch: ([ParsedChannelRecord], Int) throws -> Void
    ) throws -> Int {
        let handle = try FileHandle(forReadingFrom: fileURL)
        defer { try? handle.close() }

        var batch: [ParsedChannelRecord] = []
        batch.reserveCapacity(batchSize)
        var total = 0

        var pendingName = ""
        var pendingGroup = "Uncategorized"
        var pendingLogo = ""
        var pendingTvgId = ""

        var buffer = Data()
        let chunkSize = 64 * 1024
        let newline = UInt8(ascii: "\n")

        func processLine(_ rawLine: String) throws {
            let line = rawLine.trimmingCharacters(in: .whitespacesAndNewlines)
            if line.isEmpty { return }

            if line.lowercased().hasPrefix("#extinf") {
                pendingGroup = "Uncategorized"
                pendingLogo = ""
                pendingTvgId = ""

                let commaIndex = findMetadataComma(in: line)
                let metaPart: String
                if let idx = commaIndex {
                    metaPart = String(line[..<idx])
                    let next = line.index(after: idx)
                    pendingName = next < line.endIndex
                        ? String(line[next...]).trimmingCharacters(in: .whitespacesAndNewlines)
                        : ""
                } else {
                    metaPart = line
                    pendingName = ""
                }

                let nsMeta = metaPart as NSString
                let matches = attrRegex.matches(in: metaPart, options: [], range: NSRange(location: 0, length: nsMeta.length))
                for match in matches {
                    guard match.numberOfRanges >= 3 else { continue }
                    let key = nsMeta.substring(with: match.range(at: 1)).lowercased()
                    let value = nsMeta.substring(with: match.range(at: 2)).trimmingCharacters(in: .whitespacesAndNewlines)
                    switch key {
                    case "group-title":
                        if !value.isEmpty { pendingGroup = value }
                    case "tvg-logo":
                        pendingLogo = value
                    case "tvg-id":
                        pendingTvgId = value
                    case "tvg-name":
                        if pendingName.isEmpty && !value.isEmpty { pendingName = value }
                    default:
                        break
                    }
                }
            } else if line.lowercased().hasPrefix("#extgrp:") {
                let grp = String(line.dropFirst(8)).trimmingCharacters(in: .whitespacesAndNewlines)
                if !grp.isEmpty { pendingGroup = grp }
            } else if !line.hasPrefix("#") {
                let url = line
                let fallbackName: String
                if let lastSlash = url.lastIndex(of: "/") {
                    let after = String(url[url.index(after: lastSlash)...])
                    let beforeQuery = after.split(separator: "?").first.map(String.init) ?? ""
                    fallbackName = beforeQuery.isEmpty ? "Channel \(total + 1)" : beforeQuery
                } else {
                    fallbackName = "Channel \(total + 1)"
                }

                let name = pendingName.isEmpty ? fallbackName : pendingName
                let contentType = detectContentType(url: url, groupName: pendingGroup)

                batch.append(
                    ParsedChannelRecord(
                        name: name,
                        groupName: pendingGroup,
                        logoUrl: pendingLogo,
                        streamUrl: url,
                        tvgId: pendingTvgId,
                        contentType: contentType
                    )
                )
                total += 1
                pendingName = ""

                if batch.count >= batchSize {
                    try onBatch(batch, total)
                    batch.removeAll(keepingCapacity: true)
                }
            }
        }

        while true {
            let chunk = try handle.read(upToCount: chunkSize) ?? Data()
            if chunk.isEmpty { break }
            buffer.append(chunk)

            var searchStart = buffer.startIndex
            while let nlIndex = buffer[searchStart...].firstIndex(of: newline) {
                let lineData = buffer[searchStart..<nlIndex]
                if let lineStr = String(data: lineData, encoding: .utf8) ?? String(data: lineData, encoding: .isoLatin1) {
                    try processLine(lineStr)
                }
                searchStart = buffer.index(after: nlIndex)
            }
            if searchStart > buffer.startIndex {
                buffer.removeSubrange(buffer.startIndex..<searchStart)
            }
        }

        if !buffer.isEmpty {
            if let lineStr = String(data: buffer, encoding: .utf8) ?? String(data: buffer, encoding: .isoLatin1) {
                try processLine(lineStr)
            }
        }

        if !batch.isEmpty {
            try onBatch(batch, total)
            batch.removeAll(keepingCapacity: false)
        }

        return total
    }

    private static func findMetadataComma(in line: String) -> String.Index? {
        var inQuotes = false
        var idx = line.startIndex
        while idx < line.endIndex {
            let ch = line[idx]
            if ch == "\"" {
                inQuotes.toggle()
            } else if ch == "," && !inQuotes {
                return idx
            }
            idx = line.index(after: idx)
        }
        return nil
    }

    private static func detectContentType(url: String, groupName: String) -> String {
        let lowerUrl = url.lowercased()
        if lowerUrl.contains("/series/") { return "SERIES" }
        if lowerUrl.contains("/movie/") ||
            lowerUrl.hasSuffix(".mp4") ||
            lowerUrl.hasSuffix(".mkv") ||
            lowerUrl.hasSuffix(".avi") {
            return "MOVIE"
        }
        if lowerUrl.contains("/live/") { return "LIVE" }

        let lowerGroup = groupName.lowercased()
        if lowerGroup.contains("series") || lowerGroup.contains("serien") { return "SERIES" }
        if lowerGroup.contains("vod") || lowerGroup.contains("movie") || lowerGroup.contains("filme") {
            if !lowerGroup.contains("24/7") { return "MOVIE" }
        }
        return "LIVE"
    }
}
