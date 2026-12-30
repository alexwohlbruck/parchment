import CryptoKit
import Foundation

/// The forward-secret half of `friend-encryption.ts` (ECIES v2): a fresh X25519 key per message, the v2 envelope
/// bound to both handles and the send time, and the sender's Ed25519 signature over both.
public nonisolated enum FriendShare {
    public static let keyContext = "parchment-ecies-v1"
    public static let recordType = "friend-share-v2"
    public static let maxBlobLength = 16_384

    private static let ephemeralLength = 32
    private static let signatureLength = 64

    public nonisolated struct Binding: Equatable, Sendable {
        public var senderId: String
        public var recipientId: String
        public var relationshipId: String
        /// The sender's `sentAt`, used exactly as sent.
        public var timestamp: String

        public init(sender: String, recipient: String, timestamp: String) {
            senderId = sender
            recipientId = recipient
            relationshipId = FriendShare.relationshipId(sender, recipient)
            self.timestamp = timestamp
        }

        public init(senderId: String, recipientId: String, relationshipId: String, timestamp: String) {
            self.senderId = senderId
            self.recipientId = recipientId
            self.relationshipId = relationshipId
            self.timestamp = timestamp
        }

        public var aad: AAD {
            let sender = Handle.canonical(senderId), recipient = Handle.canonical(recipientId)
            return AAD(userId: recipient, recordType: FriendShare.recordType, recordId: Handle.canonical(relationshipId),
                       keyContext: "\(FriendShare.keyContext)|from=\(sender)|to=\(recipient)|ts=\(timestamp)")
        }
    }

    public enum Failure: Error, Equatable {
        case tooShort
        case badSignature
    }

    /// Both handles lowercased, sorted by UTF-16 code unit, joined with `::`.
    public static func relationshipId(_ a: String, _ b: String) -> String {
        let pair = [Handle.canonical(a), Handle.canonical(b)].sorted(by: JSONText.utf16Order)
        return "\(pair[0])::\(pair[1])"
    }

    /// Draws the 32-byte ephemeral key, then the envelope's 12-byte nonce.
    public static func encrypt(_ plaintext: String, signingPrivateKey: Data, recipientEncryptionKey: Data, binding: Binding,
                        random: RandomSource = SystemRandom()) throws -> String {
        var ephemeralBytes = random.bytes(ephemeralLength)
        defer { ephemeralBytes.resetBytes(in: 0..<ephemeralBytes.count) }
        let ephemeral = try Curve25519.KeyAgreement.PrivateKey(rawRepresentation: ephemeralBytes)
        let ephemeralPub = ephemeral.publicKey.rawRepresentation
        let shared = try ephemeral.sharedSecretFromKeyAgreement(with: .init(rawRepresentation: recipientEncryptionKey))
        let key = KeyDerivation.hkdf(shared.withUnsafeBytes { Data($0) }, info: keyContext)
        let envelope = try CryptoEnvelope.seal(Data(plaintext.utf8), key: key, aad: binding.aad, random: random)
        let signature = try Curve25519.Signing.PrivateKey(rawRepresentation: signingPrivateKey).signature(for: ephemeralPub + envelope)
        return (ephemeralPub + envelope + signature).base64EncodedString()
    }

    /// Checks the signature before any key agreement, then opens the envelope.
    public static func decrypt(_ blob: String, encryptionPrivateKey: Data, senderSigningKey: Data, binding: Binding) throws -> String {
        guard let raw = Data(base64Encoded: blob) else { throw EnvelopeError.badBase64 }
        guard raw.count >= ephemeralLength + CryptoEnvelope.minLength + signatureLength else { throw Failure.tooShort }
        let bytes = [UInt8](raw)
        let ephemeralPub = Data(bytes[..<ephemeralLength])
        let envelope = Data(bytes[ephemeralLength..<(bytes.count - signatureLength)])
        let signature = Data(bytes[(bytes.count - signatureLength)...])
        guard let signer = try? Curve25519.Signing.PublicKey(rawRepresentation: senderSigningKey),
              signer.isValidSignature(signature, for: ephemeralPub + envelope)
        else { throw Failure.badSignature }
        let shared = try Curve25519.KeyAgreement.PrivateKey(rawRepresentation: encryptionPrivateKey)
            .sharedSecretFromKeyAgreement(with: .init(rawRepresentation: ephemeralPub))
        let key = KeyDerivation.hkdf(shared.withUnsafeBytes { Data($0) }, info: keyContext)
        guard let text = String(data: try CryptoEnvelope.open(envelope, key: key, aad: binding.aad), encoding: .utf8) else {
            throw EnvelopeError.notUTF8
        }
        return text
    }
}
