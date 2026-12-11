import ParchmentKit

/// `RouteDetail` (`transit.types.ts`): a line as `/transit/route-detail` describes it, with its stops in route order and
/// its shape as `[lng, lat]` pairs.
nonisolated struct TransitRouteDetail: Decodable, Equatable, Sendable {
    /// `RouteDetailStop`. `parentStation` is what GTFS-RT alerts name.
    nonisolated struct Stop: Decodable, Equatable, Sendable {
        var stopId: String
        var stopName: String
        var parentStation: String?
        var lat: Double
        var lng: Double
        var distanceAlongRoute: Double = 0
        var routes: [TransferRoute] = []

        var point: Coordinates { Coordinates(lat: lat, lng: lng) }
    }

    /// `StopTransferRoute`: another line at a stop, calling there (`station`) or reached inside the paid area (`transfer`).
    nonisolated struct TransferRoute: Decodable, Equatable, Sendable {
        var routeId: String
        var routeShortName: String?
        var routeLongName: String?
        var routeType: Int?
        var routeColor: String?
        var routeTextColor: String?
        var via: String?
    }

    var feedId: String
    var routeId: String
    var routeShortName: String?
    var routeLongName: String?
    var routeColor: String?
    var routeTextColor: String?
    var routeType: Int?
    var agencyName: String?
    var stops: [Stop] = []
    var coordinates: [[Double]]?
    var relatedRouteIds: [String] = []
}

extension TransitRouteDetail {
    nonisolated init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        feedId = try c.decode(String.self, forKey: .feedId)
        routeId = try c.decode(String.self, forKey: .routeId)
        routeShortName = c.lenient(String.self, .routeShortName)
        routeLongName = c.lenient(String.self, .routeLongName)
        routeColor = c.lenient(String.self, .routeColor)
        routeTextColor = c.lenient(String.self, .routeTextColor)
        routeType = c.lenient(Int.self, .routeType)
        agencyName = c.lenient(String.self, .agencyName)
        stops = c.lenientArray(Stop.self, .stops)
        coordinates = c.lenient([[Double]].self, .coordinates)
        relatedRouteIds = c.lenient([String].self, .relatedRouteIds) ?? []
    }

    private enum CodingKeys: String, CodingKey {
        case feedId, routeId, routeShortName, routeLongName, routeColor, routeTextColor, routeType, agencyName, stops, coordinates
        case relatedRouteIds
    }
}

extension TransitRouteDetail.Stop {
    nonisolated init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        stopId = try c.decode(String.self, forKey: .stopId)
        stopName = c.lenient(String.self, .stopName) ?? ""
        parentStation = c.lenient(String.self, .parentStation)
        lat = try c.decode(Double.self, forKey: .lat)
        lng = try c.decode(Double.self, forKey: .lng)
        distanceAlongRoute = c.lenient(Double.self, .distanceAlongRoute) ?? 0
        routes = c.lenientArray(TransitRouteDetail.TransferRoute.self, .routes)
    }

    private enum CodingKeys: String, CodingKey {
        case stopId, stopName, parentStation, lat, lng, distanceAlongRoute, routes
    }
}

/// One call of a run, from `/transit/trip-stops`. `parentStation` is set when the run predicts against a platform.
nonisolated struct TripStopTime: Decodable, Equatable, Sendable {
    var stopId: String
    var parentStation: String?
    var arrivalTime: String?
    var departureTime: String?
}

/// `/transit/service-at-stops`: the lines each answering stop's board names. A stop missing is unknown.
nonisolated struct ServiceAtStops: Decodable, Equatable, Sendable {
    var running: [String: [String]] = [:]
    var feedOnestopId: String?

    init(running: [String: [String]] = [:], feedOnestopId: String? = nil) {
        self.running = running
        self.feedOnestopId = feedOnestopId
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        running = c.lenient([String: [String]].self, .running) ?? [:]
        feedOnestopId = c.lenient(String.self, .feedOnestopId)
    }

    private enum CodingKeys: String, CodingKey { case running, feedOnestopId }
}
