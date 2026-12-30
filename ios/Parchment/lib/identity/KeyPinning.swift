import Foundation
import ParchmentKit

/// A friend's public keys as first seen (`FriendPin` in `key-pinning.ts`).
nonisolated struct FriendPin: Equatable, Sendable {
    var handle: String
    var signingKey: String
    var encryptionKey: String
    var firstSeenAt: Double
    var verified: Bool

    init(handle: String, signingKey: String, encryptionKey: String, firstSeenAt: Double, verified: Bool = false) {
        self.handle = handle
        self.signingKey = signingKey
        self.encryptionKey = encryptionKey
        self.firstSeenAt = firstSeenAt
        self.verified = verified
    }

    init?(json: JSONValue) {
        guard let handle = json["handle"]?.stringValue, let signingKey = json["signingKey"]?.stringValue,
              let encryptionKey = json["encryptionKey"]?.stringValue
        else { return nil }
        self.init(handle: handle, signingKey: signingKey, encryptionKey: encryptionKey,
                  firstSeenAt: json["firstSeenAt"]?.numberValue ?? 0, verified: json["verified"]?.boolValue ?? false)
    }

    /// The web's field order: handle, signingKey, encryptionKey, firstSeenAt, verified.
    var jsonText: String {
        JSONText.object([("handle", .string(handle)), ("signingKey", .string(signingKey)), ("encryptionKey", .string(encryptionKey)),
                         ("firstSeenAt", .number(firstSeenAt)), ("verified", .bool(verified))])
    }
}

/// Port of `key-pinning.ts`: trust-on-first-use pins of friends' keys, sealed under the personal key as the web's
/// `{ciphertext, nonce, version: 1}` so the format stays the same everywhere.
nonisolated enum KeyPinning {
    enum Decision: String, Sendable { case pinned, match, mismatch }

    /// The store exists but won't open: never treat it as empty.
    struct Unreadable: Error {}

    static func compare(_ existing: FriendPin?, signingKey: String, encryptionKey: String) -> Decision {
        guard let existing else { return .pinned }
        return existing.signingKey == signingKey && existing.encryptionKey == encryptionKey ? .match : .mismatch
    }

    /// By canonical handle, keeping the oldest pin when two collide.
    static func normalize(_ pins: [String: FriendPin]) -> [String: FriendPin] {
        var normalized: [String: FriendPin] = [:]
        for pin in pins.values.sorted(by: { $0.firstSeenAt < $1.firstSeenAt }) {
            let key = Handle.canonical(pin.handle)
            guard var first = normalized[key] else {
                normalized[key] = pin
                continue
            }
            let sameKeys = compare(first, signingKey: pin.signingKey, encryptionKey: pin.encryptionKey) == .match
            first.verified = first.verified || (sameKeys && pin.verified)
            normalized[key] = first
        }
        return normalized
    }

    static func seal(_ pins: [String: FriendPin], seed: Data, random: RandomSource = SystemRandom()) throws -> String {
        let plaintext = "{" + pins.keys.sorted(by: JSONText.utf16Order).map { JSONText.quote($0) + ":" + pins[$0]!.jsonText }
            .joined(separator: ",") + "}"
        let sealed = try FriendEncryption.encrypt(plaintext, key: KeyDerivation.personalKey(seed: seed), random: random)
        return JSONText.object([("ciphertext", .string(sealed.ciphertext)), ("nonce", .string(sealed.nonce)), ("version", .number(1))])
    }

    static func open(_ stored: String, seed: Data) throws -> [String: FriendPin] {
        guard let envelope = try? JSONValue(text: stored), let ciphertext = envelope["ciphertext"]?.stringValue,
              let nonce = envelope["nonce"]?.stringValue,
              let text = try? FriendEncryption.decrypt(.init(ciphertext: ciphertext, nonce: nonce), key: KeyDerivation.personalKey(seed: seed)),
              let fields = (try? JSONValue(text: text))?.objectValue
        else { throw Unreadable() }
        return normalize(fields.compactMapValues(FriendPin.init(json:)))
    }
}
