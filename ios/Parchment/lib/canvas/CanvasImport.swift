import Foundation
import ParchmentKit

/// The import half of `canvas-geo.ts`, `canvas-layer-factory.ts` and `data-source-catalogue.ts`: what a file, a
/// curated source or a library item becomes on a canvas.
nonisolated enum CanvasImport {
    /// KML and CSV carry the record as text, GeoJSON as an object.
    private static func record(_ value: JSONValue?) -> [String: JSONValue]? {
        if let object = value?.objectValue { return object }
        guard let text = value?.stringValue else { return nil }
        return (try? JSONDecoder().decode(JSONValue.self, from: Data(text.utf8)))?.objectValue
    }

    private static func outerPolygon(_ geometry: JSONValue?) -> JSONValue? {
        switch geometry?["type"]?.stringValue {
        case "Polygon": geometry?["coordinates"]
        case "MultiPolygon": geometry?["coordinates"]?.arrayValue?.first
        default: nil
        }
    }

    /// The mark a feature was exported from, under a new id, or nil for anyone else's data.
    static func annotation(from feature: JSONValue) -> CanvasAnnotation? {
        guard var record = record(feature["properties"]?["parchment"]), let tool = record["tool"]?.stringValue,
              AnnotationTool(rawValue: tool) != nil, record["positions"]?.arrayValue != nil else { return nil }
        record["id"] = .string(CanvasBody.newId("an"))
        let geometry = feature["geometry"]
        if var routed = record["routed"]?.objectValue {
            guard geometry?["type"]?.stringValue == "LineString", let line = geometry?["coordinates"] else { return nil }
            routed["geometry"] = line
            record["routed"] = .object(routed)
        }
        if var isochrone = record["isochrone"]?.objectValue {
            guard let rings = outerPolygon(geometry) else { return nil }
            isochrone["geometry"] = rings
            record["isochrone"] = .object(isochrone)
        }
        return CanvasAnnotation(record)
    }

    /// An imported collection split into the marks it holds and everything else.
    static func split(_ collection: JSONValue) -> (annotations: [CanvasAnnotation], rest: [JSONValue]) {
        var annotations: [CanvasAnnotation] = [], rest: [JSONValue] = []
        for feature in collection["features"]?.arrayValue ?? [] {
            if let annotation = annotation(from: feature) { annotations.append(annotation) } else { rest.append(feature) }
        }
        return (annotations, rest)
    }

    static func dataLayer(name: String, features: [JSONValue], format: String) -> CanvasLayer {
        let render = DataStyleBuilders.inferRender(DataStyleBuilders.countGeometries(features))
        return CanvasLayer([
            "id": .string(CanvasBody.newId("cl")), "kind": "data", "name": .string(name), "visible": true, "render": .string(render),
            "data": ["type": "FeatureCollection", "features": .array(features)], "origin": ["format": .string(format)],
            "style": .object(DataStyleBuilders.autoStyle(features, render: render, base: DataStyleBuilders.defaultStyle(render))),
        ])
    }

    /// A layer borrowing a collection, a route or a library layer.
    static func borrowed(_ kind: CanvasLayer.Kind, _ sourceId: String) -> CanvasLayer {
        let key = switch kind {
        case .collection: "collectionId"
        case .route: "routeId"
        default: "layerId"
        }
        return CanvasLayer(["id": .string(CanvasBody.newId("cl")), "kind": .string(kind.rawValue), key: .string(sourceId), "visible": true])
    }

    /// A file's contents on the canvas: its marks back as marks, the rest one data layer, each filed in `destination`.
    static func add(_ collection: JSONValue, name: String, format: String, to body: CanvasBody, in destination: String?) -> (body: CanvasBody, layerId: String?) {
        let split = split(collection)
        var next = split.annotations.reduce(body) { $0.adding($1, in: destination) }
        guard !split.rest.isEmpty else { return (next, nil) }
        let layer = dataLayer(name: name, features: split.rest, format: format)
        next = next.adding(layer, in: destination)
        return (next, layer.id)
    }

    // MARK: The curated library (`GLOBAL_LIBRARY`)

    struct Source: Identifiable, Hashable, Sendable {
        var id: String
        var provider: String
        var icon: String
        var configuration: JSONValue?
        var url: String?
        var render = "points"

        var nameKey: String { "canvases.sources.catalogue.\(id).name" }
        var descriptionKey: String { "canvases.sources.catalogue.\(id).description" }
    }

    private static func raster(_ tiles: String, _ attribution: String) -> JSONValue {
        ["type": "raster", "source": ["type": "raster", "tiles": [.string(tiles)], "tileSize": 256, "attribution": .string(attribution)]]
    }

    static let library: [Source] = [
        Source(id: "timezones", provider: "Natural Earth", icon: "Clock",
               url: "https://raw.githubusercontent.com/evansiroky/timezone-boundary-builder/master/legacy/dist/combined-shapefile.json", render: "shapes"),
        Source(id: "osm-raster", provider: "OpenStreetMap", icon: "Map",
               configuration: raster("https://tile.openstreetmap.org/{z}/{x}/{y}.png", "© OpenStreetMap contributors")),
        Source(id: "opentopomap", provider: "OpenTopoMap", icon: "Mountain",
               configuration: raster("https://a.tile.opentopomap.org/{z}/{x}/{y}.png", "© OpenTopoMap (CC-BY-SA)")),
        Source(id: "terrain-dem", provider: "AWS Terrain Tiles", icon: "MountainSnow",
               configuration: ["type": "hillshade", "source": ["type": "raster-dem", "tiles": ["https://s3.amazonaws.com/elevation-tiles-prod/terrarium/{z}/{x}/{y}.png"],
                                                               "tileSize": 256, "encoding": "terrarium"]]),
        Source(id: "openrailwaymap", provider: "OpenRailwayMap", icon: "TrainFront",
               configuration: raster("https://a.tiles.openrailwaymap.org/standard/{z}/{x}/{y}.png", "© OpenRailwayMap contributors")),
        Source(id: "openseamap", provider: "OpenSeaMap", icon: "Anchor",
               configuration: raster("https://tiles.openseamap.org/seamark/{z}/{x}/{y}.png", "© OpenSeaMap contributors")),
    ]

    /// The database connectors offered but not yet available, with their glyphs.
    static let connectors: [(name: String, icon: String)] = [("Postgres", "Database"), ("BigQuery", "ChartColumn"), ("Snowflake", "Snowflake")]

    /// Sources whose name, description or provider contains the term.
    static func search(_ term: String, text: (Source) -> String) -> [Source] {
        let query = term.trimmingCharacters(in: .whitespaces).lowercased()
        guard !query.isEmpty else { return library }
        return library.filter { "\(text($0)) \($0.provider)".lowercased().contains(query) }
    }

    /// `librarySourceLayer`: tiles as a style layer; GeoJSON pointed at by URL, never inlined.
    static func layer(for source: Source, name: String) -> CanvasLayer {
        let id = JSONValue.string(CanvasBody.newId("cl"))
        if let configuration = source.configuration {
            return CanvasLayer(["id": id, "kind": "style", "name": .string(name), "visible": true, "configuration": configuration])
        }
        return CanvasLayer([
            "id": id, "kind": "data", "name": .string(name), "visible": true, "render": .string(source.render), "url": .string(source.url ?? ""),
            "data": ["type": "FeatureCollection", "features": []], "origin": ["format": "geojson", "filename": .string(source.provider)],
            "style": .object(DataStyleBuilders.defaultStyle(source.render)),
        ])
    }
}

/// `attribute-table.ts`: a data layer's features as rows and columns.
nonisolated enum AttributeTable {
    struct Column: Hashable, Sendable {
        var key: String
        var label: String
    }

    struct Row: Identifiable, Sendable {
        var index: Int
        var cells: [String?]
        var id: Int { index }
    }

    static func columns(_ features: [JSONValue]) -> [Column] {
        var keys: [String] = [], seen = Set<String>()
        for feature in features {
            for key in (feature["properties"]?.objectValue ?? [:]).keys.sorted() where !CanvasInspection.isHidden(key) && seen.insert(key).inserted {
                keys.append(key)
            }
        }
        return keys.map { Column(key: $0, label: CanvasInspection.label($0)) }
    }

    static func rows(_ features: [JSONValue], _ columns: [Column], query: String = "", yes: String = "Yes", no: String = "No") -> [Row] {
        let needle = query.trimmingCharacters(in: .whitespaces).lowercased()
        return features.enumerated().compactMap { index, feature in
            let cells = columns.map { column -> String? in
                feature["properties"]?[column.key].flatMap { CanvasInspection.value(column.key, $0, yes: yes, no: no)?.text }
            }
            if !needle.isEmpty, !cells.contains(where: { $0?.lowercased().contains(needle) == true }) { return nil }
            return Row(index: index, cells: cells)
        }
    }

    /// `featureAnchor`: where to frame a feature, and where its callout points.
    static func anchor(_ feature: JSONValue) -> (center: Coordinates, bounds: [Double])? {
        guard let bounds = GeoJSONBounds.of([feature]) else { return nil }
        if feature["geometry"]?["type"]?.stringValue == "Point", let p = feature["geometry"]?["coordinates"]?.arrayValue?.compactMap(\.numberValue), p.count >= 2 {
            return (Coordinates(lat: p[1], lng: p[0]), bounds)
        }
        return (Coordinates(lat: (bounds[1] + bounds[3]) / 2, lng: (bounds[0] + bounds[2]) / 2), bounds)
    }
}
