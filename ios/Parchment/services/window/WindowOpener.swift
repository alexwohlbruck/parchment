import SwiftUI
import UIKit

/// Opens pages in windows of their own, where the device has more than one (iPad and Mac).
@MainActor
enum WindowOpener {
    static var isAvailable: Bool { UIApplication.shared.supportsMultipleScenes }

    static func open(_ route: AppRoute) {
        let request = UISceneSessionActivationRequest(role: .windowApplication,
                                                      userActivity: WindowActivity.make(path: RouteParser.path(for: route)))
        UIApplication.shared.activateSceneSession(for: request) { error in
            BannerStore.shared.error(error.localizedDescription)
        }
    }

    /// An item dragged out to the screen's edge becomes a window on its page.
    static func itemProvider(for route: AppRoute) -> NSItemProvider {
        let provider = NSItemProvider()
        provider.registerObject(WindowActivity.make(path: RouteParser.path(for: route)), visibility: .all)
        return provider
    }
}

extension WindowActivity {
    /// Each window comes back on its own page where there can be more than one.
    @MainActor static var restoresPages: Bool { WindowOpener.isAvailable }
}
