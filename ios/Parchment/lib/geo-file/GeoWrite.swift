import Foundation
import ParchmentKit

// The web's lib/geo-file/geo-write.ts and wkt.ts, and `geoFilename` from geo-format.ts.

/// `[lng, lat]` or `[lng, lat, elevation]`, as GeoJSON orders them.
typealias GeoPosition = [Double]

/// The GeoJSON geometries GPX can write.
nonisolated indirect enum GeoGeometry: Equatable, Sendable {
    case point(GeoPosition)
    case multiPoint([GeoPosition])
    case lineString([GeoPosition])
    case multiLineString([[GeoPosition]])
    case polygon([[GeoPosition]])
    case multiPolygon([[[GeoPosition]]])
    case collection([GeoGeometry])
}

nonisolated struct GeoFeature: Equatable, Sendable {
    var geometry: GeoGeometry?
    var properties: [String: JSONValue] = [:]
}

nonisolated extension GeoGeometry {
    /// A GeoJSON geometry, or nil for one this can't hold.
    init?(json: JSONValue) {
        func position(_ value: JSONValue) -> GeoPosition { value.arrayValue?.compactMap(\.numberValue) ?? [] }
        func positions(_ value: JSONValue?) -> [GeoPosition] { (value?.arrayValue ?? []).map(position) }
        func rings(_ value: JSONValue?) -> [[GeoPosition]] { (value?.arrayValue ?? []).map(positions) }
        let coordinates = json["coordinates"]
        switch json["type"]?.stringValue {
        case "Point": self = .point(coordinates.map(position) ?? [])
        case "MultiPoint": self = .multiPoint(positions(coordinates))
        case "LineString": self = .lineString(positions(coordinates))
        case "MultiLineString": self = .multiLineString(rings(coordinates))
        case "Polygon": self = .polygon(rings(coordinates))
        case "MultiPolygon": self = .multiPolygon((coordinates?.arrayValue ?? []).map(rings))
        case "GeometryCollection": self = .collection((json["geometries"]?.arrayValue ?? []).compactMap(GeoGeometry.init(json:)))
        default: return nil
        }
    }
}

nonisolated extension GeoGeometry {
    /// As GeoJSON.
    var json: JSONValue {
        func position(_ p: GeoPosition) -> JSONValue { .array(p.map(JSONValue.number)) }
        func positions(_ ps: [GeoPosition]) -> JSONValue { .array(ps.map(position)) }
        func rings(_ rs: [[GeoPosition]]) -> JSONValue { .array(rs.map(positions)) }
        return switch self {
        case .point(let p): ["type": "Point", "coordinates": position(p)]
        case .multiPoint(let ps): ["type": "MultiPoint", "coordinates": positions(ps)]
        case .lineString(let ps): ["type": "LineString", "coordinates": positions(ps)]
        case .multiLineString(let rs): ["type": "MultiLineString", "coordinates": rings(rs)]
        case .polygon(let rs): ["type": "Polygon", "coordinates": rings(rs)]
        case .multiPolygon(let ps): ["type": "MultiPolygon", "coordinates": .array(ps.map(rings))]
        case .collection(let gs): ["type": "GeometryCollection", "geometries": .array(gs.map(\.json))]
        }
    }
}

nonisolated extension GeoFeature {
    init(json: JSONValue) {
        self.init(geometry: json["geometry"].flatMap(GeoGeometry.init(json:)), properties: json["properties"]?.objectValue ?? [:])
    }

    /// As a GeoJSON feature.
    var json: JSONValue {
        ["type": "Feature", "geometry": geometry?.json ?? .null, "properties": .object(properties)]
    }

    static func collection(_ features: [GeoFeature]) -> JSONValue {
        ["type": "FeatureCollection", "features": .array(features.map(\.json))]
    }
}

/// An ordered list of named points, which GPX keeps apart from tracks as a `<rte>`.
nonisolated struct GpxRoute: Equatable, Sendable {
    struct Point: Equatable, Sendable {
        var position: GeoPosition
        var name: String?
    }

    var name: String?
    var points: [Point]
}

nonisolated enum GeoWrite {
    static func toGpx(_ features: [GeoFeature], name: String = "", routes: [GpxRoute] = []) -> String {
        var waypoints: [String] = []
        var tracks: [String] = []
        for feature in features {
            guard let geometry = feature.geometry else { continue }
            let title = featureName(feature)
            let label = title.isEmpty ? "" : "<name>\(escape(title))</name>"
            let (points, segments) = parts(geometry)
            waypoints += points.map { point("wpt", $0, inner: label) }
            if !segments.isEmpty { tracks.append("<trk>\(label)\(segments.map(segment).joined())</trk>") }
        }
        // The schema orders waypoints, then routes, then tracks.
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
            + "<gpx version=\"1.1\" creator=\"Parchment\" xmlns=\"http://www.topografix.com/GPX/1/1\">"
            + (name.isEmpty ? "" : "<metadata><name>\(escape(name))</name></metadata>")
            + waypoints.joined()
            + routes.map(route).joined()
            + tracks.joined()
            + "</gpx>\n"
    }

    /// A file name from `name`: accents folded, lower case, runs of anything else as one hyphen.
    private static let styleKeys: Set<String> = ["stroke", "stroke-width", "stroke-opacity", "fill", "fill-opacity", "marker-color"]

    // MARK: KML

    static func toKml(_ features: [GeoFeature], name: String = "") -> String {
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<kml xmlns=\"http://www.opengis.net/kml/2.2\"><Document>"
            + (name.isEmpty ? "" : "<name>\(escape(name))</name>") + features.filter { $0.geometry != nil }.map(placemark).joined()
            + "</Document></kml>\n"
    }

    private static func kmlCoordinates(_ positions: [GeoPosition]) -> String {
        "<coordinates>\(positions.map { $0.map(JSONText.number).joined(separator: ",") }.joined(separator: " "))</coordinates>"
    }

    private static func kmlPolygon(_ rings: [[GeoPosition]]) -> String {
        guard let outer = rings.first else { return "<Polygon></Polygon>" }
        return "<Polygon><outerBoundaryIs><LinearRing>\(kmlCoordinates(outer))</LinearRing></outerBoundaryIs>"
            + rings.dropFirst().map { "<innerBoundaryIs><LinearRing>\(kmlCoordinates($0))</LinearRing></innerBoundaryIs>" }.joined() + "</Polygon>"
    }

    private static func kmlGeometry(_ geometry: GeoGeometry) -> String {
        switch geometry {
        case .point(let p): "<Point>\(kmlCoordinates([p]))</Point>"
        case .lineString(let line): "<LineString>\(kmlCoordinates(line))</LineString>"
        case .polygon(let rings): kmlPolygon(rings)
        case .multiPoint(let points): "<MultiGeometry>\(points.map { kmlGeometry(.point($0)) }.joined())</MultiGeometry>"
        case .multiLineString(let lines): "<MultiGeometry>\(lines.map { kmlGeometry(.lineString($0)) }.joined())</MultiGeometry>"
        case .multiPolygon(let polygons): "<MultiGeometry>\(polygons.map(kmlPolygon).joined())</MultiGeometry>"
        case .collection(let geometries): "<MultiGeometry>\(geometries.map(kmlGeometry).joined())</MultiGeometry>"
        }
    }

    /// `#rrggbb` and an opacity as KML's `aabbggrr`.
    static func kmlColor(_ hex: JSONValue?, _ opacity: JSONValue? = nil) -> String? {
        guard let hex = hex?.stringValue, hex.range(of: "^#[0-9a-fA-F]{6}$", options: .regularExpression) != nil else { return nil }
        let digits = Array(hex.dropFirst())
        let r = String(digits[0...1]), g = String(digits[2...3]), b = String(digits[4...5])
        let alpha = Int((min(1, max(0, opacity?.numberValue ?? 1)) * 255).rounded())
        return (String(format: "%02x", alpha) + b + g + r).lowercased()
    }

    private static func kmlStyle(_ properties: [String: JSONValue]) -> String {
        var parts: [String] = []
        if let icon = kmlColor(properties["marker-color"]) { parts.append("<IconStyle><color>\(icon)</color></IconStyle>") }
        if let line = kmlColor(properties["stroke"], properties["stroke-opacity"]) {
            let width = properties["stroke-width"].map { "<width>\(text($0))</width>" } ?? ""
            parts.append("<LineStyle><color>\(line)</color>\(width)</LineStyle>")
        }
        if let fill = kmlColor(properties["fill"], properties["fill-opacity"]) { parts.append("<PolyStyle><color>\(fill)</color></PolyStyle>") }
        return parts.isEmpty ? "" : "<Style>\(parts.joined())</Style>"
    }

    private static func placemark(_ feature: GeoFeature) -> String {
        let name = featureName(feature)
        let data = feature.properties.sorted { $0.key < $1.key }
            .filter { !styleKeys.contains($0.key) && $0.key != "name" && $0.value != .null }
            .map { "<Data name=\"\(escape($0.key))\"><value>\(escape(text($0.value)))</value></Data>" }.joined()
        return "<Placemark>" + (name.isEmpty ? "" : "<name>\(escape(name))</name>") + kmlStyle(feature.properties)
            + (data.isEmpty ? "" : "<ExtendedData>\(data)</ExtendedData>") + (feature.geometry.map(kmlGeometry) ?? "") + "</Placemark>"
    }

    // MARK: CSV

    /// One row per feature: its plain properties, then latitude and longitude for a point or WKT for anything else.
    static func toCsv(_ features: [GeoFeature]) -> String {
        var columns: [String] = []
        for feature in features {
            for (key, value) in feature.properties.sorted(by: { $0.key < $1.key }) where !styleKeys.contains(key) && !columns.contains(key) {
                if case .object = value { continue }
                if case .array = value { continue }
                columns.append(key)
            }
        }
        let rows = features.compactMap { feature -> String? in
            guard let geometry = feature.geometry else { return nil }
            var point: GeoPosition?
            if case .point(let p) = geometry { point = p }
            return (columns.map { cell(text(feature.properties[$0])) }
                + [point.map { JSONText.number($0[1]) } ?? "", point.map { JSONText.number($0[0]) } ?? "", point == nil ? cell(wkt(geometry)) : ""])
                .joined(separator: ",")
        }
        return ([(columns.map(cell) + ["latitude", "longitude", "wkt"]).joined(separator: ",")] + rows).joined(separator: "\n") + "\n"
    }

    private static func cell(_ text: String) -> String {
        text.rangeOfCharacter(from: CharacterSet(charactersIn: "\",\n\r")) == nil ? text : "\"\(text.replacingOccurrences(of: "\"", with: "\"\""))\""
    }

    /// `toWkt`.
    static func wkt(_ geometry: GeoGeometry) -> String {
        func pair(_ p: GeoPosition) -> String { p.map(JSONText.number).joined(separator: " ") }
        func list(_ ps: [GeoPosition]) -> String { "(\(ps.map(pair).joined(separator: ", ")))" }
        func rings(_ rs: [[GeoPosition]]) -> String { "(\(rs.map(list).joined(separator: ", ")))" }
        switch geometry {
        case .point(let p): return "POINT (\(pair(p)))"
        case .multiPoint(let ps): return "MULTIPOINT (\(ps.map { "(\(pair($0)))" }.joined(separator: ", ")))"
        case .lineString(let line): return "LINESTRING \(list(line))"
        case .multiLineString(let lines): return "MULTILINESTRING \(rings(lines))"
        case .polygon(let rs): return "POLYGON \(rings(rs))"
        case .multiPolygon(let ps): return "MULTIPOLYGON (\(ps.map(rings).joined(separator: ", ")))"
        case .collection(let gs): return "GEOMETRYCOLLECTION (\(gs.map(wkt).joined(separator: ", ")))"
        }
    }

    static func filename(_ name: String, extension ext: String) -> String {
        let folded = name.decomposedStringWithCompatibilityMapping.unicodeScalars
            .filter { !(0x300...0x36F).contains($0.value) }
        let lower = String(String.UnicodeScalarView(folded)).lowercased()
        var slug = ""
        for scalar in lower.unicodeScalars {
            if ("a"..."z").contains(scalar) || ("0"..."9").contains(scalar) {
                slug.unicodeScalars.append(scalar)
            } else if !slug.hasSuffix("-") {
                slug.append("-")
            }
        }
        slug = slug.trimmingCharacters(in: CharacterSet(charactersIn: "-"))
        return "\(slug.isEmpty ? "parchment" : slug).\(ext)"
    }

    private static func escape(_ value: String) -> String {
        value.replacingOccurrences(of: "&", with: "&amp;").replacingOccurrences(of: "<", with: "&lt;")
            .replacingOccurrences(of: ">", with: "&gt;").replacingOccurrences(of: "\"", with: "&quot;")
    }

    private static func text(_ value: JSONValue?) -> String {
        switch value {
        case nil, .null?: ""
        case .string(let text)?: text
        case .number(let number)?: JSONText.number(number)
        case let other?: JSONText.string(other)
        }
    }

    private static func featureName(_ feature: GeoFeature) -> String {
        let p = feature.properties
        return text([p["name"], p["title"], p["label"]].first { $0 != nil && $0 != .null } ?? nil)
    }

    private static func point(_ tag: String, _ position: GeoPosition, inner: String = "") -> String {
        let ele = position.count > 2 ? "<ele>\(JSONText.number(position[2]))</ele>" : ""
        return "<\(tag) lat=\"\(JSONText.number(position[1]))\" lon=\"\(JSONText.number(position[0]))\">\(ele)\(inner)</\(tag)>"
    }

    private static func segment(_ positions: [GeoPosition]) -> String {
        "<trkseg>\(positions.map { point("trkpt", $0) }.joined())</trkseg>"
    }

    /// Points as waypoints, everything else as a track of one or more segments.
    private static func parts(_ geometry: GeoGeometry) -> (points: [GeoPosition], segments: [[GeoPosition]]) {
        switch geometry {
        case .point(let p): ([p], [])
        case .multiPoint(let points): (points, [])
        case .lineString(let line): ([], [line])
        case .multiLineString(let lines), .polygon(let lines): ([], lines)
        case .multiPolygon(let polygons): ([], polygons.flatMap { $0 })
        case .collection(let geometries):
            geometries.map(parts).reduce(into: ([GeoPosition](), [[GeoPosition]]())) { $0.0 += $1.points; $0.1 += $1.segments }
        }
    }

    private static func gpxName(_ name: String?) -> String {
        guard let name, !name.isEmpty else { return "" }
        return "<name>\(escape(name))</name>"
    }

    private static func route(_ route: GpxRoute) -> String {
        "<rte>\(gpxName(route.name))\(route.points.map { point("rtept", $0.position, inner: gpxName($0.name)) }.joined())</rte>"
    }
}
