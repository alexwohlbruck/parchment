import Foundation
import ParchmentKit

/// The web's lib/data-export/export-geo.ts: saved places as features, saved routes as tracks.
nonisolated enum ExportGeo {
    /// Every saved place in an exported library, private collections' included, each naming the collections it is in.
    /// Properties are flat strings, so every format shows them: KML as data fields, CSV as columns.
    static func libraryPlaces(_ library: JSONValue) -> [GeoFeature] {
        let collections = library["collections"]?.arrayValue ?? []
        var names: [String: String] = [:]
        for collection in collections {
            if let id = collection["id"]?.stringValue, names[id] == nil { names[id] = collection["name"]?.stringValue ?? "" }
        }
        let named = { (ids: [String]) in ids.compactMap { names[$0] }.filter { !$0.isEmpty } }
        let bookmarks = (library["bookmarks"]?.arrayValue ?? []).compactMap { placeFeature($0, collections: named($0["collectionIds"]?.stringArrayValue ?? [])) }
        let points = collections.flatMap { collection in
            (collection["points"]?.arrayValue ?? []).compactMap { placeFeature($0, collections: named([collection["id"]?.stringValue ?? ""])) }
        }
        return bookmarks + points
    }

    private static func placeFeature(_ place: JSONValue, collections: [String]) -> GeoFeature? {
        guard let lat = place["lat"]?.numberValue, let lng = place["lng"]?.numberValue else { return nil }
        var properties: [String: JSONValue] = ["name": .string(place["name"]?.stringValue ?? "")]
        let optional: [(String, String?)] = [("address", place["address"]?.stringValue), ("collections", collections.joined(separator: ", ")),
                                             ("frequentType", place["frequentType"]?.stringValue)]
        for case let (key, value?) in optional where !value.isEmpty { properties[key] = .string(value) }
        for (provider, id) in place["externalIds"]?.objectValue ?? [:] { properties[provider] = id }
        return GeoFeature(geometry: .point([lng, lat]), properties: properties)
    }

    /// A saved route as a line, with elevation where the route has it for every point.
    static func routeTrack(name: String?, description: String?, mode: String, body: RouteBody) -> GeoFeature {
        let aligned = body.elevation?.count == body.geometry.count
        let positions = body.geometry.enumerated().map { i, pair in
            aligned ? [pair[0], pair[1], body.elevation![i]] : [pair[0], pair[1]]
        }
        return GeoFeature(geometry: .lineString(positions), properties: [
            "name": .string(name ?? ""),
            "description": description.map(JSONValue.string) ?? .null,
            "mode": .string(mode),
            "distance": body.stats.map { .number($0.distance) } ?? .null,
            "duration": body.stats.map { .number($0.duration) } ?? .null,
        ])
    }

    /// The exported routes long enough to draw.
    static func routeTracks(_ routes: [JSONValue]) -> [GeoFeature] {
        routes.compactMap { route in
            let body = RouteBody(json: route["body"]?.objectValue ?? [:])
            guard body.geometry.count > 1 else { return nil }
            return routeTrack(name: route["name"]?.stringValue, description: route["description"]?.stringValue,
                              mode: route["mode"]?.stringValue ?? RouteModes.walking, body: body)
        }
    }
}
