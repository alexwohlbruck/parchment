import Foundation
import ParchmentKit
import UserNotifications

/// Names the friend in a look notification (20h-d): the server's alert carries only a request id and a generic line,
/// so this resolves the id and finds the viewer's name in `location-push.json`. If it can't, the generic line stands.
nonisolated final class NotificationService: UNNotificationServiceExtension, @unchecked Sendable {
    private var content: UNMutableNotificationContent?
    private var deliver: ((UNNotificationContent) -> Void)?

    override func didReceive(_ request: UNNotificationRequest, withContentHandler contentHandler: @escaping (UNNotificationContent) -> Void) {
        let content = request.content.mutableCopy() as? UNMutableNotificationContent
        self.content = content
        deliver = contentHandler
        guard let content, content.userInfo["t"] as? String == "look", let requestId = content.userInfo["r"] as? String else {
            return finish()
        }
        Task { @MainActor [self] in
            let viewer = await Self.viewer(of: requestId)
            named(viewer)
        }
    }

    private func named(_ viewer: (handle: String, name: String?)?) {
        if let viewer, let content {
            content.userInfo["viewer"] = viewer.handle
            content.body = viewer.name.map { t("friends.looks.notification", ["name": $0]) } ?? t("friends.looks.notificationGeneric")
        }
        finish()
    }

    override func serviceExtensionTimeWillExpire() {
        finish()
    }

    private func finish() {
        if let content { deliver?(content) }
        deliver = nil
    }

    @MainActor private static func viewer(of requestId: String) async -> (handle: String, name: String?)? {
        guard let cache = LocationPushCache.read() else { return nil }
        let api = ApiClient(timeout: 5)
        api.baseURL = cache.server
        api.setSessionToken(SharedSessionStore().token(for: cache.server), for: cache.server)
        struct Resolved: Decodable { var viewers: [String] }
        guard let resolved: Resolved = try? await api.get("location/e2ee/requests/\(requestId)"), let handle = resolved.viewers.first
        else { return nil }
        return (handle, cache.name(of: handle))
    }
}
