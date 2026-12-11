import Foundation
import ParchmentKit

/// The category names and icons (`GET /search/categories`), cached per app language for a day, as
/// `category.store.ts` keeps them under `parchment-categories-<language>`.
final class CategoriesService {
    static let maxAge: TimeInterval = 24 * 60 * 60
    static let schemaVersion = 5

    private struct Stored: Codable {
        var categories: [CategoryResult]
        var savedAt: Date
        var schemaVersion: Int
    }

    private let search: SearchService
    private let defaults: UserDefaults

    init(search: SearchService = .shared, defaults: UserDefaults = .standard) {
        self.search = search
        self.defaults = defaults
    }

    static func key(_ language: String) -> String { "parchment-categories-\(language)" }

    func cached(language: String, now: Date = .now) -> [CategoryResult]? {
        guard let data = defaults.data(forKey: Self.key(language)),
              let stored = try? JSONDecoder().decode(Stored.self, from: data),
              stored.schemaVersion == Self.schemaVersion,
              now.timeIntervalSince(stored.savedAt) <= Self.maxAge,
              !stored.categories.isEmpty
        else { return nil }
        return stored.categories
    }

    func fetch(language: String) async throws -> [CategoryResult] {
        let categories = try await search.categories()
        let stored = Stored(categories: categories, savedAt: .now, schemaVersion: Self.schemaVersion)
        if let data = try? JSONEncoder().encode(stored) { defaults.set(data, forKey: Self.key(language)) }
        return categories
    }

    /// Place type names by map icon (`GET /search/categories/place-types`), cached per server and locale for a day.
    func placeTypeLabels(locale: String, server: URL, api: ApiClient = .shared,
                         documents: ServerDocumentCache = .shared) async -> [String: String]? {
        nonisolated struct Response: Codable, Sendable { var labels: [String: String] }
        let key = "parchment-place-types-\(locale)"
        let cached = await documents.read(Response.self, server: server, key: key)
        if let cached, !cached.isStale { return cached.value.labels }
        guard let fresh: Response = try? await api.get("search/categories/place-types", server: server) else { return cached?.value.labels }
        await documents.write(fresh, server: server, key: key)
        return fresh.labels
    }
}
