import Foundation

enum StreamUrlHelper {
    /// Converts MPEG-TS (.ts) IPTV links to HLS (.m3u8) for AVPlayer, AirPlay, and Picture-in-Picture.
    static func toHlsIfPossible(_ originalUrl: String) -> String {
        let trimmed = originalUrl.trimmingCharacters(in: .whitespacesAndNewlines)
        let lower = trimmed.lowercased()

        if lower.hasSuffix(".mp4") || lower.contains(".mp4?") ||
            lower.hasSuffix(".mkv") || lower.contains(".mkv?") ||
            lower.hasSuffix(".m3u8") || lower.contains(".m3u8?") {
            return trimmed
        }

        if lower.hasSuffix(".ts") {
            return String(trimmed.dropLast(3)) + ".m3u8"
        }
        if let range = trimmed.range(of: ".ts?", options: .caseInsensitive) {
            return trimmed.replacingCharacters(in: range, with: ".m3u8?")
        }
        if let range = trimmed.range(of: "output=ts", options: .caseInsensitive) {
            return trimmed.replacingCharacters(in: range, with: "output=m3u8")
        }
        return trimmed
    }

    /// Toggles a stream URL between .ts and .m3u8 when the user switches format manually.
    static func toggleTsHls(_ url: String) -> String {
        let trimmed = url.trimmingCharacters(in: .whitespacesAndNewlines)
        let lower = trimmed.lowercased()

        if lower.hasSuffix(".ts") {
            return String(trimmed.dropLast(3)) + ".m3u8"
        }
        if lower.hasSuffix(".m3u8") {
            return String(trimmed.dropLast(5)) + ".ts"
        }
        if let range = trimmed.range(of: ".ts?", options: .caseInsensitive) {
            return trimmed.replacingCharacters(in: range, with: ".m3u8?")
        }
        if let range = trimmed.range(of: ".m3u8?", options: .caseInsensitive) {
            return trimmed.replacingCharacters(in: range, with: ".ts?")
        }
        if let range = trimmed.range(of: "output=ts", options: .caseInsensitive) {
            return trimmed.replacingCharacters(in: range, with: "output=m3u8")
        }
        if let range = trimmed.range(of: "output=m3u8", options: .caseInsensitive) {
            return trimmed.replacingCharacters(in: range, with: "output=ts")
        }
        return trimmed
    }

    static func isHlsUrl(_ url: String) -> Bool {
        let lower = url.lowercased()
        return lower.contains(".m3u8") || lower.contains("output=m3u8")
    }

    static func isAvPlayerNativeFriendly(_ url: String) -> Bool {
        let lower = url.lowercased()
        if lower.hasPrefix("rtsp://") || lower.hasPrefix("rtmp://") || lower.hasPrefix("udp://") {
            return false
        }
        if lower.hasSuffix(".ts") || lower.contains(".ts?") || lower.contains("output=ts") {
            return false
        }
        if lower.hasSuffix(".mkv") || lower.contains(".mkv?") ||
            lower.hasSuffix(".avi") || lower.contains(".avi?") ||
            lower.hasSuffix(".flv") || lower.contains(".flv?") {
            return false
        }
        return lower.contains(".m3u8") ||
            lower.contains("output=m3u8") ||
            lower.hasSuffix(".mp4") || lower.contains(".mp4?") ||
            lower.hasSuffix(".mov") || lower.contains(".mov?") ||
            lower.hasSuffix(".m4v") || lower.contains(".m4v?")
    }

    static func formatTag(for url: String) -> String {
        let lower = url.lowercased()
        if lower.contains(".m3u8") || lower.contains("output=m3u8") {
            return "HLS"
        }
        if lower.hasSuffix(".mp4") || lower.contains(".mp4?") {
            return "MP4"
        }
        if lower.hasSuffix(".mkv") || lower.contains(".mkv?") {
            return "MKV"
        }
        return "TS"
    }
}
