import Foundation
import ParchmentKit

/// Port of `device-encryption.ts`: a device's name, model and latest report, sealed so only the user's own devices
/// (and the web, which also holds the seed) can open them.
nonisolated enum DeviceEncryption {
    static let keyContext = "parchment-devices-v1"

    struct Info: Codable, Equatable, Sendable {
        var name: String
        var model: String

        /// `{"name":…,"model":…}`, the web's field order.
        var jsonText: String { JSONText.object([("name", .string(name)), ("model", .string(model))]) }
    }

    static func key(seed: Data) -> Data {
        KeyDerivation.hkdf(seed, info: keyContext)
    }

    static func infoAAD(userId: String, deviceId: String) -> AAD {
        AAD(userId: userId, recordType: "device-info", recordId: deviceId, keyContext: keyContext)
    }

    /// The report's nonce is bound in, so a captured report can't be replayed as a later one.
    static func locationAAD(userId: String, deviceId: String, nonce: String) -> AAD {
        AAD(userId: userId, recordType: "device-location", recordId: deviceId, keyContext: "\(keyContext)|ts=\(nonce)")
    }

    static func sealInfo(_ info: Info, seed: Data, userId: String, deviceId: String, random: RandomSource = SystemRandom()) throws -> String {
        try CryptoEnvelope.sealString(info.jsonText, key: key(seed: seed), aad: infoAAD(userId: userId, deviceId: deviceId), random: random)
    }

    static func openInfo(_ envelope: String, seed: Data, userId: String, deviceId: String) throws -> Info {
        let text = try CryptoEnvelope.openString(envelope, key: key(seed: seed), aad: infoAAD(userId: userId, deviceId: deviceId))
        return try JSONDecoder().decode(Info.self, from: Data(text.utf8))
    }

    static func sealLocation(_ location: LocationData, seed: Data, userId: String, deviceId: String, nonce: String,
                             random: RandomSource = SystemRandom()) throws -> String {
        try CryptoEnvelope.sealString(location.jsonText, key: key(seed: seed),
                                      aad: locationAAD(userId: userId, deviceId: deviceId, nonce: nonce), random: random)
    }

    static func openLocation(_ envelope: String, seed: Data, userId: String, deviceId: String, nonce: String) throws -> LocationData? {
        LocationData(json: try CryptoEnvelope.openString(envelope, key: key(seed: seed),
                                                         aad: locationAAD(userId: userId, deviceId: deviceId, nonce: nonce)))
    }
}
