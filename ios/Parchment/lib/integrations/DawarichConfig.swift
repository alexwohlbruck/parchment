import Foundation
import ParchmentKit

/// The Dawarich address and token, opened from the user's sealed integration config. Held in memory only.
nonisolated struct DawarichCredentials: Equatable, Sendable {
    var url: String
    var apiToken: String

    /// The headers our server forwards to Dawarich for one request.
    var headers: [String: String] {
        ["X-Integration-Endpoint": url, "X-Integration-Token": apiToken]
    }
}

/// The Dawarich half of the web's `hydrateE2eeConfigs` and `dawarichConfig`.
nonisolated enum DawarichConfig {
    static let integrationId = "dawarich"
    static let capability = "locationHistory"

    /// Nil when the envelope won't open, or either value is empty.
    static func open(_ envelope: String, seed: Data, userId: String) -> DawarichCredentials? {
        guard let json = IntegrationConfigEnvelope.open(envelope, integrationId: integrationId, seed: seed, userId: userId),
              let url = json["url"]?.stringValue?.nilIfEmpty,
              let token = json["apiToken"]?.stringValue?.nilIfEmpty
        else { return nil }
        return DawarichCredentials(url: url, apiToken: token)
    }
}

/// A `user-e2ee` integration's config, sealed under the personal key as the blob `integration-config:<integrationId>`
/// (`hydrateE2eeConfigs`).
nonisolated enum IntegrationConfigEnvelope {
    static func blobType(_ integrationId: String) -> String { "integration-config:\(integrationId)" }

    static func open(_ envelope: String, integrationId: String, seed: Data, userId: String) -> [String: JSONValue]? {
        let aad = LibraryCrypto.personalBlobAAD(userId: userId, blobType: blobType(integrationId))
        guard let text = try? CryptoEnvelope.openString(envelope, key: KeyDerivation.personalKey(seed: seed), aad: aad) else { return nil }
        return (try? JSONValue(text: text))?.objectValue
    }
}
