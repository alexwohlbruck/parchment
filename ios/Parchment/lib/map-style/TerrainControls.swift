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
        /// Use 1× with 3D landmarks, which keep their real dimensions as the ground scales.
        var exaggeration: Double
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

extension TerrainControls.Terrain {
    private nonisolated enum CodingKeys: String, CodingKey { case source, exaggeration, shading }

    nonisolated init(from decoder: Decoder) throws {
        let values = try decoder.container(keyedBy: CodingKeys.self)
        source = try values.decode(String.self, forKey: .source)
        exaggeration = try values.decodeIfPresent(Double.self, forKey: .exaggeration) ?? 1
        shading = try values.decodeIfPresent(Double.self, forKey: .shading)
    }
}
