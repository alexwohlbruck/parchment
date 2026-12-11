import Foundation

/// `TransitDeparture` (`place-transit.types.ts`): one run at a stop.
public nonisolated struct TransitDeparture: Codable, Sendable, Equatable {
    public nonisolated struct Route: Codable, Sendable, Equatable {
        public var id: String
        public var shortName: String?
        public var longName: String?
        public var color: String?
        public var textColor: String?
        /// GTFS route type.
        public var type: Int?

        public init(id: String, shortName: String? = nil, longName: String? = nil, color: String? = nil, textColor: String? = nil, type: Int? = nil) {
            self.id = id
            self.shortName = shortName
            self.longName = longName
            self.color = color
            self.textColor = textColor
            self.type = type
        }
    }

    public nonisolated struct Trip: Codable, Sendable, Equatable {
        public var id: String?
        public var headsign: String?

        public init(id: String? = nil, headsign: String? = nil) {
            self.id = id
            self.headsign = headsign
        }
    }

    public nonisolated struct Agency: Codable, Sendable, Equatable {
        public var id: String?
        public var name: String?
        public var url: String?

        public init(id: String? = nil, name: String? = nil, url: String? = nil) {
            self.id = id
            self.name = name
            self.url = url
        }
    }

    public var arrivalTime: String?
    public var departureTime: String?
    public var arrivalAt: String?
    public var departureAt: String?
    /// The stop's local service date, YYYY-MM-DD.
    public var serviceDate: String?
    /// The stop's IANA zone.
    public var timezone: String?
    /// Seconds, late positive.
    public var delay: Double?
    public var realTime: Bool?
    public var cancelled: Bool?
    public var headsign: String?
    public var direction: String?
    public var directionLabel: String?
    public var trip: Trip?
    public var route: Route
    public var agency: Agency?

    public init(route: Route, departureAt: String? = nil, serviceDate: String? = nil, timezone: String? = nil, delay: Double? = nil,
         realTime: Bool? = nil, headsign: String? = nil, directionLabel: String? = nil, agency: Agency? = nil) {
        self.route = route
        self.departureAt = departureAt
        self.serviceDate = serviceDate
        self.timezone = timezone
        self.delay = delay
        self.realTime = realTime
        self.headsign = headsign
        self.directionLabel = directionLabel
        self.agency = agency
    }
}

/// A station reachable on foot, with its own board.
public nonisolated struct TransitTransferStation: Codable, Sendable, Equatable {
    public var name: String
    public var feedId: String?
    public var stopId: String?
    public var lat: Double?
    public var lng: Double?
    public var feedOnestopId: String?
    public var departures: [TransitDeparture]

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        name = try c.decode(String.self, forKey: .name)
        feedId = c.lenient(String.self, .feedId)
        stopId = c.lenient(String.self, .stopId)
        lat = c.lenient(Double.self, .lat)
        lng = c.lenient(Double.self, .lng)
        feedOnestopId = c.lenient(String.self, .feedOnestopId)
        departures = c.lenientArray(TransitDeparture.self, .departures)
    }
}

/// `TransitStopInfo`: a stop's board, its lines and its connections, from `/places/widgets/transit`.
public nonisolated struct TransitStopInfo: Codable, Sendable, Equatable {
    public nonisolated struct StationRoute: Codable, Sendable, Equatable {
        public enum Via: String, Codable, Sendable { case station, transfer, nearby }

        public var id: String
        public var shortName: String?
        public var longName: String?
        public var color: String?
        public var textColor: String?
        public var type: Int?
        public var via: Via?
        /// Metres, for `nearby` lines.
        public var distanceM: Double?

        public init(id: String, shortName: String? = nil, longName: String? = nil, color: String? = nil, textColor: String? = nil, type: Int? = nil, via: Via? = nil, distanceM: Double? = nil) {
            self.id = id
            self.shortName = shortName
            self.longName = longName
            self.color = color
            self.textColor = textColor
            self.type = type
            self.via = via
            self.distanceM = distanceM
        }
    }

    public var onestopId: String?
    public var stopId: String?
    public var parentStation: String?
    public var feedId: String?
    public var lat: Double?
    public var lng: Double?
    public var name: String?
    public var code: String?
    public var timezone: String?
    public var departures: [TransitDeparture] = []
    public var transferStations: [TransitTransferStation] = []
    public var windowMinutes: Double?
    public var hasMore: Bool = false
    public var routes: [StationRoute] = []

    public var point: Coordinates? { lat.flatMap { lat in lng.map { Coordinates(lat: lat, lng: $0) } } }

    public init(stopId: String? = nil, feedId: String? = nil, departures: [TransitDeparture] = [], routes: [StationRoute] = []) {
        self.stopId = stopId
        self.feedId = feedId
        self.departures = departures
        self.routes = routes
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        onestopId = c.lenient(String.self, .onestopId)
        stopId = c.lenient(String.self, .stopId)
        parentStation = c.lenient(String.self, .parentStation)
        feedId = c.lenient(String.self, .feedId)
        lat = c.lenient(Double.self, .lat)
        lng = c.lenient(Double.self, .lng)
        name = c.lenient(String.self, .name)
        code = c.lenient(String.self, .code)
        timezone = c.lenient(String.self, .timezone)
        departures = c.lenientArray(TransitDeparture.self, .departures)
        transferStations = c.lenientArray(TransitTransferStation.self, .transferStations)
        windowMinutes = c.lenient(Double.self, .windowMinutes)
        hasMore = c.lenient(Bool.self, .hasMore) ?? false
        routes = c.lenientArray(StationRoute.self, .routes)
    }
}
