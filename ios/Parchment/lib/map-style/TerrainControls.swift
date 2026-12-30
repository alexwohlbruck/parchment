import Foundation

/// `controls.json`'s `terrain3d`: the elevation source and terrain the web's `terrain.ts` describes.
nonisolated struct TerrainControls: Decodable, Equatable, Sendable {
    struct Source: Decodable, Equatable, Sendable {
        var tiles: [String]
        var encoding: String
        var tileSize: Double
        var maxzoom: Double
        var attribution: String?
    }

    struct Terrain: Decodable, Equatable, Sendable {
        var source: String
        // Older style bundles can carry an exaggerated scale. Decks and landmarks use real metres.
        var exaggeration: Double { 1 }
        var shading: Double?
    }

    var sourceId: String
    var source: Source
    var terrain: Terrain

    static func parse(controls data: Data) throws -> TerrainControls {
        struct Controls: Decodable { var terrain3d: TerrainControls }
        return try JSONDecoder().decode(Controls.self, from: data).terrain3d
    }
}
