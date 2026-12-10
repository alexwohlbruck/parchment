import Foundation
import ParchmentKit

// The web's lib/directions/trip-timeline.ts and trip-stops.ts: a trip as the rows of its timeline, and the stops the
// plan makes on the traveller's behalf (the rack it parks the bike at, the lot it leaves the car in).

nonisolated enum WaypointRole: Sendable {
    case origin, via, destination
}

nonisolated protocol TimelineWaypoint: Sendable {
    var role: WaypointRole { get }
}

/// What the timeline reads of a segment.
nonisolated struct TimelineLeg: Equatable, Sendable {
    var mode: String
    var legIndex = 0
    var ownership = "personal"
    var vehicle: String?
    var startLabel: String?
    var startTime: Date?
    var end: SegmentEnd?
    var endTime: Date?
}

nonisolated struct TripPlaceStop: Equatable, Sendable {
    var id: String
    /// The segment this stop ends.
    var segmentIndex: Int
    var place: Place
    var label: String
    var point: Coordinates
    /// When the trip reaches the stop.
    var time: Date?
}

nonisolated enum TimelineEntry<W: TimelineWaypoint> {
    /// `after` is the segment the stop follows; -1 for the start.
    case waypoint(W, waypointIndex: Int, after: Int)
    case segment(Int)
    case placeStop(TripPlaceStop)
    /// Walking up to your own car or bike, where the next leg starts.
    case pickup(segmentIndex: Int, mode: String, vehicle: String, label: String?, time: Date?)

    /// The segment a row belongs to: its own, or the one a stop follows.
    var segmentAfter: Int {
        switch self {
        case .waypoint(_, _, let after): after
        case .segment(let index), .pickup(let index, _, _, _, _): index
        case .placeStop(let stop): stop.segmentIndex
        }
    }
}

nonisolated enum TripTimeline {
    /// The final segment's end is the destination, a waypoint of its own; only the boundaries between segments are stops the
    /// plan invented.
    static func placeStops(_ segments: [TimelineLeg], fallbackLabel: String) -> [TripPlaceStop] {
        segments.dropLast().enumerated().compactMap { index, segment in
            guard let end = segment.end, let place = end.place, let point = end.location else { return nil }
            return TripPlaceStop(id: place.id.isEmpty ? String(index) : "\(index)-\(place.id)", segmentIndex: index, place: place,
                                 label: end.label?.nilIfEmpty ?? place.name?.value.nilIfEmpty ?? fallbackLabel, point: point,
                                 time: segment.endTime)
        }
    }

    static func pickup<W>(before index: Int, in segments: [TimelineLeg]) -> TimelineEntry<W>? {
        let segment = segments[index]
        guard segment.ownership == "personal", segment.mode != "walking", segment.mode != "transit", let vehicle = segment.vehicle,
              index > 0, segments[index - 1].mode == "walking"
        else { return nil }
        let label = segment.startLabel.flatMap { $0 != vehicle ? $0 : nil }
        return .pickup(segmentIndex: index, mode: segment.mode, vehicle: vehicle, label: label, time: segment.startTime)
    }

    /// The stops the traveller asked for, the legs between them, and the pickups and places the plan added. `origin` and
    /// `destination` supply an end the request didn't name.
    static func entries<W: TimelineWaypoint>(_ segments: [TimelineLeg], waypoints: [W], origin: () -> W, destination: () -> W,
                                             stopLabel: String) -> [TimelineEntry<W>] {
        let stops = Dictionary(placeStops(segments, fallbackLabel: stopLabel).map { ($0.segmentIndex, $0) }) { a, _ in a }
        var list: [TimelineEntry<W>] = [.waypoint(waypoints.first { $0.role == .origin } ?? origin(), waypointIndex: 0, after: -1)]
        for i in segments.indices {
            if let pickup: TimelineEntry<W> = pickup(before: i, in: segments) { list.append(pickup) }
            list.append(.segment(i))
            if let stop = stops[i] { list.append(.placeStop(stop)) }
            // A stop sits at the end of its leg, not after every segment.
            if i + 1 < segments.count {
                let viaIndex = segments[i + 1].legIndex
                if viaIndex != segments[i].legIndex, viaIndex < waypoints.count - 1, waypoints[viaIndex].role == .via {
                    list.append(.waypoint(waypoints[viaIndex], waypointIndex: viaIndex, after: i))
                }
            }
        }
        list.append(.waypoint(waypoints.first { $0.role == .destination } ?? destination(), waypointIndex: max(waypoints.count - 1, 1),
                              after: segments.count - 1))
        return list
    }

    /// Whether a row is behind a traveller on segment `current`.
    static func isPast<W>(_ entry: TimelineEntry<W>, current: Int?, segmentCount: Int) -> Bool {
        guard let current else { return false }
        let at = entry.segmentAfter
        switch entry {
        case .pickup: return at <= current
        case .segment: return at < current
        default: return at < current && at < segmentCount - 1
        }
    }

    /// How a leg is travelled, telling a scooter from a bike; nil for transit.
    static func verb(mode: String, sharedVehicleType: String?) -> String? {
        switch mode {
        case "walking": "walking"
        case "driving": "driving"
        case "cycling", "biking": sharedVehicleType == "scooter" ? "scooter" : "cycling"
        default: nil
        }
    }
}

nonisolated extension TimelineSegment {
    nonisolated func timelineLeg(_ detail: LegDetail) -> TimelineLeg {
        TimelineLeg(mode: mode, legIndex: legIndex, ownership: ownership, vehicle: detail.vehicleName, startLabel: detail.startLabel,
                    startTime: startTime, end: detail.end, endTime: endTime)
    }

    nonisolated func stripSegment(_ detail: LegDetail) -> StripSegment {
        StripSegment(mode: mode, startTime: startTime, endTime: endTime, duration: duration, waitSeconds: waitSeconds, distance: distance,
                     lineColor: lineColor,
                     geometry: geometry.enumerated().map { i, p in
                         StripPoint(lat: p.lat, lng: p.lng, elevation: i < detail.elevations.count ? detail.elevations[i] : nil)
                     },
                     totalElevationGain: detail.totalElevationGain, hazards: detail.hazards, edgeSegments: detail.edges)
    }
}
