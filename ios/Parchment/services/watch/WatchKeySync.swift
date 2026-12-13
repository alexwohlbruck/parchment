import CryptoKit
import Foundation
import Observation
import os
import ParchmentKit

/// 31m: the watch's read keys, sealed to its link key and sent over WatchConnectivity whenever what they open changes:
/// a collection created, rotated or shared, a friend's keys, a key rotation. On by default; turning it off wipes the watch.
@MainActor
final class WatchKeySync {
    static let shared = WatchKeySync()

    private let defaults = UserDefaults.standard
    private var syncing: Task<Void, Never>?
    private var again = false
    private let log = Logger(subsystem: "app.parchment", category: "watch")

    private static let enabledKey = "watch.privateData"
    private static let receiverKey = "watch.keysPublicKey"
    private static let sentKey = "watch.keysSent"

    /// *Friends and private places on your watch*.
    var isOn: Bool {
        get { defaults.object(forKey: Self.enabledKey) as? Bool ?? true }
        set {
            defaults.set(newValue, forKey: Self.enabledKey)
            newValue ? sync() : revoke()
        }
    }

    /// Re-sends whenever collections, friends or the identity's keys change.
    func observe() {
        withObservationTracking {
            _ = CollectionsStore.shared.collections
            _ = FriendsStore.shared.friends
            _ = IdentityStore.shared.keys
            _ = IdentityStore.shared.identity
        } onChange: {
            Task { @MainActor in
                WatchKeySync.shared.observe()
                WatchKeySync.shared.sync()
            }
        }
    }

    /// The watch says hello whenever the phone comes into reach, so a bundle it missed goes again; a new link key (after
    /// a wipe) gets a fresh one.
    func received(_ hello: WatchHello) {
        guard let key = hello.keysPublicKey else { return log.notice("watch can't keep keys (no passcode)") }
        defaults.set(key, forKey: Self.receiverKey)
        defaults.removeObject(forKey: Self.sentKey)
        sync()
    }

    /// Sends a bundle when it differs from the last one sent; cheap to call on every context publish. A call made while
    /// one is under way runs again after it, so a link key that arrives mid-sync isn't lost.
    func sync() {
        guard isOn else { return }
        again = true
        guard syncing == nil else { return }
        syncing = Task {
            defer { syncing = nil }
            while again, !Task.isCancelled {
                again = false
                await send()
            }
        }
    }

    private func send() async {
        guard let deviceId = WatchLinkService.shared.watchDeviceId,
              let receiver = defaults.string(forKey: Self.receiverKey).flatMap({ Data(base64Encoded: $0) }) else { return }
        guard let bundle = await bundle(), let signing = IdentityStore.shared.keys?.signingPrivateKey else {
            return log.notice("watch keys not sent: identity \(String(describing: IdentityStore.shared.status), privacy: .public)")
        }
        let envelope: WatchKeyEnvelope
        do {
            envelope = try WatchKeys.seal(bundle, receiverPublicKey: receiver, deviceId: deviceId, identitySigningKey: signing)
        } catch {
            return log.error("watch keys not sealed: \(String(describing: error), privacy: .public)")
        }
        let fingerprint = Self.fingerprint(bundle, receiver: receiver)
        guard fingerprint != defaults.string(forKey: Self.sentKey), WatchLinkService.shared.deliver(.keys(envelope)) else { return }
        defaults.set(fingerprint, forKey: Self.sentKey)
        log.notice("watch keys sent: \(bundle.collectionKeys.count, privacy: .public) collections, \(bundle.friendKeys.count, privacy: .public) friends")
    }

    /// The switch went off: the watch drops its keys at once, or when it next hears from the phone.
    func revoke() {
        syncing?.cancel()
        syncing = nil
        defaults.removeObject(forKey: Self.sentKey)
        WatchLinkService.shared.deliver(.keysRevoked)
    }

    /// The watch was unpaired or the account closed: the next watch, or account, starts again.
    func forget() {
        syncing?.cancel()
        syncing = nil
        defaults.removeObject(forKey: Self.receiverKey)
        defaults.removeObject(forKey: Self.sentKey)
    }

    private func bundle() async -> WatchKeyBundle? {
        let identity = IdentityStore.shared
        guard identity.status == .ready, let seed = identity.readableSeed, let handle = identity.handle else {
            log.notice("watch keys not sent: seed \(identity.readableSeed != nil, privacy: .public), handle \(identity.handle != nil, privacy: .public)")
            return nil
        }
        guard let userId = AccountScope.shared.current?.userId else {
            log.notice("watch keys not sent: no account open")
            return nil
        }
        let collections = CollectionsStore.shared
        let collectionKeys = collections.collections.filter { $0.isPrivate && !$0.isArchived }.compactMap { collection in
            collections.key(collection).map {
                WatchKeyBundle.CollectionKey(collectionId: collection.id, version: collection.metadataKeyVersion, key: $0,
                                             ownerId: collection.userId ?? userId)
            }
        }
        var friendKeys: [WatchKeyBundle.FriendKey] = []
        for friend in FriendsStore.shared.friends {
            guard let trusted = await FriendKeyPinsStore.shared.trustedKeys(friend), let key = Data(base64Encoded: trusted.signingKey) else { continue }
            friendKeys.append(.init(handle: friend.friendHandle, name: friend.friendName, signingKey: key))
        }
        return try? WatchKeyBundle(seed: seed, userId: userId, handle: handle, collectionKeys: collectionKeys, friendKeys: friendKeys,
                                   kmVersion: identity.identity?.kmVersion ?? 1)
    }

    private static func fingerprint(_ bundle: WatchKeyBundle, receiver: Data) -> String {
        let encoder = JSONEncoder()
        encoder.outputFormatting = .sortedKeys
        let data = (try? encoder.encode(bundle)) ?? Data()
        return Data(SHA256.hash(data: data + receiver)).base64EncodedString()
    }
}
