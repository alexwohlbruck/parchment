import Foundation
import ParchmentKit

/// Port of `web/src/lib/offline/transit/stop-board.ts`: scheduled departures in the online board's shape.
nonisolated enum OfflineStopBoard {
    static let windowMinutes = 90
    static let limit = 40
    static let nearbyMetres = 150.0

    struct Query: Equatable, Sendable {
        var feedId: String?
        var stopId: String?
        var lat: Double?
        var lng: Double?
    }

    /// The stop a place names: by feed and stop id, or else the station nearest its point.
    static func findStop(_ tt: Timetable, _ query: Query) -> Int? {
        if let feedId = query.feedId, let stopId = query.stopId, !feedId.isEmpty, !stopId.isEmpty {
            guard let feed = tt.pkg.feeds.firstIndex(where: { $0.id == feedId }),
                  let index = tt.stops.firstIndex(where: { $0.feed == feed && $0.stopId == stopId })
            else { return nil }
            return tt.stops[index].parent ?? index
        }
        guard let lat = query.lat, let lng = query.lng else { return nil }
        var best: Int?
        var bestMetres = nearbyMetres
        for (i, s) in tt.stops.enumerated() where s.parent == nil {
            let metres = PlaceIndex.approxMeters(lng, lat, s.lng, s.lat)
            if metres < bestMetres {
                best = i
                bestMetres = metres
            }
        }
        return best
    }

    private static func format(_ epoch: Int, _ timeZone: String, _ pattern: String) -> String {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.calendar = Calendar(identifier: .gregorian)
        formatter.timeZone = TimeZone(identifier: timeZone) ?? .gmt
        formatter.dateFormat = pattern
        return formatter.string(from: Date(timeIntervalSince1970: TimeInterval(epoch)))
    }

    private static func hex(_ color: String?) -> JSONValue {
        guard let color, !color.isEmpty else { return .null }
        return .string(TravelMode.routeHex(color))
    }

    private static func route(_ r: TimetablePackage.Route) -> [String: JSONValue] {
        ["id": .string(r.routeId), "shortName": r.shortName.isEmpty ? .null : .string(r.shortName),
         "longName": r.longName.isEmpty ? .null : .string(r.longName), "color": hex(r.color), "textColor": hex(r.textColor),
         "type": .number(Double(r.type))]
    }

    /// Scheduled departures from a stop over the next 90 minutes.
    static func board(_ tt: Timetable, stop: Int, after: Int) -> TransitStopInfo? {
        let until = after + windowMinutes * 60
        let all = tt.departures(from: stop, after: after, limit: limit + 1)
        let shown = Array(all.filter { $0.departure <= until }.prefix(limit))
        let s = tt.stops[stop]
        let feed = tt.pkg.feeds[s.feed]
        let departures: [JSONValue] = shown.map { d in
            let pattern = tt.pkg.patterns[d.pattern]
            let route = tt.routes[pattern.route]
            let clock = format(d.departure, feed.timezone, "HH:mm:ss")
            var row: [String: JSONValue] = [
                "departureTime": .string(clock),
                "departureAt": .string(ISODate.format(Date(timeIntervalSince1970: TimeInterval(d.departure)))),
                "scheduledDepartureTime": .string(clock),
                "serviceDate": .string(format(d.run.base + 12 * 3600, feed.timezone, "yyyy-MM-dd")),
                "timezone": .string(feed.timezone),
                "realTime": .bool(false),
                "headsign": .string(pattern.headsign),
                "trip": .object(["id": .string(tt.pkg.trips[d.run.trip].tripId), "routeId": .string(route.routeId),
                                 "headsign": .string(pattern.headsign),
                                 "directionId": pattern.directionId.map { .number(Double($0)) } ?? .null]),
                "route": .object(Self.route(route)),
            ]
            if let agency = route.agency { row["agency"] = .object(["id": .string(feed.id), "name": .string(agency)]) }
            return .object(row)
        }
        var routes: [Int: TimetablePackage.Route] = [:]
        var order: [Int] = []
        for p in ([stop] + tt.children[stop]).flatMap({ tt.stopPatterns[$0] }) {
            let r = tt.pkg.patterns[p.pattern].route
            if routes[r] == nil { order.append(r) }
            routes[r] = tt.routes[r]
        }
        let info: JSONValue = .object([
            "stopId": .string(s.stopId), "feedId": .string(feed.id), "lat": .number(s.lat), "lng": .number(s.lng),
            "name": .string(s.name), "timezone": .string(feed.timezone), "departures": .array(departures),
            "windowMinutes": .number(Double(windowMinutes)), "hasMore": .bool(all.count > shown.count),
            "routes": .array(order.map { r in
                var row = route(tt.routes[r])
                row["via"] = .string("station")
                return .object(row)
            }),
        ])
        return try? JSONDecoder().decode(TransitStopInfo.self, from: JSONEncoder().encode(info))
    }
}
