import Foundation

/// One raster source in the satellite basemap's stack.
nonisolated struct ImagerySource: Equatable, Sendable {
    var id: String
    var source: [String: JSONValue]
    var paint: [String: JSONValue]?
}

/// The aerial imagery under Hybrid and Aerial, from the web's `imagery-stack.ts`. Photorealistic 3D isn't drawn yet.
nonisolated enum ImageryStack {
    static let prefix = "imagery:"
    /// The stack when the user hasn't chosen one, top first (`DEFAULT_IMAGERY_STACK`).
    static let defaultStack = ["default:imagery-usgs-naip", "default:imagery-esri"]

    private static let photorealisticType = "3d-tiles"
    /// The engine can't draw 3D tiles yet (16b), so Photorealistic 3D isn't offered even to premium users.
    static let engineDrawsMesh = false

    static func isImageryLayer(_ layer: Layer) -> Bool {
        layer.type == LayerKind.imagery && sourceType(layer) == "raster"
    }

    /// The imagery a user may pick: the rasters, and Photorealistic 3D when `photorealistic`.
    static func available(_ layers: [Layer], photorealistic: Bool = false) -> [Layer] {
        layers.filter { isImageryLayer($0) || (photorealistic && $0.type == LayerKind.imagery && sourceType($0) == photorealisticType) }
    }

    /// Whether the editor offers Photorealistic 3D: the premium permission, once the engine draws it.
    static func canPickPhotorealistic(premium: Bool, engineDrawsMesh: Bool = engineDrawsMesh) -> Bool {
        engineDrawsMesh && premium
    }

    /// The stored stack with its shown sources put in `shownOrder`. Stored ids the user can't see (a source they lost
    /// access to) keep their slots, so they come back if access does.
    static func reorder(_ stored: [String], shownOrder: [String]) -> [String] {
        let shown = Set(shownOrder)
        var next = shownOrder.makeIterator()
        return stored.map { shown.contains($0) ? next.next() ?? $0 : $0 }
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
