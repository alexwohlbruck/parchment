import Foundation

// The web's lib/directions/arrival-points.ts with the server's offersArrivalPointsIn
// (server/src/lib/place/arrival-points.ts): precise places to arrive at inside a big one.

nonisolated struct ArrivalTarget: Equatable, Sendable {
    var id: String?
    var lat: Double
    var lng: Double
}

nonisolated enum ArrivalPoints {
    /// Rows before the rest fold behind "N more".
    static let shownBeforeMore = 6
    /// Only the top few big places in suggestions get their points listed.
    static let maxParents = 2

    private enum Source { case categories(walking: [String], driving: [String]), children }

    private static let rules: [(presets: [String], source: Source)] = [
        (["aeroway/aerodrome"], .categories(walking: ["aeroway/terminal"], driving: ["amenity/parking"])),
        ([
            "amenity/university", "amenity/college", "education/university", "education/college", "amenity/hospital",
            "leisure/stadium", "shop/mall", "tourism/theme_park", "tourism/zoo",
        ], .children),
    ]

    private static func source(_ presetId: String?) -> Source? {
        guard let presetId else { return nil }
        return rules.first { $0.presets.contains { presetId.hasPrefix($0) } }?.source
    }

    /// Whether a place has precise destinations worth listing in this mode.
    static func offered(presetId: String?, mode: String?) -> Bool {
        switch source(presetId) {
        case .children: true
        case .categories(let walking, let driving): !(walking + (["driving", "multi"].contains(mode ?? "") ? driving : [])).isEmpty
        case nil: false
        }
    }

    /// What to ask about a stop: its OSM id when it has one, and always its point to 5 decimals.
    static func target(_ waypoint: Waypoint?) -> ArrivalTarget? {
        guard let waypoint, let point = waypoint.point, waypoint.place?.id != SearchResults.currentLocationId else { return nil }
        let id = waypoint.place?.id
        let round = { (value: Double) in (value * 100_000).rounded() / 100_000 }
        return ArrivalTarget(id: id?.hasPrefix("osm/") == true ? id : nil, lat: round(point.lat), lng: round(point.lng))
    }

    /// The points to list and how many fold away; folding a single row saves nothing.
    static func visible<T>(_ points: [T], expanded: Bool) -> (shown: [T], hidden: Int) {
        if expanded || points.count <= shownBeforeMore + 1 { return (points, 0) }
        return (Array(points.prefix(shownBeforeMore)), points.count - shownBeforeMore)
    }
}
