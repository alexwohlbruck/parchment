import UIKit

@MainActor
enum Frontmost {
    static var window: UIWindow? {
        UIApplication.shared.connectedScenes.compactMap { ($0 as? UIWindowScene)?.keyWindow }.first
    }

    /// What a UIKit controller is presented from, above any sheet already up.
    static var viewController: UIViewController? {
        guard var top = window?.rootViewController else { return nil }
        while let next = top.presentedViewController, !next.isBeingDismissed { top = next }
        return top
    }
}
