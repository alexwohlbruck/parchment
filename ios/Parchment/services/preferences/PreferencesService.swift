import Foundation
import ParchmentKit

/// `users/me/preferences`, as the web's `preferences.service.ts`.
struct PreferencesService {
    /// Identifies this launch's saves, so a pushed echo of its own change can be told apart.
    static let origin = UUID().uuidString.lowercased()

    var api: ApiClient = .shared

    /// The account's preferences, or nil when signed out or offline.
    func fetch() async -> JSONValue? {
        try? await api.get("users/me/preferences")
    }

    /// Each `app` section sent replaces the stored one; sections left out are kept.
    func save(_ body: [String: JSONValue]) async throws {
        var body = body
        body["origin"] = .string(Self.origin)
        let _: JSONValue = try await api.put("users/me/preferences", body: JSONValue.object(body))
    }
}
