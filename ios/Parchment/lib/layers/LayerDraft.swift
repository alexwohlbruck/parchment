import Foundation
import ParchmentKit

/// The web's `lib/layers/editor/draft.ts`: the editable shape of a custom layer and the conversions either side of it.
/// Keys the editor has no control for ride in `extra`, so a round trip never loses them.
nonisolated struct LayerDraft: Equatable, Sendable {
    struct Source: Equatable, Sendable {
        var id = ""
        var kind = "raster"
        /// `tilejson`, `tiles`, `url` or `inline`.
        var mode = "tiles"
        var url = ""
        var tiles: [String] = [""]
        var tileSize: Double?
        var minzoom: Double?
        var maxzoom: Double?
        var attribution: String?
        var scheme: String?
        var encoding: String?
        /// Pasted GeoJSON, as text so its parse errors can show.
        var data = ""
        var cluster: Bool?
        var coordinates: JSONValue?
        var extra: [String: JSONValue] = [:]
    }

    var type = "custom"
    var name = ""
    var icon: String?
    var showInLayerSelector = true
    var fadeBasemap = false
    var visible = true
    var engines = ["mapbox", "maplibre"]

    var layerId = ""
    var kind = "raster"
    var sourceLayer = ""
    var minzoom: Double?
    var maxzoom: Double?
    var filter: JSONValue?
    var paint: [String: JSONValue] = [:]
    var layout: [String: JSONValue] = [:]
    var extra: [String: JSONValue] = [:]
    var source = Source()

    static let imagery = "imagery", custom = "custom"
    static let sourceKinds = ["raster", "raster-dem", "vector", "geojson", "image"]

    /// Valid modes for each source kind, most common first.
    static func modes(_ kind: String) -> [String] {
        switch kind {
        case "vector": ["tilejson", "tiles"]
        case "geojson": ["url", "inline"]
        case "image": ["url"]
        default: ["tiles", "tilejson"]
        }
    }

    private static let modelledLayerKeys: Set<String> = ["id", "type", "source", "source-layer", "minzoom", "maxzoom", "filter", "paint", "layout"]
    private static let modelledSourceKeys: Set<String> = ["id", "type", "url", "tiles", "tileSize", "minzoom", "maxzoom", "attribution", "scheme",
                                                          "encoding", "data", "cluster", "coordinates"]

    static func emptySource(_ kind: String) -> Source {
        var source = Source(kind: kind, mode: modes(kind)[0])
        if kind == "raster" { source.tileSize = 256 }
        if kind == "raster-dem" { source.encoding = "mapbox" }
        return source
    }

    /// A fresh draft for a new layer, pre-filled with something that renders.
    static func new(_ kind: String = "raster", type: String = custom) -> LayerDraft {
        LayerDraft(type: type, kind: StyleCatalogue.shared.layerKinds(for: kind).first ?? "raster", source: emptySource(kind))
    }

    /// A URL-safe slug, so generated ids read like the layer they belong to.
    static func slugify(_ input: String, fallback: String) -> String {
        var slug = ""
        var dash = false
        for scalar in input.lowercased().unicodeScalars {
            if ("a"..."z").contains(scalar) || ("0"..."9").contains(scalar) {
                if dash, !slug.isEmpty { slug.append("-") }
                dash = false
                slug.unicodeScalars.append(scalar)
            } else {
                dash = true
            }
        }
        slug = String(slug.prefix(48))
        return slug.isEmpty ? fallback : slug
    }

    private static func partition(_ object: [String: JSONValue], _ modelled: Set<String>) -> [String: JSONValue] {
        object.filter { !modelled.contains($0.key) }
    }

    private static func source(_ raw: JSONValue?) -> Source {
        let object = raw?.objectValue ?? [:]
        let declared = object["type"]?.stringValue ?? "raster"
        var source = emptySource(sourceKinds.contains(declared) ? declared : "raster")
        let tiles = (object["tiles"]?.arrayValue ?? []).compactMap(\.stringValue)
        let geojsonUrl = object["data"]?.stringValue ?? ""
        let inline: String = switch object["data"] {
        case .object?, .array?: Self.pretty(object["data"]!)
        default: ""
        }
        source.mode = switch source.kind {
        case "geojson": inline.isEmpty ? "url" : "inline"
        case "image": "url"
        default: !tiles.isEmpty ? "tiles" : object["url"]?.stringValue != nil ? "tilejson" : source.mode
        }
        source.id = object["id"]?.stringValue ?? ""
        source.url = source.kind == "geojson" ? geojsonUrl : object["url"]?.stringValue ?? ""
        source.tiles = tiles.isEmpty ? [""] : tiles
        source.tileSize = object["tileSize"]?.numberValue ?? source.tileSize
        source.minzoom = object["minzoom"]?.numberValue
        source.maxzoom = object["maxzoom"]?.numberValue
        source.attribution = object["attribution"]?.stringValue
        source.scheme = object["scheme"]?.stringValue == "tms" ? "tms" : nil
        source.encoding = object["encoding"]?.stringValue == "terrarium" ? "terrarium" : source.kind == "raster-dem" ? "mapbox" : nil
        source.data = inline
        source.cluster = object["cluster"]?.boolValue == true ? true : nil
        source.coordinates = object["coordinates"]?.arrayValue.map(JSONValue.array)
        source.extra = partition(object, modelledSourceKeys)
        return source
    }

    /// An existing layer's row (`layerToDraft`).
    init(layer row: [String: JSONValue]) {
        let configuration = row["configuration"]?.objectValue ?? [:]
        type = row["type"]?.stringValue ?? Self.custom
        name = row["name"]?.stringValue ?? ""
        icon = row["icon"]?.stringValue
        showInLayerSelector = row["showInLayerSelector"]?.boolValue ?? true
        fadeBasemap = row["fadeBasemap"]?.boolValue ?? false
        visible = row["visible"]?.boolValue ?? true
        let engine = (row["engine"]?.arrayValue ?? []).compactMap(\.stringValue)
        engines = engine.isEmpty ? ["mapbox", "maplibre"] : engine
        layerId = configuration["id"]?.stringValue ?? ""
        kind = configuration["type"]?.stringValue ?? "raster"
        sourceLayer = configuration["source-layer"]?.stringValue ?? ""
        minzoom = configuration["minzoom"]?.numberValue
        maxzoom = configuration["maxzoom"]?.numberValue
        filter = configuration["filter"]
        paint = configuration["paint"]?.objectValue ?? [:]
        layout = configuration["layout"]?.objectValue ?? [:]
        extra = Self.partition(configuration, Self.modelledLayerKeys)
        source = Self.source(configuration["source"])
    }

    init(type: String = custom, kind: String = "raster", source: Source = Source()) {
        self.type = type
        self.kind = kind
        self.source = source
    }

    // MARK: Out

    /// The source as the style spec wants it, `id` included.
    var sourceSpec: [String: JSONValue] {
        var spec = source.extra
        spec["id"] = .string(source.id)
        spec["type"] = .string(source.kind)
        switch source.kind {
        case "geojson":
            spec["data"] = source.mode == "inline"
                ? Self.parseGeoJson(source.data) ?? .object(["type": "FeatureCollection", "features": .array([])])
                : .string(source.url)
            if source.cluster == true { spec["cluster"] = .bool(true) }
        case "image":
            spec["url"] = .string(source.url)
            if let coordinates = source.coordinates { spec["coordinates"] = coordinates }
        default:
            if source.mode == "tilejson" {
                spec["url"] = .string(source.url)
            } else {
                spec["tiles"] = .array(Self.tileTemplates(source.tiles).map(JSONValue.string))
            }
        }
        if source.kind == "raster", let tileSize = source.tileSize { spec["tileSize"] = .number(tileSize) }
        if source.kind == "raster-dem", let encoding = source.encoding { spec["encoding"] = .string(encoding) }
        if let minzoom = source.minzoom { spec["minzoom"] = .number(minzoom) }
        if let maxzoom = source.maxzoom { spec["maxzoom"] = .number(maxzoom) }
        if let attribution = source.attribution, !attribution.isEmpty { spec["attribution"] = .string(attribution) }
        if source.scheme == "tms" { spec["scheme"] = .string("tms") }
        return spec
    }

    /// `draftToConfiguration`.
    var configuration: [String: JSONValue] {
        var configuration = extra
        configuration["id"] = .string(layerId)
        configuration["type"] = .string(kind)
        configuration["source"] = .object(sourceSpec)
        if source.kind == "vector", !sourceLayer.isEmpty { configuration["source-layer"] = .string(sourceLayer) }
        if let minzoom { configuration["minzoom"] = .number(minzoom) }
        if let maxzoom { configuration["maxzoom"] = .number(maxzoom) }
        if let filter { configuration["filter"] = filter }
        if !paint.isEmpty { configuration["paint"] = .object(paint) }
        if !layout.isEmpty { configuration["layout"] = .object(layout) }
        return configuration
    }

    /// The library fields, ready for `POST` or `PUT /library/layers`.
    var layerFields: [String: JSONValue] {
        [
            "type": .string(type),
            "name": .string(name.trimmingCharacters(in: .whitespacesAndNewlines)),
            "icon": icon.map(JSONValue.string) ?? .null,
            "showInLayerSelector": .bool(type == Self.imagery ? false : showInLayerSelector),
            "fadeBasemap": .bool(fadeBasemap),
            "visible": .bool(visible),
            "engine": .array(engines.map(JSONValue.string)),
            "configuration": .object(configuration),
        ]
    }

    /// Fills in ids the user never has to think about, derived from the name.
    func withGeneratedIds(seed: String) -> LayerDraft {
        let slug = Self.slugify(name, fallback: seed)
        var draft = self
        if draft.layerId.isEmpty { draft.layerId = slug }
        if draft.source.id.isEmpty { draft.source.id = "\(slug)-source" }
        return draft
    }

    // MARK: Editing

    /// Picks a compatible layer type and the kind's first mode; paint and layout are keyed by layer type, so they go.
    mutating func setSourceKind(_ next: String) {
        guard next != source.kind else { return }
        kind = StyleCatalogue.shared.layerKinds(for: next).first ?? "raster"
        paint = [:]
        layout = [:]
        source.kind = next
        source.mode = Self.modes(next)[0]
        source.tileSize = next == "raster" ? source.tileSize ?? 256 : nil
        source.encoding = next == "raster-dem" ? source.encoding ?? "mapbox" : nil
    }

    /// Pasted GeoJSON picks the layer type that will draw it, while the style is untouched.
    mutating func setGeoJson(_ text: String) {
        source.data = text
        guard paint.isEmpty, layout.isEmpty, let parsed = Self.parseGeoJson(text), let inferred = StyleCatalogue.inferLayerKind(parsed) else { return }
        kind = inferred
    }

    /// A cleared engine list would mean "drawn nowhere", so clearing the last one keeps it.
    mutating func setEngine(_ engine: String, _ on: Bool) {
        let next = on ? (engines.contains(engine) ? engines : engines + [engine]) : engines.filter { $0 != engine }
        engines = next.isEmpty ? [engine] : next
    }

    // MARK: Validation

    /// XYZ or quadkey tiles, or a WMS-style export addressed by tile bounds.
    static func isTileTemplate(_ url: String) -> Bool {
        let lower = url.lowercased()
        return lower.contains("{z}") || lower.contains("{quadkey}") || lower.contains("{bbox-epsg-3857}")
    }

    /// The tile URLs as the engine reads them; some providers spell zoom `{zoom}`.
    static func tileTemplates(_ tiles: [String]) -> [String] {
        tiles.map { $0.trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: "{zoom}", with: "{z}", options: .caseInsensitive) }
            .filter { !$0.isEmpty }
    }

    /// Indented JSON for a field the user edits by hand.
    static func pretty(_ value: JSONValue) -> String {
        guard let object = try? JSONSerialization.jsonObject(with: Data(JSONText.string(value).utf8), options: .fragmentsAllowed),
              let data = try? JSONSerialization.data(withJSONObject: object, options: [.prettyPrinted, .sortedKeys, .withoutEscapingSlashes, .fragmentsAllowed])
        else { return JSONText.string(value) }
        return String(decoding: data, as: UTF8.self)
    }

    static func parseGeoJson(_ text: String) -> JSONValue? {
        guard !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty, let value = try? JSONValue(data: Data(text.utf8)) else { return nil }
        switch value {
        case .object, .array: return value
        default: return nil
        }
    }

    struct Issue: Equatable {
        var field: String
        /// The key under `layers.editor.errors`.
        var message: String

        /// Name and source problems are on Source; the rest on Options.
        var onSourceTab: Bool { field.hasPrefix("source") || field == "sourceLayer" || field == "name" }
    }

    /// Everything that would stop the layer drawing, the one worth jumping to first.
    var issues: [Issue] {
        var issues: [Issue] = []
        if name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { issues.append(Issue(field: "name", message: "nameRequired")) }
        let blank = source.url.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        switch source.kind {
        case "geojson":
            if source.mode == "inline" {
                if Self.parseGeoJson(source.data) == nil { issues.append(Issue(field: "source.data", message: "invalidGeoJson")) }
            } else if blank {
                issues.append(Issue(field: "source.url", message: "urlRequired"))
            }
        case "image":
            if blank { issues.append(Issue(field: "source.url", message: "urlRequired")) }
            if source.coordinates?.arrayValue?.count != 4 { issues.append(Issue(field: "source.coordinates", message: "cornersRequired")) }
        default:
            if source.mode == "tilejson" {
                if blank { issues.append(Issue(field: "source.url", message: "urlRequired")) }
            } else {
                let tiles = Self.tileTemplates(source.tiles)
                if tiles.isEmpty {
                    issues.append(Issue(field: "source.tiles", message: "tilesRequired"))
                } else if !tiles.allSatisfy(Self.isTileTemplate) {
                    issues.append(Issue(field: "source.tiles", message: "tileTemplate"))
                }
            }
        }
        if type == Self.imagery, source.kind != "raster" { issues.append(Issue(field: "source.kind", message: "imageryNeedsRaster")) }
        if source.kind == "vector", sourceLayer.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            issues.append(Issue(field: "sourceLayer", message: "sourceLayerRequired"))
        }
        if let minzoom, let maxzoom, minzoom > maxzoom { issues.append(Issue(field: "minzoom", message: "zoomRange")) }
        return issues
    }
}
