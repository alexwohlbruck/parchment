import Foundation

// The GPX half of the web's lib/geo-file/geo-write.ts, and `geoFilename` from geo-format.ts.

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
