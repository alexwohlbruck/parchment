import Foundation
import ParchmentKit

/// The app's drawings in the words of Ressel's layers: GeoJSON and looks, as JSON.
nonisolated enum ResselDrawing {
    /// A layer of the app's own things.
    struct Layer: Equatable {
        var look: String
        var things: String
    }

    static func json(_ value: Any) -> String {
        guard let data = try? JSONSerialization.data(withJSONObject: value, options: .sortedKeys) else { return "[]" }
        return String(decoding: data, as: UTF8.self)
    }

    /// `0xRRGGBBAA`, the way routes and the own position take colours.
    static func number(_ css: String, opacity: Double = 1) -> Int64 {
        let color = CSSColor(css) ?? CSSColor(red: 0.53, green: 0.53, blue: 0.53)
        return [color.red, color.green, color.blue, color.alpha * opacity].reduce(0) { sum, part in
            sum << 8 | Int64((min(max(part, 0), 1) * 255).rounded())
        }
    }

    /// The open place's area or line.
    static func outline(_ outline: PlaceGeometryGeoJSON.Feature, color: String) -> Layer? {
        guard let collection = try? JSONSerialization.jsonObject(with: outline.data) as? [String: Any] else { return nil }
        let look: [String: Any] = [
            "slot": "road", "order": 5,
            "areas": ["color": color, "opacity": 0.08],
            "lines": ["color": color, "opacity": 0.75, "width": 2.5],
        ]
        return Layer(look: json(look), things: json(collection["features"] ?? [collection]))
    }

    struct Line: Equatable {
        struct Leg: Equatable {
            /// Metres from the start to where it ends.
            var end: Double
            var color: String
            var edge: String
        }

        var points: [Coordinates]
        var legs: [Leg]
        var measures: [Double] = []
        var opacity = 1.0
        var structures: [JSONValue] = []
        var levels: [JSONValue] = []

        /// Encode only when geometry changes, leaving progress updates independent of the full line.
        var elevatedRoute: String? {
            guard !structures.isEmpty || !levels.isEmpty else { return nil }
            let path: [JSONValue] = points.map { .array([.number($0.lng), .number($0.lat)]) }
            let bands: [JSONValue] = legs.map { .object(["until": .number($0.end), "color": .string($0.color), "casing": .string($0.edge)]) }
            var route: [String: JSONValue] = ["path": .array(path), "legs": .array(bands), "structures": .array(structures),
                                              "levels": .array(levels), "opacity": .number(opacity), "corner": .number(0)]
            if !measures.isEmpty { route["along"] = .array(measures.map(JSONValue.number)) }
            guard let data = try? JSONEncoder().encode(route) else { return nil }
            return String(decoding: data, as: UTF8.self)
        }

        var places: [Double] { points.flatMap { [$0.lng, $0.lat] } }

        var legNumbers: [Double] {
            legs.flatMap { [$0.end, Double(number($0.color, opacity: opacity)), Double(number($0.edge, opacity: opacity)), 0] }
        }
    }

    @MainActor static func lines(_ trip: TripOption) -> [Line] {
        let replaced = StationGuidance.replacedTransferWalks(trip.segments.map(StationGuidance.Segment.init))
        return trip.segments.enumerated().compactMap { index, segment in
            guard segment.geometry.count > 1, !replaced.contains(index) else { return nil }
            return Line(points: segment.geometry, legs: [.init(
                end: GeoLine.length(segment.geometry),
                color: TravelModeColors.segmentColor(mode: segment.mode, lineColor: segment.lineColor),
                edge: TravelModeColors.segmentCaseColor(mode: segment.mode, lineColor: segment.lineColor)
            )], structures: segment.raw["structures"]?.arrayValue ?? [])
        }
    }

    @MainActor static func line(_ route: RouteLineDrawing) -> Line? {
        let points = route.geometry.compactMap { $0.count > 1 ? Coordinates(lat: $0[1], lng: $0[0]) : nil }
        guard points.count > 1 else { return nil }
        return Line(points: points, legs: [.init(end: GeoLine.length(points), color: TravelModeColors.color(route.mode),
                                                 edge: TravelModeColors.caseColor(route.mode))])
    }

    @MainActor static func line(_ route: GuidanceRouteDrawing) -> Line? {
        guard route.points.count > 1 else { return nil }
        let ends = route.spans.dropFirst().map(\.start) + [route.length]
        return Line(points: route.points, legs: zip(route.spans, ends).map { .init(end: $1, color: $0.color, edge: $0.caseColor) }, measures: route.measures,
                    structures: route.structures, levels: route.levels)
    }

    /// The aerial pictures under Hybrid and Aerial, or nothing for the map's own ground.
    static func ground(_ basemap: BasemapSelection, buildings: Bool) -> String {
        guard basemap.variant.basemap != .standard else { return "" }
        let imagery = basemap.imagery.filter { $0.kind == .raster }.compactMap { source -> [String: Any]? in
            guard let plain = source.source.mapValues(\.foundationValue) as [String: Any]?, let tiles = plain["tiles"] as? [String],
                  !tiles.isEmpty else { return nil }
            var picture: [String: Any] = ["tiles": tiles]
            for (ours, theirs) in [("maxzoom", "maxZoom"), ("minzoom", "minZoom"), ("tileSize", "tileSize"), ("scheme", "scheme")] {
                if let value = plain[ours] { picture[theirs] = value }
            }
            if let bounds = plain["bounds"] as? [NSNumber], bounds.count == 4 {
                picture["bounds"] = Dictionary(uniqueKeysWithValues: zip(["west", "south", "east", "north"], bounds))
            }
            return picture
        }
        guard !imagery.isEmpty else { return "" }
        let labels = basemap.variant.basemap == .hybrid
        return json(["imagery": imagery, "labels": labels, "roads": labels, "buildings": buildings])
    }
}

/// What Ressel says, as far as the app listens.
nonisolated enum ResselWords {
    struct Camera: Decodable, Equatable {
        var lon: Double
        var lat: Double
        var zoom: Double
        var bearing: Double
        var pitch: Double
    }

    struct Point: Decodable {
        var lon: Double
        var lat: Double
    }

    struct Hit: Decodable {
        struct Osm: Decodable {
            var type: String
            var id: String
        }

        var kind: String
        var at: Point
        var key: String?
        var source: String?
        var name: String?
        var osm: Osm?
    }

    struct Event: Decodable {
        struct Screen: Decodable {
            var x: Double
            var y: Double
        }

        var type: String
        var cause: String?
        var screen: Screen?
        var at: Point?
        var hits: [Hit]?
    }

    private struct Floors: Decodable {
        struct Level: Decodable {
            var floor: Double
            var name: String
        }

        struct Venue: Decodable {
            var id: Int64
            var name: String
            var floors: [Level]
        }

        var venue: Venue?
        var floor: Double?
    }

    /// The `floors` event: the venue in view, or nil with none.
    static func floors(_ json: String) -> IndoorFocus? {
        guard let state = read(json, as: Floors.self), let venue = state.venue, !venue.floors.isEmpty else { return nil }
        return IndoorFocus(venue: venue.id, name: venue.name.isEmpty ? nil : venue.name,
                           levels: venue.floors.map { IndoorLevel(level: $0.floor, name: $0.name) }, level: state.floor)
    }

    static func read<T: Decodable>(_ json: String, as type: T.Type = T.self) -> T? {
        try? JSONDecoder().decode(type, from: Data(json.utf8))
    }
}
