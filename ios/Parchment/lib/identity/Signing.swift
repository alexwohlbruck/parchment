import CryptoKit
import Foundation
import ParchmentKit

/// Port of `signing.ts`. CryptoKit's Ed25519 signatures are randomized: they verify everywhere, but don't
/// match the web's bytes for the same input.
nonisolated enum Signing {
    static func sign(_ message: String, privateKey: Data) throws -> String {
        try Curve25519.Signing.PrivateKey(rawRepresentation: privateKey).signature(for: Data(message.utf8)).base64EncodedString()
    }

    static func verify(_ message: String, signature: String, publicKey: Data) -> Bool {
        guard let signature = Data(base64Encoded: signature),
              let key = try? Curve25519.Signing.PublicKey(rawRepresentation: publicKey)
        else { return false }
        return key.isValidSignature(signature, for: Data(message.utf8))
    }

    static func publicKey(signingPrivateKey: Data) throws -> Data {
        try Curve25519.Signing.PrivateKey(rawRepresentation: signingPrivateKey).publicKey.rawRepresentation
    }

    /// `{"type":"<type>"` then the payload's members sorted by UTF-16 code unit, then `}`.
    static func signableMessage(type: String, payload: [String: JSONValue]) throws -> String {
        guard payload["type"] == nil else { throw CanonicalJSON.Error.typeKey }
        let canonical = try CanonicalJSON.string(.object(payload))
        let members = canonical.dropFirst().dropLast()
        return "{\"type\":" + JSONText.quote(type) + (members.isEmpty ? "" : "," + members) + "}"
    }

    /// Unsigned, byte by byte; a shorter prefix sorts first.
    static func compare(_ a: Data, _ b: Data) -> Int {
        for (x, y) in zip(a, b) where x != y { return Int(x) - Int(y) }
        return a.count - b.count
    }
}
