/// `RouteDetail` (`transit.types.ts`): a line as `/transit/route-detail` describes it. The line page (15c) adds its
/// stops and shape.
nonisolated struct TransitRouteDetail: Decodable, Equatable, Sendable {
    var feedId: String
    var routeId: String
    var routeShortName: String?
    var routeLongName: String?
    var routeColor: String?
    var routeTextColor: String?
    var routeType: Int?
    var agencyName: String?
}

/// `TransitDeparture` (`place-transit.types.ts`): one run at a stop.
nonisolated struct TransitDeparture: Codable, Sendable, Equatable {
    nonisolated struct Route: Codable, Sendable, Equatable {
        var id: String
        var shortName: String?
        var longName: String?
        var color: String?
        var textColor: String?
        /// GTFS route type.
        var type: Int?
    }

    nonisolated struct Trip: Codable, Sendable, Equatable {
        var id: String?
        var headsign: String?
    }

    nonisolated struct Agency: Codable, Sendable, Equatable {
        var id: String?
        var name: String?
        var url: String?
    }

    var arrivalTime: String?
    var departureTime: String?
    var arrivalAt: String?
    var departureAt: String?
    /// The stop's local service date, YYYY-MM-DD.
    var serviceDate: String?
    /// The stop's IANA zone.
    var timezone: String?
    /// Seconds, late positive.
    var delay: Double?
    var realTime: Bool?
    var headsign: String?
    var direction: String?
    var directionLabel: String?
    var trip: Trip?
    var route: Route
    var agency: Agency?

    init(route: Route, departureAt: String? = nil, serviceDate: String? = nil, timezone: String? = nil, delay: Double? = nil,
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
nonisolated struct TransitTransferStation: Codable, Sendable, Equatable {
    var name: String
    var feedId: String?
    var stopId: String?
    var lat: Double?
    var lng: Double?
    var feedOnestopId: String?
    var departures: [TransitDeparture]

    init(from decoder: Decoder) throws {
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
nonisolated struct TransitStopInfo: Codable, Sendable, Equatable {
    nonisolated struct StationRoute: Codable, Sendable, Equatable {
        enum Via: String, Codable, Sendable { case station, transfer, nearby }

        var id: String
        var shortName: String?
        var longName: String?
        var color: String?
        var textColor: String?
        var type: Int?
        var via: Via?
        /// Metres, for `nearby` lines.
        var distanceM: Double?
    }

    var onestopId: String?
    var stopId: String?
    var parentStation: String?
    var feedId: String?
    var lat: Double?
    var lng: Double?
    var name: String?
    var code: String?
    var timezone: String?
    var departures: [TransitDeparture] = []
    var transferStations: [TransitTransferStation] = []
    var windowMinutes: Double?
    var hasMore: Bool = false
    var routes: [StationRoute] = []

    var point: Coordinates? { lat.flatMap { lat in lng.map { Coordinates(lat: lat, lng: $0) } } }

    init(stopId: String? = nil, feedId: String? = nil, departures: [TransitDeparture] = [], routes: [StationRoute] = []) {
        self.stopId = stopId
        self.feedId = feedId
        self.departures = departures
        self.routes = routes
    }

    init(from decoder: Decoder) throws {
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

/// `ServiceAlert` (`transit.types.ts`): an agency's GTFS-RT alert.
nonisolated struct ServiceAlert: Codable, Sendable, Equatable, Identifiable {
    nonisolated struct ActivePeriod: Codable, Sendable, Equatable {
        var start: String?
        var end: String?
    }

    nonisolated struct InformedEntity: Codable, Sendable, Equatable {
        var routeId: String?
        var tripId: String?
        var stopId: String?
    }

    var id: String
    var feedId: String?
    var cause: String?
    var effect: String
    var severity: String
    var header: String
    var description: String?
    var url: String?
    var category: String?
    var planned: Bool?
    var postedAt: String?
    var updatedAt: String?
    var activePeriods: [ActivePeriod]
    var informedEntities: [InformedEntity]

    init(id: String, effect: String = "UNKNOWN_EFFECT", severity: String = "UNKNOWN_SEVERITY", header: String = "",
         description: String? = nil, url: String? = nil, postedAt: String? = nil, activePeriods: [ActivePeriod] = [],
         informedEntities: [InformedEntity] = []) {
        self.id = id
        self.effect = effect
        self.severity = severity
        self.header = header
        self.description = description
        self.url = url
        self.postedAt = postedAt
        self.activePeriods = activePeriods
        self.informedEntities = informedEntities
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        feedId = c.lenient(String.self, .feedId)
        cause = c.lenient(String.self, .cause)
        effect = c.lenient(String.self, .effect) ?? "UNKNOWN_EFFECT"
        severity = c.lenient(String.self, .severity) ?? "UNKNOWN_SEVERITY"
        header = c.lenient(String.self, .header) ?? ""
        description = c.lenient(String.self, .description)
        url = c.lenient(String.self, .url)
        category = c.lenient(String.self, .category)
        planned = c.lenient(Bool.self, .planned)
        postedAt = c.lenient(String.self, .postedAt)
        updatedAt = c.lenient(String.self, .updatedAt)
        activePeriods = c.lenientArray(ActivePeriod.self, .activePeriods)
        informedEntities = c.lenientArray(InformedEntity.self, .informedEntities)
    }
}
