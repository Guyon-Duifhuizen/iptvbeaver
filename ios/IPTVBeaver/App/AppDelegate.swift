import UIKit

final class AppDelegate: NSObject, UIApplicationDelegate {
    static var orientationLock: UIInterfaceOrientationMask = .all

    func application(
        _ application: UIApplication,
        supportedInterfaceOrientationsFor window: UIWindow?
    ) -> UIInterfaceOrientationMask {
        if UIDevice.current.userInterfaceIdiom == .pad {
            return .all
        }
        return Self.orientationLock
    }

    @MainActor
    static func setFullscreenOrientation(_ fullscreen: Bool) {
        guard UIDevice.current.userInterfaceIdiom == .phone else { return }

        if fullscreen {
            orientationLock = .allButUpsideDown
            requestOrientation(.landscapeRight)
        } else {
            orientationLock = .portrait
            requestOrientation(.portrait)
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
                orientationLock = .allButUpsideDown
            }
        }
    }

    @MainActor
    private static func requestOrientation(_ target: UIInterfaceOrientation) {
        if #available(iOS 16.0, *) {
            guard let windowScene = UIApplication.shared.connectedScenes
                .compactMap({ $0 as? UIWindowScene })
                .first else { return }
            let mask: UIInterfaceOrientationMask = (target == .portrait) ? .portrait : .landscapeRight
            windowScene.requestGeometryUpdate(.iOS(interfaceOrientations: mask)) { _ in }
            windowScene.windows.first?.rootViewController?.setNeedsUpdateOfSupportedInterfaceOrientations()
        } else {
            UIDevice.current.setValue(target.rawValue, forKey: "orientation")
            UIViewController.attemptRotationToDeviceOrientation()
        }
    }
}
