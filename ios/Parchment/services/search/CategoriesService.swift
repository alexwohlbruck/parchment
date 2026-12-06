import Foundation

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
}
