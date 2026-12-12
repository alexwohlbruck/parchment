import Foundation
import ParchmentKit

/// Port of `lib/map/style/basemap-poi-look.ts`: the lettering of the style's first labelled POI badge layer, so a
/// search result's label matches the basemap POI under it.
nonisolated struct BasemapPoiLook: Equatable {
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

    static func resolve(layers: [JSONValue]) -> BasemapPoiLook? {
        for case .object(let layer) in layers {
            guard case .string("symbol")? = layer["type"], case .string(let id)? = layer["id"],
                  id != poiDotsLayer, id != buildingLabelsLayer
            else { continue }
            let isPoi = layer["source-layer"] == .string("poi") || layer["source"] == .string(raisedPoiSource)
            guard isPoi, case .object(let layout)? = layer["layout"], layout["text-field"] != nil else { continue }
            let paint: [String: JSONValue] = if case .object(let paint)? = layer["paint"] { paint } else { [:] }
            return BasemapPoiLook(layout: layout.filter { !ownKeys.contains($0.key) }, paint: paint.filter { !ownKeys.contains($0.key) })
        }
        return nil
    }

    /// From a style document's JSON text.
    static func resolve(styleJSON: String?) -> BasemapPoiLook? {
        guard let data = styleJSON?.data(using: .utf8),
              case .object(let style)? = try? JSONDecoder().decode(JSONValue.self, from: data),
              case .array(let layers)? = style["layers"]
        else { return nil }
        return resolve(layers: layers)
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
