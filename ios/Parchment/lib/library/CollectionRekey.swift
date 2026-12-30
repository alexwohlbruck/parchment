import Foundation
import ParchmentKit

/// The request bodies that move a private collection to a new key (`collection-rotation.service.ts`) or between
/// schemes (`collection-scheme-switch.service.ts`). Pure: the caller fetches the rows and sends the body. Every one
/// refuses to build when anything won't open, so no point is ever lost.
nonisolated enum CollectionRekey {
    /// What a builder needs to know about the collection and its owner.
    struct Owner {
        var seed: Data
        var userId: String
        var encryptionPrivateKey: Data
    }

    struct Target {
        var collectionId: String
        var version: Int
        var metadataEncrypted: String?
    }

    struct EncryptedPoint: Equatable, Sendable {
        var id: String
        var encryptedData: String
    }

    enum Failure: Error, Equatable { case unreadable }

    /// `rotateCollectionKey`: the metadata and every point re-sealed under version + 1 with their same ids, an envelope
    /// with the new key for each remaining recipient, and the removed handles.
    static func rotation(_ target: Target, owner: Owner, points: [EncryptedPoint], remaining: [ShareRecipient], revoke: [String],
                         random: RandomSource = SystemRandom()) throws -> JSONValue {
        let newVersion = target.version + 1
        let oldKey = KeyDerivation.collectionKey(seed: owner.seed, collectionId: target.collectionId, version: target.version)
        let newKey = KeyDerivation.collectionKey(seed: owner.seed, collectionId: target.collectionId, version: newVersion)
        let plaintexts = try points.map { point in
            let aad = LibraryCrypto.pointAAD(ownerUserId: owner.userId, collectionId: target.collectionId, pointId: point.id)
            guard let text = try? CryptoEnvelope.openString(point.encryptedData, key: oldKey, aad: aad) else { throw Failure.unreadable }
            return (point.id, text, aad)
        }
        let metadata = try target.metadataEncrypted.map { try openMetadata($0, target: target, owner: owner) }
        let newMetadata = try metadata.map {
            try LibraryCrypto.sealCollectionMetadata($0.plaintext, source: .seed(owner.seed), userId: owner.userId,
                                                     collectionId: target.collectionId, version: newVersion, random: random)
        } ?? ""
        let newPoints = try plaintexts.map { id, text, aad in
            JSONValue.object(["id": .string(id), "encryptedData": .string(try CryptoEnvelope.sealString(text, key: newKey, aad: aad, random: random)),
                              "nonce": .string("")])
        }
        let share = CollectionShare(collectionId: target.collectionId, scheme: CollectionScheme.userE2ee.rawValue, key: newKey, keyVersion: newVersion)
        return .object([
            "newMetadataEncrypted": .string(newMetadata),
            "newMetadataKeyVersion": .number(Double(newVersion)),
            "newEncryptedPoints": .array(newPoints),
            "updatedShareEnvelopes": try envelopes(share, owner: owner, recipients: remaining, random: random),
            "revokeRecipientHandles": .array(revoke.map(JSONValue.string)),
        ])
    }

    /// `upgradeCollectionToE2ee`: each bookmark becomes a point under its own id, sealed at version + 1.
    static func toPrivate(_ target: Target, metadata: CollectionMetadata, bookmarks: [Bookmark], owner: Owner, recipients: [ShareRecipient],
                          expectedUpdatedAt: String?, random: RandomSource = SystemRandom()) throws -> JSONValue {
        let newVersion = target.version + 1
        let newKey = KeyDerivation.collectionKey(seed: owner.seed, collectionId: target.collectionId, version: newVersion)
        let points = try bookmarks.map { bookmark in
            let point = CollectionPoint(json: bookmark.json)
            return JSONValue.object([
                "id": .string(bookmark.id),
                "encryptedData": .string(try LibraryCrypto.sealPoint(point, pointId: bookmark.id, source: .seed(owner.seed), ownerUserId: owner.userId,
                                                                     collectionId: target.collectionId, version: newVersion, random: random)),
                "nonce": .string(""),
            ])
        }
        let share = CollectionShare(collectionId: target.collectionId, scheme: CollectionScheme.userE2ee.rawValue, key: newKey, keyVersion: newVersion)
        var body: [String: JSONValue] = [
            "targetScheme": .string(CollectionScheme.userE2ee.rawValue),
            "newMetadataEncrypted": .string(try LibraryCrypto.sealCollectionMetadata(metadata.plaintext, source: .seed(owner.seed), userId: owner.userId,
                                                                                     collectionId: target.collectionId, version: newVersion, random: random)),
            "newMetadataKeyVersion": .number(Double(newVersion)),
            "newEncryptedPoints": .array(points),
            "updatedShareEnvelopes": try envelopes(share, owner: owner, recipients: recipients, random: random),
        ]
        if let expectedUpdatedAt { body["expectedUpdatedAt"] = .string(expectedUpdatedAt) }
        return .object(body)
    }

    /// `downgradeCollectionToServerKey`: every point opened under the current version into a plain bookmark.
    static func toShareable(_ target: Target, metadata: CollectionMetadata, points: [EncryptedPoint], owner: Owner, recipients: [ShareRecipient],
                            expectedUpdatedAt: String?, random: RandomSource = SystemRandom()) throws -> JSONValue {
        let bookmarks = try points.map { row in
            guard let point = try? LibraryCrypto.openPoint(row.encryptedData, pointId: row.id, source: .seed(owner.seed), ownerUserId: owner.userId,
                                                           collectionId: target.collectionId, version: target.version)
            else { throw Failure.unreadable }
            return JSONValue.object([
                "id": .string(row.id), "externalIds": .object(point.externalIds), "name": .string(point.name),
                "address": point.address.map(JSONValue.string) ?? .null, "lat": .number(point.lat), "lng": .number(point.lng),
                "icon": .string(point.icon), "iconPack": .string(point.iconPack), "iconColor": .string(point.iconColor),
                "frequentType": point.frequentType.map(JSONValue.string) ?? .null,
            ])
        }
        let share = CollectionShare(collectionId: target.collectionId, scheme: CollectionScheme.serverKey.rawValue)
        var body: [String: JSONValue] = [
            "targetScheme": .string(CollectionScheme.serverKey.rawValue),
            "metadata": .object(metadata.fields),
            "newMetadataKeyVersion": .number(Double(target.version + 1)),
            "newBookmarks": .array(bookmarks),
            "updatedShareEnvelopes": try envelopes(share, owner: owner, recipients: recipients, random: random),
        ]
        if let expectedUpdatedAt { body["expectedUpdatedAt"] = .string(expectedUpdatedAt) }
        return .object(body)
    }

    /// `sealForRecipients`.
    static func envelopes(_ share: CollectionShare, owner: Owner, recipients: [ShareRecipient], random: RandomSource = SystemRandom()) throws -> JSONValue {
        .array(try recipients.map { recipient in
            let sealed = try share.seal(ownerPrivateKey: owner.encryptionPrivateKey, recipientPublicKey: recipient.encryptionKey, random: random)
            return .object(["recipientHandle": .string(recipient.handle), "encryptedData": .string(sealed.ciphertext), "nonce": .string(sealed.nonce)])
        })
    }

    private static func openMetadata(_ envelope: String, target: Target, owner: Owner) throws -> CollectionMetadata {
        guard let json = try? LibraryCrypto.openCollectionMetadata(envelope, source: .seed(owner.seed), userId: owner.userId,
                                                                   collectionId: target.collectionId, version: target.version)
        else { throw Failure.unreadable }
        return CollectionMetadata(json: json)
    }
}
