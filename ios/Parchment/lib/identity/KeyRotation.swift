import Foundation
import ParchmentKit

/// The record-by-record half of `key-rotation.service.ts` and `rotation/rebuild-records.ts`: every encrypted record
/// re-sealed from the old seed to the new one, at the same key versions and ids. Pure; anything that won't open aborts
/// the whole rotation, since a record skipped now is lost once the old seed is gone.
nonisolated enum KeyRotation {
    struct Seeds {
        var old: Data
        var new: Data
        var userId: String
    }

    enum Record: String { case collection, savedPlace, route, canvas, trip, blob }

    enum Failure: LocalizedError, Equatable {
        case unreadable(Record, type: String? = nil)
        case remoteRecipients([String])
        case missingFriendKey(String)
        /// Another device rotated first.
        case conflict
        case server(String)
        case cancelled

        var errorDescription: String? {
            switch self {
            case .unreadable(let record, let type):
                t("friends.rotateKeys.errors.unreadable", ["what": t("friends.rotateKeys.errors.records.\(record.rawValue)", ["type": type ?? ""])])
            case .remoteRecipients(let handles): t("friends.rotateKeys.errors.remoteRecipients", ["handles": handles.joined(separator: ", ")])
            case .missingFriendKey(let handle): t("friends.rotateKeys.errors.missingFriendKey", ["handle": handle])
            case .conflict: String(localized: "friends.rotateKeys.errors.staleKeys")
            case .server(let message): message
            case .cancelled: String(localized: "friends.rotateKeys.failedFallback")
            }
        }
    }

    /// A share as the rotation sees it: outgoing rows name the recipient, incoming ones the sender and its envelope.
    struct Share: Equatable, Sendable {
        var id: String
        var handle: String
        var resourceType: String
        var resourceId: String = ""
        var status: String
        /// Outgoing only: nil for a recipient on another server.
        var recipientUserId: String?
        var encryptedData: String = ""
        var nonce: String = ""

        var isLive: Bool { status == "pending" || status == "accepted" }
    }

    static func blob(_ envelope: String, type: String, seeds: Seeds, random: RandomSource = SystemRandom()) throws -> JSONValue {
        let aad = LibraryCrypto.personalBlobAAD(userId: seeds.userId, blobType: type)
        guard let plaintext = try? CryptoEnvelope.openString(envelope, key: KeyDerivation.personalKey(seed: seeds.old), aad: aad) else {
            throw Failure.unreadable(.blob, type: type)
        }
        return .object(["blobType": .string(type), "encryptedBlob": .string(try CryptoEnvelope.sealString(
            plaintext, key: KeyDerivation.personalKey(seed: seeds.new), aad: aad, random: random))])
    }

    /// An owned collection's metadata at its same version, and a private one's points under their same ids. Nil for a
    /// shareable collection with no envelope, which has nothing sealed.
    static func collection(id: String, scheme: CollectionScheme, metadataEncrypted: String?, version: Int, points: [CollectionRekey.EncryptedPoint],
                           seeds: Seeds, random: RandomSource = SystemRandom()) throws -> JSONValue? {
        guard metadataEncrypted != nil || scheme == .userE2ee else { return nil }
        var row: [String: JSONValue] = ["id": .string(id)]
        if let metadataEncrypted {
            guard let json = try? LibraryCrypto.openCollectionMetadata(metadataEncrypted, source: .seed(seeds.old), userId: seeds.userId,
                                                                       collectionId: id, version: version)
            else { throw Failure.unreadable(.collection) }
            row["metadataEncrypted"] = .string(try LibraryCrypto.sealCollectionMetadata(
                CollectionMetadata(json: json).plaintext, source: .seed(seeds.new), userId: seeds.userId, collectionId: id, version: version, random: random))
        }
        if scheme == .userE2ee {
            let oldKey = KeyDerivation.collectionKey(seed: seeds.old, collectionId: id, version: version)
            let newKey = KeyDerivation.collectionKey(seed: seeds.new, collectionId: id, version: version)
            row["points"] = .array(try points.map { point in
                let aad = LibraryCrypto.pointAAD(ownerUserId: seeds.userId, collectionId: id, pointId: point.id)
                guard let text = try? CryptoEnvelope.openString(point.encryptedData, key: oldKey, aad: aad) else { throw Failure.unreadable(.savedPlace) }
                return .object(["id": .string(point.id), "encryptedData": .string(try CryptoEnvelope.sealString(text, key: newKey, aad: aad, random: random))])
            })
        }
        return .object(row)
    }

    enum SealedKind { case route, canvas, trip }

    /// A route, canvas or trip's envelopes; nil when it has none.
    static func record(_ kind: SealedKind, id: String, metadataEncrypted: String?, bodyEncrypted: String?, seeds: Seeds,
                       random: RandomSource = SystemRandom()) throws -> JSONValue? {
        guard metadataEncrypted != nil || bodyEncrypted != nil else { return nil }
        let (metadataRecord, bodyRecord, label): (LibraryCrypto.Record, LibraryCrypto.Record, Record) = switch kind {
        case .route: (.routeMetadata, .routeBody, .route)
        case .canvas: (.canvasMetadata, .canvasBody, .canvas)
        case .trip: (.tripMetadata, .tripBody, .trip)
        }
        var row: [String: JSONValue] = ["id": .string(id)]
        do {
            if let metadataEncrypted {
                row["metadataEncrypted"] = .string(try LibraryCrypto.resealRecord(metadataRecord, envelope: metadataEncrypted, oldSeed: seeds.old,
                                                                                  newSeed: seeds.new, userId: seeds.userId, id: id, random: random))
            }
            if let bodyEncrypted {
                row["bodyEncrypted"] = .string(try LibraryCrypto.resealRecord(bodyRecord, envelope: bodyEncrypted, oldSeed: seeds.old,
                                                                              newSeed: seeds.new, userId: seeds.userId, id: id, random: random))
            }
        } catch {
            throw Failure.unreadable(label)
        }
        return .object(row)
    }

    /// Every live share of a private collection, sealed with the new encryption key and the new seed's collection key at
    /// the same version. A recipient on another server, or one whose key is unknown, aborts.
    static func outgoingShares(_ shares: [Share], privateVersions: [String: Int], newSeed: Data, newPrivateKey: Data,
                               recipientKeys: [String: Data], random: RandomSource = SystemRandom()) throws -> [JSONValue] {
        let live = shares.filter { $0.resourceType == "collection" && privateVersions[$0.resourceId] != nil && $0.isLive }
        let remote = live.filter { $0.recipientUserId == nil }.map(\.handle)
        guard remote.isEmpty else { throw Failure.remoteRecipients(remote) }
        return try live.map { share in
            guard let recipientKey = recipientKeys[Handle.canonical(share.handle)] else { throw Failure.missingFriendKey(share.handle) }
            let version = privateVersions[share.resourceId] ?? 1
            let sealed = try CollectionShare(collectionId: share.resourceId, scheme: CollectionScheme.userE2ee.rawValue,
                                             key: KeyDerivation.collectionKey(seed: newSeed, collectionId: share.resourceId, version: version),
                                             keyVersion: version)
                .seal(ownerPrivateKey: newPrivateKey, recipientPublicKey: recipientKey, random: random)
            return .object(["id": .string(share.id), "encryptedData": .string(sealed.ciphertext), "nonce": .string(sealed.nonce)])
        }
    }

    /// Each live collection share sent to this user, re-sealed to its sender under the new key so this user still opens
    /// it. One that won't open, or whose sender's key is unknown, is left out.
    static func incomingShares(_ shares: [Share], oldPrivateKey: Data, newPrivateKey: Data, senderKeys: [String: Data],
                               random: RandomSource = SystemRandom()) -> [JSONValue] {
        shares.compactMap { share in
            guard share.resourceType == "collection", share.isLive, let senderKey = senderKeys[Handle.canonical(share.handle)],
                  let opened = try? CollectionShare.open(.init(ciphertext: share.encryptedData, nonce: share.nonce),
                                                         recipientPrivateKey: oldPrivateKey, senderPublicKey: senderKey),
                  let sealed = try? opened.seal(ownerPrivateKey: newPrivateKey, recipientPublicKey: senderKey, random: random)
            else { return nil }
            return .object(["id": .string(share.id), "encryptedData": .string(sealed.ciphertext), "nonce": .string(sealed.nonce)])
        }
    }
}
