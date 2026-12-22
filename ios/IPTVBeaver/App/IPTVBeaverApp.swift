import SwiftUI

@main
struct IPTVBeaverApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate
    @StateObject private var playerManager: PlayerManager
    @StateObject private var viewModel: MainViewModel

    init() {
        let repository = IptvRepository()
        let pm = PlayerManager()
        _playerManager = StateObject(wrappedValue: pm)
        _viewModel = StateObject(wrappedValue: MainViewModel(repository: repository, playerManager: pm))
    }

    var body: some Scene {
        WindowGroup {
            MainView(viewModel: viewModel, playerManager: playerManager)
                .preferredColorScheme(.dark)
        }
    }
}
