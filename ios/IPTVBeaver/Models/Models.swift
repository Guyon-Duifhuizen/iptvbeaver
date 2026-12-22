import Foundation

struct ChannelItem: Identifiable, Hashable, Sendable {
    let id: Int64
    let name: String
    let groupName: String
    let logoUrl: String
    let streamUrl: String
    let tvgId: String
    let contentType: String // "LIVE", "MOVIE", "SERIES"
    var isStarred: Bool

    var uniqueKey: String {
        "\(id)_\(streamUrl)"
    }
}

struct GroupSummary: Identifiable, Hashable, Sendable {
    var id: String { name }
    let name: String
    let channelCount: Int
    var isStarred: Bool
}

enum MainTab: String, CaseIterable {
    case groups
    case channels
    case starred
}

enum BufferPreset: String, CaseIterable, Identifiable, Sendable {
    case fastZap = "FAST_ZAP"
    case balanced = "BALANCED"
    case smooth4k = "SMOOTH_4K"

    var id: String { rawValue }

    var label: String {
        switch self {
        case .fastZap: return "Fast Zap"
        case .balanced: return "Balanced"
        case .smooth4k: return "Smooth 4K"
        }
    }

    var shortLabel: String {
        switch self {
        case .fastZap: return "Fast"
        case .balanced: return "Balanced"
        case .smooth4k: return "Smooth 4K"
        }
    }

    var description: String {
        switch self {
        case .fastZap: return "Fastest channel switching (3s buffer)"
        case .balanced: return "Smooth HD & 4K playback (8s buffer)"
        case .smooth4k: return "Extra anti-stutter headroom for 4K 60fps (15s buffer)"
        }
    }

    var minBufferMs: Int {
        switch self {
        case .fastZap: return 3_000
        case .balanced: return 8_000
        case .smooth4k: return 15_000
        }
    }

    var forwardBufferSeconds: TimeInterval {
        TimeInterval(minBufferMs) / 1000.0
    }

    static func fromKey(_ key: String?) -> BufferPreset {
        guard let key else { return .balanced }
        return BufferPreset(rawValue: key) ?? .balanced
    }
}

enum PlaybackEnginePreference: String, CaseIterable, Identifiable, Sendable {
    case auto = "AUTO"
    case vlc = "VLC"
    case avPlayer = "AVPLAYER"

    var id: String { rawValue }

    var label: String {
        switch self {
        case .auto: return "Auto"
        case .vlc: return "VLC"
        case .avPlayer: return "AVPlayer"
        }
    }

    var description: String {
        switch self {
        case .auto: return "AVPlayer for HLS/MP4 (AirPlay & PiP), VLC for MPEG-TS & MKV"
        case .vlc: return "Always use VLCKit (broadest IPTV codec support)"
        case .avPlayer: return "Always use Apple AVPlayer (native AirPlay & PiP)"
        }
    }

    static func fromKey(_ key: String?) -> PlaybackEnginePreference {
        guard let key else { return .auto }
        return PlaybackEnginePreference(rawValue: key) ?? .auto
    }
}

struct UserSettings: Equatable, Sendable {
    static let defaultUserAgent = "IPTVSmartersPro"

    var playlistUrl: String = ""
    var userAgent: String = UserSettings.defaultUserAgent
    var preferHlsForAirPlay: Bool = false
    var enginePreference: PlaybackEnginePreference = .auto
    var bufferPreset: BufferPreset = .balanced
    var pipEnabled: Bool = true
    var backgroundAudioEnabled: Bool = true
    var selectedRegions: Set<RegionTag> = []
    var lastSyncedAt: Int64 = 0
}

struct SyncState: Equatable {
    var isSyncing: Bool = false
    var loadedCount: Int = 0
    var error: String? = nil
    var successMessage: String? = nil
}

struct AllChannelsPage: Sendable {
    let channels: [ChannelItem]
    let hasMore: Bool
}
