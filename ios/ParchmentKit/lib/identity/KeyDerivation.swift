import CryptoKit
import Foundation

/// The identity's key pairs: Ed25519 for signing, X25519 for encryption. The private halves are the raw
/// HKDF outputs (the Ed25519 seed and the X25519 scalar), never hashed again.
nonisolated struct IdentityKeys: Equatable, Sendable {
    var signingPrivateKey: Data
    var signingPublicKey: Data
    var encryptionPrivateKey: Data
    var encryptionPublicKey: Data

    var signingPublicKeyBase64: String { signingPublicKey.base64EncodedString() }
    var encryptionPublicKeyBase64: String { encryptionPublicKey.base64EncodedString() }
}

/// Port of `key-derivation.ts`: every key is HKDF-SHA256 with no salt.
nonisolated enum KeyDerivation {
    static let personalContext = "parchment-personal-v1"
    static let metadataContext = "parchment-metadata-v1"

    static func hkdf(_ ikm: Data, salt: Data = Data(), info: String, length: Int = 32) -> Data {
        hkdf(ikm, salt: salt, info: Data(info.utf8), length: length)
    }

    static func hkdf(_ ikm: Data, salt: Data = Data(), info: Data, length: Int) -> Data {
        HKDF<SHA256>.deriveKey(inputKeyMaterial: SymmetricKey(data: ikm), salt: salt, info: info, outputByteCount: length)
            .withUnsafeBytes { Data($0) }
    }

    static func generateSeed(random: RandomSource = SystemRandom()) -> Data {
        random.bytes(32)
    }

    static func keys(seed: Data) throws -> IdentityKeys {
        let signing = hkdf(seed, info: "parchment-signing-v1")
        let encryption = hkdf(seed, info: "parchment-encryption-v1")
        return IdentityKeys(
            signingPrivateKey: signing,
            signingPublicKey: try Curve25519.Signing.PrivateKey(rawRepresentation: signing).publicKey.rawRepresentation,
            encryptionPrivateKey: encryption,
            encryptionPublicKey: try Curve25519.KeyAgreement.PrivateKey(rawRepresentation: encryption).publicKey.rawRepresentation
        )
    }

    static func personalKey(seed: Data) -> Data {
        hkdf(seed, info: personalContext)
    }

    static func metadataKey(seed: Data) -> Data {
        hkdf(seed, info: metadataContext)
    }

    /// Version 1 has no suffix. Routes, canvases and trips use the id `route:<id>` (and so on) at version 1.
    static func collectionKey(seed: Data, collectionId: String, version: Int = 1) -> Data {
        hkdf(seed, info: version == 1 ? "parchment-collection-\(collectionId)" : "parchment-collection-\(collectionId)-v\(version)")
    }
}
