import Foundation
import ParchmentKit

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
