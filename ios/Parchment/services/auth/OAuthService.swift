import Foundation
import ParchmentKit

/// A third-party app asking to use the account (`oauth.service.ts`).
nonisolated struct AuthorizationRequest: Decodable, Equatable, Sendable {
    struct Client: Decodable, Equatable, Sendable {
        let id: String
        let name: String
        let redirectHost: String
        /// The host that published the client's metadata, when it identified itself with one.
        let verifiedHost: String?
    }

    let client: Client
    let scopes: [String]
    /// Where to send the user if they decline.
    let denyUrl: String
}

struct OAuthService {
    var api: ApiClient = .shared

    func describe(_ query: [String: String]) async throws -> AuthorizationRequest {
        try await api.get("oauth/authorize/request", query: query)
    }

    /// Where to send the user: back to the app, carrying a code.
    func approve(_ query: [String: String], scopes: [String]) async throws -> URL {
        struct Response: Decodable { let redirectTo: String }
        let response: Response = try await api.post("oauth/authorize", body: Self.approval(query, scopes: scopes))
        guard let url = URL(string: response.redirectTo) else { throw URLError(.badURL) }
        return url
    }

    /// The request as it came, with the scopes the user left on, space-separated.
    static func approval(_ query: [String: String], scopes: [String]) -> [String: String] {
        query.merging(["scope": scopes.joined(separator: " ")]) { _, chosen in chosen }
    }

    /// Unticking keeps the request's own order (`ScopePicker.vue`).
    static func toggle(_ scope: String, on: Bool, selected: [String], requested: [String]) -> [String] {
        on ? requested.filter { $0 == scope || selected.contains($0) } : selected.filter { $0 != scope }
    }
}
