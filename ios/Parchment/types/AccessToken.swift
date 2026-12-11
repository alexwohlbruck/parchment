import Foundation

/// `server/src/types/access-token.types.ts`.
nonisolated struct AccessTokenSummary: Codable, Hashable, Sendable, Identifiable {
    enum Kind: String, Codable, Sendable { case personal, oauth }

    var id: String
    var kind: Kind
    var name: String
    var scopes: [String]
    var hint: String
    var unlimited: Bool
    var createdAt: String
    var lastUsedAt: String?
    var expiresAt: String?
    /// Only in the creation response.
    var secret: String?
}

nonisolated enum AccessTokenScopes {
    /// `TOKEN_SCOPES`, in the server's order.
    static let all = ["places:read", "trips:read", "weather:read", "library:read", "library:write"]
    static let defaults = all.filter { $0.hasSuffix(":read") }
    /// `PERSONAL_TOKEN_DAYS`; nil never expires.
    static let lifetimes: [Int?] = [30, 90, 365, nil]
    static let defaultLifetime: Int? = 90
}
