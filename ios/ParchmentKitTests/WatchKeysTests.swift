import Foundation
import Testing
@testable import ParchmentKit

private let seed = Data((0..<32).map { UInt8($0) })
private let userId = "user-me"
private let me = "me@parchment.test"
private let deviceId = "watch-1"

private final class MemorySecrets: WatchSecretStorage, @unchecked Sendable {
    var items: [String: Data] = [:]
    func read(_ account: String) -> Data? { items[account] }
    func write(_ data: Data, _ account: String) throws { items[account] = data }
    func delete(_ account: String) { items[account] = nil }
}

private func identity() throws -> IdentityKeys { try KeyDerivation.keys(seed: seed) }

private func bundle(collectionKeys: [WatchKeyBundle.CollectionKey] = [], friendKeys: [WatchKeyBundle.FriendKey] = [],
                    kmVersion: Int = 1) throws -> WatchKeyBundle {
    try WatchKeyBundle(seed: seed, userId: userId, handle: me, collectionKeys: collectionKeys, friendKeys: friendKeys, kmVersion: kmVersion)
}

/// Seals on the phone's side and stores on the watch's, as the paired link carries it.
private func deliver(_ bundle: WatchKeyBundle, to vault: WatchKeyVault, signingKey: Data? = nil, device: String = deviceId) throws -> WatchKeyBundle {
    let keys = try identity()
    let receiver = try #require(vault.linkPublicKey())
    let envelope = try WatchKeys.seal(bundle, receiverPublicKey: receiver, deviceId: device, identitySigningKey: signingKey ?? keys.signingPrivateKey)
    return try vault.store(envelope, deviceId: deviceId, identitySigningKey: keys.signingPublicKey, identityEncryptionKey: keys.encryptionPublicKey)
}

@Suite struct WatchKeysTests {
    @Test func opensOnTheWatchWhatThePhoneSealed() throws {
        let vault = WatchKeyVault(storage: MemorySecrets())
        let sent = try bundle(collectionKeys: [.init(collectionId: "c1", version: 2, key: Data(repeating: 7, count: 32), ownerId: userId)])
        let opened = try deliver(sent, to: vault)
        #expect(opened == sent)
        #expect(vault.bundle == sent)
        #expect(opened.encryptionPrivateKey == (try identity()).encryptionPrivateKey)
        #expect(opened.personalKey == KeyDerivation.personalKey(seed: seed))
        #expect(opened.metadataKey == KeyDerivation.metadataKey(seed: seed))
    }

    @Test func carriesNoSeedAndNoSigningKey() throws {
        let sent = try bundle()
        let json = try JSONEncoder().encode(sent)
        let text = String(decoding: json, as: UTF8.self)
        #expect(!text.contains(seed.base64EncodedString()))
        #expect(!text.contains((try identity()).signingPrivateKey.base64EncodedString()))
        let fields = try #require(try JSONSerialization.jsonObject(with: json) as? [String: Any])
        #expect(Set(fields.keys) == ["userId", "handle", "encryptionPrivateKey", "personalKey", "metadataKey", "collectionKeys", "friendKeys", "kmVersion"])
    }

    @Test func refusesABundleSignedByAnotherKey() throws {
        let vault = WatchKeyVault(storage: MemorySecrets())
        let stranger = try KeyDerivation.keys(seed: Data(repeating: 9, count: 32))
        #expect(throws: WatchKeys.Failure.badSignature) { try deliver(try bundle(), to: vault, signingKey: stranger.signingPrivateKey) }
        #expect(vault.bundle == nil)
    }

    @Test func refusesABundleSealedForAnotherWatch() throws {
        let vault = WatchKeyVault(storage: MemorySecrets())
        #expect(throws: WatchKeys.Failure.badSignature) { try deliver(try bundle(), to: vault, device: "watch-2") }
    }

    @Test func refusesKeysThatArentThePublishedIdentitys() throws {
        let vault = WatchKeyVault(storage: MemorySecrets())
        let other = try WatchKeyBundle(seed: Data(repeating: 3, count: 32), userId: userId, handle: me, collectionKeys: [], friendKeys: [], kmVersion: 1)
        #expect(throws: WatchKeys.Failure.wrongIdentity) { try deliver(other, to: vault) }
        #expect(vault.bundle == nil)
    }

    @Test func aWipeDropsTheKeysAndTheLinkKey() throws {
        let vault = WatchKeyVault(storage: MemorySecrets())
        let keys = try identity()
        let oldLink = try #require(vault.linkPublicKey())
        let early = try WatchKeys.seal(try bundle(), receiverPublicKey: oldLink, deviceId: deviceId, identitySigningKey: keys.signingPrivateKey)
        try deliver(try bundle(), to: vault)

        vault.wipe()

        #expect(vault.bundle == nil)
        #expect(throws: WatchKeys.Failure.unreadable) {
            try vault.store(early, deviceId: deviceId, identitySigningKey: keys.signingPublicKey, identityEncryptionKey: keys.encryptionPublicKey)
        }
        #expect(vault.linkPublicKey() != oldLink)
        #expect(throws: WatchKeys.Failure.badSignature) {
            try vault.store(early, deviceId: deviceId, identitySigningKey: keys.signingPublicKey, identityEncryptionKey: keys.encryptionPublicKey)
        }
    }

    @Test func keysFromBeforeARotationAreStale() throws {
        let sent = try bundle(kmVersion: 2)
        #expect(WatchKeys.isCurrent(sent, serverKmVersion: 2))
        #expect(!WatchKeys.isCurrent(sent, serverKmVersion: 3))
        #expect(!WatchKeys.isCurrent(sent, serverKmVersion: nil))
    }
}

@Suite struct WatchPrivateDataTests {
    private let maya = try! KeyDerivation.keys(seed: Data(repeating: 1, count: 32))

    @Test func decryptsFriendsWithThePinnedKeysOnly() throws {
        let keys = try bundle(friendKeys: [.init(handle: "maya@parchment.test", name: "Maya", signingKey: maya.signingPublicKey)])
        let sentAt = "2026-12-13T09:00:00.000Z"
        let location = LocationData(lat: 35.2, lng: -80.8, accuracy: 12, timestamp: 1_765_616_400_000, battery: 0.5)
        let blob = try FriendShare.encrypt(location.jsonText, signingPrivateKey: maya.signingPrivateKey,
                                           recipientEncryptionKey: (try identity()).encryptionPublicKey,
                                           binding: .init(sender: "maya@parchment.test", recipient: me, timestamp: sentAt))
        let row = EncryptedFriendLocation(id: "1", fromUserId: "u-maya", senderHandle: "maya@parchment.test", encryptedLocation: blob,
                                          nonce: sentAt, updatedAt: sentAt)
        let stranger = EncryptedFriendLocation(id: "2", fromUserId: "u-sam", senderHandle: "sam@parchment.test", encryptedLocation: blob,
                                               nonce: sentAt, updatedAt: sentAt)

        let friends = WatchPrivateData.friends([row, stranger], keys: keys)

        #expect(friends.count == 1)
        #expect(friends.first?.name == "Maya")
        #expect(friends.first?.coordinates == Coordinates(lat: 35.2, lng: -80.8))
        #expect(friends.first?.battery == 0.5)
    }

    @Test func dropsALocationSignedByAnotherKey() throws {
        let keys = try bundle(friendKeys: [.init(handle: "maya@parchment.test", name: "Maya", signingKey: maya.signingPublicKey)])
        let impostor = try KeyDerivation.keys(seed: Data(repeating: 2, count: 32))
        let sentAt = "2026-12-13T09:00:00.000Z"
        let blob = try FriendShare.encrypt(LocationData(lat: 1, lng: 1, timestamp: 1).jsonText, signingPrivateKey: impostor.signingPrivateKey,
                                           recipientEncryptionKey: (try identity()).encryptionPublicKey,
                                           binding: .init(sender: "maya@parchment.test", recipient: me, timestamp: sentAt))
        let row = EncryptedFriendLocation(id: "1", fromUserId: "u", senderHandle: "maya@parchment.test", encryptedLocation: blob, nonce: sentAt,
                                          updatedAt: sentAt)
        #expect(WatchPrivateData.friends([row], keys: keys).isEmpty)
    }

    @Test func opensAPrivateCollectionWithItsKey() throws {
        let id = "c-date"
        let key = KeyDerivation.collectionKey(seed: seed, collectionId: id, version: 2)
        let keys = try bundle(collectionKeys: [.init(collectionId: id, version: 2, key: key, ownerId: userId)])
        let metadata = try LibraryCrypto.sealCollectionMetadata(#"{"name":"Date night"}"#, source: .seed(seed), userId: userId, collectionId: id, version: 2)
        let point = CollectionPoint(json: .object(["name": .string("Haberdish"), "lat": .number(35.24), "lng": .number(-80.8),
                                                   "externalIds": .object(["osm": .string("node/7")])]))
        let sealed = try LibraryCrypto.sealPoint(point, pointId: "p1", source: .seed(seed), ownerUserId: userId, collectionId: id, version: 2)
        let row = WatchCollectionRow(id: id, name: nil, scheme: "user-e2ee", userId: userId, metadataEncrypted: metadata, metadataKeyVersion: 2)
        let locked = WatchCollectionRow(id: "c-other", name: nil, scheme: "user-e2ee", userId: userId, metadataEncrypted: metadata)

        let collections = WatchPrivateData.collections([row, locked], points: [id: [.init(id: "p1", encryptedData: sealed)]], keys: keys)

        #expect(collections.map(\.name) == ["Date night"])
        #expect(collections.first?.places.map(\.name) == ["Haberdish"])
        #expect(collections.first?.places.first?.path == "/place/node/7")
    }

    @Test func readsSyncedRecentsNewestFirst() throws {
        let keys = try bundle()
        let value = #"{"entries":[{"id":"a","title":"Older","lat":1,"lng":2,"at":1},{"id":"transit-route/x","title":"Line","lat":1,"lng":2,"at":3},{"id":"b","title":"Newer","subtitle":"Cafe","lat":3,"lng":4,"at":2}]}"#
        let envelope = try CryptoEnvelope.sealString(value, key: KeyDerivation.personalKey(seed: seed),
                                                     aad: LibraryCrypto.personalBlobAAD(userId: userId, blobType: WatchPrivateData.placesBlob))
        let blob = WatchPrivateData.blob(envelope, type: WatchPrivateData.placesBlob, keys: keys)
        #expect(WatchPrivateData.recents(blob).map(\.title) == ["Newer", "Older"])
        #expect(WatchPrivateData.blob(envelope, type: "search-history", keys: keys) == nil)
    }

    @Test func standsInForThePhoneInTheMergedContext() throws {
        let friend = WatchContext.Friend(handle: "maya@parchment.test", name: "Maya", coordinates: .init(lat: 1, lng: 2), updatedAt: .now)
        let place = WatchContext.Place(id: "p1", kind: .saved, name: "Haberdish", coordinates: .init(lat: 1, lng: 2), path: "/place/node/7")
        let recent = WatchContext.Recent(kind: .place, title: "Newer", coordinates: .init(lat: 3, lng: 4))
        let merged = WatchStandalone.merge(server: WatchServerData(fetchedAt: .now), phone: nil, recents: [],
                                           sessionServer: URL(string: "https://api.parchment.app")!, friends: [friend],
                                           syncedRecents: [recent], privatePlaces: [place])
        #expect(merged?.friends == [friend])
        #expect(merged?.favourites == [place])
        #expect(merged?.recents == [recent])
    }
}

@Suite struct WatchArrivalTests {
    private let start = Date(timeIntervalSince1970: 1_000_000)

    private func trip(_ state: WatchArrival.State = .onTheWay) -> WatchArrival {
        WatchArrival(handles: ["maya@parchment.test"], destination: "Work", arrivesAt: start.addingTimeInterval(900), state: state, sentAt: start)
    }

    @Test func aQueuedRequestGoesStaleWhenItWouldMislead() {
        #expect(!trip().isStale(now: start.addingTimeInterval(600)))
        #expect(trip().isStale(now: start.addingTimeInterval(900)))
        #expect(!trip(.arrived).isStale(now: start.addingTimeInterval(14 * 60)))
        #expect(trip(.arrived).isStale(now: start.addingTimeInterval(16 * 60)))
    }

    @Test func followsTheTrip() {
        let shared = trip()
        #expect(shared.next(arrivesAt: shared.arrivesAt.addingTimeInterval(60), arrived: false, active: true, now: start) == nil)
        #expect(shared.next(arrivesAt: shared.arrivesAt.addingTimeInterval(180), arrived: false, active: true, now: start)?.arrivesAt
            == shared.arrivesAt.addingTimeInterval(180))
        #expect(shared.next(arrivesAt: shared.arrivesAt, arrived: true, active: true, now: start)?.state == .arrived)
        #expect(shared.next(arrivesAt: shared.arrivesAt, arrived: false, active: false, now: start)?.state == .cancelled)
        #expect(trip(.arrived).next(arrivesAt: start, arrived: false, active: false, now: start) == nil)
    }

    @Test func aSharedLocationCarriesTheArrival() throws {
        let arrival = SharedArrival(destination: "Work", arrivesAt: Date(timeIntervalSince1970: 1_765_620_000), arrived: false)
        let location = LocationData(lat: 1, lng: 2, timestamp: 3, arrival: arrival)
        #expect(location.jsonText.hasSuffix(#","arrival":{"arrived":false,"at":1765620000000,"name":"Work"}}"#))
        #expect(LocationData(json: location.jsonText)?.arrival == arrival)
        #expect(LocationData(json: LocationData(lat: 1, lng: 2, timestamp: 3).jsonText)?.arrival == nil)
    }

    @Test func readsForTheFriendOnlyWhileItsCurrent() {
        let arrival = SharedArrival(destination: "Work", arrivesAt: start, arrived: false)
        #expect(FriendArrival.text(arrival, name: "Maya", now: start.addingTimeInterval(-600)) != nil)
        #expect(FriendArrival.text(arrival, name: "Maya", now: start.addingTimeInterval(16 * 60)) == nil)
        let arrived = SharedArrival(destination: "Work", arrivesAt: start, arrived: true)
        #expect(FriendArrival.text(arrived, name: "Maya", now: start.addingTimeInterval(5 * 60)) != nil)
        #expect(FriendArrival.text(arrived, name: "Maya", now: start.addingTimeInterval(11 * 60)) == nil)
    }
}
