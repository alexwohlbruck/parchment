import Foundation
import ParchmentKit

/// `TransitVehiclePosition`: a live vehicle as `GET /transit/route-vehicles` sends it.
nonisolated struct TransitVehiclePosition: Decodable, Equatable, Sendable {
    nonisolated struct Point: Decodable, Equatable, Sendable {
        var lat: Double
        var lng: Double
    }

    var vehicleId: String
    var tripId: String?
    var routeId: String?
    var feedId: String
    var position: Point
    var bearing: Double?
    var speed: Double?
    var timestamp: String
    var routeColor: String?
    var routeTextColor: String?
    var routeShortName: String?
    var routeType: Int?
    var nextStopId: String?
    var nextStopArrival: String?
    var previousPosition: Point?
    var previousTimestamp: String?

    var point: Coordinates { Coordinates(lat: position.lat, lng: position.lng) }

    init(vehicleId: String, tripId: String? = nil, routeId: String? = nil, feedId: String, position: Point, bearing: Double? = nil,
         speed: Double? = nil, timestamp: String, routeColor: String? = nil, routeTextColor: String? = nil, routeShortName: String? = nil,
         routeType: Int? = nil, nextStopId: String? = nil, nextStopArrival: String? = nil, previousPosition: Point? = nil,
         previousTimestamp: String? = nil) {
        self.vehicleId = vehicleId
        self.tripId = tripId
        self.routeId = routeId
        self.feedId = feedId
        self.position = position
        self.bearing = bearing
        self.speed = speed
        self.timestamp = timestamp
        self.routeColor = routeColor
        self.routeTextColor = routeTextColor
        self.routeShortName = routeShortName
        self.routeType = routeType
        self.nextStopId = nextStopId
        self.nextStopArrival = nextStopArrival
        self.previousPosition = previousPosition
        self.previousTimestamp = previousTimestamp
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.init(vehicleId: try c.decode(String.self, forKey: .vehicleId), tripId: c.lenient(String.self, .tripId),
                  routeId: c.lenient(String.self, .routeId), feedId: try c.decode(String.self, forKey: .feedId),
                  position: try c.decode(Point.self, forKey: .position), bearing: c.lenient(Double.self, .bearing),
                  speed: c.lenient(Double.self, .speed), timestamp: try c.decode(String.self, forKey: .timestamp),
                  routeColor: c.lenient(String.self, .routeColor), routeTextColor: c.lenient(String.self, .routeTextColor),
                  routeShortName: c.lenient(String.self, .routeShortName), routeType: c.lenient(Int.self, .routeType),
                  nextStopId: c.lenient(String.self, .nextStopId), nextStopArrival: c.lenient(String.self, .nextStopArrival),
                  previousPosition: c.lenient(Point.self, .previousPosition), previousTimestamp: c.lenient(String.self, .previousTimestamp))
    }

    private enum CodingKeys: String, CodingKey {
        case vehicleId, tripId, routeId, feedId, position, bearing, speed, timestamp, routeColor, routeTextColor, routeShortName
        case routeType, nextStopId, nextStopArrival, previousPosition, previousTimestamp
    }
    var timestampMs: Double? { ISODate.parse(timestamp).map { $0.timeIntervalSince1970 * 1000 } }
}
