import SwiftUI

@main
struct ParchmentApp: App {
    init() {
        PreferencesStore.shared.follow(AuthStore.shared)
    }

    var body: some Scene {
        WindowGroup {
            AppView()
        }
    }
}
