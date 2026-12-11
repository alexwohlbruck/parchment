import Foundation

/// `controls.json`'s `layerAppearances` and `temporalLayers`: the built-in layers' looks, the street pattern
/// their preview tiles draw along, and which layers read the map time.
nonisolated struct LayerAppearanceControls: Equatable, Sendable {
    /// One stroke of the preview tiles' street pattern, in a 100 × 42 box.
    struct PreviewPath: Decodable, Equatable, Sendable {
        var d: String
        var width: Double
    }

    var table: LayerAppearanceTable
    var paths: [PreviewPath]
    var temporalLayers: [TemporalLayer]

    /// Empty for an export that predates them.
    static func parse(controls data: Data) throws -> LayerAppearanceControls {
        struct Appearances: Decodable {
            var groups: LayerAppearanceTable
            var paths: [PreviewPath]
        }
        struct Controls: Decodable {
            var layerAppearances: Appearances?
            var temporalLayers: [TemporalLayer]?
        }
        let controls = try JSONDecoder().decode(Controls.self, from: data)
        return LayerAppearanceControls(
            table: controls.layerAppearances?.groups ?? [:],
            paths: controls.layerAppearances?.paths ?? [],
            temporalLayers: controls.temporalLayers ?? []
        )
    }
}
