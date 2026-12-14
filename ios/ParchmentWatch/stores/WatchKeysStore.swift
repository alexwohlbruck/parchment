import Foundation
import Observation
import os
import ParchmentKit

/// 31m on the watch: the read keys the phone sent, and what they open with the watch's own session: friends' locations,
/// private collections and synced recents. What they open stays in memory; the keys stay in the Keychain until a wipe.
@Observable
final class WatchKeysStore {
    static let shared = WatchKeysStore()

    private(set) var keys: WatchKeyBundle?
    /// Nil until the first poll answers, so the phone's last list shows meanwhile.
    private(set) var friends: [WatchContext.Friend]?
    private(set) var collections: [WatchCollection] = []
    private(set) var recents: [WatchContext.Recent] = []

    @ObservationIgnored private let vault: WatchKeyVault
    @ObservationIgnored private let log = Logger(subsystem: "app.parchment", category: "watch-keys")
    /// A bundle that arrived before the watch had a session to check it against.
    @ObservationIgnored private var pending: WatchKeyEnvelope?
    @ObservationIgnored private var openedAt: Date?

    /// Friends are polled this often while their screen is open, never in the background.
    static let friendsPoll: Duration = .seconds(60)

    private nonisolated struct Identity: Decodable {
        var signingKey: String?
        var encryptionKey: String?
        var kmVersion: Int?
    }

    private nonisolated struct Scope: Encodable {
        var scope: String?

        func encode(to encoder: Encoder) throws {
            var container = encoder.container(keyedBy: CodingKeys.self)
            try container.encode(scope, forKey: .scope)
        }

        enum CodingKeys: String, CodingKey { case scope }
    }

    init(vault: WatchKeyVault = WatchKeyVault()) {
        self.vault = vault
        keys = vault.bundle
    }

    var hasKeys: Bool { keys != nil }

    /// Announced in the watch's hello; nil when the watch has no passcode to protect keys with.
    var linkPublicKey: String? {
        let key = vault.linkPublicKey()?.base64EncodedString()
        if key == nil { log.notice("no link key: the Keychain refused it") }
        return key
    }

    func receive(_ envelope: WatchKeyEnvelope) async {
        let session = WatchSessionStore.shared
        guard session.isSignedIn else { return pending = envelope }
        pending = nil
        guard let identity: Identity = try? await session.api.get("/users/me/identity"),
              let signing = identity.signingKey.flatMap({ Data(base64Encoded: $0) }),
              let encryption = identity.encryptionKey.flatMap({ Data(base64Encoded: $0) })
        else { return log.notice("keys not checked: no identity") }
        let bundle: WatchKeyBundle
        do {
            bundle = try vault.store(envelope, deviceId: WatchDevice.id, identitySigningKey: signing, identityEncryptionKey: encryption)
        } catch {
            return log.notice("keys refused: \(String(describing: error), privacy: .public)")
        }
        guard WatchKeys.isCurrent(bundle, serverKmVersion: identity.kmVersion) else { return wipe(.keysRotated) }
        keys = bundle
        log.notice("keys stored: \(bundle.collectionKeys.count, privacy: .public) collections, \(bundle.friendKeys.count, privacy: .public) friends")
        _ = try? await session.api.put("/auth/sessions/current/key-scope", body: Scope(scope: "watch-read"))
        await refreshLibrary()
    }

    /// A session arrived: a bundle that came first is checked now.
    func signedIn() {
        guard let pending else { return }
        Task { await receive(pending) }
    }

    /// Keys from before a rotation open nothing new.
    func check(kmVersion: Int?) {
        guard let keys, !WatchKeys.isCurrent(keys, serverKmVersion: kmVersion) else { return }
        wipe(.keysRotated)
    }

    func wipe(_ reason: WatchKeyWipe) {
        let had = keys != nil
        vault.wipe()
        log.notice("keys wiped: \(reason.rawValue, privacy: .public)")
        keys = nil
        pending = nil
        openedAt = nil
        friends = nil
        collections = []
        recents = []
        WatchContextStore.shared.privateDataChanged()
        switch reason {
        case .signedOut, .sessionRevoked:
            break
        case .turnedOff, .keysRotated, .unpaired:
            if had { Task { _ = try? await WatchSessionStore.shared.api.put("/auth/sessions/current/key-scope", body: Scope(scope: nil)) } }
            PhoneLink.shared.sayHello(now: true)
        }
    }

    func refreshFriends() async {
        guard let keys, WatchSessionStore.shared.isSignedIn,
              let response: FriendsResponse = try? await WatchSessionStore.shared.api.get("/location/e2ee/friends"),
              self.keys == keys
        else { return }
        friends = WatchPrivateData.friends(response.locations, keys: keys)
        WatchContextStore.shared.privateDataChanged()
    }

    /// Private collections with their places, 13d's synced recents and friends' latest locations, on open. What they
    /// open is kept in memory only, so a relaunch fetches again whatever `maxAge` says.
    func refreshLibrary(maxAge: TimeInterval = 0, now: Date = .now) async {
        guard let keys, WatchSessionStore.shared.isSignedIn else { return }
        if let openedAt, now.timeIntervalSince(openedAt) < maxAge { return }
        openedAt = now
        async let friendsFetched: Void = refreshFriends()
        let api = WatchSessionStore.shared.api
        async let rows: [WatchCollectionRow]? = try? api.get("/library/collections")
        async let shared: [WatchCollectionRow]? = try? api.get("/library/collections/shared-with-me")
        async let blob: BlobEnvelope? = try? api.getIfPresent("/users/me/blobs/\(WatchPrivateData.placesBlob)")
        let sealed = ((await rows) ?? []) + ((await shared) ?? []).filter { $0.isPrivate }
        let readable = sealed.filter { $0.isPrivate && $0.archivedAt == nil && keys.collectionKey($0.id, version: $0.metadataKeyVersion ?? 1) != nil }
        let points = await withTaskGroup(of: (String, [EncryptedPointRow]).self) { group in
            for row in readable {
                group.addTask {
                    let response: PointsResponse? = try? await api.get("/library/collections/\(row.id)/encrypted-points")
                    return (row.id, response?.points ?? [])
                }
            }
            var points: [String: [EncryptedPointRow]] = [:]
            for await (id, rows) in group { points[id] = rows }
            return points
        }
        let envelope = await blob
        _ = await friendsFetched
        guard self.keys == keys else { return }
        collections = WatchPrivateData.collections(readable, points: points, keys: keys)
        recents = WatchPrivateData.recents(envelope.flatMap { WatchPrivateData.blob($0.encryptedBlob, type: WatchPrivateData.placesBlob, keys: keys) })
        WatchContextStore.shared.privateDataChanged()
    }

    private nonisolated struct FriendsResponse: Decodable { var locations: [EncryptedFriendLocation] }
    private nonisolated struct PointsResponse: Decodable { var points: [EncryptedPointRow] }
    private nonisolated struct BlobEnvelope: Decodable { var encryptedBlob: String }
}
