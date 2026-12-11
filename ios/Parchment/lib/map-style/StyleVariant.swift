nonisolated enum MapFlavor: String, Sendable {
    case light, dark
}

nonisolated enum PoiStyle: String, CaseIterable, Sendable {
    case badge, glyph
}

/// One exported style, keyed as `web/src/lib/map-style/style-export.ts` names it.
nonisolated struct StyleVariant: Hashable, Sendable {
    var basemap: Basemap = .standard
    var mapStyle: String
    /// The app's flavor. Hybrid draws its labels dark and aerial its sky light, whatever the theme,
    /// because the ground is daytime photography.
    var flavor: MapFlavor
    var poiStyle: PoiStyle
    var hdRoads: Bool

    var drawnFlavor: MapFlavor {
        switch basemap {
        case .standard: flavor
        case .hybrid: .dark
        case .satellite: .light
        }
    }

    var key: String {
        switch basemap {
        case .satellite: "\(mapStyle)-aerial"
        case .hybrid: "\(mapStyle)-hybrid-\(poiStyle.rawValue)-\(hdRoads ? "hd" : "sd")"
        case .standard: "\(mapStyle)-\(flavor.rawValue)-\(poiStyle.rawValue)-\(hdRoads ? "hd" : "sd")"
        }
    }

    /// One sprite serves every variant of a map style and drawn flavor.
    var spriteKey: String { "\(mapStyle)-\(drawnFlavor.rawValue)" }

    /// The same look on the standard basemap.
    var standard: StyleVariant {
        var variant = self
        variant.basemap = .standard
        return variant
    }
}
