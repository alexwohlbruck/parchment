import Foundation
import ParchmentKit

// The web's `lib/guidance/free-roam.ts`: free roam has no route, so it follows the path ahead instead, a short plan
// straight on from the traveller, replanned when they leave it or near its end.

nonisolated enum FreeMode: String, CaseIterable, Equatable, Sendable {
    case driving, cycling, walking

    var vehicleType: String {
        switch self {
        case .driving: "car"
        case .cycling: "bicycle"
        case .walking: "foot"
        }
    }

    /// How far ahead the path is planned, and how close to its end it is replanned, in metres.
    var horizon: (ahead: Double, refresh: Double) {
        switch self {
        case .driving: (3000, 1000)
        case .cycling: (1200, 400)
        case .walking: (500, 150)
        }
    }
}

nonisolated enum FreeRoam {
    /// Below this the puck is idling and its jitter isn't distance travelled.
    private static let odometerMinSpeed = 0.5

    static func freeMode(for mode: String) -> FreeMode? {
        FreeMode(rawValue: TravelMode.canonical(mode))
    }

    static func horizonTarget(_ position: Coordinates, heading: Double, mode: FreeMode) -> Coordinates {
        Geodesy.offset(position, meters: mode.horizon.ahead, headingDeg: heading)
    }

    /// The path ahead is a guess: its turns are not instructions, so nothing frames or announces them.
    static func horizonSegment(_ segment: NavSegmentInput, mode: FreeMode) -> NavSegmentInput {
        var ahead = segment
        ahead.mode = mode.rawValue
        ahead.instructions = segment.instructions.map { instruction in
            var straight = instruction
            straight.modifier = "straight"
            return straight
        }
        return ahead
    }

    /// Off any road there is nothing to plan along; the traveller is assumed to carry straight on.
    static func straightSegment(_ position: Coordinates, heading: Double, mode: FreeMode) -> NavSegmentInput {
        NavSegmentInput(mode: mode.rawValue, geometry: [position, horizonTarget(position, heading: heading, mode: mode)])
    }

    static func needsHorizon(_ horizon: NavRoute?, puck: PuckState?, mode: FreeMode) -> Bool {
        guard let horizon, let puck, horizon.segments.first?.mode == mode.rawValue else { return true }
        return !puck.snapped || horizon.length - puck.s < mode.horizon.refresh
    }

    /// Progress without a destination: only what the road under the puck says.
    static func roamProgress(_ horizon: NavRoute, puck: PuckState) -> ProgressSummary {
        ProgressSummary(
            remainingSeconds: 0,
            remainingMeters: 0,
            stepIndex: puck.stepIndex,
            next: nil,
            then: nil,
            distanceToNext: nil,
            speedLimitKmh: puck.snapped ? horizon.edge(at: puck.s)?.speedLimit : nil
        )
    }

    /// A server segment (a reroute's) as a timeline segment of `mode`, ending at `end`.
    static func segment(_ fresh: [String: JSONValue], mode: FreeMode, end: JSONValue? = nil, now: Date = .now) -> TimelineSegment {
        let base = TimelineSegment(id: UUID().uuidString, legIndex: 0, mode: mode.rawValue, vehicleType: mode.vehicleType, startTime: now,
                                   endTime: now, duration: 0, distance: 0, end: end, raw: end.map { ["end": $0] } ?? [:])
        var merged = Reroute.merge(base, fresh)
        merged.mode = mode.rawValue
        merged.endTime = now.addingTimeInterval(merged.duration)
        return merged
    }

    /// A one-leg trip around `segments`, for guiding to a place picked while roaming.
    static func trip(_ segments: [TimelineSegment], mode: FreeMode, now: Date = .now) -> TripOption {
        TripOption(id: "free-" + UUID().uuidString, mode: mode.rawValue, vehicleType: mode.vehicleType,
                   totalDuration: segments.reduce(0) { $0 + $1.duration }, totalDistance: segments.reduce(0) { $0 + $1.distance },
                   segments: segments, startTime: now, endTime: segments.last?.endTime ?? now, isRecommended: false, rank: 1)
    }

    /// Metres to add to the trip odometer for a move from `last` to the puck.
    static func odometerAdvance(from last: Coordinates?, position: Coordinates, speed: Double) -> Double {
        guard let last, speed > odometerMinSpeed else { return 0 }
        return Geodesy.distanceMeters(last, position)
    }
}

/// Raises each hazard ahead once, though the path it lies on is replanned under it.
nonisolated struct HazardWatch: Sendable {
    private var raised = Set<String>()

    mutating func update(_ horizon: NavRoute, puck: PuckState) -> (hazard: NavHazard, distance: Double)? {
        guard puck.snapped, let ahead = Hazards.upcomingHazard(horizon, s: puck.s, speed: puck.speed) else { return nil }
        guard raised.insert(Self.key(ahead.hazard)).inserted else { return nil }
        return ahead
    }

    private static func key(_ hazard: NavHazard) -> String {
        let at = hazard.coordinate.map { String(format: "%.4f,%.4f", $0.lat, $0.lng) } ?? String(hazard.startDistance)
        return "\(hazard.kind):\(at)"
    }
}
