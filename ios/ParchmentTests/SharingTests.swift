import Foundation
import ParchmentKit
@testable import Parchment
@testable import ParchmentKit
import Testing

private let ownerSeed = Data((0..<32).map { UInt8($0) })
private let recipientSeed = Data((0..<32).map { UInt8(0xA0 + $0) })
private let otherSeed = Data(repeating: 0x55, count: 32)
private let ownerId = "user-owner"
private let collectionId = "col-1"

private func keys(_ seed: Data) -> IdentityKeys { try! KeyDerivation.keys(seed: seed) }
private var owner: CollectionRekey.Owner {
    .init(seed: ownerSeed, userId: ownerId, encryptionPrivateKey: keys(ownerSeed).encryptionPrivateKey)
}
private var recipient: ShareRecipient { .init(handle: "bob@remote.example", encryptionKey: keys(recipientSeed).encryptionPublicKey) }

private func point(_ id: String, version: Int, seed: Data = ownerSeed) -> CollectionRekey.EncryptedPoint {
    let fields = CollectionPoint(json: .object(["name": .string("Place \(id)"), "lat": .number(1), "lng": .number(2)]))
    return .init(id: id, encryptedData: try! LibraryCrypto.sealPoint(fields, pointId: id, source: .seed(seed), ownerUserId: ownerId,
                                                                      collectionId: collectionId, version: version))
}

private func openShare(_ envelope: JSONValue) throws -> CollectionShare {
    try CollectionShare.open(.init(ciphertext: envelope["encryptedData"]!.stringValue!, nonce: envelope["nonce"]!.stringValue!),
                             recipientPrivateKey: keys(recipientSeed).encryptionPrivateKey, senderPublicKey: keys(ownerSeed).encryptionPublicKey)
}

/// `collection-rotation.service.ts` and `collection-scheme-switch.service.ts`.
struct CollectionRekeyTests {
    let metadata = CollectionMetadata(name: "Coffee", icon: "Coffee", iconPack: "lucide", iconColor: "amber")

    private func target(version: Int, sealed: Bool = true) -> CollectionRekey.Target {
        let envelope = sealed ? try! LibraryCrypto.sealCollectionMetadata(metadata.plaintext, source: .seed(ownerSeed), userId: ownerId,
                                                                          collectionId: collectionId, version: version) : nil
        return .init(collectionId: collectionId, version: version, metadataEncrypted: envelope)
    }

    @Test func rotationResealsEverythingUnderTheNextVersionWithTheSameIds() throws {
        let body = try CollectionRekey.rotation(target(version: 2), owner: owner, points: [point("a", version: 2), point("b", version: 2)],
                                                remaining: [recipient], revoke: ["carol@here.example"])
        #expect(body["newMetadataKeyVersion"]?.numberValue == 3)
        #expect(body["revokeRecipientHandles"] == .array([.string("carol@here.example")]))
        let points = body["newEncryptedPoints"]!.arrayValue!
        #expect(points.map { $0["id"]!.stringValue! } == ["a", "b"])
        for row in points {
            let id = row["id"]!.stringValue!
            let opened = try LibraryCrypto.openPoint(row["encryptedData"]!.stringValue!, pointId: id, source: .seed(ownerSeed),
                                                     ownerUserId: ownerId, collectionId: collectionId, version: 3)
            #expect(opened.name == "Place \(id)")
            #expect(row["nonce"] == .string(""))
            #expect((try? LibraryCrypto.openPoint(row["encryptedData"]!.stringValue!, pointId: id, source: .seed(ownerSeed),
                                                  ownerUserId: ownerId, collectionId: collectionId, version: 2)) == nil)
        }
        let opened = try LibraryCrypto.openCollectionMetadata(body["newMetadataEncrypted"]!.stringValue!, source: .seed(ownerSeed), userId: ownerId,
                                                              collectionId: collectionId, version: 3)
        #expect(CollectionMetadata(json: opened) == metadata)

        let envelopes = body["updatedShareEnvelopes"]!.arrayValue!
        #expect(envelopes.count == 1)
        #expect(envelopes[0]["recipientHandle"] == .string(recipient.handle))
        let share = try openShare(envelopes[0])
        #expect(share.keyVersion == 3)
        #expect(share.key == KeyDerivation.collectionKey(seed: ownerSeed, collectionId: collectionId, version: 3))
    }

    @Test func rotationRefusesWhenAnyPointWontOpen() {
        #expect(throws: CollectionRekey.Failure.unreadable) {
            try CollectionRekey.rotation(target(version: 1), owner: owner, points: [point("a", version: 1), point("b", version: 1, seed: otherSeed)],
                                         remaining: [], revoke: ["x@y"])
        }
    }

    @Test func rotationRefusesWhenTheMetadataWontOpen() {
        var broken = target(version: 1)
        broken.metadataEncrypted = try! LibraryCrypto.sealCollectionMetadata(metadata.plaintext, source: .seed(otherSeed), userId: ownerId,
                                                                             collectionId: collectionId, version: 1)
        #expect(throws: CollectionRekey.Failure.unreadable) {
            try CollectionRekey.rotation(broken, owner: owner, points: [], remaining: [], revoke: [])
        }
    }

    @Test func goingPrivateSealsEachBookmarkUnderItsOwnId() throws {
        let bookmark = Bookmark(json: .object(["id": .string("bm-1"), "externalIds": .object(["osm": .string("node/1")]), "name": .string("Cafe"),
                                               "lat": .number(3), "lng": .number(4), "icon": .string("cafe"), "iconColor": .string("#fff")]))!
        let body = try CollectionRekey.toPrivate(target(version: 1, sealed: false), metadata: metadata, bookmarks: [bookmark], owner: owner,
                                                 recipients: [recipient], expectedUpdatedAt: "2026-01-01T00:00:00.000Z")
        #expect(body["targetScheme"] == .string("user-e2ee"))
        #expect(body["newMetadataKeyVersion"]?.numberValue == 2)
        #expect(body["expectedUpdatedAt"] == .string("2026-01-01T00:00:00.000Z"))
        let row = body["newEncryptedPoints"]!.arrayValue![0]
        #expect(row["id"] == .string("bm-1"))
        let opened = try LibraryCrypto.openPoint(row["encryptedData"]!.stringValue!, pointId: "bm-1", source: .seed(ownerSeed), ownerUserId: ownerId,
                                                 collectionId: collectionId, version: 2)
        #expect(opened.name == "Cafe")
        #expect(opened.iconPack == "lucide")
        #expect(try openShare(body["updatedShareEnvelopes"]!.arrayValue![0]).keyVersion == 2)
    }

    @Test func goingShareableOpensEveryPointIntoABookmarkAndDropsTheKey() throws {
        let body = try CollectionRekey.toShareable(target(version: 2), metadata: metadata, points: [point("p", version: 2)], owner: owner,
                                                   recipients: [recipient], expectedUpdatedAt: nil)
        #expect(body["targetScheme"] == .string("server-key"))
        #expect(body["newMetadataKeyVersion"]?.numberValue == 3)
        #expect(body["expectedUpdatedAt"] == nil)
        #expect(body["metadata"]?["name"] == .string("Coffee"))
        let bookmark = body["newBookmarks"]!.arrayValue![0]
        #expect(bookmark["id"] == .string("p"))
        #expect(bookmark["name"] == .string("Place p"))
        #expect(bookmark["address"] == .null)
        let share = try openShare(body["updatedShareEnvelopes"]!.arrayValue![0])
        #expect(share.scheme == "server-key")
        #expect(share.key == nil)
    }

    @Test func goingShareableRefusesWhenAPointWontOpen() {
        #expect(throws: CollectionRekey.Failure.unreadable) {
            try CollectionRekey.toShareable(target(version: 1), metadata: metadata, points: [point("p", version: 2)], owner: owner,
                                            recipients: [], expectedUpdatedAt: nil)
        }
    }
}

/// `ShareDialog.addShare`'s body.
struct ShareRequestTests {
    @Test func sealsTheEnvelopeForTheRecipient() throws {
        let share = CollectionShare(collectionId: collectionId, scheme: "user-e2ee", key: Data(repeating: 7, count: 32), keyVersion: 4)
        let body = try ShareRequest.body(share: share, ownerPrivateKey: owner.encryptionPrivateKey, recipient: recipient, role: .viewer, federation: nil)
        #expect(body["role"] == .string("viewer"))
        #expect(body["resourceType"] == .string("collection"))
        #expect(body["federationSignature"] == nil)
        #expect(try openShare(body) == share)
    }

    @Test func signsTheFederationEnvelopeForARemoteFriend() throws {
        let federation = ShareRequest.Federation(from: "alice@here.example", signingPrivateKey: keys(ownerSeed).signingPrivateKey,
                                                 nonce: "AAAAAAAAAAAAAAAAAAAAAA==", timestamp: "2026-12-08T12:00:00.000Z")
        let share = CollectionShare(collectionId: collectionId, scheme: "server-key")
        let body = try ShareRequest.body(share: share, ownerPrivateKey: owner.encryptionPrivateKey, recipient: recipient, role: .viewer,
                                         federation: federation)
        let signable = try CanonicalJSON.clientSignableV2(
            protocolVersion: 2, messageType: "RESOURCE_SHARE", messageVersion: 1, from: "alice@here.example", to: recipient.handle,
            nonce: federation.nonce, timestamp: federation.timestamp,
            payload: ["resourceType": .string("collection"), "resourceId": .string(collectionId), "encryptedData": body["encryptedData"]!,
                      "nonce": body["nonce"]!, "role": .string("viewer")])
        #expect(Signing.verify(signable, signature: body["federationSignature"]!.stringValue!, publicKey: keys(ownerSeed).signingPublicKey))
        #expect(body["federationNonce"] == .string(federation.nonce))
        #expect(body["federationTimestamp"] == .string(federation.timestamp))
    }

    @Test func federationNonceIsSixteenBytesAndTheTimestampHasMilliseconds() {
        let federation = ShareRequest.Federation.make(from: "a@b", signingPrivateKey: Data(count: 32), now: Date(timeIntervalSince1970: 0))
        #expect(Data(base64Encoded: federation.nonce)?.count == 16)
        #expect(federation.timestamp == "1970-01-01T00:00:00.000Z")
    }
}

/// `key-pinning.ts` and `handle.ts`.
struct KeyPinningTests {
    let pin = FriendPin(handle: "Bob@B.example", signingKey: "s1", encryptionKey: "e1", firstSeenAt: 10)

    @Test func comparesPins() {
        #expect(KeyPinning.compare(nil, signingKey: "s1", encryptionKey: "e1") == .pinned)
        #expect(KeyPinning.compare(pin, signingKey: "s1", encryptionKey: "e1") == .match)
        #expect(KeyPinning.compare(pin, signingKey: "s1", encryptionKey: "e2") == .mismatch)
    }

    @Test func normalizesByCanonicalHandleKeepingTheOldest() {
        var newer = FriendPin(handle: "bob@b.example", signingKey: "s1", encryptionKey: "e1", firstSeenAt: 20, verified: true)
        var pins = KeyPinning.normalize(["Bob@B.example": pin, "bob@b.example": newer])
        #expect(pins.count == 1)
        #expect(pins["bob@b.example"]?.firstSeenAt == 10)
        #expect(pins["bob@b.example"]?.verified == true)
        newer.signingKey = "other"
        pins = KeyPinning.normalize(["Bob@B.example": pin, "bob@b.example": newer])
        #expect(pins["bob@b.example"]?.verified == false)
    }

    @Test func sealedPinsOpenOnlyWithTheSameSeed() throws {
        let sealed = try KeyPinning.seal(["bob@b.example": pin], seed: ownerSeed)
        let envelope = try JSONValue(text: sealed)
        #expect(envelope["version"]?.numberValue == 1)
        #expect(try KeyPinning.open(sealed, seed: ownerSeed)["bob@b.example"] == pin)
        #expect(throws: KeyPinning.Unreadable.self) { try KeyPinning.open(sealed, seed: otherSeed) }
    }

    /// The web's `encrypt(JSON.stringify(pins), personalKey)`, as stored under `parchment-friend-pins`.
    @Test func opensPinsTheWebSealed() throws {
        let plaintext = #"{"bob@b.example":{"handle":"bob@b.example","signingKey":"s1","encryptionKey":"e1","firstSeenAt":10,"verified":false}}"#
        let sealed = try FriendEncryption.encrypt(plaintext, key: KeyDerivation.personalKey(seed: ownerSeed))
        let stored = JSONText.object([("ciphertext", .string(sealed.ciphertext)), ("nonce", .string(sealed.nonce)), ("version", .number(1))])
        #expect(try KeyPinning.open(stored, seed: ownerSeed)["bob@b.example"]?.encryptionKey == "e1")
    }

    @Test func tellsRemoteHandles() {
        #expect(Handle.isRemote("bob@other.example", ourDomain: "parchment.app"))
        #expect(!Handle.isRemote("bob@Parchment.app", ourDomain: "parchment.app"))
        #expect(!Handle.isRemote("bob", ourDomain: "parchment.app"))
        #expect(!Handle.isRemote("bob@x.example", ourDomain: ""))
        #expect(Handle.canonical("Bob@X.example") == "bob@x.example")
    }
}

struct ShareSheetLibTests {
    private func friend(_ handle: String, _ name: String?) -> Friendship {
        Friendship(id: handle, friendHandle: handle, friendName: name)
    }

    @Test func searchMatchesHandlesAndNamesAndLeavesOutPeopleAlreadyShared() {
        let friends = [friend("bob@x", "Robert Smith"), friend("carol@x", nil), friend("dave@x", "Dave")]
        #expect(ShareSearch.matches(friends, query: "rob", excluding: []).map(\.friendHandle) == ["bob@x"])
        #expect(ShareSearch.matches(friends, query: "CAROL", excluding: []).map(\.friendHandle) == ["carol@x"])
        #expect(ShareSearch.matches(friends, query: "x", excluding: ["Bob@X"]).map(\.friendHandle) == ["carol@x", "dave@x"])
    }

    @Test func displayNamesAndInitials() {
        #expect(friend("bob@x", nil).displayName == "bob")
        #expect(friend("bob@x", "Robert Smith").initials == "RS")
        #expect(friend("bob@x", nil).initials == "BO")
    }

    @Test func sharedPrivateCollectionOpensWithTheSharedKeyUnderTheOwnersId() {
        let key = KeyDerivation.collectionKey(seed: ownerSeed, collectionId: collectionId, version: 2)
        let envelope = try! LibraryCrypto.sealCollectionMetadata(CollectionMetadata(name: "Shared").plaintext, source: .key(key), userId: ownerId,
                                                                 collectionId: collectionId, version: 2)
        let row = Parchment.Collection(json: .object([
            "id": .string(collectionId), "userId": .string(ownerId), "scheme": .string("user-e2ee"), "role": .string("viewer"),
            "metadataEncrypted": .string(envelope), "metadataKeyVersion": .number(2),
        ]))!
        guard case .opened(let opened) = CollectionsService.hydrate(row, source: .key(key), userId: "user-recipient") else {
            Issue.record("expected opened")
            return
        }
        #expect(!opened.locked)
        #expect(opened.name == "Shared")
        guard case .opened(let locked) = CollectionsService.hydrate(row, source: nil, userId: "user-recipient") else { return }
        #expect(locked.locked)
    }
}
