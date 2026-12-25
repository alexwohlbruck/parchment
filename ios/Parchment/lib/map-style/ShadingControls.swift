import Foundation
import ParchmentKit

/// `controls.json`'s `shading` and `shadowModes`: each flavor's engine shading (`edgeWidth` in CSS pixels), each map
/// style's overrides, the style light's intensity, and each shadow mode's visibility settings.
nonisolated struct ShadingControls: Decodable, Equatable, Sendable {
    struct Flavor: Decodable, Equatable, Sendable {
        var options: [String: JSONValue]
        var themes: [String: [String: JSONValue]]
        var styleLightIntensity: Double
    }

    var shading: [String: Flavor]
    var shadowModes: [String: [String: JSONValue]]

    static func parse(controls data: Data) throws -> ShadingControls {
        try JSONDecoder().decode(ShadingControls.self, from: data)
    }

    /// The shading for a flavor and map style, as `createBuildingShade`, `setShadowMode` and `updateSunShadow` leave
    /// it: the theme over the flavor, `edgeWidth` in device pixels, the mode's visibility and the shadow's sun.
    /// [overrides] replace the tuning's own values before any scaling, as the Developer page's tuner sets them.
    func options(flavor: MapFlavor, mapStyle: String, minZoom: Double?, scale: Double, opacity: Double,
                 mode: ShadowMode, shadow: BuildingShade.Shadow, overrides: [String: JSONValue] = [:]) -> [String: JSONValue]? {
        guard var options = tuning(flavor: flavor, mapStyle: mapStyle) else { return nil }
        options.merge(overrides) { $1 }
        if case .number(let width)? = options["edgeWidth"] { options["edgeWidth"] = .number(width * scale) }
        if let minZoom { options["minZoom"] = .number(minZoom) }
        options["opacity"] = .number(opacity)
        options.merge(shadowModes[mode.rawValue] ?? [:]) { $1 }
        options["shadowOffset"] = .array([.number(shadow.offset.x), .number(shadow.offset.y)])
        options["heightScale"] = .number(shadow.heightScale)
        if case .number(let alpha)? = options["shadowAlpha"] { options["shadowAlpha"] = .number(alpha * shadow.strength) }
        return options
    }

    /// The flavor's options under the map style's, unscaled.
    func tuning(flavor: MapFlavor, mapStyle: String) -> [String: JSONValue]? {
        guard let tuning = shading[flavor.rawValue] else { return nil }
        return tuning.options.merging(tuning.themes[mapStyle] ?? [:]) { $1 }
    }

    func styleLightIntensity(_ flavor: MapFlavor) -> Double? {
        shading[flavor.rawValue]?.styleLightIntensity
    }
}
