import ParchmentKit
import UIKit

/// The Home Screen icon's quick actions: Search and Directions from Info.plist, then *Directions to* the first two
/// frequents, rebuilt with the Spotlight index. Each carries the app link it opens.
enum QuickActions {
    static let linkKey = "link"
    static let directionsToType = "app.parchment.directions-to"
    /// The system shows four actions; the two static ones come first.
    static let maxFrequents = 2

    private static var pending: UIApplicationShortcutItem?

    static func items(_ snapshot: PlatformSnapshot?) -> [UIApplicationShortcutItem] {
        (snapshot?.frequents ?? []).prefix(maxFrequents).map { frequent in
            let link = AppLinks.directions(to: .init(coordinates: frequent.coordinates, name: frequent.name, mode: snapshot?.mode))
            return UIApplicationShortcutItem(type: directionsToType, localizedTitle: t("platform.shortcuts.directionsTo", ["place": frequent.name]),
                                             localizedSubtitle: nil, icon: UIApplicationShortcutIcon(systemImageName: FrequentEntity.symbol(frequent.type)),
                                             userInfo: [linkKey: link.absoluteString as NSString])
        }
    }

    static func update(_ snapshot: PlatformSnapshot?) {
        UIApplication.shared.shortcutItems = items(snapshot)
    }

    static func link(_ item: UIApplicationShortcutItem) -> URL? {
        (item.userInfo?[linkKey] as? String).flatMap(URL.init(string:))
    }

    /// A cold launch waits for the scene to come to the front, so the router is up.
    static func launched(with item: UIApplicationShortcutItem) { pending = item }

    static func openPending() {
        guard let item = pending else { return }
        pending = nil
        open(item)
    }

    @discardableResult
    static func open(_ item: UIApplicationShortcutItem) -> Bool {
        guard let url = link(item) else { return false }
        PlatformLinks.open(url)
        return true
    }
}

/// Quick actions reach the scene, which SwiftUI has no API for.
final class ParchmentSceneDelegate: NSObject, UIWindowSceneDelegate {
    func scene(_ scene: UIScene, willConnectTo session: UISceneSession, options connectionOptions: UIScene.ConnectionOptions) {
        if let item = connectionOptions.shortcutItem { QuickActions.launched(with: item) }
        if let scene = scene as? UIWindowScene { LaunchCover.install(on: scene) }
    }

    func sceneDidBecomeActive(_ scene: UIScene) {
        QuickActions.openPending()
    }

    func windowScene(_ windowScene: UIWindowScene, performActionFor shortcutItem: UIApplicationShortcutItem) async -> Bool {
        QuickActions.open(shortcutItem)
    }
}
