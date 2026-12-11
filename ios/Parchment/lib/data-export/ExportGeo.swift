import Foundation

/// `routeTrack` from the web's lib/data-export/export-geo.ts.
nonisolated enum ExportGeo {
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
}
