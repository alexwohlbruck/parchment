import Foundation
import ParchmentKit

/// What the app's own layers read from a basemap style document, parsed once per style rather than by each layer: a
/// style runs to megabytes.
nonisolated struct BasemapStyleFacts: Equatable, Sendable {
    /// `metadata["parchment:slots"]`: the style layer each of the app's slots draws beneath.
    var slots: [String: String] = [:]
    var poiLook: BasemapPoiLook?
    /// `sky.fog-color`, the colour the web's terrain hazes into at the horizon.
    var fogColor: CSSColor?

    static let none = BasemapStyleFacts()

    private init() {}

    init(styleJSON: String) {
        struct Document: Decodable {
            var metadata: [String: JSONValue]?
            var sky: [String: JSONValue]?
            var layers: [BasemapPoiLook.Layer]?
        }
        guard let style = try? JSONDecoder().decode(Document.self, from: Data(styleJSON.utf8)) else { return }
        if case .object(let slots)? = style.metadata?["parchment:slots"] {
            self.slots = slots.compactMapValues { if case .string(let id) = $0 { id } else { nil } }
        }
        poiLook = style.layers.flatMap(BasemapPoiLook.resolve(layers:))
        if case .string(let fog)? = style.sky?["fog-color"] { fogColor = CSSColor(fog) }
    }
}
