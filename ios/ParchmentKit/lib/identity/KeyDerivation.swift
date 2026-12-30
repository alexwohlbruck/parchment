import CryptoKit
import Foundation

/// The identity's key pairs: Ed25519 for signing, X25519 for encryption. The private halves are the raw
/// HKDF outputs (the Ed25519 seed and the X25519 scalar), never hashed again.
public nonisolated struct IdentityKeys: Equatable, Sendable {
    public var signingPrivateKey: Data
    public var signingPublicKey: Data
    public var encryptionPrivateKey: Data
    public var encryptionPublicKey: Data

    public init(signingPrivateKey: Data, signingPublicKey: Data, encryptionPrivateKey: Data, encryptionPublicKey: Data) {
        self.signingPrivateKey = signingPrivateKey
        self.signingPublicKey = signingPublicKey
        self.encryptionPrivateKey = encryptionPrivateKey
        self.encryptionPublicKey = encryptionPublicKey
    }

    public var signingPublicKeyBase64: String { signingPublicKey.base64EncodedString() }
    public var encryptionPublicKeyBase64: String { encryptionPublicKey.base64EncodedString() }
}

/// Port of `key-derivation.ts`: every key is HKDF-SHA256 with no salt.
public nonisolated enum KeyDerivation {
    public static let personalContext = "parchment-personal-v1"
    public static let metadataContext = "parchment-metadata-v1"

    public static func hkdf(_ ikm: Data, salt: Data = Data(), info: String, length: Int = 32) -> Data {
        hkdf(ikm, salt: salt, info: Data(info.utf8), length: length)
    }

    public static func hkdf(_ ikm: Data, salt: Data = Data(), info: Data, length: Int) -> Data {
        HKDF<SHA256>.deriveKey(inputKeyMaterial: SymmetricKey(data: ikm), salt: salt, info: info, outputByteCount: length)
            .withUnsafeBytes { Data($0) }
    }

    public static func generateSeed(random: RandomSource = SystemRandom()) -> Data {
        random.bytes(32)
    }

    public static func keys(seed: Data) throws -> IdentityKeys {
        let signing = hkdf(seed, info: "parchment-signing-v1")
        let encryption = hkdf(seed, info: "parchment-encryption-v1")
        return IdentityKeys(
            signingPrivateKey: signing,
            signingPublicKey: try Curve25519.Signing.PrivateKey(rawRepresentation: signing).publicKey.rawRepresentation,
            encryptionPrivateKey: encryption,
            encryptionPublicKey: try Curve25519.KeyAgreement.PrivateKey(rawRepresentation: encryption).publicKey.rawRepresentation
        )
    }

    public static func personalKey(seed: Data) -> Data {
        hkdf(seed, info: personalContext)
    }

    public static func metadataKey(seed: Data) -> Data {
        hkdf(seed, info: metadataContext)
    }

    /// Version 1 has no suffix. Routes, canvases and trips use the id `route:<id>` (and so on) at version 1.
    public static func collectionKey(seed: Data, collectionId: String, version: Int = 1) -> Data {
        hkdf(seed, info: version == 1 ? "parchment-collection-\(collectionId)" : "parchment-collection-\(collectionId)-v\(version)")
    }
}
