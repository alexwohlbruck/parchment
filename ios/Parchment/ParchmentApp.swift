import SwiftUI

@main
struct ParchmentApp: App {
    init() {
        AuthBootstrap.shared.install()
    }

    var body: some Scene {
        WindowGroup {
            AppView()
        }
    }
}
