import Foundation

/// A stop's board as a widget or snippet lists it: one row per line and direction, soonest first, with its next runs.
public nonisolated enum BoardRows {
    public struct Row: Equatable, Sendable, Identifiable {
        public var id: String { "\(routeKey)|\(headsign)" }
        public var routeKey: String
        public var route: TransitDeparture.Route
        /// The line's bullet as the stop page letters it.
        public var bullet: LineBullet
        public var headsign: String
        /// When the next runs leave, soonest first.
        public var departures: [Date]
        public var realtime: Bool
        public var delay: Double?
    }

    /// Rows with a run still to come after `now`, soonest first, at most `limit`.
    public static func make(_ departures: [TransitDeparture], now: Date, unknownDirection: String, limit: Int, runs: Int = 2,
                            bullet: (TransitDeparture.Route) -> LineBullet) -> [Row] {
        let groups = TransitDepartures.group(departures, now: now, unknownDirection: unknownDirection)
        let rows = groups.flatMap { group in
            group.directions.compactMap { direction -> Row? in
                let upcoming = direction.departures.compactMap { board -> (Date, TransitDeparture)? in
                    guard let date = TransitDepartures.departureDate(board.departure, now: now), date > now else { return nil }
                    return (date, board.departure)
                }
                guard let first = upcoming.first else { return nil }
                return Row(routeKey: group.routeKey, route: group.route, bullet: bullet(group.route), headsign: direction.headsign, departures: upcoming.prefix(runs).map(\.0),
                           realtime: first.1.realTime == true, delay: first.1.delay)
            }
        }
        return Array(rows.stableSorted { $0.departures[0] < $1.departures[0] }.prefix(limit))
    }

    /// The board as of a later moment: runs gone by dropped, and rows left with none.
    public static func at(_ moment: Date, _ rows: [Row], limit: Int) -> [Row] {
        Array(rows.compactMap { row -> Row? in
            var row = row
            row.departures = row.departures.filter { $0 > moment }
            return row.departures.isEmpty ? nil : row
        }
        .stableSorted { $0.departures[0] < $1.departures[0] }
        .prefix(limit))
    }

    /// The moments the list changes: each run leaving, soonest first.
    public static func changes(_ rows: [Row]) -> [Date] {
        Array(Set(rows.flatMap(\.departures))).sorted()
    }
}
