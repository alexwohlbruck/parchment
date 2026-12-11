import CoreLocation
import Foundation
import UIKit
import UserNotifications

/// The device's push tokens (20h-b): `apns` for look notifications and `apns-location` for the Location Push Service
/// Extension. Each is off until its capability is granted (`ParchmentPush` and `ParchmentLocationPush` in Info.plist,
/// from the `PARCHMENT_PUSH` and `PARCHMENT_LOCATION_PUSH` build settings), so builds without them register nothing.
@MainActor
final class PushRegistration {
    static let shared = PushRegistration()

    private let service = DevicesService()
    private let manager = CLLocationManager()
    private var apnsToken: String?

    static var pushEnabled: Bool { flag("ParchmentPush") }
    static var locationPushEnabled: Bool { flag("ParchmentLocationPush") }

    private static func flag(_ key: String) -> Bool {
        (Bundle.main.object(forInfoDictionaryKey: key) as? String).map { $0 == "YES" } ?? false
    }

    /// `sandbox` for debug and Xcode-installed builds, from the `aps-environment` the build was signed with.
    private static var environment: String {
        #if DEBUG
        "sandbox"
        #else
        "production"
        #endif
    }

    /// On every launch and whenever the location permission changes.
    func refresh() async {
        if Self.pushEnabled { UIApplication.shared.registerForRemoteNotifications() }
        await refreshLocationPush()
    }

    func didRegister(deviceToken: Data) {
        apnsToken = deviceToken.map { String(format: "%02x", $0) }.joined()
        Task { await uploadApns() }
    }

    private func uploadApns() async {
        guard let apnsToken else { return }
        try? await service.setPushToken(.init(kind: .apns, token: apnsToken, environment: Self.environment, capabilities: []))
    }

    /// Registered only with Always; a downgrade stops monitoring and removes the token. The Mac has no location pushes.
    private func refreshLocationPush() async {
        #if targetEnvironment(macCatalyst)
        DevicesStore.shared.setPushRoute(false)
        #else
        let always = manager.authorizationStatus == .authorizedAlways
        guard Self.locationPushEnabled, always else {
            DevicesStore.shared.setPushRoute(false)
            if Self.locationPushEnabled {
                manager.stopMonitoringLocationPushes()
                try? await service.removePushToken(.apnsLocation)
            }
            return
        }
        let token: Data? = await withCheckedContinuation { continuation in
            manager.startMonitoringLocationPushes { token, _ in continuation.resume(returning: token) }
        }
        guard let token else { return DevicesStore.shared.setPushRoute(false) }
        let hex = token.map { String(format: "%02x", $0) }.joined()
        do {
            try await service.setPushToken(.init(kind: .apnsLocation, token: hex, environment: Self.environment, capabilities: ["locate"]))
            DevicesStore.shared.setPushRoute(DevicesStore.shared.push.ios)
        } catch {
            DevicesStore.shared.setPushRoute(false)
        }
        #endif
    }
}
