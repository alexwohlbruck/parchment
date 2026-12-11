import Foundation

/// One stop's board from `GET /transit/departures` near a point.
public nonisolated struct NearbyBoard: Decodable, Sendable {
    public struct Stop: Decodable, Sendable {
        public var stopId: String?
        public var feedId: String?
        public var name: String
        public var lat: Double
        public var lng: Double
        /// Metres from the point asked about.
        public var distance: Double?

        public init(stopId: String? = nil, feedId: String? = nil, name: String, lat: Double, lng: Double, distance: Double? = nil) {
            self.stopId = stopId
            self.feedId = feedId
            self.name = name
            self.lat = lat
            self.lng = lng
            self.distance = distance
        }
    }

    public var stop: Stop
    public var departures: [TransitDeparture]

    public init(stop: Stop, departures: [TransitDeparture]) {
        self.stop = stop
        self.departures = departures
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        stop = try c.decode(Stop.self, forKey: .stop)
        departures = c.lenientArray(TransitDeparture.self, .departures)
    }

    private enum CodingKeys: String, CodingKey { case stop, departures }
}

/// A station near the user, its lines grouped by direction with their next runs.
public nonisolated struct NearbyStation: Codable, Hashable, Sendable, Identifiable {
    public struct Line: Codable, Hashable, Sendable, Identifiable {
        public var id: String { "\(routeKey)|\(headsign)" }
        public var routeKey: String
        public var routeId: String
        public var bullet: LineBullet
        public var headsign: String
        /// The next runs, soonest first.
        public var departures: [Date]
        public var realtime: Bool
        /// An alert about the line is in effect.
        public var alert: Bool = false

        public init(routeKey: String, routeId: String, bullet: LineBullet, headsign: String, departures: [Date], realtime: Bool, alert: Bool = false) {
            self.routeKey = routeKey
            self.routeId = routeId
            self.bullet = bullet
            self.headsign = headsign
            self.departures = departures
            self.realtime = realtime
            self.alert = alert
        }
    }

    public var id: String { name }
    public var name: String
    public var coordinates: Coordinates
    public var feedId: String?
    public var distance: Double
    public var lines: [Line]

    public init(name: String, coordinates: Coordinates, feedId: String? = nil, distance: Double, lines: [Line]) {
        self.name = name
        self.coordinates = coordinates
        self.feedId = feedId
        self.distance = distance
        self.lines = lines
    }

    /// The station's own page.
    public var path: String {
        let name = self.name.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed.subtracting(["/"])) ?? self.name
        return "/place/location/\(name)/\(coordinates.lat)/\(coordinates.lng)"
    }
}

/// What Nearby departures shows: the one or two nearest stations, one row per line and direction, soonest first.
public nonisolated enum NearbyDepartures {
    /// A fix older than this, or one without a station in reach, gives way to the saved stops.
    public static let staleFix: TimeInterval = 30 * 60

    /// Stations from boards near `here`: platforms of one station merge by name, nearest first.
    public static func stations(_ boards: [NearbyBoard], here: Coordinates, now: Date, unknownDirection: String, maxStations: Int = 2,
                                runs: Int = 3, bullet: (TransitDeparture.Route, Coordinates) -> LineBullet) -> [NearbyStation] {
        var order: [String] = []
        var grouped: [String: [NearbyBoard]] = [:]
        for board in boards {
            let key = fold(board.stop.name)
            if grouped[key] == nil { order.append(key) }
            grouped[key, default: []].append(board)
        }
        let stations = order.compactMap { key -> NearbyStation? in
            let boards = grouped[key]!
            let first = boards[0].stop
            let point = Coordinates(lat: first.lat, lng: first.lng)
            let distance = boards.map { $0.stop.distance ?? Coordinates(lat: $0.stop.lat, lng: $0.stop.lng).meters(to: here) }.min() ?? 0
            let departures = boards.flatMap(\.departures).filter { $0.cancelled != true }
            let groups = TransitDepartures.group(departures, now: now, unknownDirection: unknownDirection)
            let lines = groups.flatMap { group in
                group.directions.compactMap { direction -> NearbyStation.Line? in
                    let upcoming = direction.departures.compactMap { board -> (Date, TransitDeparture)? in
                        guard let date = TransitDepartures.departureDate(board.departure, now: now), date > now else { return nil }
                        return (date, board.departure)
                    }
                    guard let next = upcoming.first else { return nil }
                    return NearbyStation.Line(routeKey: group.routeKey, routeId: group.route.id, bullet: bullet(group.route, point),
                                              headsign: direction.headsign, departures: upcoming.prefix(runs).map(\.0), realtime: next.1.realTime == true)
                }
            }
            guard !lines.isEmpty else { return nil }
            return NearbyStation(name: first.name, coordinates: point, feedId: first.feedId, distance: distance,
                                 lines: lines.stableSorted(by: { $0.departures[0] < $1.departures[0] }))
        }
        return Array(stations.stableSorted(by: { $0.distance < $1.distance }).prefix(maxStations))
    }

    /// Lines with an alert in effect marked, by route id.
    public static func marking(_ stations: [NearbyStation], alerts: [ServiceAlert], now: Date) -> [NearbyStation] {
        let live = alerts.filter { TransitAlerts.isInEffect($0, now: now) }
        return stations.map { station in
            var station = station
            station.lines = station.lines.map { line in
                var line = line
                line.alert = !TransitAlerts.alerts(live, routeId: line.routeId).isEmpty
                return line
            }
            return station
        }
    }

    /// The stations as of a later moment: runs gone by dropped, lines left with none dropped, re-sorted.
    public static func at(_ moment: Date, _ stations: [NearbyStation]) -> [NearbyStation] {
        stations.map { station in
            var station = station
            station.lines = station.lines.compactMap { line in
                var line = line
                line.departures = line.departures.filter { $0 > moment }
                return line.departures.isEmpty ? nil : line
            }
            .stableSorted(by: { $0.departures[0] < $1.departures[0] })
            return station
        }
    }

    /// The next run as the stop page counts it ("4 min"), and the ones after with the unit said once ("12, 19 min").
    public static func times(_ departures: [Date], now: Date) -> (next: String, later: String?) {
        let minutes = departures.map { Int($0.timeIntervalSince(now) / 60) }
        let label = { (i: Int) in
            TransitDepartures.countdown(minutes: minutes[i]) ?? departures[i].formatted(date: .omitted, time: .shortened)
        }
        guard !departures.isEmpty else { return ("", nil) }
        let rest = Array(minutes.indices.dropFirst())
        guard let last = rest.last else { return (label(0), nil) }
        let bare = rest.dropLast().allSatisfy { (1..<60).contains(minutes[$0]) } && (1..<60).contains(minutes[last])
        let later = bare ? (rest.dropLast().map { String(minutes[$0]) } + [label(last)]).joined(separator: ", ") : rest.map(label).joined(separator: ", ")
        return (label(0), later)
    }

    /// The name a station's platforms share: case, accents and punctuation aside.
    static func fold(_ name: String) -> String {
        name.folding(options: [.caseInsensitive, .diacriticInsensitive], locale: nil).filter { $0.isLetter || $0.isNumber }
    }
}
