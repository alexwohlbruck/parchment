import Foundation
import ParchmentKit
import WatchKit

/// The watch's push route (31j). It registers as a device only to hold its APNs token, so a session revoked anywhere
/// wipes the watch at once, even with the app closed. Off until the build has Push Notifications (`ParchmentPush`).
enum WatchPush {
    static var enabled: Bool { Bundle.main.object(forInfoDictionaryKey: "ParchmentPush") as? String == "YES" }

    private static var environment: String {
        #if DEBUG
        "sandbox"
        #else
        "production"
        #endif
    }

    private struct Registration: Encodable {
        var deviceId: String
        var platform = "watchos"
        var formFactor = "watch"
        var appVersion: String
        var osVersion: String
    }

    private struct Token: Encodable {
        var kind = "apns"
        var token: String
        var environment: String
        var capabilities: [String] = []
    }

    static func register() {
        guard enabled, WatchSessionStore.shared.isSignedIn else { return }
        WKApplication.shared().registerForRemoteNotifications()
    }

    static func didRegister(deviceToken: Data) async {
        let session = WatchSessionStore.shared
        guard session.isSignedIn else { return }
        let hex = deviceToken.map { String(format: "%02x", $0) }.joined()
        let device = Registration(deviceId: WatchDevice.id, appVersion: AppInfo.version, osVersion: WKInterfaceDevice.current().systemVersion)
        guard (try? await session.api.post("/devices", body: device) as ApiResponse) != nil else { return }
        _ = try? await session.api.put("/devices/current/push-tokens", body: Token(token: hex, environment: environment))
    }

    private struct Current: Decodable {}

    /// True when the push was ours to act on. A new sign-in on this watch revokes its old session, so the push is
    /// checked against the current one: only a signed-out answer (204, or the 401 the client already handles) wipes.
    static func receive(_ userInfo: [AnyHashable: Any]) async -> Bool {
        guard userInfo["t"] as? String == "sessionRevoked" else { return false }
        let session = WatchSessionStore.shared
        guard session.isSignedIn else { return true }
        do {
            let current: Current? = try await session.api.getIfPresent("/auth/sessions/current")
            if current == nil { session.wipe() }
        } catch {}
        return true
    }
}

final class WatchAppDelegate: NSObject, WKApplicationDelegate {
    func didRegisterForRemoteNotifications(withDeviceToken deviceToken: Data) {
        Task { await WatchPush.didRegister(deviceToken: deviceToken) }
    }

    func didReceiveRemoteNotification(_ userInfo: [AnyHashable: Any]) async -> WKBackgroundFetchResult {
        await WatchPush.receive(userInfo) ? .newData : .noData
    }
}
