import CryptoKit
import Foundation

/// The static Diffie-Hellman half of `friend-encryption.ts`, and its sealed pair: AES-256-GCM with no AAD,
/// the ciphertext and tag in one base64 field and the nonce in another.
public nonisolated enum FriendEncryption {
    public static let defaultContext = "parchment-share-v1"

    public nonisolated struct SealedPair: Equatable, Sendable {
        public var ciphertext: String
        public var nonce: String

        public init(ciphertext: String, nonce: String) {
            self.ciphertext = ciphertext
            self.nonce = nonce
        }
    }

    public static func publicKey(encryptionPrivateKey: Data) throws -> Data {
        try Curve25519.KeyAgreement.PrivateKey(rawRepresentation: encryptionPrivateKey).publicKey.rawRepresentation
    }

    public static func sharedSecret(privateKey: Data, publicKey: Data) throws -> Data {
        let secret = try Curve25519.KeyAgreement.PrivateKey(rawRepresentation: privateKey)
            .sharedSecretFromKeyAgreement(with: Curve25519.KeyAgreement.PublicKey(rawRepresentation: publicKey))
        return secret.withUnsafeBytes { Data($0) }
    }

    public static func aesKey(sharedSecret: Data, context: String = defaultContext) -> Data {
        KeyDerivation.hkdf(sharedSecret, info: context)
    }

    public static func encrypt(_ plaintext: String, key: Data, random: RandomSource = SystemRandom()) throws -> SealedPair {
        let nonce = random.bytes(12)
        let box = try AES.GCM.seal(Data(plaintext.utf8), using: SymmetricKey(data: key), nonce: AES.GCM.Nonce(data: nonce))
        return SealedPair(ciphertext: (box.ciphertext + box.tag).base64EncodedString(), nonce: nonce.base64EncodedString())
    }

    public static func decrypt(_ pair: SealedPair, key: Data) throws -> String {
        guard let combined = Data(base64Encoded: pair.ciphertext), combined.count >= 16,
              let nonce = Data(base64Encoded: pair.nonce)
        else { throw EnvelopeError.badBase64 }
        let box = try AES.GCM.SealedBox(nonce: AES.GCM.Nonce(data: nonce), ciphertext: combined.dropLast(16), tag: combined.suffix(16))
        guard let text = String(data: try AES.GCM.open(box, using: SymmetricKey(data: key)), encoding: .utf8) else {
            throw EnvelopeError.notUTF8
        }
        return text
    }

    public static func encryptForFriend(_ plaintext: String, privateKey: Data, friendPublicKey: Data, context: String = defaultContext,
                                 random: RandomSource = SystemRandom()) throws -> SealedPair {
        try encrypt(plaintext, key: aesKey(sharedSecret: sharedSecret(privateKey: privateKey, publicKey: friendPublicKey), context: context),
                    random: random)
    }

    public static func decryptFromFriend(_ pair: SealedPair, privateKey: Data, friendPublicKey: Data, context: String = defaultContext) throws -> String {
        try decrypt(pair, key: aesKey(sharedSecret: sharedSecret(privateKey: privateKey, publicKey: friendPublicKey), context: context))
    }
}
