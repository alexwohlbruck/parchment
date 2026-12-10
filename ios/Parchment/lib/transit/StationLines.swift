import ParchmentKit

/// `station-lines.ts`: a station's lines as its header and transfers list draw them.
nonisolated enum StationLines {
    typealias Route = TransitStopInfo.StationRoute

    struct Line: Equatable, Sendable {
        var route: Route
        /// False when the board was read and shows no run of this line.
        var inService: Bool
    }

    private static func bullet(_ r: Route) -> TransitBullets.Route {
        TransitBullets.Route(label: r.shortName?.nilIfEmpty ?? r.longName ?? "", color: r.color, id: r.id)
    }

    /// The station's own lines (`via` station, or none from an older server) in bullet order. Service is judged only
    /// when the board had any run at all.
    static func own(_ routes: [Route], running: Set<String>) -> [Line] {
        let own = routes.filter { $0.via == nil || $0.via == .station }
        return TransitBullets.order(own, read: bullet).map { Line(route: $0, inService: running.isEmpty || running.contains($0.id)) }
    }

    /// Transfer lines in bullet order, then nearby ones by distance, each group keeping bullet order within itself.
    static func transfers(_ routes: [Route]) -> [Route] {
        let published = routes.filter { $0.via == .transfer }
        let walked = routes.filter { $0.via == .nearby }.enumerated()
            .sorted { ($0.element.distanceM ?? .infinity, $0.offset) < ($1.element.distanceM ?? .infinity, $1.offset) }.map(\.element)
        return TransitBullets.order(published, read: bullet) + TransitBullets.order(walked, read: bullet)
    }

    /// Lines with a run on the board, less the ones an in-effect alert says skip this stop.
    static func served(_ departures: [TransitDeparture], alerts: [ServiceAlert], stopIds: [String?]) -> Set<String> {
        let running = Set(departures.map(\.route.id))
        let skips = TransitAlerts.stopSkips(alerts)
        let skipped = stopIds.compactMap { $0 }.reduce(into: Set<String>()) { $0.formUnion(skips[$1] ?? []) }
        return running.subtracting(skipped)
    }
}
