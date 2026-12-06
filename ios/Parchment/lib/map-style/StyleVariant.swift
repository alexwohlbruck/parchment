nonisolated enum MapFlavor: String, Sendable {
    case light, dark
}

nonisolated enum PoiStyle: String, Sendable {
    case badge, glyph
}

/// One exported style, keyed as `web/src/lib/map-style/style-export.ts` names it.
nonisolated struct StyleVariant: Hashable, Sendable {
    var mapStyle: String
    var flavor: MapFlavor
    var poiStyle: PoiStyle
    var hdRoads: Bool

    var key: String { "\(mapStyle)-\(flavor.rawValue)-\(poiStyle.rawValue)-\(hdRoads ? "hd" : "sd")" }

    /// One sprite serves every variant of a map style and flavor.
    var spriteKey: String { "\(mapStyle)-\(flavor.rawValue)" }
}
