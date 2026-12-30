import Foundation
import ParchmentKit

/// A passkey recovery slot: the seed wrapped under one passkey's PRF output (`passkey-prf.ts`).
nonisolated struct WrappedKeySlot: Codable, Equatable, Sendable {
    var credentialId: String
    var wrappedKm: String
    var wrapAlgo: String
    var slotSignature: String
}

nonisolated enum PasskeyPRF {
    static let wrapContext = "parchment-prf-wrap-v1"
    static let wrapAlgo = "aes-256-gcm-prf-v1"

    enum Failure: Error, Equatable {
        case outputTooShort
        case unsupportedAlgorithm(String)
        case wrongSeedLength
    }

    /// The constant PRF input the server sends (`31e086b6…a076`).
    static let salt = KeyDerivation.hkdf(Data("parchment".utf8), info: "parchment-prf-salt-v2")

    static func wrapKey(prfOutput: Data) throws -> Data {
        guard prfOutput.count >= 16 else { throw Failure.outputTooShort }
        return KeyDerivation.hkdf(prfOutput, info: wrapContext)
    }

    static func buildSlot(seed: Data, prfOutput: Data, userId: String, credentialId: String, signingPrivateKey: Data,
                          random: RandomSource = SystemRandom()) throws -> WrappedKeySlot {
        let wrappedKm = try CryptoEnvelope.sealString(seed.base64EncodedString(), key: wrapKey(prfOutput: prfOutput),
                                                      aad: aad(userId: userId, credentialId: credentialId), random: random)
        let message = try signable(userId: userId, credentialId: credentialId, wrappedKm: wrappedKm, wrapAlgo: wrapAlgo)
        return WrappedKeySlot(credentialId: credentialId, wrappedKm: wrappedKm, wrapAlgo: wrapAlgo,
                              slotSignature: try Signing.sign(message, privateKey: signingPrivateKey))
    }

    /// The server may have swapped the slot; only the identity's signing key can vouch for it.
    static func verify(_ slot: WrappedKeySlot, userId: String, signingPublicKey: Data) -> Bool {
        guard let message = try? signable(userId: userId, credentialId: slot.credentialId, wrappedKm: slot.wrappedKm, wrapAlgo: slot.wrapAlgo)
        else { return false }
        return Signing.verify(message, signature: slot.slotSignature, publicKey: signingPublicKey)
    }

    /// Call only after `verify` passed.
    static func unwrap(_ slot: WrappedKeySlot, prfOutput: Data, userId: String) throws -> Data {
        guard slot.wrapAlgo == wrapAlgo else { throw Failure.unsupportedAlgorithm(slot.wrapAlgo) }
        let text = try CryptoEnvelope.openString(slot.wrappedKm, key: wrapKey(prfOutput: prfOutput),
                                                 aad: aad(userId: userId, credentialId: slot.credentialId))
        guard let seed = Data(base64Encoded: text), seed.count == 32 else { throw Failure.wrongSeedLength }
        return seed
    }

    private static func aad(userId: String, credentialId: String) -> AAD {
        AAD(userId: userId, recordType: "wrapped-master-key", recordId: credentialId, keyContext: wrapContext)
    }

    private static func signable(userId: String, credentialId: String, wrappedKm: String, wrapAlgo: String) throws -> String {
        try Signing.signableMessage(type: "wrapped-km-slot", payload: [
            "userId": .string(userId), "credentialId": .string(credentialId),
            "wrappedKm": .string(wrappedKm), "wrapAlgo": .string(wrapAlgo),
        ])
    }
}
