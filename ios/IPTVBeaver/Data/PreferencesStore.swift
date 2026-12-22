import Foundation

final class PreferencesStore {
    private enum Keys {
        static let playlistUrl = "playlist_url"
        static let userAgent = "user_agent"
        static let preferHlsForAirPlay = "prefer_hls_for_airplay"
        static let enginePreference = "engine_preference"
        static let bufferPreset = "buffer_preset"
        static let pipEnabled = "pip_enabled"
        static let backgroundAudioEnabled = "background_audio_enabled"
        static let selectedRegions = "selected_regions"
        static let lastSyncedAt = "last_synced_at"
    }

    private let defaults: UserDefaults

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
    }

    func load() -> UserSettings {
        let playlistUrl = defaults.string(forKey: Keys.playlistUrl) ?? ""
        let rawUa = defaults.string(forKey: Keys.userAgent) ?? UserSettings.defaultUserAgent
        let userAgent = rawUa.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            ? UserSettings.defaultUserAgent
            : rawUa
        let preferHls = defaults.object(forKey: Keys.preferHlsForAirPlay) as? Bool ?? false
        let enginePreference = PlaybackEnginePreference.fromKey(defaults.string(forKey: Keys.enginePreference))
        let bufferPreset = BufferPreset.fromKey(defaults.string(forKey: Keys.bufferPreset))
        let pipEnabled = defaults.object(forKey: Keys.pipEnabled) as? Bool ?? true
        let backgroundAudioEnabled = defaults.object(forKey: Keys.backgroundAudioEnabled) as? Bool ?? true
        let regionCodes = Set(defaults.stringArray(forKey: Keys.selectedRegions) ?? [])
        let selectedRegions = RegionTag.parseCodes(regionCodes)
        let lastSyncedAt = Int64(defaults.double(forKey: Keys.lastSyncedAt))

        return UserSettings(
            playlistUrl: playlistUrl,
            userAgent: userAgent,
            preferHlsForAirPlay: preferHls,
            enginePreference: enginePreference,
            bufferPreset: bufferPreset,
            pipEnabled: pipEnabled,
            backgroundAudioEnabled: backgroundAudioEnabled,
            selectedRegions: selectedRegions,
            lastSyncedAt: lastSyncedAt
        )
    }

    func save(_ settings: UserSettings) {
        defaults.set(settings.playlistUrl.trimmingCharacters(in: .whitespacesAndNewlines), forKey: Keys.playlistUrl)
        let cleanUa = settings.userAgent.trimmingCharacters(in: .whitespacesAndNewlines)
        defaults.set(cleanUa.isEmpty ? UserSettings.defaultUserAgent : cleanUa, forKey: Keys.userAgent)
        defaults.set(settings.preferHlsForAirPlay, forKey: Keys.preferHlsForAirPlay)
        defaults.set(settings.enginePreference.rawValue, forKey: Keys.enginePreference)
        defaults.set(settings.bufferPreset.rawValue, forKey: Keys.bufferPreset)
        defaults.set(settings.pipEnabled, forKey: Keys.pipEnabled)
        defaults.set(settings.backgroundAudioEnabled, forKey: Keys.backgroundAudioEnabled)
        defaults.set(settings.selectedRegions.map(\.code).sorted(), forKey: Keys.selectedRegions)
        defaults.set(Double(settings.lastSyncedAt), forKey: Keys.lastSyncedAt)
    }
}
