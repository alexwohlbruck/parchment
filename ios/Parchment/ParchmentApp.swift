import SwiftUI

@main
struct ParchmentApp: App {
    init() {
        AuthBootstrap.shared.install()
        PreferencesStore.shared.follow(AuthStore.shared)
    }

    var body: some Scene {
        WindowGroup {
            AppView()
        }
    }
}
