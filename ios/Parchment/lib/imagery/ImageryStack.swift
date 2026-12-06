import Foundation

/// One raster source in the satellite basemap's stack.
nonisolated struct ImagerySource: Equatable, Sendable {
    var id: String
    var source: [String: JSONValue]
    var paint: [String: JSONValue]?
}

/// The aerial imagery under Hybrid and Aerial, from the web's `imagery-stack.ts`. Photorealistic 3D isn't drawn.
nonisolated enum ImageryStack {
    static let prefix = "imagery:"
    /// The stack when the user hasn't chosen one, top first (`DEFAULT_IMAGERY_STACK`).
    static let defaultStack = ["default:imagery-usgs-naip", "default:imagery-esri"]

    static func isImageryLayer(_ layer: Layer) -> Bool {
        layer.type == LayerKind.imagery && sourceType(layer) == "raster"
    }

    /// The imagery a user may pick. Only rasters: the apps skip Photorealistic 3D.
    static func available(_ layers: [Layer]) -> [Layer] {
        layers.filter(isImageryLayer)
    }

    /// The chosen imagery, top first, without any that left the library.
    static func resolve(_ ids: [String], layers: [Layer]) -> [ImagerySource] {
        let byId = Dictionary(layers.filter(isImageryLayer).map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
        return ids.compactMap { id in
            guard let layer = byId[id], var source = layer.configuration?["source"]?.objectValue else { return nil }
            source["id"] = nil
            return ImagerySource(id: layer.id, source: source, paint: layer.configuration?["paint"]?.objectValue)
        }
    }

    /// The stack's sources and layers. The bottom source is drawn first, so each shows through
    /// wherever those above it have no tile.
    static func style(_ stack: [ImagerySource]) -> (sources: [String: Any], layers: [[String: Any]]) {
        let sources = Dictionary(stack.map { (prefix + $0.id, JSONValue.object($0.source).foundationValue) }, uniquingKeysWith: { first, _ in first })
        let layers: [[String: Any]] = stack.reversed().map { source in
            var layer: [String: Any] = ["id": prefix + source.id, "type": "raster", "source": prefix + source.id]
            if let paint = source.paint { layer["paint"] = JSONValue.object(paint).foundationValue }
            return layer
        }
        return (sources, layers)
    }

    /// The basemap to draw: Hybrid and Aerial fall back to Standard while no imagery resolves or the export lacks
    /// the variant. The stored choice is left as it is.
    static func drawnBasemap(_ chosen: Basemap, stack: [ImagerySource], hasStyle: Bool) -> Basemap {
        chosen == .standard || stack.isEmpty || !hasStyle ? .standard : chosen
    }

    /// Inserts the stack's rasters under every other layer.
    static func insert(_ stack: [ImagerySource], into style: inout [String: Any]) {
        let imagery = Self.style(stack)
        var sources = style["sources"] as? [String: Any] ?? [:]
        sources.merge(imagery.sources) { current, _ in current }
        style["sources"] = sources
        style["layers"] = imagery.layers + (style["layers"] as? [[String: Any]] ?? [])
    }

    private static func sourceType(_ layer: Layer) -> String? {
        layer.configuration?["source"]?["type"]?.stringValue
    }
}
