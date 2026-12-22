import AVFoundation
import AVKit
import Combine
import Foundation
import MediaPlayer
import UIKit
import VLCKitSPM

enum ActivePlaybackEngine: String {
    case avPlayer = "AVPlayer"
    case vlc = "VLC"
}

enum VideoResizeMode: String, CaseIterable {
    case fit
    case zoom
    case stretch

    var label: String {
        switch self {
        case .fit: return "Fit"
        case .zoom: return "Zoom (Fill)"
        case .stretch: return "Stretch"
        }
    }

    var bannerText: String {
        switch self {
        case .fit: return "Original fit"
        case .zoom: return "Zoomed to fill"
        case .stretch: return "Stretched to fill"
        }
    }

    var next: VideoResizeMode {
        switch self {
        case .fit: return .zoom
        case .zoom: return .stretch
        case .stretch: return .fit
        }
    }

    var avVideoGravity: AVLayerVideoGravity {
        switch self {
        case .fit: return .resizeAspect
        case .zoom: return .resizeAspectFill
        case .stretch: return .resize
        }
    }
}

@MainActor
final class PlayerManager: NSObject, ObservableObject {
    @Published var activeChannel: ChannelItem? = nil
    @Published var streamUrlOverride: String? = nil
    @Published var activeEngine: ActivePlaybackEngine = .avPlayer
    @Published var isPlaying: Bool = false
    @Published var playWhenReady: Bool = false
    @Published var isBuffering: Bool = false
    @Published var isAirPlayActive: Bool = false
    @Published var isInPipMode: Bool = false
    @Published var canStartPip: Bool = false
    @Published var videoWidth: Int = 0
    @Published var videoHeight: Int = 0
    @Published var currentTimeSeconds: Double = 0
    @Published var durationSeconds: Double = 0
    @Published var isSeekableVod: Bool = false
    @Published var errorMessage: String? = nil
    @Published var resizeMode: VideoResizeMode = .fit

    var effectiveStreamUrl: String? {
        streamUrlOverride ?? activeChannel?.streamUrl
    }

    var resolutionTag: String? {
        let h = videoHeight
        let w = videoWidth
        if h >= 2000 || w >= 3600 { return "4K" }
        if h >= 1000 { return "1080p" }
        if h >= 680 { return "720p" }
        if h > 0 { return "\(h)p" }
        return nil
    }

    // AVPlayer stack
    private(set) var avPlayer: AVPlayer = AVPlayer()
    private weak var attachedPlayerLayer: AVPlayerLayer?
    private var pipController: AVPictureInPictureController?
    private var avItemStatusObs: NSKeyValueObservation?
    private var avTimeControlObs: NSKeyValueObservation?
    private var avPresentationSizeObs: NSKeyValueObservation?
    private var avExternalPlaybackObs: NSKeyValueObservation?
    private var avPeriodicTimeObserver: Any?
    private var avFailedNotificationObs: NSObjectProtocol?

    // VLCKit stack
    private var vlcPlayer: VLCMediaPlayer?
    private weak var attachedVlcView: UIView?
    private var vlcPollTimer: Timer?

    // Settings & state
    private var currentLoadedUrl: String? = nil
    private var currentUserAgent: String = UserSettings.defaultUserAgent
    private var currentBufferPreset: BufferPreset = .balanced
    private var currentEnginePreference: PlaybackEnginePreference = .auto
    private var pipEnabledSetting: Bool = true
    private var backgroundAudioEnabledSetting: Bool = true
    private var didAutoFallbackToVlc: Bool = false
    private var pendingPipAfterAvReady: Bool = false
    private var pendingVlcResizeWorkItem: DispatchWorkItem?
    private var lastDrawableSize: CGSize = .zero

    override init() {
        super.init()
        configureAudioSession()
        configureRemoteCommands()
        configureAvPlayerDefaults()
        observeAppLifecycle()
    }

    deinit {
        vlcPollTimer?.invalidate()
        NotificationCenter.default.removeObserver(self)
    }

    // MARK: - Audio Session & Remote Commands

    private func configureAudioSession() {
        let session = AVAudioSession.sharedInstance()
        do {
            try session.setCategory(.playback, mode: .moviePlayback, options: [])
            try session.setActive(true)
        } catch {
            // Audio session may fail in simulator or restricted states; non-fatal
        }
    }

    private func configureRemoteCommands() {
        let commandCenter = MPRemoteCommandCenter.shared()
        commandCenter.playCommand.isEnabled = true
        commandCenter.pauseCommand.isEnabled = true
        commandCenter.togglePlayPauseCommand.isEnabled = true

        commandCenter.playCommand.addTarget { [weak self] _ in
            Task { @MainActor in self?.play() }
            return .success
        }
        commandCenter.pauseCommand.addTarget { [weak self] _ in
            Task { @MainActor in self?.pause() }
            return .success
        }
        commandCenter.togglePlayPauseCommand.addTarget { [weak self] _ in
            Task { @MainActor in self?.togglePlayPause() }
            return .success
        }
    }

    private func configureAvPlayerDefaults() {
        avPlayer.allowsExternalPlayback = true
        avPlayer.usesExternalPlaybackWhileExternalScreenIsActive = true
        avPlayer.automaticallyWaitsToMinimizeStalling = true
        avPlayer.preventsDisplaySleepDuringVideoPlayback = true

        avTimeControlObs = avPlayer.observe(\.timeControlStatus, options: [.new]) { [weak self] player, _ in
            Task { @MainActor [weak self] in
                guard let self, self.activeEngine == .avPlayer else { return }
                switch player.timeControlStatus {
                case .playing:
                    self.isPlaying = true
                    self.isBuffering = false
                    self.errorMessage = nil
                    self.updateIdleTimer()
                    self.updateNowPlayingInfo()
                    if self.pendingPipAfterAvReady {
                        self.pendingPipAfterAvReady = false
                        self.startPipIfPossible()
                    }
                case .waitingToPlayAtSpecifiedRate:
                    self.isPlaying = false
                    self.isBuffering = self.playWhenReady
                    self.updateIdleTimer()
                case .paused:
                    self.isPlaying = false
                    self.isBuffering = false
                    self.updateIdleTimer()
                    self.updateNowPlayingInfo()
                @unknown default:
                    break
                }
            }
        }

        avExternalPlaybackObs = avPlayer.observe(\.isExternalPlaybackActive, options: [.new]) { [weak self] player, _ in
            Task { @MainActor [weak self] in
                self?.isAirPlayActive = player.isExternalPlaybackActive
            }
        }

        let interval = CMTime(seconds: 0.5, preferredTimescale: CMTimeScale(NSEC_PER_SEC))
        avPeriodicTimeObserver = avPlayer.addPeriodicTimeObserver(forInterval: interval, queue: .main) { [weak self] time in
            Task { @MainActor [weak self] in
                guard let self, self.activeEngine == .avPlayer, let item = self.avPlayer.currentItem else { return }
                let dur = item.duration.seconds
                let isLive = self.activeChannel?.contentType == "LIVE" || !dur.isFinite || dur <= 0
                if !isLive {
                    self.isSeekableVod = true
                    self.durationSeconds = dur
                    self.currentTimeSeconds = max(0, min(time.seconds.isFinite ? time.seconds : 0, dur))
                } else {
                    self.isSeekableVod = false
                    self.durationSeconds = 0
                    self.currentTimeSeconds = 0
                }
            }
        }
    }

    private func observeAppLifecycle() {
        NotificationCenter.default.addObserver(
            self,
            selector: #selector(handleDidEnterBackground),
            name: UIApplication.didEnterBackgroundNotification,
            object: nil
        )
        NotificationCenter.default.addObserver(
            self,
            selector: #selector(handleWillEnterForeground),
            name: UIApplication.willEnterForegroundNotification,
            object: nil
        )
        NotificationCenter.default.addObserver(
            self,
            selector: #selector(handleAudioRouteChange),
            name: AVAudioSession.routeChangeNotification,
            object: nil
        )
    }

    @objc private func handleDidEnterBackground() {
        guard activeChannel != nil else { return }
        if isInPipMode || isAirPlayActive { return }

        if backgroundAudioEnabledSetting && playWhenReady {
            // Detach video layer from AVPlayer in background so iOS keeps audio playing smoothly
            if activeEngine == .avPlayer && !(pipController?.isPictureInPictureActive ?? false) {
                attachedPlayerLayer?.player = nil
            }
            updateNowPlayingInfo()
        } else if playWhenReady {
            pause()
        }
    }

    @objc private func handleWillEnterForeground() {
        if activeEngine == .avPlayer {
            attachedPlayerLayer?.player = avPlayer
        } else if activeEngine == .vlc, let vlcView = attachedVlcView {
            vlcPlayer?.drawable = vlcView
        }
        updateIdleTimer()
    }

    @objc private func handleAudioRouteChange() {
        let outputs = AVAudioSession.sharedInstance().currentRoute.outputs
        let airPlayConnected = outputs.contains { $0.portType == .airPlay }
        isAirPlayActive = airPlayConnected || avPlayer.isExternalPlaybackActive
    }

    // MARK: - Surface & PiP Attachment

    func attachAvPlayerLayer(_ layer: AVPlayerLayer) {
        if attachedPlayerLayer === layer {
            layer.videoGravity = resizeMode.avVideoGravity
            if layer.player !== avPlayer {
                layer.player = avPlayer
            }
            return
        }
        attachedPlayerLayer = layer
        layer.player = avPlayer
        layer.videoGravity = resizeMode.avVideoGravity

        if AVPictureInPictureController.isPictureInPictureSupported() {
            let controller = AVPictureInPictureController(playerLayer: layer)
            controller?.delegate = self
            controller?.canStartPictureInPictureAutomaticallyFromInline = pipEnabledSetting && activeEngine == .avPlayer
            pipController = controller
            canStartPip = controller != nil
        } else {
            pipController = nil
            canStartPip = false
        }
    }

    func attachVlcDrawable(_ view: UIView) {
        attachedVlcView = view
        lastDrawableSize = view.bounds.size
        if let vlcPlayer {
            vlcPlayer.drawable = view
            applyVlcResizeMode()
        }
    }

    func updateDrawableSize(_ size: CGSize) {
        guard size.width > 1, size.height > 1 else { return }
        if abs(size.width - lastDrawableSize.width) > 1 || abs(size.height - lastDrawableSize.height) > 1 {
            lastDrawableSize = size
            if activeEngine == .vlc {
                applyVlcResizeMode()
            }
        }
    }

    // MARK: - Public Playback API

    func applySettings(_ settings: UserSettings) {
        pipEnabledSetting = settings.pipEnabled
        backgroundAudioEnabledSetting = settings.backgroundAudioEnabled
        currentUserAgent = settings.userAgent
        currentBufferPreset = settings.bufferPreset
        currentEnginePreference = settings.enginePreference
        pipController?.canStartPictureInPictureAutomaticallyFromInline = pipEnabledSetting && activeEngine == .avPlayer
    }

    func playChannel(
        _ channel: ChannelItem,
        settings: UserSettings,
        streamUrlOverride: String? = nil,
        forceReload: Bool = false
    ) {
        applySettings(settings)

        let rawUrl: String
        if let override = streamUrlOverride {
            rawUrl = override
        } else if settings.preferHlsForAirPlay && channel.contentType == "LIVE" {
            rawUrl = StreamUrlHelper.toHlsIfPossible(channel.streamUrl)
        } else {
            rawUrl = channel.streamUrl
        }

        let effectiveOverride = (rawUrl == channel.streamUrl) ? nil : rawUrl
        let alreadyLoaded = !forceReload &&
            currentLoadedUrl == rawUrl &&
            activeChannel?.streamUrl == channel.streamUrl &&
            errorMessage == nil &&
            (isPlaying || isBuffering)

        if alreadyLoaded {
            activeChannel = channel
            self.streamUrlOverride = effectiveOverride
            return
        }

        activeChannel = channel
        self.streamUrlOverride = effectiveOverride
        didAutoFallbackToVlc = false
        pendingPipAfterAvReady = false
        errorMessage = nil
        videoWidth = 0
        videoHeight = 0
        currentTimeSeconds = 0
        durationSeconds = 0
        isSeekableVod = false

        let targetEngine = resolveEngine(for: rawUrl, preference: settings.enginePreference)
        startStream(urlString: rawUrl, engine: targetEngine)
    }

    func reloadCurrentStream(settings: UserSettings) {
        guard let channel = activeChannel else { return }
        let url = effectiveStreamUrl ?? channel.streamUrl
        playChannel(channel, settings: settings, streamUrlOverride: url, forceReload: true)
    }

    func toggleStreamFormat(settings: UserSettings) {
        guard let channel = activeChannel else { return }
        let current = effectiveStreamUrl ?? channel.streamUrl
        let toggled = StreamUrlHelper.toggleTsHls(current)
        guard toggled != current else {
            reloadCurrentStream(settings: settings)
            return
        }
        playChannel(channel, settings: settings, streamUrlOverride: toggled, forceReload: true)
    }

    func switchEngine(to engine: ActivePlaybackEngine) {
        guard let url = effectiveStreamUrl else { return }
        didAutoFallbackToVlc = (engine == .vlc)
        errorMessage = nil
        startStream(urlString: url, engine: engine)
    }

    func toggleActiveEngine() {
        let next: ActivePlaybackEngine = (activeEngine == .avPlayer) ? .vlc : .avPlayer
        switchEngine(to: next)
    }

    func updateActiveChannelStarred(streamUrl: String, isStarred: Bool) {
        if var ch = activeChannel, ch.streamUrl == streamUrl {
            ch.isStarred = isStarred
            activeChannel = ch
        }
    }

    func play() {
        playWhenReady = true
        if activeEngine == .avPlayer {
            avPlayer.play()
        } else {
            vlcPlayer?.play()
        }
        updateIdleTimer()
        updateNowPlayingInfo()
    }

    func pause() {
        playWhenReady = false
        if activeEngine == .avPlayer {
            avPlayer.pause()
        } else {
            vlcPlayer?.pause()
        }
        isPlaying = false
        isBuffering = false
        updateIdleTimer()
        updateNowPlayingInfo()
    }

    func togglePlayPause() {
        if playWhenReady {
            pause()
        } else {
            play()
        }
    }

    func seek(to seconds: Double) {
        guard isSeekableVod, durationSeconds > 0 else { return }
        let clamped = max(0, min(seconds, durationSeconds))
        currentTimeSeconds = clamped
        if activeEngine == .avPlayer {
            let cm = CMTime(seconds: clamped, preferredTimescale: 600)
            avPlayer.seek(to: cm, toleranceBefore: .zero, toleranceAfter: .zero)
        } else if let vlcPlayer, durationSeconds > 0 {
            vlcPlayer.position = Float(clamped / durationSeconds)
        }
    }

    func seekRelative(_ deltaSeconds: Double) {
        seek(to: currentTimeSeconds + deltaSeconds)
    }

    func cycleResizeMode() -> VideoResizeMode {
        resizeMode = resizeMode.next
        attachedPlayerLayer?.videoGravity = resizeMode.avVideoGravity
        if activeEngine == .vlc {
            applyVlcResizeMode()
        }
        return resizeMode
    }

    func startPictureInPicture(settings: UserSettings) {
        guard AVPictureInPictureController.isPictureInPictureSupported() else { return }

        if activeEngine == .avPlayer {
            startPipIfPossible()
            return
        }

        // Currently on VLC (e.g. .ts stream): if we can switch to .m3u8, transition to AVPlayer and auto-enter PiP
        guard let channel = activeChannel else { return }
        let current = effectiveStreamUrl ?? channel.streamUrl
        let hlsUrl = StreamUrlHelper.toHlsIfPossible(current)
        if StreamUrlHelper.isAvPlayerNativeFriendly(hlsUrl) {
            pendingPipAfterAvReady = true
            streamUrlOverride = (hlsUrl == channel.streamUrl) ? nil : hlsUrl
            applySettings(settings)
            startStream(urlString: hlsUrl, engine: .avPlayer)
        }
    }

    private func startPipIfPossible() {
        guard let pipController, pipController.isPictureInPicturePossible else { return }
        pipController.startPictureInPicture()
    }

    func stopAndClear() {
        stopInternal()
        activeChannel = nil
        streamUrlOverride = nil
        currentLoadedUrl = nil
        errorMessage = nil
        videoWidth = 0
        videoHeight = 0
        currentTimeSeconds = 0
        durationSeconds = 0
        isSeekableVod = false
        clearNowPlayingInfo()
        updateIdleTimer()
    }

    // MARK: - Internal Engine Control

    private func resolveEngine(for url: String, preference: PlaybackEnginePreference) -> ActivePlaybackEngine {
        switch preference {
        case .vlc:
            return .vlc
        case .avPlayer:
            return .avPlayer
        case .auto:
            return StreamUrlHelper.isAvPlayerNativeFriendly(url) ? .avPlayer : .vlc
        }
    }

    private func startStream(urlString: String, engine: ActivePlaybackEngine) {
        guard let url = URL(string: urlString) else {
            errorMessage = "Invalid stream URL"
            return
        }

        configureAudioSession()
        stopInternal()

        currentLoadedUrl = urlString
        activeEngine = engine
        playWhenReady = true
        isBuffering = true
        isPlaying = false
        errorMessage = nil

        pipController?.canStartPictureInPictureAutomaticallyFromInline = pipEnabledSetting && engine == .avPlayer

        switch engine {
        case .avPlayer:
            startAvPlayer(url: url)
        case .vlc:
            startVlcPlayer(url: url)
        }

        updateIdleTimer()
        updateNowPlayingInfo()
    }

    private func startAvPlayer(url: URL) {
        let headers = ["User-Agent": currentUserAgent]
        let asset = AVURLAsset(url: url, options: ["AVURLAssetHTTPHeaderFieldsKey": headers])
        let item = AVPlayerItem(asset: asset)
        item.preferredForwardBufferDuration = currentBufferPreset.forwardBufferSeconds

        avItemStatusObs = item.observe(\.status, options: [.new]) { [weak self] item, _ in
            Task { @MainActor [weak self] in
                guard let self, self.activeEngine == .avPlayer else { return }
                switch item.status {
                case .failed:
                    let reason = item.error?.localizedDescription ?? "Stream failed to open"
                    self.handleAvPlayerFailure(reason: reason)
                case .readyToPlay:
                    self.errorMessage = nil
                default:
                    break
                }
            }
        }

        avPresentationSizeObs = item.observe(\.presentationSize, options: [.new]) { [weak self] item, _ in
            Task { @MainActor [weak self] in
                guard let self, self.activeEngine == .avPlayer else { return }
                let size = item.presentationSize
                if size.width > 0 && size.height > 0 {
                    self.videoWidth = Int(size.width)
                    self.videoHeight = Int(size.height)
                }
            }
        }

        avFailedNotificationObs = NotificationCenter.default.addObserver(
            forName: .AVPlayerItemFailedToPlayToEndTime,
            object: item,
            queue: .main
        ) { [weak self] notif in
            let err = notif.userInfo?[AVPlayerItemFailedToPlayToEndTimeErrorKey] as? Error
            Task { @MainActor [weak self] in
                guard let self, self.activeEngine == .avPlayer else { return }
                self.handleAvPlayerFailure(reason: err?.localizedDescription ?? "Playback interrupted")
            }
        }

        attachedPlayerLayer?.player = avPlayer
        attachedPlayerLayer?.videoGravity = resizeMode.avVideoGravity
        avPlayer.replaceCurrentItem(with: item)
        avPlayer.play()
    }

    private func handleAvPlayerFailure(reason: String) {
        // Auto-fallback to VLCKit if engine preference is Auto and we haven't tried VLC yet
        if currentEnginePreference == .auto && !didAutoFallbackToVlc, let url = currentLoadedUrl {
            didAutoFallbackToVlc = true
            pendingPipAfterAvReady = false
            startStream(urlString: url, engine: .vlc)
            return
        }
        isBuffering = false
        isPlaying = false
        errorMessage = reason
        updateIdleTimer()
    }

    private func startVlcPlayer(url: URL) {
        let player: VLCMediaPlayer
        if let existing = vlcPlayer {
            player = existing
        } else {
            player = VLCMediaPlayer()
            player.delegate = self
            vlcPlayer = player
        }

        if let vlcView = attachedVlcView {
            player.drawable = vlcView
        }

        let media = VLCMedia(url: url)
        media.addOption(":http-user-agent=\(currentUserAgent)")
        media.addOption(":network-caching=\(currentBufferPreset.minBufferMs)")
        media.addOption(":live-caching=\(currentBufferPreset.minBufferMs)")
        media.addOption(":clock-jitter=0")
        media.addOption(":http-reconnect=true")
        media.addOption(":avcodec-hw=any")

        player.media = media
        applyVlcResizeMode()
        player.play()

        vlcPollTimer?.invalidate()
        vlcPollTimer = Timer.scheduledTimer(withTimeInterval: 0.5, repeats: true) { [weak self] _ in
            Task { @MainActor [weak self] in
                self?.pollVlcState()
            }
        }
    }

    private func pollVlcState() {
        guard activeEngine == .vlc, let player = vlcPlayer else { return }

        let size = player.videoSize
        if size.width > 0 && size.height > 0 {
            let w = Int(size.width)
            let h = Int(size.height)
            if w != videoWidth || h != videoHeight {
                videoWidth = w
                videoHeight = h
                applyVlcResizeMode()
            }
        }

        let totalMs = Double(player.media?.length.intValue ?? 0)
        let currentMs = Double(player.time.intValue)
        let isLive = activeChannel?.contentType == "LIVE" || totalMs <= 0 || !player.isSeekable
        if !isLive {
            isSeekableVod = true
            durationSeconds = totalMs / 1000.0
            currentTimeSeconds = max(0, min(currentMs / 1000.0, durationSeconds))
        } else {
            isSeekableVod = false
            durationSeconds = 0
            currentTimeSeconds = 0
        }
    }

    private func applyVlcResizeMode() {
        guard let player = vlcPlayer else { return }
        pendingVlcResizeWorkItem?.cancel()

        switch resizeMode {
        case .fit:
            player.videoAspectRatio = nil
            player.videoCropGeometry = nil
        case .zoom:
            player.videoAspectRatio = nil
            if lastDrawableSize.width > 1 && lastDrawableSize.height > 1 {
                let ratio = "\(Int(lastDrawableSize.width)):\(Int(lastDrawableSize.height))"
                ratio.withCString { cStr in
                    player.videoCropGeometry = UnsafeMutablePointer(mutating: cStr)
                }
            }
        case .stretch:
            player.videoCropGeometry = nil
            if lastDrawableSize.width > 1 && lastDrawableSize.height > 1 {
                let ratio = "\(Int(lastDrawableSize.width)):\(Int(lastDrawableSize.height))"
                ratio.withCString { cStr in
                    player.videoAspectRatio = UnsafeMutablePointer(mutating: cStr)
                }
            }
        }
    }

    private func stopInternal() {
        avItemStatusObs?.invalidate()
        avItemStatusObs = nil
        avPresentationSizeObs?.invalidate()
        avPresentationSizeObs = nil
        if let obs = avFailedNotificationObs {
            NotificationCenter.default.removeObserver(obs)
            avFailedNotificationObs = nil
        }
        avPlayer.pause()
        avPlayer.replaceCurrentItem(with: nil)

        vlcPollTimer?.invalidate()
        vlcPollTimer = nil
        vlcPlayer?.stop()
        vlcPlayer?.media = nil

        isPlaying = false
        playWhenReady = false
        isBuffering = false
    }

    private func updateIdleTimer() {
        UIApplication.shared.isIdleTimerDisabled = (isPlaying || isBuffering) && activeChannel != nil
    }

    private func updateNowPlayingInfo() {
        guard let channel = activeChannel else {
            clearNowPlayingInfo()
            return
        }
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: channel.name,
            MPMediaItemPropertyArtist: channel.groupName,
            MPNowPlayingInfoPropertyPlaybackRate: isPlaying ? 1.0 : 0.0,
            MPNowPlayingInfoPropertyIsLiveStream: channel.contentType == "LIVE"
        ]
        if isSeekableVod && durationSeconds > 0 {
            info[MPMediaItemPropertyPlaybackDuration] = durationSeconds
            info[MPNowPlayingInfoPropertyElapsedPlaybackTime] = currentTimeSeconds
        }
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
    }

    private func clearNowPlayingInfo() {
        MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
    }
}

// MARK: - VLCMediaPlayerDelegate

extension PlayerManager: VLCMediaPlayerDelegate {
    nonisolated func mediaPlayerStateChanged(_ aNotification: Notification) {
        Task { @MainActor [weak self] in
            guard let self, self.activeEngine == .vlc, let player = self.vlcPlayer else { return }
            switch player.state {
            case .opening, .buffering:
                self.isBuffering = true
                self.updateIdleTimer()
            case .playing:
                self.isPlaying = true
                self.isBuffering = false
                self.errorMessage = nil
                self.updateIdleTimer()
                self.updateNowPlayingInfo()
            case .paused:
                self.isPlaying = false
                self.isBuffering = false
                self.updateIdleTimer()
                self.updateNowPlayingInfo()
            case .error:
                self.isPlaying = false
                self.isBuffering = false
                self.errorMessage = "VLC couldn't open this stream. Try switching TS / HLS or retrying."
                self.updateIdleTimer()
            case .ended:
                self.isPlaying = false
                self.isBuffering = false
                self.updateIdleTimer()
            case .stopped:
                self.isPlaying = false
                self.isBuffering = false
                self.updateIdleTimer()
            default:
                break
            }
        }
    }
}

// MARK: - AVPictureInPictureControllerDelegate

extension PlayerManager: AVPictureInPictureControllerDelegate {
    nonisolated func pictureInPictureControllerWillStartPictureInPicture(_ pictureInPictureController: AVPictureInPictureController) {
        Task { @MainActor [weak self] in
            self?.isInPipMode = true
        }
    }

    nonisolated func pictureInPictureControllerDidStopPictureInPicture(_ pictureInPictureController: AVPictureInPictureController) {
        Task { @MainActor [weak self] in
            self?.isInPipMode = false
        }
    }

    nonisolated func pictureInPictureController(
        _ pictureInPictureController: AVPictureInPictureController,
        restoreUserInterfaceForPictureInPictureStopWithCompletionHandler completionHandler: @escaping (Bool) -> Void
    ) {
        Task { @MainActor [weak self] in
            self?.isInPipMode = false
            completionHandler(true)
        }
    }
}
