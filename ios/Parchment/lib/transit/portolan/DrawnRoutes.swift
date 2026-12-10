import ParchmentKit

/// A line no pyramid draws, in Portolan's own style: its colour (`#rrggbb` or bare hex), its own line or nil when the
/// trip's line already draws it, and its stops with the bullets their names carry.
nonisolated struct DrawnRoute: Equatable, Sendable {
    struct Bullet: Equatable, Sendable {
        var label: String
        var color: String?
        var shape: String?
    }

    struct Stop: Equatable, Sendable {
        var name: String
        var point: Coordinates
        var bullets: [Bullet]
    }

    var color: String?
    var coordinates: [[Double]]?
    var stops: [Stop]
}

/// The web's `lib/transit/portolan/drawn-routes.ts`, and `routeLineLayer` / `widthExpr` of `ribbon-layers.ts` and
/// `expressions.ts`.
nonisolated enum DrawnRoutes {
    static let source = "portolan-drawn-lines"
    static let line = "portolan-drawn-lines"
    static let ghost = "portolan-drawn-lines-ghost"
    private static let defaultHex = "007CBF"
    /// A bullet label longer than this is a name, not a bullet.
    private static let maxBulletLabel = 8

    /// A colour as bare upper-case hex, or the default line colour when it isn't one.
    static func hex(_ color: String?) -> String {
        var hex = (color ?? "").uppercased()
        if hex.hasPrefix("#") { hex.removeFirst() }
        return hex.wholeMatch(of: /[0-9A-F]{6}/) == nil ? defaultHex : hex
    }

    /// The routes with something to draw: stops, or a line of at least two points.
    static func drawable(_ routes: [DrawnRoute]) -> [DrawnRoute] {
        routes.filter { !$0.stops.isEmpty || ($0.coordinates?.count ?? 0) >= 2 }
    }

    /// The lines to draw as one GeoJSON collection, each densified so no tile drops a long segment, with its `#HEX`.
    static func lines(_ routes: [DrawnRoute]) -> JSONValue? {
        let features: [JSONValue] = routes.compactMap { route in
            guard let line = route.coordinates, line.count >= 2 else { return nil }
            return .object([
                "type": .string("Feature"),
                "properties": .object(["color": .string("#\(hex(route.color))")]),
                "geometry": .object(["type": .string("LineString"),
                                     "coordinates": .array(GeoLine.densify(line).map { .array($0.map(JSONValue.number)) })]),
            ])
        }
        guard !features.isEmpty else { return nil }
        return .object(["type": .string("FeatureCollection"), "features": .array(features)])
    }

    /// The drawn routes' stops shaped like the tiles' own: a dot in the line's colour and a labelled station each.
    static func stationSymbols(_ routes: [DrawnRoute], rows: (String) -> Int) -> [(Coordinates, StationSymbols.Props)] {
        routes.flatMap { route in
            let hex = hex(route.color)
            return route.stops.enumerated().flatMap { i, stop -> [(Coordinates, StationSymbols.Props)] in
                let terminus = i == 0 || i == route.stops.count - 1
                var ids: [String] = []
                for bullet in stop.bullets where !bullet.label.isEmpty && bullet.label.count <= maxBulletLabel {
                    let id = StationSymbols.bulletId(label: bullet.label, hex: Self.hex(bullet.color), shape: bullet.shape ?? "")
                    if !ids.contains(id) { ids.append(id) }
                }
                var station: StationSymbols.Props = ["ftype": "station", "name": stop.name, "nmarkers": 1, "rank": 0,
                                                     "imp": terminus ? 1 : 0, "nrows": rows(stop.name)]
                if !ids.isEmpty { station["brow"] = "row-" + ids.joined(separator: "|") }
                let marker: StationSymbols.Props = ["ftype": "marker", "icon": "dots-\(hex)@0", "bearing": 0, "nmarkers": 1]
                return [(stop.point, marker), (stop.point, station)]
            }
        }
    }

    /// `widthExpr`: the ribbons' width curve at class width `w`.
    static func widthExpr(_ w: JSONValue) -> JSONValue {
        let at = { (k: Double) in JSONValue.array([.string("*"), .number(k), w]) }
        return .array([.string("interpolate"), .array([.string("linear")]), .array([.string("zoom")]),
                       .number(10), at(1), .number(13), at(2), .number(15), at(3), .number(16), at(3.6)])
    }

    /// `routeLineLayer`: a line drawn outside the tiles, styled as an isolated ribbon of class width 1 and full opacity.
    static func layer(_ id: String, ghost: Bool, occluded: Double) -> [String: JSONValue] {
        [
            "id": .string(id), "type": .string("line"), "source": .string(source),
            "layout": .object(["line-cap": .string("round"), "line-join": .string("round")]),
            "paint": .object([
                "line-color": .array([.string("get"), .string("color")]),
                "line-width": widthExpr(.number(Isolation.width)),
                "line-opacity": .number(ghost ? occluded : 1),
            ]),
        ]
    }
}
