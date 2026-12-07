import CryptoKit
import Foundation
import Security

/// Where randomness comes from, injectable so the web's vectors can fix nonces and ephemeral keys.
nonisolated protocol RandomSource: Sendable {
    func bytes(_ count: Int) -> Data
}

nonisolated struct SystemRandom: RandomSource {
    func bytes(_ count: Int) -> Data {
        var data = Data(count: count)
        let status = data.withUnsafeMutableBytes { SecRandomCopyBytes(kSecRandomDefault, count, $0.baseAddress!) }
        precondition(status == errSecSuccess, "SecRandomCopyBytes failed")
        return data
    }
}

nonisolated enum EnvelopeError: Error, Equatable {
    case fieldTooLong
    case badKey
    case tooShort
    case unsupportedVersion(UInt8)
    case unsupportedAlgorithm(UInt8)
    case badBase64
    case notUTF8
}

/// The four fields AES-GCM authenticates beside every v2 envelope, in this order.
nonisolated struct AAD: Equatable, Sendable {
    var userId: String
    var recordType: String
    var recordId: String
    var keyContext: String

    /// Each field as its UTF-8 length in two big-endian bytes, then its bytes (`encodeAAD`).
    func encoded() throws -> Data {
        var out = Data()
        for field in [userId, recordType, recordId, keyContext] {
            let bytes = Data(field.utf8)
            guard bytes.count <= 0xFFFF else { throw EnvelopeError.fieldTooLong }
            out.append(UInt8(bytes.count >> 8))
            out.append(UInt8(bytes.count & 0xFF))
            out.append(bytes)
        }
        return out
    }
}

/// Port of `crypto-envelope.ts`: `[0x02][0x01][12-byte nonce][ciphertext][16-byte tag]`, AES-256-GCM.
nonisolated enum CryptoEnvelope {
    static let version: UInt8 = 0x02
    static let algorithm: UInt8 = 0x01
    static let nonceLength = 12
    static let minLength = 2 + nonceLength + 16

    static func seal(_ plaintext: Data, key: Data, aad: AAD, random: RandomSource = SystemRandom()) throws -> Data {
        guard key.count == 32 else { throw EnvelopeError.badKey }
        let nonce = try AES.GCM.Nonce(data: random.bytes(nonceLength))
        let box = try AES.GCM.seal(plaintext, using: SymmetricKey(data: key), nonce: nonce, authenticating: aad.encoded())
        return Data([version, algorithm]) + Data(nonce) + box.ciphertext + box.tag
    }

    /// Rejects the wrong length, version or algorithm before decrypting. A failed tag check throws.
    static func open(_ envelope: Data, key: Data, aad: AAD) throws -> Data {
        let bytes = [UInt8](envelope)
        guard bytes.count >= minLength else { throw EnvelopeError.tooShort }
        guard bytes[0] == version else { throw EnvelopeError.unsupportedVersion(bytes[0]) }
        guard bytes[1] == algorithm else { throw EnvelopeError.unsupportedAlgorithm(bytes[1]) }
        guard key.count == 32 else { throw EnvelopeError.badKey }
        let box = try AES.GCM.SealedBox(
            nonce: AES.GCM.Nonce(data: Data(bytes[2..<14])),
            ciphertext: Data(bytes[14..<(bytes.count - 16)]),
            tag: Data(bytes[(bytes.count - 16)...])
        )
        return try AES.GCM.open(box, using: SymmetricKey(data: key), authenticating: aad.encoded())
    }

    static func sealString(_ plaintext: String, key: Data, aad: AAD, random: RandomSource = SystemRandom()) throws -> String {
        try seal(Data(plaintext.utf8), key: key, aad: aad, random: random).base64EncodedString()
    }

    static func openString(_ envelope: String, key: Data, aad: AAD) throws -> String {
        guard let data = Data(base64Encoded: envelope) else { throw EnvelopeError.badBase64 }
        guard let text = String(data: try open(data, key: key, aad: aad), encoding: .utf8) else { throw EnvelopeError.notUTF8 }
        return text
    }
}
