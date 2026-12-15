import Foundation
import ParchmentKit

/// Port of `lib/map/style/basemap-poi-look.ts`: the lettering of the style's first labelled POI badge layer, so a
/// search result's label matches the basemap POI under it.
nonisolated struct BasemapPoiLook: Equatable, Sendable {
    var layout: [String: JSONValue]
    var paint: [String: JSONValue]

    static let raisedPoiSource = "poi-dots-raised"
    static let poiDotsLayer = "POI dots"
    static let buildingLabelsLayer = "Building labels"
    private static let ownKeys: Set = ["icon-image", "text-field", "text-color", "symbol-sort-key", "icon-opacity", "text-opacity", "visibility"]

    /// `POI_LABEL_LAYOUT`, for a style without POI badges.
    static let fallbackLayout: [String: JSONValue] = [
        "text-size": .number(13),
        "text-font": .array([.string("DIN Pro Medium"), .string("Arial Unicode MS Regular")]),
        "text-max-width": .number(7),
        "text-line-height": .number(1.05),
        "text-padding": .array([.string("interpolate"), .array([.string("linear")]), .array([.string("zoom")]), .number(16), .number(6), .number(17), .number(4)]),
        "text-offset": .array([.number(0), .number(1)]),
        "text-anchor": .string("top"),
    ]

    /// A style layer as far as the look needs it: only a labelled POI symbol layer decodes its layout and paint.
    struct Layer: Decodable, Sendable {
        var look: BasemapPoiLook?

        private enum Key: String, CodingKey {
            case id, type, source, sourceLayer = "source-layer", layout, paint
        }

        init(from decoder: Decoder) throws {
            let layer = try decoder.container(keyedBy: Key.self)
            guard (try? layer.decode(String.self, forKey: .type)) == "symbol",
                  let id = try? layer.decode(String.self, forKey: .id), id != poiDotsLayer, id != buildingLabelsLayer,
                  (try? layer.decode(String.self, forKey: .sourceLayer)) == "poi" || (try? layer.decode(String.self, forKey: .source)) == raisedPoiSource,
                  let layout = try? layer.decode([String: JSONValue].self, forKey: .layout), layout["text-field"] != nil
            else { return }
            let paint = (try? layer.decode([String: JSONValue].self, forKey: .paint)) ?? [:]
            look = BasemapPoiLook(layout: layout.filter { !ownKeys.contains($0.key) }, paint: paint.filter { !ownKeys.contains($0.key) })
        }
    }

    static func resolve(layers: [Layer]) -> BasemapPoiLook? {
        layers.lazy.compactMap(\.look).first
    }
}

/// `poi-badge-colors.json` and `poi-badge-metrics.json` from the style export.
nonisolated struct PoiBadgeColors: Decodable, Equatable, Sendable {
    var plate: String
    var ink: String
    var ring: String
    var lift: String
}

nonisolated struct PoiBadgeMetrics: Decodable, Equatable, Sendable {
    var plateSize: Double
    var glyphRatio: Double
    var ringWidth: Double
    var liftBlur: Double
    var liftDrop: Double

    static let fallback = PoiBadgeMetrics(plateSize: 19, glyphRatio: 0.57, ringWidth: 1.9, liftBlur: 2.2, liftDrop: 0.7)
}
