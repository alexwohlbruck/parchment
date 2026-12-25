import Foundation
import ParchmentKit

/// `geo-read.ts` and `wkt.ts`'s `fromWkt`: GeoJSON, KML, GPX and CSV read into one `FeatureCollection`, with KML and
/// GPX read the way `@tmcw/togeojson` reads them.
nonisolated enum GeoRead {
    enum Format: String, Sendable { case geojson, kml, gpx, csv }

    /// `key` names the message under `canvases.import.errors`.
    struct ImportError: Error, Equatable { let key: String }

    struct Result: Sendable {
        var collection: JSONValue
        var format: Format
        var filename: String
    }

    /// Roughly 4 MB of GeoJSON; past it every save ships the whole thing again.
    static let maxBytes = 4 * 1024 * 1024

    static func format(_ filename: String) -> Format? {
        switch (filename as NSString).pathExtension.lowercased() {
        case "json", "geojson": .geojson
        case "kml", "kmz": .kml
        case "gpx": .gpx
        case "csv", "tsv": .csv
        default: nil
        }
    }

    /// The file's name without its extension, for the layer it becomes.
    static func baseName(_ filename: String) -> String {
        ((filename as NSString).lastPathComponent as NSString).deletingPathExtension
    }

    /// The size ceiling applies before and after converting, since a GPX track grows as GeoJSON.
    static func importData(_ data: Data, filename: String) throws -> Result {
        guard data.count <= maxBytes else { throw ImportError(key: "tooLarge") }
        if (filename as NSString).pathExtension.lowercased() == "kmz" {
            guard let kml = ZipRead.firstEntry(data, withExtension: "kml") else { throw ImportError(key: "badKml") }
            return try importData(kml, filename: baseName(filename) + ".kml")
        }
        let result = try parse(String(decoding: data, as: UTF8.self), filename: filename)
        if JSONText.string(result.collection).utf8.count > maxBytes { throw ImportError(key: "tooLarge") }
        return result
    }

    static func parse(_ text: String, filename: String, format: Format? = nil) throws -> Result {
        guard let resolved = format ?? Self.format(filename) else { throw ImportError(key: "unsupportedFormat") }
        let features: [JSONValue] = switch resolved {
        case .geojson: try geojson(text)
        case .kml: kml(try xml(text, error: "badKml"))
        case .gpx: gpx(try xml(text, error: "badGpx"))
        case .csv: try csv(text, delimiter: filename.lowercased().hasSuffix(".tsv") ? "\t" : ",")
        }
        let kept = features.filter { $0["geometry"]?.objectValue != nil }
        guard !kept.isEmpty else { throw ImportError(key: "noFeatures") }
        return Result(collection: ["type": "FeatureCollection", "features": .array(kept)], format: resolved, filename: filename)
    }

    // MARK: GeoJSON

    private static func geojson(_ text: String) throws -> [JSONValue] {
        guard let value = try? JSONDecoder().decode(JSONValue.self, from: Data(text.utf8)), let type = value["type"]?.stringValue else {
            throw ImportError(key: "notGeoJson")
        }
        if type == "FeatureCollection", let features = value["features"]?.arrayValue { return features }
        if type == "Feature" { return [value] }
        return [feature(value, [:])]
    }

    private static func feature(_ geometry: JSONValue?, _ properties: [String: JSONValue]) -> JSONValue {
        ["type": "Feature", "geometry": geometry ?? .null, "properties": .object(properties)]
    }

    private static func geometry(_ type: String, _ coordinates: JSONValue) -> JSONValue {
        ["type": .string(type), "coordinates": coordinates]
    }

    private static func position(_ values: [Double]) -> JSONValue { .array(values.map(JSONValue.number)) }

    // MARK: CSV

    /// RFC 4180: quoted fields, doubled quotes inside them, and newlines within a quoted field.
    static func delimited(_ text: String, delimiter: Character = ",") -> [[String]] {
        var rows: [[String]] = [], row: [String] = [], field = "", quoted = false
        var iterator = Array(text).makeIterator()
        var pending: Character?
        func next() -> Character? {
            if let p = pending { pending = nil; return p }
            return iterator.next()
        }
        while let c = next() {
            if quoted {
                if c == "\"" {
                    if let following = next() {
                        if following == "\"" { field.append("\"") } else { quoted = false; pending = following }
                    } else {
                        quoted = false
                    }
                } else {
                    field.append(c)
                }
                continue
            }
            switch c {
            case "\"": quoted = true
            case delimiter: row.append(field); field = ""
            case "\n", "\r", "\r\n": row.append(field); rows.append(row); row = []; field = ""
            default: field.append(c)
            }
        }
        if !field.isEmpty || !row.isEmpty {
            row.append(field)
            rows.append(row)
        }
        return rows.filter { $0.contains { !$0.trimmingCharacters(in: .whitespaces).isEmpty } }
    }

    private static func column(_ headers: [String], _ candidates: [String]) -> Int? {
        let normalised = headers.map { $0.trimmingCharacters(in: .whitespaces).lowercased() }
        return candidates.lazy.compactMap { normalised.firstIndex(of: $0) }.first
    }

    private static func point(_ lat: String?, _ lng: String?) -> JSONValue? {
        guard let lat = lat.flatMap({ Double($0.trimmingCharacters(in: .whitespaces)) }), let lng = lng.flatMap({ Double($0.trimmingCharacters(in: .whitespaces)) }),
              lat.isFinite, lng.isFinite, abs(lat) <= 90, abs(lng) <= 180 else { return nil }
        return geometry("Point", position([lng, lat]))
    }

    private static func csv(_ text: String, delimiter: Character) throws -> [JSONValue] {
        let rows = delimited(text, delimiter: delimiter)
        guard rows.count >= 2 else { throw ImportError(key: "csvEmpty") }
        let headers = rows[0]
        let lat = column(headers, ["latitude", "lat", "y"]), lng = column(headers, ["longitude", "lng", "lon", "long", "x"])
        let wkt = column(headers, ["wkt", "geometry", "geom", "the_geom"])
        let hasPoints = lat != nil && lng != nil
        guard hasPoints || wkt != nil else { throw ImportError(key: "csvNoCoordinates") }
        let geometryColumns = Set([lat, lng, wkt].compactMap { $0 })
        func cell(_ cells: [String], _ index: Int?) -> String? { index.flatMap { cells.indices.contains($0) ? cells[$0] : nil } }
        let features = rows.dropFirst().compactMap { cells -> JSONValue? in
            let fromWkt = cell(cells, wkt).flatMap { $0.trimmingCharacters(in: .whitespaces).isEmpty ? nil : Self.fromWkt($0) }
            guard let geometry = fromWkt ?? (hasPoints ? point(cell(cells, lat), cell(cells, lng)) : nil) else { return nil }
            var properties: [String: JSONValue] = [:]
            for (index, header) in headers.enumerated() where !geometryColumns.contains(index) {
                let key = header.trimmingCharacters(in: .whitespaces)
                if !key.isEmpty { properties[key] = .string(cell(cells, index) ?? "") }
            }
            return feature(geometry, properties)
        }
        guard !features.isEmpty else { throw ImportError(key: "csvNoRows") }
        return features
    }

    // MARK: WKT

    private static let number = "[-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?"
    private static let coordinate = try! NSRegularExpression(pattern: "(\(number))\\s+(\(number))(?:\\s+(\(number)))?(?:\\s+\(number))?")
    private static let wktPattern = try! NSRegularExpression(pattern: "^\\s*([A-Za-z]+)\\s*(?:ZM|Z|M)?\\s*(\\(.*\\))\\s*$", options: .dotMatchesLineSeparators)

    /// A WKT geometry as GeoJSON, or nil for anything not understood.
    static func fromWkt(_ text: String) -> JSONValue? {
        let ns = text as NSString
        guard let match = wktPattern.firstMatch(in: text, range: NSRange(location: 0, length: ns.length)) else { return nil }
        let type = ns.substring(with: match.range(at: 1)).uppercased()
        let body = ns.substring(with: match.range(at: 2))
        let arrays = coordinate.stringByReplacingMatches(in: body, range: NSRange(location: 0, length: (body as NSString).length),
                                                         withTemplate: "[$1,$2,$3]")
            .replacingOccurrences(of: ",]", with: "]").replacingOccurrences(of: "(", with: "[").replacingOccurrences(of: ")", with: "]")
        guard let nested = try? JSONDecoder().decode(JSONValue.self, from: Data(arrays.utf8)), let parts = nested.arrayValue else { return nil }
        switch type {
        case "POINT": return parts.first.map { geometry("Point", $0) }
        case "MULTIPOINT": return geometry("MultiPoint", .array(parts.map { $0.arrayValue?.first?.arrayValue != nil ? $0.arrayValue![0] : $0 }))
        case "LINESTRING": return geometry("LineString", nested)
        case "MULTILINESTRING": return geometry("MultiLineString", nested)
        case "POLYGON": return geometry("Polygon", nested)
        case "MULTIPOLYGON": return geometry("MultiPolygon", nested)
        default: return nil
        }
    }

    // MARK: XML

    final class Element {
        let name: String
        let attributes: [String: String]
        var children: [Element] = []
        var text = ""

        init(name: String, attributes: [String: String]) {
            self.name = name
            self.attributes = attributes
        }

        func children(_ name: String) -> [Element] { children.filter { $0.name == name } }
        func descendants(_ name: String) -> [Element] { children.flatMap { ($0.name == name ? [$0] : []) + $0.descendants(name) } }
        func childText(_ name: String) -> String? {
            children(name).first.map { $0.text.trimmingCharacters(in: .whitespacesAndNewlines) }.flatMap { $0.isEmpty ? nil : $0 }
        }
    }

    private final class Builder: NSObject, XMLParserDelegate {
        var stack: [Element] = [Element(name: "#document", attributes: [:])]

        func parser(_ parser: XMLParser, didStartElement name: String, namespaceURI: String?, qualifiedName: String?, attributes: [String: String] = [:]) {
            let local = name.split(separator: ":").last.map(String.init) ?? name
            let element = Element(name: local, attributes: attributes)
            stack.last?.children.append(element)
            stack.append(element)
        }

        func parser(_ parser: XMLParser, didEndElement name: String, namespaceURI: String?, qualifiedName: String?) {
            if stack.count > 1 { stack.removeLast() }
        }

        func parser(_ parser: XMLParser, foundCharacters string: String) { stack.last?.text += string }
        func parser(_ parser: XMLParser, foundCDATA data: Data) { stack.last?.text += String(decoding: data, as: UTF8.self) }
    }

    private static func xml(_ text: String, error: String) throws -> Element {
        let parser = XMLParser(data: Data(text.trimmingCharacters(in: .whitespacesAndNewlines).utf8))
        parser.shouldResolveExternalEntities = false
        let builder = Builder()
        parser.delegate = builder
        guard parser.parse(), let root = builder.stack.first?.children.first else { throw ImportError(key: error) }
        return root
    }

    private static func kmlCoordinates(_ element: Element?) -> [JSONValue] {
        (element?.childText("coordinates") ?? "").split(whereSeparator: \.isWhitespace).compactMap { tuple in
            let values = tuple.split(separator: ",").compactMap { Double($0) }
            return values.count >= 2 ? position(values) : nil
        }
    }

    private static func kmlGeometries(_ element: Element) -> [JSONValue] {
        element.children.flatMap { child -> [JSONValue] in
            switch child.name {
            case "Point": return kmlCoordinates(child).first.map { [geometry("Point", $0)] } ?? []
            case "LineString":
                let points = kmlCoordinates(child)
                return points.count >= 2 ? [geometry("LineString", .array(points))] : []
            case "Polygon":
                let rings = (child.children("outerBoundaryIs") + child.children("innerBoundaryIs")).compactMap { boundary -> JSONValue? in
                    let ring = kmlCoordinates(boundary.children("LinearRing").first)
                    return ring.count >= 4 ? .array(ring) : nil
                }
                return rings.isEmpty ? [] : [geometry("Polygon", .array(rings))]
            case "MultiGeometry": return kmlGeometries(child)
            default: return []
            }
        }
    }

    /// Several parts of one kind become its Multi- type; mixed kinds a GeometryCollection.
    private static func combine(_ parts: [JSONValue]) -> JSONValue? {
        guard parts.count > 1 else { return parts.first }
        let type = parts[0]["type"]?.stringValue ?? ""
        if ["Point", "LineString", "Polygon"].contains(type), parts.allSatisfy({ $0["type"]?.stringValue == type }) {
            return geometry("Multi\(type)", .array(parts.compactMap { $0["coordinates"] }))
        }
        return ["type": "GeometryCollection", "geometries": .array(parts)]
    }

    private static func kml(_ root: Element) -> [JSONValue] {
        root.descendants("Placemark").map { placemark in
            var properties: [String: JSONValue] = [:]
            if let name = placemark.childText("name") { properties["name"] = .string(name) }
            if let description = placemark.childText("description") { properties["description"] = .string(description) }
            for extended in placemark.children("ExtendedData") {
                for data in extended.descendants("Data") {
                    if let name = data.attributes["name"], !name.isEmpty { properties[name] = .string(data.childText("value") ?? "") }
                }
                for data in extended.descendants("SimpleData") {
                    if let name = data.attributes["name"], !name.isEmpty { properties[name] = .string(data.text.trimmingCharacters(in: .whitespacesAndNewlines)) }
                }
            }
            return feature(combine(kmlGeometries(placemark)), properties)
        }
    }

    private static func gpxPoint(_ point: Element) -> JSONValue? {
        guard let lat = point.attributes["lat"].flatMap(Double.init), let lon = point.attributes["lon"].flatMap(Double.init) else { return nil }
        return position([lon, lat] + (point.childText("ele").flatMap(Double.init).map { [$0] } ?? []))
    }

    private static func gpxProperties(_ element: Element) -> [String: JSONValue] {
        var properties: [String: JSONValue] = [:]
        for key in ["name", "desc", "cmt", "type", "time"] { if let text = element.childText(key) { properties[key] = .string(text) } }
        return properties
    }

    private static func gpx(_ root: Element) -> [JSONValue] {
        var features: [JSONValue] = []
        for track in root.children("trk") {
            let lines = track.children("trkseg").map { $0.children("trkpt").compactMap(gpxPoint) }.filter { $0.count >= 2 }
            let shape: JSONValue? = switch lines.count {
            case 0: nil
            case 1: geometry("LineString", .array(lines[0]))
            default: geometry("MultiLineString", .array(lines.map { .array($0) }))
            }
            features.append(feature(shape, gpxProperties(track)))
        }
        for route in root.children("rte") {
            let points = route.children("rtept").compactMap(gpxPoint)
            features.append(feature(points.count >= 2 ? geometry("LineString", .array(points)) : nil, gpxProperties(route)))
        }
        for point in root.children("wpt") {
            features.append(feature(gpxPoint(point).map { geometry("Point", $0) }, gpxProperties(point)))
        }
        return features
    }
}
