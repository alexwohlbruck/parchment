import Foundation
import UserNotifications

/// "{name} checked your location" (20h-d). The server's alert push carries it; the Notification Service Extension names
/// the viewer and adds their handle, which a tap opens.
enum LookNotifications {
    static let viewerKey = "viewer"

    /// Asked directly when the setting turns on; false when the user declined.
    static func requestAuthorization() async -> Bool {
        (try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound])) ?? false
    }

    /// The friend to open for a tapped look notification.
    static func viewer(in userInfo: [AnyHashable: Any]) -> String? {
        guard userInfo["t"] as? String == "look" else { return nil }
        return userInfo[viewerKey] as? String
    }
}
