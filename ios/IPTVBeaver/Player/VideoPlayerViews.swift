import AVFoundation
import AVKit
import SwiftUI
import UIKit

/// Hosts both an AVPlayerLayer (for native HLS/MP4 + PiP + AirPlay) and a VLC drawable UIView
/// inside a single zero-flicker container.
struct HybridVideoSurfaceView: UIViewRepresentable {
    @ObservedObject var playerManager: PlayerManager

    func makeUIView(context: Context) -> HybridVideoContainerUIView {
        let view = HybridVideoContainerUIView()
        view.backgroundColor = .black
        playerManager.attachAvPlayerLayer(view.avPlayerLayer)
        playerManager.attachVlcDrawable(view.vlcContainer)
        view.onBoundsChange = { [weak playerManager] size in
            Task { @MainActor in
                playerManager?.updateDrawableSize(size)
            }
        }
        return view
    }

    func updateUIView(_ uiView: HybridVideoContainerUIView, context: Context) {
        let isAv = playerManager.activeEngine == .avPlayer
        uiView.avContainer.isHidden = !isAv
        uiView.vlcContainer.isHidden = isAv
        uiView.avPlayerLayer.videoGravity = playerManager.resizeMode.avVideoGravity
        playerManager.attachAvPlayerLayer(uiView.avPlayerLayer)
        if !isAv {
            playerManager.attachVlcDrawable(uiView.vlcContainer)
        }
    }
}

final class HybridVideoContainerUIView: UIView {
    let avContainer = AVPlayerLayerHostView()
    let vlcContainer = UIView()
    var onBoundsChange: ((CGSize) -> Void)?

    var avPlayerLayer: AVPlayerLayer {
        avContainer.playerLayer
    }

    override init(frame: CGRect) {
        super.init(frame: frame)
        backgroundColor = .black
        clipsToBounds = true

        avContainer.backgroundColor = .black
        avContainer.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        avContainer.frame = bounds
        addSubview(avContainer)

        vlcContainer.backgroundColor = .black
        vlcContainer.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        vlcContainer.frame = bounds
        addSubview(vlcContainer)
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    override func layoutSubviews() {
        super.layoutSubviews()
        avContainer.frame = bounds
        vlcContainer.frame = bounds
        onBoundsChange?(bounds.size)
    }
}

final class AVPlayerLayerHostView: UIView {
    override class var layerClass: AnyClass { AVPlayerLayer.self }

    var playerLayer: AVPlayerLayer {
        layer as! AVPlayerLayer
    }
}

/// Native iOS AirPlay button styled cleanly for dark top bars and player overlays.
struct AirPlayRoutePickerButton: UIViewRepresentable {
    var tintColor: UIColor = .white
    var activeTintColor: UIColor = UIColor(red: 0.729, green: 0.765, blue: 1.0, alpha: 1.0)

    func makeUIView(context: Context) -> AVRoutePickerView {
        let picker = AVRoutePickerView()
        picker.tintColor = tintColor
        picker.activeTintColor = activeTintColor
        picker.prioritizesVideoDevices = true
        picker.backgroundColor = .clear
        return picker
    }

    func updateUIView(_ uiView: AVRoutePickerView, context: Context) {
        uiView.tintColor = tintColor
        uiView.activeTintColor = activeTintColor
    }
}
