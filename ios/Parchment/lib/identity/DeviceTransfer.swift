import CryptoKit
import Foundation
import ParchmentKit

/// The parts of `device-transfer.ts` 13i builds on, ported now for their vector.
nonisolated enum DeviceTransfer {
    static let keyContext = "parchment-device-transfer-v1"

    nonisolated struct Payload: Codable, Equatable, Sendable {
        var senderEphemeralPub: String
        var sealedSeed: String
        var senderSignature: String
    }

    enum Failure: Error { case badSignature, wrongSeedLength }

    /// The 6-digit matching number both screens show.
    static func sas(receiverPublicKey: Data, senderPublicKey: Data, sessionId: String) -> String {
        let (a, b) = Signing.compare(receiverPublicKey, senderPublicKey) <= 0 ? (receiverPublicKey, senderPublicKey) : (senderPublicKey, receiverPublicKey)
        let digest = KeyDerivation.hkdf(a + b + Data(sessionId.utf8), info: "parchment-device-sas-v1", length: 4)
        let number = digest.reduce(UInt32(0)) { $0 << 8 | UInt32($1) } % 1_000_000
        return String(format: "%06u", number)
    }

    static func seal(seed: Data, senderPrivateKey: Data, receiverPublicKey: Data, sessionId: String, identitySigningKey: Data,
                     random: RandomSource = SystemRandom()) throws -> Payload {
        let senderPublic = try FriendEncryption.publicKey(encryptionPrivateKey: senderPrivateKey).base64EncodedString()
        let receiverPublic = receiverPublicKey.base64EncodedString()
        let key = KeyDerivation.hkdf(try FriendEncryption.sharedSecret(privateKey: senderPrivateKey, publicKey: receiverPublicKey), info: keyContext)
        let sealed = try CryptoEnvelope.sealString(seed.base64EncodedString(), key: key,
                                                   aad: aad(receiver: receiverPublic, sender: senderPublic, sessionId: sessionId), random: random)
        let signature = try Signing.sign(try signable(sessionId: sessionId, receiver: receiverPublic, sender: senderPublic),
                                         privateKey: identitySigningKey)
        return Payload(senderEphemeralPub: senderPublic, sealedSeed: sealed, senderSignature: signature)
    }

    static func open(_ payload: Payload, receiverPrivateKey: Data, sessionId: String, identityPublicKey: Data) throws -> Data {
        let receiverPublic = try FriendEncryption.publicKey(encryptionPrivateKey: receiverPrivateKey).base64EncodedString()
        let message = try signable(sessionId: sessionId, receiver: receiverPublic, sender: payload.senderEphemeralPub)
        guard Signing.verify(message, signature: payload.senderSignature, publicKey: identityPublicKey),
              let senderPublic = Data(base64Encoded: payload.senderEphemeralPub)
        else { throw Failure.badSignature }
        let key = KeyDerivation.hkdf(try FriendEncryption.sharedSecret(privateKey: receiverPrivateKey, publicKey: senderPublic), info: keyContext)
        let text = try CryptoEnvelope.openString(payload.sealedSeed, key: key,
                                                 aad: aad(receiver: receiverPublic, sender: payload.senderEphemeralPub, sessionId: sessionId))
        guard let seed = Data(base64Encoded: text), seed.count == 32 else { throw Failure.wrongSeedLength }
        return seed
    }

    private static func aad(receiver: String, sender: String, sessionId: String) -> AAD {
        AAD(userId: sessionId, recordType: "device-transfer", recordId: "\(receiver)|\(sender)", keyContext: keyContext)
    }

    private static func signable(sessionId: String, receiver: String, sender: String) throws -> String {
        try Signing.signableMessage(type: "device-transfer", payload: [
            "sessionId": .string(sessionId), "receiverEphemeralPub": .string(receiver), "senderEphemeralPub": .string(sender),
        ])
    }
}

/// `deriveSafetyNumber` from `key-pinning.ts`, for Friends: 12 digits from both signing keys.
nonisolated enum SafetyNumber {
    static func derive(_ a: Data, _ b: Data) -> String {
        let (first, second) = Signing.compare(a, b) <= 0 ? (a, b) : (b, a)
        let digest = KeyDerivation.hkdf(first + second, info: "parchment-safety-v1", length: 8)
        let number = String(format: "%012llu", digest.reduce(UInt64(0)) { $0 << 8 | UInt64($1) } % 1_000_000_000_000)
        return stride(from: 0, to: 12, by: 3).map { start in
            String(number.dropFirst(start).prefix(3))
        }.joined(separator: " ")
    }
}

/// The QR the receiver shows (`TransferIdentityDialog.vue`): `{"v":1,"sessionId":"…","receiverPub":"<base64>"}`.
nonisolated struct TransferQR: Equatable, Sendable {
    enum Problem: Error, Equatable { case invalid, missingData }

    var sessionId: String
    var receiverPub: String

    var text: String {
        JSONText.object([("v", .number(1)), ("sessionId", .string(sessionId)), ("receiverPub", .string(receiverPub))])
    }

    /// Not JSON, or not version 1, is invalid; a missing session or key is missing data.
    static func parse(_ text: String) throws(Problem) -> TransferQR {
        guard let json = try? JSONValue(text: text), json.objectValue != nil, json["v"]?.numberValue == 1 else { throw .invalid }
        guard let sessionId = json["sessionId"]?.stringValue?.nilIfEmpty, let receiverPub = json["receiverPub"]?.stringValue?.nilIfEmpty,
              Data(base64Encoded: receiverPub) != nil
        else { throw .missingData }
        return TransferQR(sessionId: sessionId, receiverPub: receiverPub)
    }
}
