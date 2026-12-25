import Foundation
import ParchmentKit

/// One source in the satellite basemap's stack: a raster, or 3D tiles drawn by the engine's `mesh-3d` layer.
nonisolated struct ImagerySource: Equatable, Sendable {
    enum Kind: Equatable, Sendable { case raster, tiles3d }

    var id: String
    var source: [String: JSONValue]
    var paint: [String: JSONValue]?
    var kind: Kind = .raster
}

/// The aerial imagery under Hybrid and Aerial, from the web's `imagery-stack.ts`.
nonisolated enum ImageryStack {
    static let prefix = "imagery:"
    /// The stack when the user hasn't chosen one, top first (`DEFAULT_IMAGERY_STACK`).
    static let defaultStack = ["default:imagery-usgs-naip", "default:imagery-esri"]

    private static let photorealisticType = "3d-tiles"
    /// Whether the engine draws 3D tiles (the fork's `mesh-3d` layer).
    static let engineDrawsMesh = true
    /// Zoom the 3D tiles are drawn from; below it the rasters show instead (`PHOTOREALISTIC_MIN_ZOOM`).
    static let photorealisticMinZoom = 12.0

    static func isImageryLayer(_ layer: Layer) -> Bool {
        layer.type == LayerKind.imagery && [Optional("raster"), Optional(photorealisticType)].contains(sourceType(layer))
    }

    /// The imagery a user may pick: the rasters, and Photorealistic 3D when `photorealistic`.
    static func available(_ layers: [Layer], photorealistic: Bool = false) -> [Layer] {
        layers.filter { isImageryLayer($0) && (photorealistic || sourceType($0) != photorealisticType) }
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
            let kind: ImagerySource.Kind = source["type"]?.stringValue == photorealisticType ? .tiles3d : .raster
            return ImagerySource(id: layer.id, source: source, paint: layer.configuration?["paint"]?.objectValue, kind: kind)
        }
    }

    /// The 3D tiles to draw over the rasters: the topmost in the stack, since a mesh hides all below it.
    static func photorealisticSource(_ stack: [ImagerySource]) -> ImagerySource? {
        stack.first { $0.kind == .tiles3d }
    }

    /// The stack's sources and layers. The bottom source is drawn first, so each shows through
    /// wherever those above it have no tile. 3D tiles draw over them from z12, the rasters still showing wherever the
    /// mesh has no tile yet: unlike the web, they aren't capped at z12, since a draped raster with a layer `maxzoom`
    /// vanishes under terrain in a pitched view.
    static func style(_ stack: [ImagerySource]) -> (sources: [String: Any], layers: [[String: Any]]) {
        let rasters = stack.filter { $0.kind == .raster }
        let mesh = photorealisticSource(stack)
        let drawn = rasters + (mesh.map { [$0] } ?? [])
        let sources = Dictionary(drawn.map { (prefix + $0.id, JSONValue.object($0.source).foundationValue) }, uniquingKeysWith: { first, _ in first })
        var layers: [[String: Any]] = rasters.reversed().map { source in
            var layer: [String: Any] = ["id": prefix + source.id, "type": "raster", "source": prefix + source.id]
            if let paint = source.paint { layer["paint"] = JSONValue.object(paint).foundationValue }
            return layer
        }
        if let mesh {
            layers.append(["id": prefix + mesh.id, "type": "mesh-3d", "source": prefix + mesh.id, "minzoom": photorealisticMinZoom])
        }
        return (sources, layers)
    }

    /// The basemap to draw: Hybrid and Aerial fall back to Standard while no imagery resolves or the export lacks
    /// the variant. The stored choice is left as it is.
    static func drawnBasemap(_ chosen: Basemap, stack: [ImagerySource], hasStyle: Bool) -> Basemap {
        chosen == .standard || stack.isEmpty || !hasStyle ? .standard : chosen
    }

    /// Inserts the stack's rasters and mesh over the style's background, the ground where none has loaded, and under every other layer.
    static func insert(_ stack: [ImagerySource], into style: inout [String: Any]) {
        let imagery = Self.style(stack)
        var sources = style["sources"] as? [String: Any] ?? [:]
        sources.merge(imagery.sources) { current, _ in current }
        style["sources"] = sources
        let layers = style["layers"] as? [[String: Any]] ?? []
        let ground = layers.prefix { $0["type"] as? String == "background" }
        style["layers"] = Array(ground) + imagery.layers + layers.dropFirst(ground.count)
    }

    private static func sourceType(_ layer: Layer) -> String? {
        layer.configuration?["source"]?["type"]?.stringValue
    }
}
