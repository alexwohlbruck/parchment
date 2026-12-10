import Foundation
import ParchmentKit

nonisolated struct PlaceCategoryDefinition: Codable, Equatable, Sendable {
    struct Colors: Codable, Equatable, Sendable {
        var light: String
        var dark: String
    }

    var id: String
    var label: String
    var colors: Colors
}

/// Fetches the category colours (`GET /search/categories/palette`), cached per server for a day.
final class CategoryPaletteService {
    static let key = "parchment-category-palette"

    private struct Response: Decodable {
        var palette: [PlaceCategoryDefinition]
    }

    private let api: ApiClient
    private let documents: ServerDocumentCache

    init(api: ApiClient = .shared, documents: ServerDocumentCache = .shared) {
        self.api = api
        self.documents = documents
    }

    func cached(server: URL) async -> ServerDocumentCache.Entry<[PlaceCategoryDefinition]>? {
        await documents.read([PlaceCategoryDefinition].self, server: server, key: Self.key)
    }

    func fetch(server: URL) async throws -> [PlaceCategoryDefinition] {
        let palette = (try await api.get("/search/categories/palette", server: server) as Response).palette
        await documents.write(palette, server: server, key: Self.key)
        return palette
    }
}
