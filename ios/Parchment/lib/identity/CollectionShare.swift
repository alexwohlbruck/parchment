import Foundation
import ParchmentKit

/// Port of `collection-share.ts`: a collection's key sealed for one recipient under the X25519 share key.
nonisolated struct CollectionShare: Equatable, Sendable {
    static let context = "parchment-share-collection-v1"

    var collectionId: String
    var scheme: String
    /// Only for private (`user-e2ee`) collections.
    var key: Data?
    var keyVersion: Int?

    func seal(ownerPrivateKey: Data, recipientPublicKey: Data, random: RandomSource = SystemRandom()) throws -> FriendEncryption.SealedPair {
        let plaintext = JSONText.object([
            ("collectionId", .string(collectionId)),
            ("scheme", .string(scheme)),
            ("key", key.map { .string($0.base64EncodedString()) }),
            ("keyVersion", key.map { _ in .number(Double(keyVersion ?? 1)) }),
        ])
        return try FriendEncryption.encryptForFriend(plaintext, privateKey: ownerPrivateKey, friendPublicKey: recipientPublicKey,
                                                     context: Self.context, random: random)
    }

    static func open(_ envelope: FriendEncryption.SealedPair, recipientPrivateKey: Data, senderPublicKey: Data) throws -> CollectionShare {
        let payload = try JSONValue(text: FriendEncryption.decryptFromFriend(envelope, privateKey: recipientPrivateKey,
                                                                             friendPublicKey: senderPublicKey, context: context))
        guard let collectionId = payload["collectionId"]?.stringValue, let scheme = payload["scheme"]?.stringValue else {
            throw EnvelopeError.badBase64
        }
        let key = payload["key"]?.stringValue.flatMap { Data(base64Encoded: $0) }
        return CollectionShare(collectionId: collectionId, scheme: scheme, key: key,
                               keyVersion: key == nil ? nil : payload["keyVersion"]?.numberValue.map(Int.init) ?? 1)
    }
}
