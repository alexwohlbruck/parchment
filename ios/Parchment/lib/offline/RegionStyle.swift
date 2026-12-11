import Foundation

/// The style each of an area's packs downloads from: exactly the sources the area saves, with the map's own tile URLs.
/// It names no glyphs or sprite: those are bundled, or saved once per device (`OfflineGlyphs`).
nonisolated enum RegionStyle {
    static let host = "offline.parchment.invalid"

    static func url(area: String, part: OfflinePart) -> URL {
        URL(string: "https://\(host)/\(area)/\(part.rawValue).json")!
    }

    /// The area and part an offline style URL names.
    static func parse(_ url: URL) -> (area: String, part: OfflinePart)? {
        guard url.host() == host else { return nil }
        let components = url.pathComponents.filter { $0 != "/" }
        guard components.count == 2, components[1].hasSuffix(".json"),
              let part = OfflinePart(rawValue: String(components[1].dropLast(5)))
        else { return nil }
        return (components[0], part)
    }

    /// The pack a source belongs in: by the zoom its tiles stop at. Sources the app bundles go in none.
    static func part(of source: OfflineSource, bundledOrigins: [String]) -> OfflinePart? {
        guard !source.tiles.contains(where: { tile in bundledOrigins.contains { tile.hasPrefix($0) } }) else { return nil }
        switch source.kind {
        case .vector: return .tiles
        case .rasterDem: return .terrain
        case .raster: return source.tileSize == 256 ? .raster : .tiles
        }
    }

    static func split(_ sources: [OfflineSource], bundledOrigins: [String]) -> [OfflinePart: [OfflineSource]] {
        var parts: [OfflinePart: [OfflineSource]] = [:]
        for source in sources {
            guard let part = part(of: source, bundledOrigins: bundledOrigins) else { continue }
            parts[part, default: []].append(source)
        }
        return parts
    }

    static func json(area: String, part: OfflinePart, sources: [OfflineSource]) -> [String: Any] {
        var styleSources: [String: Any] = [:]
        for (index, source) in sources.enumerated() {
            var spec: [String: Any] = ["type": source.kind.rawValue, "tiles": source.tiles, "minzoom": source.minzoom,
                                       "maxzoom": source.styleMaxzoom ?? source.maxzoom]
            if let tileSize = source.tileSize { spec["tileSize"] = tileSize }
            if let encoding = source.encoding { spec["encoding"] = encoding }
            if let bounds = source.bounds { spec["bounds"] = [bounds.west, bounds.south, bounds.east, bounds.north] }
            styleSources["s\(index)"] = spec
        }
        return ["version": 8, "name": "parchment-offline:\(area):\(part.rawValue)", "sources": styleSources, "layers": []]
    }
}
