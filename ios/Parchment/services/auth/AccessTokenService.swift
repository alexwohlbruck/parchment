import Foundation
import ParchmentKit

/// API keys and connected apps, as the web's `access-token.service.ts`.
protocol AccessTokenService: Sendable {
    func list() async throws -> [AccessTokenSummary]
    func create(_ request: AccessTokenCreate) async throws -> AccessTokenSummary
    func revoke(_ id: String) async throws
}

nonisolated struct AccessTokenCreate: Encodable, Sendable {
    var name: String
    var scopes: [String]
    /// Nil never expires, sent as `null`.
    var expiresInDays: Int?
    var unlimited: Bool

    func encode(to encoder: Encoder) throws {
        var container = encoder.container(keyedBy: CodingKeys.self)
        try container.encode(name, forKey: .name)
        try container.encode(scopes, forKey: .scopes)
        try container.encode(expiresInDays, forKey: .expiresInDays)
        if unlimited { try container.encode(true, forKey: .unlimited) }
    }

    private enum CodingKeys: String, CodingKey { case name, scopes, expiresInDays, unlimited }
}

struct LiveAccessTokenService: AccessTokenService {
    var api: ApiClient = .shared

    func list() async throws -> [AccessTokenSummary] { try await api.get("auth/tokens") }
    func create(_ request: AccessTokenCreate) async throws -> AccessTokenSummary { try await api.post("auth/tokens", body: request) }
    func revoke(_ id: String) async throws { try await api.delete("auth/tokens/\(id.pathEscaped)") }
}

