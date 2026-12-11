import CoreLocation
import Foundation
import ParchmentKit
import UIKit

/// The Location Push Service Extension (20h-c): wakes for a friend's request or a locate without launching the app,
/// takes one fix under the same power rules, and sends it as the app would. It links only CoreLocation, CryptoKit and
/// the shared crypto and `LocationData` files, to stay inside the extension's memory cap.
final class LocationPushService: NSObject, CLLocationPushServiceExtension {
    private var completion: (() -> Void)?

    func didReceiveLocationPushPayload(_ payload: [String: Any], completion: @escaping () -> Void) {
        self.completion = completion
        guard let requestId = payload["r"] as? String else { return finish() }
        Task {
            await answer(requestId)
            finish()
        }
    }

    func serviceExtensionWillTerminate() {
        finish()
    }

    private func finish() {
        completion?()
        completion = nil
    }

    private func answer(_ requestId: String) async {
        guard RequestLedger().claim(requestId), let cache = LocationPushCache.read(), let seed = LocationPushCache.seed() else { return }
        let api = ApiClient(timeout: 10)
        api.baseURL = cache.server
        api.setSessionToken(SharedSessionStore().token(for: cache.server), for: cache.server)
        struct Resolved: Decodable { var kind: String; var viewers: [String] }
        guard let request: Resolved = try? await api.get("location/e2ee/requests/\(requestId)"),
              let location = await OneShotLocator.fix()
        else { return }
        var fix = LocationData(
            lat: location.coordinate.latitude, lng: location.coordinate.longitude, accuracy: location.horizontalAccuracy,
            heading: location.course >= 0 ? location.course : nil, speed: location.speed >= 0 ? location.speed : nil,
            timestamp: (location.timestamp.timeIntervalSince1970 * 1000).rounded())
        UIDevice.current.isBatteryMonitoringEnabled = true
        if UIDevice.current.batteryLevel >= 0 {
            fix.battery = Double(UIDevice.current.batteryLevel)
            fix.batteryCharging = UIDevice.current.batteryState == .charging || UIDevice.current.batteryState == .full
        }
        if cache.isPrimary { await broadcast(fix, cache: cache, seed: seed, viewers: request.viewers, requestId: requestId, api: api) }
        await report(fix, cache: cache, seed: seed, api: api)
    }

    /// Every active share, or only the viewers while the user lets friends check on request.
    private func broadcast(_ fix: LocationData, cache: LocationPushCache, seed: Data, viewers: [String], requestId: String,
                           api: ApiClient) async {
        struct Item: Encodable { var forFriendHandle: String; var encryptedLocation: String; var nonce: String; var requestId: String }
        struct Body: Encodable { var locations: [Item] }
        guard let keys = try? KeyDerivation.keys(seed: seed) else { return }
        let asked = Set(viewers.map(Handle.canonical))
        let plaintext = fix.jsonText
        let items: [Item] = cache.friends.compactMap { friend in
            guard let key = friend.encryptionKey.flatMap({ Data(base64Encoded: $0) }),
                  !cache.notifyOnLook || asked.contains(Handle.canonical(friend.handle)) else { return nil }
            let sentAt = ISODate.format(.now)
            let binding = FriendShare.Binding(sender: cache.handle, recipient: friend.handle, timestamp: sentAt)
            guard let blob = try? FriendShare.encrypt(plaintext, signingPrivateKey: keys.signingPrivateKey, recipientEncryptionKey: key,
                                                      binding: binding) else { return nil }
            return Item(forFriendHandle: friend.handle, encryptedLocation: blob, nonce: sentAt, requestId: requestId)
        }
        guard !items.isEmpty else { return }
        _ = try? await api.post("location/e2ee/update", body: Body(locations: items))
    }

    private func report(_ fix: LocationData, cache: LocationPushCache, seed: Data, api: ApiClient) async {
        struct Body: Encodable { var encryptedLocation: String; var nonce: String }
        let nonce = ISODate.format(.now)
        guard let sealed = try? DeviceEncryption.sealLocation(fix, seed: seed, userId: cache.userId, deviceId: cache.deviceId, nonce: nonce)
        else { return }
        _ = try? await api.post("devices/current/location", body: Body(encryptedLocation: sealed, nonce: nonce))
    }
}
