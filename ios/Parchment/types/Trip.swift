import Foundation
import ParchmentKit

// The client's trip shapes: web/src/types/directions.types.ts `TripsResponse` over server/src/types/unified-routing.types.ts
// `TripOption` and `TimelineSegment`. The planner's answer is read as `JSONValue` and mapped once (`TripResponse`); each
// segment keeps the server's own object in `raw`, so later phases read any field without changing the decoder.

/// The modes the planner takes (`SelectedMode`); `biking` is `cycling` everywhere client-side.
nonisolated enum SelectedMode {
    static let multi = "multi"
    static let walking = "walking"
    static let driving = "driving"
    static let biking = "biking"
    static let transit = "transit"

    /// Modes a user can select; anything else stored falls back to `multi`.
    static let selectable = [multi, walking, driving, biking, transit]
}

/// A stop: where it is and, when known, the place there.
nonisolated struct Waypoint: Codable, Sendable, Equatable {
    var point: Coordinates?
    var place: Place?
    /// The stop's own time (14d); the origin's is the trip's departure instead.
    var timeConstraint: WaypointTimeConstraint?

    init(point: Coordinates? = nil, place: Place? = nil, timeConstraint: WaypointTimeConstraint? = nil) {
        self.point = point
        self.place = place
        self.timeConstraint = timeConstraint
    }
}

nonisolated struct CurrencyAmount: Codable, Sendable, Equatable {
    var amount: Double
    var currency: String
}

/// One leg part, flattened from the planner's segment with its transit details lifted to the top (`mapSegment`).
nonisolated struct TimelineSegment: Codable, Sendable, Equatable, Identifiable {
    var id: String
    var legIndex: Int
    var mode: String
    var vehicleType: String
    var startTime: Date
    var endTime: Date
    /// Seconds.
    var duration: Double
    /// Metres.
    var distance: Double
    var waitSeconds: Double?
    var geometry: [Coordinates] = []
    var ownership: String = "personal"
    var sharedMobilityDetails: JSONValue?
    var lineName: String?
    var lineColor: String?
    var lineTextColor: String?
    /// Portolan's curated outline, set with the curated colour.
    var lineShape: String?
    var lineLongName: String?
    var headsign: String?
    var directionLabel: String?
    var routeType: String?
    var transitDetails: JSONValue?
    /// The waypoint the segment ends at, with the stop's place on a leg's last segment.
    var end: JSONValue?
    var raw: [String: JSONValue] = [:]

    var sharedVehicleType: String? { sharedMobilityDetails?["vehicleType"]?.stringValue }

    var isShared: Bool { sharedMobilityDetails != nil }
}

nonisolated struct TripOption: Codable, Sendable, Equatable, Identifiable {
    var id: String
    var mode: String
    var vehicleType: String
    var totalDuration: Double
    var totalDistance: Double
    var segments: [TimelineSegment]
    var startTime: Date
    var endTime: Date
    var isRecommended: Bool
    var rank: Int
    var cost: CurrencyAmount?
    var co2Emissions: Double?
    var departureProfile: JSONValue?
    var vehicleInHand: JSONValue?
}

/// A stop as the plan echoes it: `name` is what the timeline and markers label it.
nonisolated struct PlannedWaypoint: Codable, Sendable, Equatable, Identifiable {
    var id: String
    var coordinate: Coordinates
    var name: String
    var place: Place?
}

nonisolated struct TripsResponse: Codable, Sendable, Equatable {
    var trips: [TripOption]
    var waypoints: [PlannedWaypoint]
    var earliestStart: Date
    var latestEnd: Date
    var metadata: JSONValue?
}
