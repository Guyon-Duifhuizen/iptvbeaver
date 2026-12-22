import SwiftUI

struct SettingsView: View {
    let settings: UserSettings
    let syncState: SyncState
    let onBack: () -> Void
    let onSyncPlaylist: (String, String) -> Void
    let onSaveSettings: (UserSettings) -> Void

    @State private var playlistUrl: String = ""
    @State private var userAgent: String = UserSettings.defaultUserAgent
    @State private var preferHlsForAirPlay: Bool = false
    @State private var enginePreference: PlaybackEnginePreference = .auto
    @State private var bufferPreset: BufferPreset = .balanced
    @State private var pipEnabled: Bool = true
    @State private var backgroundAudioEnabled: Bool = true
    @State private var showAdvanced: Bool = false

    private var appVersion: String {
        Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "1.8.1"
    }

    private var appBuild: String {
        Bundle.main.infoDictionary?["CFBundleVersion"] as? String ?? "13"
    }

    var body: some View {
        VStack(spacing: 0) {
            // Top bar
            HStack(spacing: 12) {
                Button {
                    persist()
                    onBack()
                } label: {
                    Image(systemName: "chevron.left")
                        .font(.system(size: 18, weight: .semibold))
                        .foregroundColor(BeaverTheme.onSurface)
                        .frame(width: 36, height: 36)
                }
                .disabled(syncState.isSyncing)

                Text("Settings")
                    .font(.system(size: 20, weight: .semibold))
                    .foregroundColor(BeaverTheme.onSurface)

                Spacer()
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 10)
            .background(BeaverTheme.surface)

            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    // Section 1: Playlist
                    sectionHeader("Playlist")
                    VStack(spacing: 12) {
                        VStack(alignment: .leading, spacing: 6) {
                            Text("M3U / Xtream URL")
                                .font(.system(size: 12, weight: .medium))
                                .foregroundColor(BeaverTheme.onSurfaceVariant)
                                .padding(.leading, 4)

                            TextField(
                                "http://.../get.php?username=...&type=m3u_plus",
                                text: $playlistUrl
                            )
                            .textInputAutocapitalization(.never)
                            .disableAutocorrection(true)
                            .keyboardType(.URL)
                            .disabled(syncState.isSyncing)
                            .font(.system(size: 14))
                            .foregroundColor(BeaverTheme.onSurface)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 11)
                            .background(
                                RoundedRectangle(cornerRadius: 14, style: .continuous)
                                    .fill(BeaverTheme.surfaceContainer)
                            )
                            .overlay(
                                RoundedRectangle(cornerRadius: 14, style: .continuous)
                                    .stroke(BeaverTheme.outlineVariant, lineWidth: 1)
                            )
                        }

                        Button {
                            persist()
                            onSyncPlaylist(playlistUrl, userAgent)
                        } label: {
                            HStack(spacing: 10) {
                                if syncState.isSyncing {
                                    ProgressView()
                                        .progressViewStyle(CircularProgressViewStyle(tint: BeaverTheme.onPrimary))
                                        .scaleEffect(0.85)
                                    Text("Loading… \(formatCount(syncState.loadedCount)) channels")
                                        .font(.system(size: 15, weight: .semibold))
                                } else {
                                    Text(settings.playlistUrl.isEmpty ? "Load playlist" : "Refresh playlist")
                                        .font(.system(size: 15, weight: .semibold))
                                }
                            }
                            .foregroundColor(BeaverTheme.onPrimary)
                            .frame(maxWidth: .infinity)
                            .frame(height: 46)
                            .background(
                                Capsule()
                                    .fill(canSync ? BeaverTheme.primary : BeaverTheme.primary.opacity(0.4))
                            )
                        }
                        .disabled(!canSync)

                        if let error = syncState.error {
                            Text(error)
                                .font(.system(size: 13))
                                .foregroundColor(BeaverTheme.onErrorContainer)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .padding(12)
                                .background(
                                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                                        .fill(BeaverTheme.errorContainer)
                                )
                        }

                        if let success = syncState.successMessage {
                            Text(success)
                                .font(.system(size: 13))
                                .foregroundColor(BeaverTheme.onPrimaryContainer)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .padding(12)
                                .background(
                                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                                        .fill(BeaverTheme.primaryContainer)
                                )
                        }
                    }
                    .padding(16)
                    .background(cardBackground)

                    // Section 2: Playback
                    sectionHeader("Playback")
                    VStack(spacing: 0) {
                        switchRow(
                            title: "Picture-in-Picture",
                            subtitle: "Float video when leaving the app (HLS / MP4)",
                            isOn: Binding(
                                get: { pipEnabled },
                                set: { pipEnabled = $0; persist() }
                            )
                        )

                        divider

                        switchRow(
                            title: "Background audio",
                            subtitle: "Keep listening with the screen off",
                            isOn: Binding(
                                get: { backgroundAudioEnabled },
                                set: { backgroundAudioEnabled = $0; persist() }
                            )
                        )

                        divider

                        VStack(alignment: .leading, spacing: 10) {
                            Text("Buffer mode")
                                .font(.system(size: 15, weight: .medium))
                                .foregroundColor(BeaverTheme.onSurface)

                            HStack(spacing: 6) {
                                ForEach(BufferPreset.allCases) { preset in
                                    let isSelected = bufferPreset == preset
                                    Button {
                                        bufferPreset = preset
                                        persist()
                                    } label: {
                                        Text(preset.shortLabel)
                                            .font(.system(size: 13, weight: isSelected ? .semibold : .medium))
                                            .foregroundColor(isSelected ? BeaverTheme.onPrimaryContainer : BeaverTheme.onSurfaceVariant)
                                            .frame(maxWidth: .infinity)
                                            .frame(height: 36)
                                            .background(
                                                RoundedRectangle(cornerRadius: 10, style: .continuous)
                                                    .fill(isSelected ? BeaverTheme.primaryContainer : BeaverTheme.surfaceContainerHigh)
                                            )
                                    }
                                    .buttonStyle(.plain)
                                }
                            }

                            Text(bufferPreset.description)
                                .font(.system(size: 12))
                                .foregroundColor(BeaverTheme.onSurfaceVariant)
                        }
                        .padding(16)
                    }
                    .background(cardBackground)

                    // Section 3: Advanced (collapsible)
                    VStack(spacing: 0) {
                        Button {
                            withAnimation(.easeInOut(duration: 0.2)) {
                                showAdvanced.toggle()
                            }
                        } label: {
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text("Advanced")
                                        .font(.system(size: 15, weight: .medium))
                                        .foregroundColor(BeaverTheme.onSurface)
                                    Text("Playback engine, AirPlay HLS & User-Agent")
                                        .font(.system(size: 12))
                                        .foregroundColor(BeaverTheme.onSurfaceVariant)
                                }
                                Spacer()
                                Image(systemName: showAdvanced ? "chevron.up" : "chevron.down")
                                    .font(.system(size: 13, weight: .semibold))
                                    .foregroundColor(BeaverTheme.onSurfaceVariant)
                            }
                            .padding(.horizontal, 16)
                            .padding(.vertical, 14)
                        }
                        .buttonStyle(.plain)

                        if showAdvanced {
                            divider

                            switchRow(
                                title: "Prefer HLS (.m3u8) for live TV",
                                subtitle: "Converts .ts links to .m3u8 for native AirPlay & automatic PiP",
                                isOn: Binding(
                                    get: { preferHlsForAirPlay },
                                    set: { preferHlsForAirPlay = $0; persist() }
                                )
                            )

                            divider

                            VStack(alignment: .leading, spacing: 10) {
                                Text("Playback engine")
                                    .font(.system(size: 15, weight: .medium))
                                    .foregroundColor(BeaverTheme.onSurface)

                                HStack(spacing: 6) {
                                    ForEach(PlaybackEnginePreference.allCases) { pref in
                                        let isSelected = enginePreference == pref
                                        Button {
                                            enginePreference = pref
                                            persist()
                                        } label: {
                                            Text(pref.label)
                                                .font(.system(size: 13, weight: isSelected ? .semibold : .medium))
                                                .foregroundColor(isSelected ? BeaverTheme.onPrimaryContainer : BeaverTheme.onSurfaceVariant)
                                                .frame(maxWidth: .infinity)
                                                .frame(height: 36)
                                                .background(
                                                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                                                        .fill(isSelected ? BeaverTheme.primaryContainer : BeaverTheme.surfaceContainerHigh)
                                                )
                                        }
                                        .buttonStyle(.plain)
                                    }
                                }

                                Text(enginePreference.description)
                                    .font(.system(size: 12))
                                    .foregroundColor(BeaverTheme.onSurfaceVariant)
                            }
                            .padding(16)

                            divider

                            VStack(alignment: .leading, spacing: 6) {
                                Text("HTTP User-Agent")
                                    .font(.system(size: 12, weight: .medium))
                                    .foregroundColor(BeaverTheme.onSurfaceVariant)
                                    .padding(.leading, 4)

                                TextField(UserSettings.defaultUserAgent, text: $userAgent)
                                    .textInputAutocapitalization(.never)
                                    .disableAutocorrection(true)
                                    .disabled(syncState.isSyncing)
                                    .font(.system(size: 14))
                                    .foregroundColor(BeaverTheme.onSurface)
                                    .padding(.horizontal, 12)
                                    .padding(.vertical, 11)
                                    .background(
                                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                                            .fill(BeaverTheme.surfaceContainer)
                                    )
                                    .overlay(
                                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                                            .stroke(BeaverTheme.outlineVariant, lineWidth: 1)
                                    )
                                    .onChange(of: userAgent) { _ in
                                        persist()
                                    }
                            }
                            .padding(16)
                        }
                    }
                    .background(cardBackground)

                    // Section 4: About
                    sectionHeader("About")
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("IPTVBeaver")
                                .font(.system(size: 15, weight: .medium))
                                .foregroundColor(BeaverTheme.onSurface)
                            Text("Build \(appBuild) • iOS & iPadOS")
                                .font(.system(size: 12))
                                .foregroundColor(BeaverTheme.onSurfaceVariant)
                        }
                        Spacer()
                        Text("v\(appVersion)")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundColor(BeaverTheme.onSecondaryContainer)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 6)
                            .background(
                                Capsule()
                                    .fill(BeaverTheme.secondaryContainer)
                            )
                    }
                    .padding(.horizontal, 16)
                    .padding(.vertical, 14)
                    .background(cardBackground)
                    .padding(.bottom, 20)
                }
                .padding(.horizontal, 16)
                .padding(.top, 8)
                .frame(maxWidth: 720)
                .frame(maxWidth: .infinity)
            }
        }
        .background(BeaverTheme.surface.ignoresSafeArea())
        .onAppear {
            playlistUrl = settings.playlistUrl
            userAgent = settings.userAgent
            preferHlsForAirPlay = settings.preferHlsForAirPlay
            enginePreference = settings.enginePreference
            bufferPreset = settings.bufferPreset
            pipEnabled = settings.pipEnabled
            backgroundAudioEnabled = settings.backgroundAudioEnabled
        }
    }

    private var canSync: Bool {
        !syncState.isSyncing && !playlistUrl.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    private var cardBackground: some View {
        RoundedRectangle(cornerRadius: 20, style: .continuous)
            .fill(BeaverTheme.surfaceContainerLow)
    }

    private var divider: some View {
        Rectangle()
            .fill(BeaverTheme.outlineVariant.opacity(0.45))
            .frame(height: 1)
            .padding(.horizontal, 16)
    }

    private func sectionHeader(_ title: String) -> some View {
        Text(title)
            .font(.system(size: 13, weight: .semibold))
            .foregroundColor(BeaverTheme.primary)
            .padding(.leading, 6)
    }

    private func switchRow(title: String, subtitle: String, isOn: Binding<Bool>) -> some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 2) {
                Text(title)
                    .font(.system(size: 15, weight: .medium))
                    .foregroundColor(BeaverTheme.onSurface)
                Text(subtitle)
                    .font(.system(size: 12))
                    .foregroundColor(BeaverTheme.onSurfaceVariant)
            }
            Spacer()
            Toggle("", isOn: isOn)
                .labelsHidden()
                .tint(BeaverTheme.primary)
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 12)
    }

    private func persist() {
        var next = settings
        next.playlistUrl = playlistUrl.trimmingCharacters(in: .whitespacesAndNewlines)
        next.userAgent = userAgent
        next.preferHlsForAirPlay = preferHlsForAirPlay
        next.enginePreference = enginePreference
        next.bufferPreset = bufferPreset
        next.pipEnabled = pipEnabled
        next.backgroundAudioEnabled = backgroundAudioEnabled
        onSaveSettings(next)
    }

    private func formatCount(_ count: Int) -> String {
        NumberFormatter.localizedString(from: NSNumber(value: count), number: .decimal)
    }
}
