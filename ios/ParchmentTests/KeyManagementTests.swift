import Foundation
import ParchmentKit
@testable import Parchment
@testable import ParchmentKit
import Testing

private let oldSeed = Data((0..<32).map { UInt8($0) })
private let newSeed = Data((0..<32).map { UInt8(0x40 + $0) })
private let friendSeed = Data((0..<32).map { UInt8(0xA0 + $0) })
private let userId = "user-alice"
private let seeds = KeyRotation.Seeds(old: oldSeed, new: newSeed, userId: userId)
private func keys(_ seed: Data) -> IdentityKeys { try! KeyDerivation.keys(seed: seed) }

/// `key-rotation.service.ts` and `rotation/rebuild-records.ts`, for a fixed old and new seed.
struct KeyRotationTests {
    @Test func blobsMoveToTheNewPersonalKeyUnderTheSameAAD() throws {
        let aad = LibraryCrypto.personalBlobAAD(userId: userId, blobType: "search-history")
        let envelope = try CryptoEnvelope.sealString(#"{"entries":[]}"#, key: KeyDerivation.personalKey(seed: oldSeed), aad: aad)
        let row = try KeyRotation.blob(envelope, type: "search-history", seeds: seeds)
        #expect(row["blobType"] == .string("search-history"))
        #expect(try CryptoEnvelope.openString(row["encryptedBlob"]!.stringValue!, key: KeyDerivation.personalKey(seed: newSeed), aad: aad)
            == #"{"entries":[]}"#)
        #expect(throws: KeyRotation.Failure.unreadable(.blob, type: "x")) {
            try KeyRotation.blob(envelope, type: "x", seeds: seeds)
        }
    }

    @Test func privateCollectionsKeepTheirVersionAndPointIds() throws {
        let metadata = CollectionMetadata(name: "Secret").plaintext
        let envelope = try LibraryCrypto.sealCollectionMetadata(metadata, source: .seed(oldSeed), userId: userId, collectionId: "c", version: 3)
        let point = CollectionPoint(json: .object(["name": .string("Spot")]))
        let sealedPoint = try LibraryCrypto.sealPoint(point, pointId: "p1", source: .seed(oldSeed), ownerUserId: userId, collectionId: "c", version: 3)
        let row = try #require(try KeyRotation.collection(id: "c", scheme: .userE2ee, metadataEncrypted: envelope, version: 3,
                                                          points: [.init(id: "p1", encryptedData: sealedPoint)], seeds: seeds))
        let opened = try LibraryCrypto.openCollectionMetadata(row["metadataEncrypted"]!.stringValue!, source: .seed(newSeed), userId: userId,
                                                              collectionId: "c", version: 3)
        #expect(opened["name"] == .string("Secret"))
        let newPoint = row["points"]!.arrayValue![0]
        #expect(newPoint["id"] == .string("p1"))
        #expect(try LibraryCrypto.openPoint(newPoint["encryptedData"]!.stringValue!, pointId: "p1", source: .seed(newSeed), ownerUserId: userId,
                                            collectionId: "c", version: 3).name == "Spot")
    }

    @Test func shareableCollectionsWithoutAnEnvelopeAreLeftAlone() throws {
        #expect(try KeyRotation.collection(id: "c", scheme: .serverKey, metadataEncrypted: nil, version: 1, points: [], seeds: seeds) == nil)
    }

    @Test func anUnreadablePointAbortsTheRotation() throws {
        let foreign = try LibraryCrypto.sealPoint(CollectionPoint(json: .object([:])), pointId: "p", source: .seed(friendSeed), ownerUserId: userId,
                                                  collectionId: "c", version: 1)
        #expect(throws: KeyRotation.Failure.unreadable(.savedPlace)) {
            try KeyRotation.collection(id: "c", scheme: .userE2ee, metadataEncrypted: nil, version: 1, points: [.init(id: "p", encryptedData: foreign)],
                                       seeds: seeds)
        }
    }

    @Test func sealedRecordsMoveToTheNewSeedsPerRecordKeys() throws {
        let metadata = try LibraryCrypto.sealRecord(.routeMetadata, plaintext: #"{"name":"Loop"}"#, seed: oldSeed, userId: userId, id: "r")
        let body = try LibraryCrypto.sealRecord(.routeBody, plaintext: #"{"geometry":[]}"#, seed: oldSeed, userId: userId, id: "r")
        let row = try #require(try KeyRotation.record(.route, id: "r", metadataEncrypted: metadata, bodyEncrypted: body, seeds: seeds))
        #expect(try LibraryCrypto.openRecord(.routeMetadata, envelope: row["metadataEncrypted"]!.stringValue!, seed: newSeed, userId: userId, id: "r")["name"]
            == .string("Loop"))
        #expect(try LibraryCrypto.openRecord(.routeBody, envelope: row["bodyEncrypted"]!.stringValue!, seed: newSeed, userId: userId, id: "r")["geometry"]
            == .array([]))
        #expect(try KeyRotation.record(.canvas, id: "x", metadataEncrypted: nil, bodyEncrypted: nil, seeds: seeds) == nil)
        #expect(throws: KeyRotation.Failure.unreadable(.trip)) {
            try KeyRotation.record(.trip, id: "r", metadataEncrypted: metadata, bodyEncrypted: nil, seeds: seeds)
        }
    }

    private func outgoing(_ id: String, _ handle: String, collection: String = "c", status: String = "accepted", local: Bool = true) -> KeyRotation.Share {
        .init(id: id, handle: handle, resourceType: "collection", resourceId: collection, status: status, recipientUserId: local ? "u-\(handle)" : nil)
    }

    @Test func outgoingSharesCarryTheNewCollectionKeyAtTheSameVersion() throws {
        let rows = try KeyRotation.outgoingShares(
            [outgoing("s1", "Bob@here"), outgoing("s2", "bob@here", status: "revoked"), outgoing("s3", "bob@here", collection: "shareable")],
            privateVersions: ["c": 2], newSeed: newSeed, newPrivateKey: keys(newSeed).encryptionPrivateKey,
            recipientKeys: ["bob@here": keys(friendSeed).encryptionPublicKey])
        #expect(rows.count == 1)
        #expect(rows[0]["id"] == .string("s1"))
        let share = try CollectionShare.open(.init(ciphertext: rows[0]["encryptedData"]!.stringValue!, nonce: rows[0]["nonce"]!.stringValue!),
                                             recipientPrivateKey: keys(friendSeed).encryptionPrivateKey, senderPublicKey: keys(newSeed).encryptionPublicKey)
        #expect(share.keyVersion == 2)
        #expect(share.key == KeyDerivation.collectionKey(seed: newSeed, collectionId: "c", version: 2))
    }

    @Test func remoteRecipientsAndUnknownKeysAbortBeforeAnythingIsSent() {
        #expect(throws: KeyRotation.Failure.remoteRecipients(["carol@far"])) {
            try KeyRotation.outgoingShares([outgoing("s", "carol@far", local: false)], privateVersions: ["c": 1], newSeed: newSeed,
                                           newPrivateKey: keys(newSeed).encryptionPrivateKey, recipientKeys: [:])
        }
        #expect(throws: KeyRotation.Failure.missingFriendKey("dave@here")) {
            try KeyRotation.outgoingShares([outgoing("s", "dave@here")], privateVersions: ["c": 1], newSeed: newSeed,
                                           newPrivateKey: keys(newSeed).encryptionPrivateKey, recipientKeys: [:])
        }
    }

    @Test func incomingSharesAreResealedToTheSenderAndUnreadableOnesDropped() throws {
        let share = CollectionShare(collectionId: "c", scheme: "user-e2ee", key: Data(repeating: 9, count: 32), keyVersion: 4)
        let sealed = try share.seal(ownerPrivateKey: keys(friendSeed).encryptionPrivateKey, recipientPublicKey: keys(oldSeed).encryptionPublicKey)
        let incoming = KeyRotation.Share(id: "i1", handle: "bob@here", resourceType: "collection", status: "accepted",
                                         encryptedData: sealed.ciphertext, nonce: sealed.nonce)
        var garbled = incoming
        garbled.id = "i2"
        var corrupted = try #require(Data(base64Encoded: sealed.ciphertext))
        corrupted[0] ^= 0xFF
        garbled.encryptedData = corrupted.base64EncodedString()
        let rows = KeyRotation.incomingShares([incoming, garbled], oldPrivateKey: keys(oldSeed).encryptionPrivateKey,
                                              newPrivateKey: keys(newSeed).encryptionPrivateKey,
                                              senderKeys: ["bob@here": keys(friendSeed).encryptionPublicKey])
        #expect(rows.map { $0["id"]!.stringValue! } == ["i1"])
        let reopened = try CollectionShare.open(.init(ciphertext: rows[0]["encryptedData"]!.stringValue!, nonce: rows[0]["nonce"]!.stringValue!),
                                                recipientPrivateKey: keys(newSeed).encryptionPrivateKey, senderPublicKey: keys(friendSeed).encryptionPublicKey)
        #expect(reopened == share)
    }
}

/// The receiver's QR (`TransferIdentityDialog.vue`).
struct TransferQRTests {
    @Test func encodesAsTheWebDoes() {
        #expect(TransferQR(sessionId: "s-1", receiverPub: "AAAA").text == #"{"v":1,"sessionId":"s-1","receiverPub":"AAAA"}"#)
    }

    @Test func parsesAndRejects() throws {
        #expect(try TransferQR.parse(#"{"v":1,"sessionId":"s","receiverPub":"AAAA"}"#) == TransferQR(sessionId: "s", receiverPub: "AAAA"))
        #expect(throws: TransferQR.Problem.invalid) { try TransferQR.parse("https://example.org") }
        #expect(throws: TransferQR.Problem.invalid) { try TransferQR.parse(#"{"v":2,"sessionId":"s","receiverPub":"AAAA"}"#) }
        #expect(throws: TransferQR.Problem.missingData) { try TransferQR.parse(#"{"v":1,"sessionId":"s"}"#) }
        #expect(throws: TransferQR.Problem.missingData) { try TransferQR.parse(#"{"v":1,"receiverPub":"AAAA"}"#) }
    }

    @Test func aTransferRoundTripsAndBothSidesShowTheSameCode() throws {
        let receiverPrivate = Data(repeating: 3, count: 32), senderPrivate = Data(repeating: 5, count: 32)
        let receiverPub = try FriendEncryption.publicKey(encryptionPrivateKey: receiverPrivate)
        let senderPub = try FriendEncryption.publicKey(encryptionPrivateKey: senderPrivate)
        let payload = try DeviceTransfer.seal(seed: oldSeed, senderPrivateKey: senderPrivate, receiverPublicKey: receiverPub, sessionId: "s",
                                              identitySigningKey: keys(oldSeed).signingPrivateKey)
        #expect(try DeviceTransfer.open(payload, receiverPrivateKey: receiverPrivate, sessionId: "s", identityPublicKey: keys(oldSeed).signingPublicKey)
            == oldSeed)
        #expect(throws: DeviceTransfer.Failure.badSignature) {
            try DeviceTransfer.open(payload, receiverPrivateKey: receiverPrivate, sessionId: "s", identityPublicKey: keys(newSeed).signingPublicKey)
        }
        #expect(payload.senderEphemeralPub == senderPub.base64EncodedString())
        #expect(DeviceTransfer.sas(receiverPublicKey: receiverPub, senderPublicKey: senderPub, sessionId: "s")
            == DeviceTransfer.sas(receiverPublicKey: senderPub, senderPublicKey: receiverPub, sessionId: "s"))
    }
}
