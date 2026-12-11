import Foundation
import ParchmentKit

// The web's `lib/guidance/transit-progress.ts`: where a rider is on a transit leg, walking to the stop, waiting,
// riding, or past the point where the plan still works. Times are epoch ms.

nonisolated struct TransitStopInput: Equatable, Sendable {
    var id: String?
    var name: String
    var location: Coordinates?
    var arrivalMs: Double?
    var departureMs: Double?

    /// The stop's timetable id, else its name.
    var key: String { id?.nilIfEmpty ?? name }
}

/// A plan segment as transit guidance reads it.
nonisolated struct TransitSegmentInput: Equatable, Sendable {
    var mode: String
    var ownership: String?
    var startMs: Double?
    var endMs: Double?
    var duration: Double?
    var tripId: String?
    var lineName: String?
    var lineColor: String?
    var lineTextColor: String?
    var routeType: String?
    var headsign: String?
    /// What the boarding platform's signs call the direction.
    var directionLabel: String?
    /// Stop times carry live delays.
    var realTimeData: Bool?
    /// Seconds behind the timetable at departure.
    var delay: Int?
    var departureStop: TransitStopInput?
    var arrivalStop: TransitStopInput?
    var intermediateStops: [TransitStopInput] = []
    var geometry: [Coordinates] = []
    var distance: Double?
    /// Short names of the lines the plan takes as interchangeable with this one.
    var routeOptions: [String] = []
}

nonisolated extension TransitSegmentInput {
    init(_ segment: TimelineSegment) {
        let td = segment.transitDetails
        func stop(_ value: JSONValue?) -> TransitStopInput? {
            guard let value, let name = value["name"]?.stringValue else { return nil }
            let time = { (key: String) in value[key]?.stringValue.flatMap(ISODate.parse).map { $0.timeIntervalSince1970 * 1000 } }
            let location = value["location"].flatMap { l in
                l["lat"]?.numberValue.flatMap { lat in l["lng"]?.numberValue.map { Coordinates(lat: lat, lng: $0) } }
            }
            return TransitStopInput(id: value["id"]?.stringValue, name: name, location: location,
                                    arrivalMs: time("arrivalTime"), departureMs: time("departureTime"))
        }
        self.init(
            mode: segment.mode, ownership: segment.ownership,
            startMs: segment.startTime.timeIntervalSince1970 * 1000, endMs: segment.endTime.timeIntervalSince1970 * 1000,
            duration: segment.duration, tripId: td?["trip"]?["id"]?.stringValue,
            lineName: segment.lineName, lineColor: segment.lineColor, lineTextColor: segment.lineTextColor,
            routeType: segment.routeType, headsign: segment.headsign, directionLabel: segment.directionLabel,
            realTimeData: td?["realTimeData"]?.boolValue, delay: td?["delay"]?.numberValue.map { Int($0) },
            departureStop: stop(td?["departureStop"]), arrivalStop: stop(td?["arrivalStop"]),
            intermediateStops: Array((td?["stops"]?.arrayValue ?? []).dropFirst().dropLast()).compactMap(stop),
            geometry: segment.geometry, distance: segment.distance,
            routeOptions: (td?["routeOptions"]?.arrayValue ?? []).compactMap { $0["shortName"]?.stringValue }
        )
    }
}

nonisolated struct RideStop: Equatable, Sendable {
    /// The stop's timetable id, else its name.
    var key: String
    var name: String
    var s: Double
    /// Arrival, or departure at the boarding stop.
    var timeMs: Double?
    var departureMs: Double?
}

/// Heading for, or at, the stop a ride boards at.
nonisolated struct TransitBoarding: Equatable, Sendable {
    var segmentIndex: Int
    var stop: String
    var departureMs: Double
}

nonisolated struct TransitRide: Equatable, Sendable {
    var segmentIndex: Int
    /// Stops still ahead, counting the one to get off at.
    var stopsLeft: Int
    var passed: Int
    var nextStop: String
    var alight: String
    var arrivalMs: Double?
    var remaining: Double
    /// At or pulling into the alighting stop: get off now.
    var alighting: Bool
}

nonisolated enum TransitStage: Equatable, Sendable {
    case toStop(TransitBoarding)
    case wait(TransitBoarding)
    case missedVehicle(TransitBoarding)
    case riding(TransitRide)
    case missedStop(segmentIndex: Int, alight: String)

    var segmentIndex: Int {
        switch self {
        case .toStop(let b), .wait(let b), .missedVehicle(let b): b.segmentIndex
        case .riding(let ride): ride.segmentIndex
        case .missedStop(let index, _): index
        }
    }

    var boarding: TransitBoarding? {
        switch self {
        case .toStop(let b), .wait(let b), .missedVehicle(let b): b
        default: nil
        }
    }

    var ride: TransitRide? {
        if case .riding(let ride) = self { ride } else { nil }
    }
}

nonisolated enum TransitEvent: String, Equatable, Sendable {
    case wait
    case missedVehicle = "missed-vehicle"
    case missedStop = "missed-stop"
    case alightNext = "alight-next"
    case alightNow = "alight-now"
}

nonisolated enum TransitProgress {
    /// Within this of the stop counts as there, waiting.
    static let atStopMeters = 40.0
    /// Still at the stop this long after the planned departure: the vehicle has gone.
    static let missedGraceMs = 90_000.0
    /// Closer than this to the alighting stop: get off now.
    static let alightNowMeters = 150.0
    static let stopPassedMeters = 25.0
    private static let boardedMeters = 60.0
    /// Further along than the longest platform: no rider waiting on it reaches this.
    private static let pastPlatformMeters = 250.0
    private static let vehicleSpeed = 4.0
    private static let missedStopSearch = 1500.0
    /// Metres a second on each way of reaching a stop, where the plan doesn't time the segment.
    private static let modePace = ["walking": 1.3, "cycling": 4.5, "driving": 9.0]

    private static func at<T>(_ items: [T], _ i: Int) -> T? { items.indices.contains(i) ? items[i] : nil }

    /// Board, intermediate and alight stops of a transit segment, placed on the route.
    static func rideStops(_ route: NavRoute, segmentIndex: Int, segment: TransitSegmentInput) -> [RideStop] {
        guard let span = at(route.segments, segmentIndex) else { return [] }
        let stops = [segment.departureStop].compactMap { $0 } + segment.intermediateStops + [segment.arrivalStop].compactMap { $0 }
        var from = span.startDistance
        return stops.enumerated().map { i, stop in
            let edge: Double? = i == 0 ? span.startDistance : i == stops.count - 1 ? span.endDistance : nil
            let s = edge ?? stop.location.map { route.distanceAlong($0, from: from) } ?? from
            from = min(span.endDistance, max(from, s))
            let departureMs = i == 0 ? stop.departureMs ?? segment.startMs : stop.departureMs
            return RideStop(key: stop.key, name: stop.name, s: from, timeMs: i == 0 ? departureMs : stop.arrivalMs, departureMs: departureMs)
        }
    }

    static func stage(_ route: NavRoute, segments: [TransitSegmentInput], rides: [[RideStop]?], puck: PuckState, nowMs: Double) -> TransitStage? {
        guard let span = route.segment(at: puck.s) else { return nil }
        let segment = at(segments, span.index)
        let next = at(segments, span.index + 1)
        let previous = at(segments, span.index - 1)

        if let segment, segment.mode == "transit" {
            let stops = at(rides, span.index).flatMap { $0 } ?? []
            guard let board = stops.first, let alight = stops.last else { return nil }
            let along = puck.s - board.s
            let boarded = along > pastPlatformMeters || (along > boardedMeters && puck.speed >= vehicleSpeed)
            if !boarded { return waiting(span.index, segment, atStop: puck.s >= span.startDistance - atStopMeters, nowMs: nowMs) }
            let passed = stops.filter { $0.s <= puck.s + stopPassedMeters }.count
            let remaining = max(0, alight.s - puck.s)
            let offAtStop = remaining < alightNowMeters && puck.speed < vehicleSpeed
            if !puck.snapped && remaining < missedStopSearch && !offAtStop { return .missedStop(segmentIndex: span.index, alight: alight.name) }
            return .riding(TransitRide(
                segmentIndex: span.index, stopsLeft: max(1, stops.count - passed), passed: passed,
                nextStop: stops[min(passed, stops.count - 1)].name, alight: alight.name, arrivalMs: alight.timeMs,
                remaining: remaining, alighting: remaining < alightNowMeters
            ))
        }

        // Off the route just after getting off, faster than the next mode could go: still on board.
        let sinceAlight = puck.s - span.startDistance
        let stillRiding = !puck.snapped && puck.speed > max(vehicleSpeed, ModeProfile.of(span.mode).baseSpeed * 1.8)
        if let previous, previous.mode == "transit", sinceAlight < missedStopSearch, stillRiding {
            return .missedStop(segmentIndex: span.index - 1, alight: previous.arrivalStop?.name ?? "")
        }
        if let next, next.mode == "transit" {
            return waiting(span.index + 1, next, atStop: span.endDistance - puck.s <= atStopMeters, nowMs: nowMs)
        }
        return nil
    }

    private static func waiting(_ segmentIndex: Int, _ segment: TransitSegmentInput, atStop: Bool, nowMs: Double) -> TransitStage {
        let boarding = TransitBoarding(segmentIndex: segmentIndex, stop: segment.departureStop?.name ?? "", departureMs: segment.startMs ?? nowMs)
        if nowMs > boarding.departureMs + missedGraceMs { return .missedVehicle(boarding) }
        return atStop ? .wait(boarding) : .toStop(boarding)
    }

    /// The stage's own event, which is announced once.
    static func event(_ stage: TransitStage) -> TransitEvent? {
        switch stage {
        case .wait: .wait
        case .missedVehicle: .missedVehicle
        case .missedStop: .missedStop
        case .riding(let ride): ride.alighting ? .alightNow : ride.stopsLeft == 1 ? .alightNext : nil
        case .toStop: nil
        }
    }

    /// Whole minutes until `arrivalMs`, rounded up; nil once it is under half a minute away or unknown.
    static func minutesUntil(_ arrivalMs: Double?, nowMs: Double) -> Int? {
        guard let arrivalMs else { return nil }
        let sec = (arrivalMs - nowMs) / 1000
        return sec < 30 ? nil : Int((sec / 60).rounded(.up))
    }

    /// Seconds to the leg's end when a ride is still ahead: the vehicle keeps its timetable however fast the rider
    /// walks, so the last ride's arrival anchors it.
    static func timetabledRemaining(_ route: NavRoute, segments: [TransitSegmentInput], durations: [Double], s: Double, nowMs: Double) -> Double? {
        let current = route.segment(at: s)?.index ?? 0
        guard let last = segments.indices.last(where: { $0 >= current && segments[$0].mode == "transit" }),
              let arrival = segments[last].endMs else { return nil }
        return max(0, (arrival - nowMs) / 1000) + durations.dropFirst(last + 1).reduce(0, +)
    }

    /// Seconds of travel left to the boarding stop of `stage`, at each segment's planned pace.
    static func secondsToStop(_ route: NavRoute, stage: TransitStage, s: Double) -> Double {
        var sec = 0.0
        for segment in route.segments {
            if segment.index >= stage.segmentIndex { break }
            let left = segment.endDistance - max(s, segment.startDistance)
            if left <= 0 { continue }
            let length = segment.endDistance - segment.startDistance
            let pace = segment.movingSec.flatMap { $0 > 0 ? length / $0 : nil } ?? modePace[segment.mode] ?? modePace["walking"]!
            sec += left / pace
        }
        return sec
    }

    /// Whether the rider reaches ride `segmentIndex` on foot, so running for it is an option.
    static func walksToStop(_ route: NavRoute, segmentIndex: Int) -> Bool {
        at(route.segments, segmentIndex - 1)?.mode == "walking"
    }
}
