import Foundation
import ParchmentKit

/// One overlay style layer ready for the engine: its configuration with placeholders filled, and its visibility.
nonisolated struct OverlayLayer: Equatable, Sendable {
    var id: String
    var configuration: [String: JSONValue]
    var visible: Bool
}

/// Which template layers the apps draw as style overlays, and how each one goes into the style
/// (the web's `initializeLayers` and `maplibre-strategy.ts` `addLayer`).
nonisolated enum OverlayLayers {
    /// The group and ungrouped-layer template ids the apps can draw. Rows outside it are hidden from the selector.
    static let drawableTemplates: Set<String> = [
        "default:group:cycling",
        "default:group:mapillary",
        "default:group:loom-transit",
        "default:group:terrain",
        "default:group:daynight",
        "default:group:timezone",
        "default:group:air-quality",
    ]

    /// Rows the selector offers: the overlays, and the transit network (15e), friends (20d), trackers (20g) and OSM notes
    /// (26), which draw themselves.
    static let selectableTemplates = drawableTemplates.union([
        TransitClassGroup.groupId, "default:friends-locations", "default:trackers-locations", "default:osm-notes",
    ])

    /// Drawn by their own services, or not at all: never a style layer (`NON_OVERLAY_LAYER_TYPES`).
    static let nonOverlayTypes: Set<String> = ["friends", "trackers", "notes", "imagery"]

    /// The template layers to draw, in the order the API lists them: those under a drawable top-level group,
    /// or drawable themselves. Day and night has its own image source.
    static func drawn(_ library: LayerLibrary, drawable: Set<String> = drawableTemplates) -> [Layer] {
        let parents = Dictionary(library.groups.map { ($0.id, $0.parentGroupId) }, uniquingKeysWith: { first, _ in first })
        func root(_ groupId: String) -> String {
            var id = groupId
            var seen: Set<String> = []
            while let parent = parents[id] ?? nil, !seen.contains(parent) {
                seen.insert(id)
                id = parent
            }
            return id
        }
        return library.layers.filter { layer in
            guard !nonOverlayTypes.contains(layer.type), layer.configuration?["id"]?.stringValue != DayNight.layerId else { return false }
            return drawable.contains(layer.groupId.map(root) ?? layer.id)
        }
    }

    /// Each drawn layer's configuration from the exported `overlays.json`, for the flavor and server.
    static func resolve(
        _ layers: [Layer],
        overlays: [String: [String: JSONValue]],
        flavor: MapFlavor,
        server: URL,
        now: Date = .now
    ) -> [OverlayLayer] {
        layers.compactMap { layer in
            guard let configuration = overlays[layer.id]?[flavor.rawValue],
                  case .object(let resolved) = OverlayPlaceholders.resolve(configuration, server: server, now: now),
                  let id = resolved["id"]?.stringValue
            else { return nil }
            return OverlayLayer(id: id, configuration: resolved, visible: layer.visible)
        }
    }

    /// The user's own layers the map draws (`isOverlayLayer`), after the templates, in the library's order. Each is
    /// already draw-ready: the editor writes MapLibre layers with their sources inlined.
    static func custom(_ library: LayerLibrary, server: URL, now: Date = .now) -> [OverlayLayer] {
        library.layers.compactMap { layer in
            guard layer.isCustom, !nonOverlayTypes.contains(layer.type), layer.engines.isEmpty || layer.engines.contains("maplibre"),
                  case .object(let resolved)? = layer.configuration.map({ OverlayPlaceholders.resolve($0, server: server, now: now) }),
                  let id = resolved["id"]?.stringValue, resolved["type"]?.stringValue != nil
            else { return nil }
            return OverlayLayer(id: id, configuration: resolved, visible: layer.visible)
        }
    }

    /// The layer an overlay goes under: its slot's anchor in this style, or the top when it names none.
    static func beforeId(slot: String?, anchors: [String: String?]) -> String? {
        guard let slot, let anchor = anchors[slot] else { return nil }
        return anchor
    }

    /// Adds each overlay to a style before its slot's anchor (`metadata["parchment:slots"]`), in order. Two layers
    /// can share one source, which is added only once.
    static func insert(_ overlays: [OverlayLayer], into style: inout [String: Any]) {
        let anchors = (style["metadata"] as? [String: Any])?["parchment:slots"] as? [String: Any] ?? [:]
        var sources = style["sources"] as? [String: Any] ?? [:]
        var layers = style["layers"] as? [[String: Any]] ?? []
        for overlay in overlays {
            var layer = overlay.configuration
            let slot = layer.removeValue(forKey: "slot")?.stringValue
            if case .object(var source) = layer["source"], let id = source["id"]?.stringValue {
                source["id"] = nil
                source["generateId"] = nil
                if sources[id] == nil { sources[id] = JSONValue.object(source).foundationValue }
                layer["source"] = .string(id)
            } else if let id = layer["source"]?.stringValue, sources[id] == nil {
                // A named source the style lacks: the web skips the layer rather than break the style.
                continue
            }
            if layers.contains(where: { $0["id"] as? String == overlay.id }) { continue }
            var layout = layer["layout"]?.objectValue ?? [:]
            layout["visibility"] = .string(overlay.visible ? "visible" : "none")
            layer["layout"] = .object(layout)
            guard let spec = JSONValue.object(layer).foundationValue as? [String: Any] else { continue }
            let before = beforeId(slot: slot, anchors: anchors.mapValues { $0 as? String })
            let index = before.flatMap { id in layers.firstIndex { $0["id"] as? String == id } } ?? layers.endIndex
            layers.insert(spec, at: index)
        }
        style["sources"] = sources
        style["layers"] = layers
    }
}
