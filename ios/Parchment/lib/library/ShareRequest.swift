import Foundation
import ParchmentKit

/// The `POST /sharing` body for one friend, as `ShareDialog.addShare` builds it: the sealed envelope always, and for a
/// friend on another server the signed v2 `RESOURCE_SHARE` envelope the remote server checks.
nonisolated enum ShareRequest {
    struct Federation {
        var from: String
        var signingPrivateKey: Data
        var nonce: String
        var timestamp: String

        static func make(from: String, signingPrivateKey: Data, now: Date = .now, random: RandomSource = SystemRandom()) -> Federation {
            Federation(from: from, signingPrivateKey: signingPrivateKey, nonce: random.bytes(16).base64EncodedString(), timestamp: ISODate.format(now))
        }
    }

    static func body(share: CollectionShare, ownerPrivateKey: Data, recipient: ShareRecipient, role: ShareRole, federation: Federation?,
                     random: RandomSource = SystemRandom()) throws -> JSONValue {
        let sealed = try share.seal(ownerPrivateKey: ownerPrivateKey, recipientPublicKey: recipient.encryptionKey, random: random)
        var body: [String: JSONValue] = [
            "recipientHandle": .string(recipient.handle), "resourceType": .string("collection"), "resourceId": .string(share.collectionId),
            "role": .string(role.rawValue), "encryptedData": .string(sealed.ciphertext), "nonce": .string(sealed.nonce),
        ]
        if let federation {
            let signable = try CanonicalJSON.clientSignableV2(
                protocolVersion: 2, messageType: "RESOURCE_SHARE", messageVersion: 1, from: federation.from, to: recipient.handle,
                nonce: federation.nonce, timestamp: federation.timestamp,
                payload: ["resourceType": .string("collection"), "resourceId": .string(share.collectionId),
                          "encryptedData": .string(sealed.ciphertext), "nonce": .string(sealed.nonce), "role": .string(role.rawValue)]
            )
            body["federationSignature"] = .string(try Signing.sign(signable, privateKey: federation.signingPrivateKey))
            body["federationNonce"] = .string(federation.nonce)
            body["federationTimestamp"] = .string(federation.timestamp)
        }
        return .object(body)
    }
}
