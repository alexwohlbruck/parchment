import Foundation

nonisolated struct PlaceCategoryDefinition: Codable, Equatable, Sendable {
    struct Colors: Codable, Equatable, Sendable {
        var light: String
        var dark: String
    }

    var id: String
    var label: String
    var colors: Colors
}

/// Fetches the category colours (`GET /search/categories/palette`) and keeps them for a week.
final class CategoryPaletteService {
    static let maxAge: TimeInterval = 7 * 24 * 60 * 60
    private static let key = "parchment-category-palette"

    private struct Response: Decodable {
        var palette: [PlaceCategoryDefinition]
    }

    private struct Stored: Codable {
        var palette: [PlaceCategoryDefinition]
        var savedAt: Date
    }

    private let api: ApiClient
    private let defaults: UserDefaults

    init(api: ApiClient = .shared, defaults: UserDefaults = .standard) {
        self.api = api
        self.defaults = defaults
    }

    func cached() -> (palette: [PlaceCategoryDefinition], isStale: Bool)? {
        guard let data = defaults.data(forKey: Self.key), let stored = try? JSONDecoder().decode(Stored.self, from: data) else { return nil }
        return (stored.palette, Date.now.timeIntervalSince(stored.savedAt) > Self.maxAge)
    }

    func fetch() async throws -> [PlaceCategoryDefinition] {
        let palette = (try await api.get("/search/categories/palette") as Response).palette
        if let data = try? JSONEncoder().encode(Stored(palette: palette, savedAt: .now)) { defaults.set(data, forKey: Self.key) }
        return palette
    }
}
