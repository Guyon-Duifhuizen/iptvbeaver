import AVKit
import SwiftUI
import UIKit

struct VideoPlayerPanelView: View {
    let channel: ChannelItem
    let settings: UserSettings
    @ObservedObject var playerManager: PlayerManager
    let isFullscreen: Bool
    let onToggleFullscreen: () -> Void
    let onToggleStarChannel: () -> Void
    let onClose: () -> Void

    @State private var controlsVisible: Bool = true
    @State private var hideTask: Task<Void, Never>? = nil
    @State private var fitBannerLabel: String? = nil
    @State private var fitBannerTask: Task<Void, Never>? = nil
    @State private var showPlayerOptions: Bool = false
    @State private var showCopiedToast: Bool = false

    private var effectiveUrl: String {
        playerManager.effectiveStreamUrl ?? channel.streamUrl
    }

    private var formatTag: String {
        StreamUrlHelper.formatTag(for: effectiveUrl)
    }

    private var canSwitchFormat: Bool {
        StreamUrlHelper.toggleTsHls(effectiveUrl) != effectiveUrl
    }

    private var pipSupported: Bool {
        AVPictureInPictureController.isPictureInPictureSupported() &&
            (playerManager.activeEngine == .avPlayer || StreamUrlHelper.isAvPlayerNativeFriendly(StreamUrlHelper.toHlsIfPossible(effectiveUrl)))
    }

    var body: some View {
        ZStack {
            Color.black

            HybridVideoSurfaceView(playerManager: playerManager)
                .frame(maxWidth: .infinity, maxHeight: .infinity)

            // Tap-to-toggle overlay gesture layer
            Color.clear
                .contentShape(Rectangle())
                .onTapGesture {
                    withAnimation(.easeInOut(duration: 0.18)) {
                        controlsVisible.toggle()
                    }
                    if controlsVisible {
                        scheduleAutoHide()
                    } else {
                        hideTask?.cancel()
                    }
                }

            // Buffering indicator
            if playerManager.isBuffering && playerManager.errorMessage == nil {
                ProgressView()
                    .progressViewStyle(CircularProgressViewStyle(tint: .white))
                    .scaleEffect(1.25)
            }

            // Transient aspect-fit / copied toast pill
            if let toast = fitBannerLabel ?? (showCopiedToast ? "Stream URL copied" : nil) {
                VStack {
                    Text(toast)
                        .font(.system(size: 12, weight: .medium))
                        .foregroundColor(.white)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 6)
                        .background(Capsule().fill(Color.black.opacity(0.74)))
                        .padding(.top, isFullscreen ? 20 : 12)
                    Spacer()
                }
                .transition(.opacity)
            }

            // YouTube-style overlay controls
            if controlsVisible && playerManager.errorMessage == nil {
                controlsOverlay
                    .transition(.opacity)
            }

            // Error overlay (always keeps Close / Exit Fullscreen accessible)
            if let err = playerManager.errorMessage {
                errorOverlay(message: err)
            }
        }
        .sheet(isPresented: $showPlayerOptions) {
            PlayerOptionsSheetView(
                channel: channel,
                formatTag: formatTag,
                canSwitchFormat: canSwitchFormat,
                engineLabel: playerManager.activeEngine.rawValue,
                resizeModeLabel: playerManager.resizeMode.label,
                pipSupported: pipSupported,
                onToggleFormat: {
                    showPlayerOptions = false
                    playerManager.toggleStreamFormat(settings: settings)
                },
                onToggleEngine: {
                    showPlayerOptions = false
                    playerManager.toggleActiveEngine()
                },
                onCycleResizeMode: {
                    showPlayerOptions = false
                    cycleResizeMode()
                },
                onReload: {
                    showPlayerOptions = false
                    playerManager.reloadCurrentStream(settings: settings)
                },
                onEnterPip: {
                    showPlayerOptions = false
                    playerManager.startPictureInPicture(settings: settings)
                },
                onToggleStar: {
                    showPlayerOptions = false
                    onToggleStarChannel()
                },
                onOpenExternal: {
                    showPlayerOptions = false
                    openInExternalPlayer()
                },
                onCopyUrl: {
                    showPlayerOptions = false
                    UIPasteboard.general.string = effectiveUrl
                    flashCopiedToast()
                },
                onClosePlayer: {
                    showPlayerOptions = false
                    onClose()
                }
            )
            .preferredColorScheme(.dark)
        }
        .onAppear {
            controlsVisible = !isFullscreen
            if controlsVisible {
                scheduleAutoHide()
            }
        }
        .onChange(of: channel.streamUrl) { _ in
            if !isFullscreen {
                controlsVisible = true
                scheduleAutoHide()
            }
        }
        .onChange(of: isFullscreen) { full in
            showPlayerOptions = false
            controlsVisible = !full
            if controlsVisible {
                scheduleAutoHide()
            }
        }
        .onChange(of: playerManager.playWhenReady) { playing in
            if playing && controlsVisible {
                scheduleAutoHide()
            } else if !playing {
                hideTask?.cancel()
            }
        }
    }

    // MARK: - Overlay

    private var controlsOverlay: some View {
        ZStack {
            LinearGradient(
                gradient: Gradient(stops: [
                    .init(color: Color.black.opacity(0.72), location: 0.0),
                    .init(color: Color.black.opacity(0.20), location: 0.32),
                    .init(color: Color.black.opacity(0.20), location: 0.68),
                    .init(color: Color.black.opacity(0.78), location: 1.0)
                ]),
                startPoint: .top,
                endPoint: .bottom
            )
            .allowsHitTesting(false)

            VStack(spacing: 0) {
                // Top Bar
                HStack(spacing: 4) {
                    if isFullscreen {
                        Button {
                            onToggleFullscreen()
                        } label: {
                            Image(systemName: "chevron.down")
                                .font(.system(size: 18, weight: .semibold))
                                .foregroundColor(.white)
                                .frame(width: 38, height: 38)
                        }
                    }

                    VStack(alignment: .leading, spacing: 1) {
                        Text(channel.name)
                            .font(.system(size: isFullscreen ? 16 : 14, weight: .semibold))
                            .foregroundColor(.white)
                            .lineLimit(1)
                        if isFullscreen {
                            Text(channel.groupName)
                                .font(.system(size: 12))
                                .foregroundColor(.white.opacity(0.78))
                                .lineLimit(1)
                        }
                    }
                    .padding(.leading, isFullscreen ? 2 : 6)

                    Spacer(minLength: 4)

                    Button {
                        scheduleAutoHide()
                        onToggleStarChannel()
                    } label: {
                        Image(systemName: channel.isStarred ? "star.fill" : "star")
                            .font(.system(size: 17))
                            .foregroundColor(channel.isStarred ? BeaverTheme.tertiary : .white)
                            .frame(width: 36, height: 36)
                    }

                    AirPlayRoutePickerButton(tintColor: .white)
                        .frame(width: 36, height: 36)

                    Button {
                        hideTask?.cancel()
                        showPlayerOptions = true
                    } label: {
                        Image(systemName: "gearshape")
                            .font(.system(size: 17))
                            .foregroundColor(.white)
                            .frame(width: 36, height: 36)
                    }

                    Button {
                        onClose()
                    } label: {
                        Image(systemName: "xmark")
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundColor(.white)
                            .frame(width: 36, height: 36)
                    }
                }
                .padding(.horizontal, isFullscreen ? 16 : 6)
                .padding(.top, isFullscreen ? 12 : 4)

                Spacer()

                // Center Transport Controls
                if !playerManager.isBuffering {
                    HStack(spacing: isFullscreen ? 36 : 24) {
                        if playerManager.isSeekableVod {
                            Button {
                                scheduleAutoHide()
                                playerManager.seekRelative(-10)
                            } label: {
                                Image(systemName: "gobackward.10")
                                    .font(.system(size: 22, weight: .medium))
                                    .foregroundColor(.white)
                                    .frame(width: 44, height: 44)
                                    .background(Circle().fill(Color.black.opacity(0.42)))
                            }
                        }

                        Button {
                            scheduleAutoHide()
                            playerManager.togglePlayPause()
                        } label: {
                            Image(systemName: playerManager.playWhenReady ? "pause.fill" : "play.fill")
                                .font(.system(size: isFullscreen ? 30 : 24, weight: .semibold))
                                .foregroundColor(.white)
                                .frame(width: isFullscreen ? 62 : 52, height: isFullscreen ? 62 : 52)
                                .background(Circle().fill(Color.black.opacity(0.54)))
                        }

                        if playerManager.isSeekableVod {
                            Button {
                                scheduleAutoHide()
                                playerManager.seekRelative(10)
                            } label: {
                                Image(systemName: "goforward.10")
                                    .font(.system(size: 22, weight: .medium))
                                    .foregroundColor(.white)
                                    .frame(width: 44, height: 44)
                                    .background(Circle().fill(Color.black.opacity(0.42)))
                            }
                        }
                    }
                }

                Spacer()

                // Bottom Bar
                VStack(spacing: 4) {
                    if playerManager.isSeekableVod && playerManager.durationSeconds > 0 {
                        Slider(
                            value: Binding(
                                get: { playerManager.currentTimeSeconds },
                                set: { newVal in
                                    scheduleAutoHide()
                                    playerManager.seek(to: newVal)
                                }
                            ),
                            in: 0...max(playerManager.durationSeconds, 1)
                        )
                        .tint(BeaverTheme.liveRed)
                    }

                    HStack(spacing: 6) {
                        if playerManager.isSeekableVod && playerManager.durationSeconds > 0 {
                            Text("\(formatTime(playerManager.currentTimeSeconds)) / \(formatTime(playerManager.durationSeconds))")
                                .font(.system(size: 12, weight: .medium).monospacedDigit())
                                .foregroundColor(.white)
                        } else {
                            HStack(spacing: 5) {
                                Circle()
                                    .fill(BeaverTheme.liveRed)
                                    .frame(width: 7, height: 7)
                                Text("LIVE")
                                    .font(.system(size: 11, weight: .bold))
                                    .foregroundColor(.white)
                            }
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(Capsule().fill(Color.black.opacity(0.48)))
                        }

                        let badgeParts = [playerManager.resolutionTag, formatTag, playerManager.activeEngine.rawValue]
                            .compactMap { $0 }
                            .joined(separator: " • ")
                        Text(badgeParts)
                            .font(.system(size: 11, weight: .medium))
                            .foregroundColor(.white.opacity(0.82))
                            .lineLimit(1)

                        Spacer(minLength: 4)

                        if pipSupported {
                            Button {
                                playerManager.startPictureInPicture(settings: settings)
                            } label: {
                                Image(systemName: "pip.enter")
                                    .font(.system(size: 17))
                                    .foregroundColor(.white)
                                    .frame(width: 36, height: 36)
                            }
                        }

                        if isFullscreen {
                            Button {
                                cycleResizeMode()
                            } label: {
                                Image(systemName: "aspectratio")
                                    .font(.system(size: 17))
                                    .foregroundColor(.white)
                                    .frame(width: 36, height: 36)
                            }
                        }

                        Button {
                            onToggleFullscreen()
                        } label: {
                            Image(systemName: isFullscreen ? "arrow.down.right.and.arrow.up.left" : "arrow.up.left.and.arrow.down.right")
                                .font(.system(size: 16, weight: .semibold))
                                .foregroundColor(.white)
                                .frame(width: 38, height: 38)
                        }
                    }
                }
                .padding(.horizontal, isFullscreen ? 18 : 10)
                .padding(.bottom, isFullscreen ? 12 : 4)
            }
        }
    }

    // MARK: - Error Overlay

    private func errorOverlay(message: String) -> some View {
        ZStack {
            Color.black.opacity(0.86)

            VStack {
                HStack {
                    Spacer()
                    if isFullscreen {
                        Button {
                            onToggleFullscreen()
                        } label: {
                            Image(systemName: "arrow.down.right.and.arrow.up.left")
                                .font(.system(size: 16, weight: .semibold))
                                .foregroundColor(.white)
                                .frame(width: 38, height: 38)
                        }
                    }
                    Button {
                        onClose()
                    } label: {
                        Image(systemName: "xmark")
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundColor(.white)
                            .frame(width: 38, height: 38)
                    }
                }
                .padding(8)
                Spacer()
            }

            VStack(spacing: 8) {
                Text("Stream couldn't play")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundColor(BeaverTheme.error)

                Text(message)
                    .font(.system(size: 12))
                    .foregroundColor(BeaverTheme.onSurfaceVariant)
                    .multilineTextAlignment(.center)
                    .lineLimit(2)
                    .padding(.horizontal, 20)

                HStack(spacing: 8) {
                    Button {
                        playerManager.reloadCurrentStream(settings: settings)
                    } label: {
                        Label("Retry", systemImage: "arrow.clockwise")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundColor(BeaverTheme.onPrimary)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 8)
                            .background(Capsule().fill(BeaverTheme.primary))
                    }

                    if canSwitchFormat {
                        Button {
                            playerManager.toggleStreamFormat(settings: settings)
                        } label: {
                            Label("Try \(formatTag == "TS" ? "HLS" : "TS")", systemImage: "arrow.left.arrow.right")
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundColor(BeaverTheme.onSecondaryContainer)
                                .padding(.horizontal, 14)
                                .padding(.vertical, 8)
                                .background(Capsule().fill(BeaverTheme.secondaryContainer))
                        }
                    }

                    Button {
                        playerManager.toggleActiveEngine()
                    } label: {
                        Text("Try \(playerManager.activeEngine == .vlc ? "AVPlayer" : "VLC")")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundColor(BeaverTheme.onSurface)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 8)
                            .background(Capsule().fill(BeaverTheme.surfaceContainerHigh))
                    }
                }
                .padding(.top, 4)
            }
        }
    }

    // MARK: - Helpers

    private func scheduleAutoHide() {
        hideTask?.cancel()
        guard playerManager.playWhenReady, !showPlayerOptions else { return }
        hideTask = Task {
            try? await Task.sleep(nanoseconds: 3_500_000_000)
            guard !Task.isCancelled else { return }
            if playerManager.playWhenReady && !showPlayerOptions {
                withAnimation(.easeInOut(duration: 0.2)) {
                    controlsVisible = false
                }
            }
        }
    }

    private func cycleResizeMode() {
        let mode = playerManager.cycleResizeMode()
        fitBannerLabel = mode.bannerText
        fitBannerTask?.cancel()
        fitBannerTask = Task {
            try? await Task.sleep(nanoseconds: 1_400_000_000)
            guard !Task.isCancelled else { return }
            withAnimation { fitBannerLabel = nil }
        }
        scheduleAutoHide()
    }

    private func flashCopiedToast() {
        showCopiedToast = true
        Task {
            try? await Task.sleep(nanoseconds: 1_500_000_000)
            withAnimation { showCopiedToast = false }
        }
    }

    private func openInExternalPlayer() {
        let encoded = effectiveUrl.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? effectiveUrl
        let candidates = [
            "vlc-x-callback://x-callback-url/stream?url=\(encoded)",
            "infuse://x-callback-url/play?url=\(encoded)",
            "outplayer://\(effectiveUrl)"
        ]
        for scheme in candidates {
            if let url = URL(string: scheme), UIApplication.shared.canOpenURL(url) {
                UIApplication.shared.open(url)
                return
            }
        }
        // Fallback: copy stream URL to clipboard
        UIPasteboard.general.string = effectiveUrl
        flashCopiedToast()
    }

    private func formatTime(_ seconds: Double) -> String {
        let total = max(0, Int(seconds))
        let h = total / 3600
        let m = (total % 3600) / 60
        let s = total % 60
        if h > 0 {
            return String(format: "%d:%02d:%02d", h, m, s)
        }
        return String(format: "%02d:%02d", m, s)
    }
}

private struct PlayerOptionsSheetView: View {
    let channel: ChannelItem
    let formatTag: String
    let canSwitchFormat: Bool
    let engineLabel: String
    let resizeModeLabel: String
    let pipSupported: Bool
    let onToggleFormat: () -> Void
    let onToggleEngine: () -> Void
    let onCycleResizeMode: () -> Void
    let onReload: () -> Void
    let onEnterPip: () -> Void
    let onToggleStar: () -> Void
    let onOpenExternal: () -> Void
    let onCopyUrl: () -> Void
    let onClosePlayer: () -> Void

    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationView {
            ScrollView {
                VStack(spacing: 0) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(channel.name)
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundColor(BeaverTheme.onSurface)
                            .lineLimit(1)
                        Text(channel.groupName)
                            .font(.system(size: 13))
                            .foregroundColor(BeaverTheme.onSurfaceVariant)
                            .lineLimit(1)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, 20)
                    .padding(.vertical, 12)

                    Divider().background(BeaverTheme.outlineVariant)

                    if canSwitchFormat {
                        optionRow(
                            icon: "arrow.left.arrow.right",
                            title: "Stream format",
                            value: "\(formatTag) (tap to switch)",
                            action: onToggleFormat
                        )
                    }

                    optionRow(
                        icon: "cpu",
                        title: "Playback engine",
                        value: "\(engineLabel) (tap to switch)",
                        action: onToggleEngine
                    )

                    optionRow(
                        icon: "aspectratio",
                        title: "Screen fit",
                        value: resizeModeLabel,
                        action: onCycleResizeMode
                    )

                    optionRow(
                        icon: "arrow.clockwise",
                        title: "Reload stream",
                        value: nil,
                        action: onReload
                    )

                    if pipSupported {
                        optionRow(
                            icon: "pip.enter",
                            title: "Picture-in-Picture",
                            value: nil,
                            action: onEnterPip
                        )
                    }

                    optionRow(
                        icon: channel.isStarred ? "star.fill" : "star",
                        title: channel.isStarred ? "Remove from Starred" : "Add to Starred",
                        value: nil,
                        iconColor: channel.isStarred ? BeaverTheme.tertiary : BeaverTheme.onSurface,
                        action: onToggleStar
                    )

                    optionRow(
                        icon: "arrow.up.forward.app",
                        title: "Open in VLC / Infuse",
                        value: nil,
                        action: onOpenExternal
                    )

                    optionRow(
                        icon: "doc.on.doc",
                        title: "Copy stream URL",
                        value: nil,
                        action: onCopyUrl
                    )

                    optionRow(
                        icon: "xmark.circle",
                        title: "Close player",
                        value: nil,
                        iconColor: BeaverTheme.error,
                        titleColor: BeaverTheme.error,
                        action: onClosePlayer
                    )
                }
            }
            .background(BeaverTheme.surfaceContainerHigh.ignoresSafeArea())
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button("Done") { dismiss() }
                        .foregroundColor(BeaverTheme.primary)
                }
            }
        }
        .navigationViewStyle(.stack)
    }

    private func optionRow(
        icon: String,
        title: String,
        value: String?,
        iconColor: Color = BeaverTheme.onSurface,
        titleColor: Color = BeaverTheme.onSurface,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            HStack(spacing: 14) {
                Image(systemName: icon)
                    .font(.system(size: 18))
                    .foregroundColor(iconColor)
                    .frame(width: 24)
                Text(title)
                    .font(.system(size: 15))
                    .foregroundColor(titleColor)
                Spacer()
                if let value {
                    Text(value)
                        .font(.system(size: 13))
                        .foregroundColor(BeaverTheme.onSurfaceVariant)
                }
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 14)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}
