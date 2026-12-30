import Foundation
import ParchmentKit

// The web's `lib/guidance/vehicle-switch.ts`: which vehicle a rider actually boarded, an earlier or later run than
// planned, or an interchangeable line serving the same stops.

/// Where a vehicle was seen, and when.
nonisolated struct VehicleFix: Equatable, Sendable {
    var position: Coordinates
    var atMs: Double
    /// The stop the feed places it by, with `status`.
    var stop: String?
    var status: VehicleStopStatus?
    /// Placed from its stop and timings rather than measured, as the subway underground.
    var estimated = false
}

nonisolated struct VehicleCall: Equatable, Sendable {
    var stop: String
    var timeMs: Double
}

nonisolated struct VehicleCandidate: Equatable, Sendable {
    var tripId: String
    var line: String
    var color: String?
    var textColor: String?
    var routeType: String?
    var headsign: String?
    var departureMs: Double
    /// The timetable's departure, where the feed predicts its own.
    var scheduledMs: Double?
    var realTime: Bool?
    /// The leg's later stops this run calls at, by stop key.
    var calls: [VehicleCall] = []
    var position: VehicleFix?

    func call(at stop: String?) -> VehicleCall? { calls.first { $0.stop == stop } }
}

nonisolated struct CandidateSet: Equatable, Sendable {
    var candidates: [VehicleCandidate]
    /// Stops whose calls are known: a run missing a call at one of them passes it by.
    var known: [String]
}

nonisolated struct StopObservation: Equatable, Sendable {
    var stop: String
    var atMs: Double
    var dwelled: Bool
}

nonisolated struct RideEvidence: Equatable, Sendable {
    /// When the rider left the boarding stop at vehicle speed.
    var boardedAtMs: Double?
    /// The last fix placing the rider at the boarding stop: no run that left before it was boarded.
    var seenAtBoardMs: Double?
    /// When guidance took the rider as aboard, GPS or not: no run that left after it was boarded.
    var ridingSinceMs: Double?
    var stops: [StopObservation] = []
    /// The next planned stop when the rider left the planned path for good.
    var divergedBefore: String?
    var position: Coordinates?
    var positionMs: Double?
}

nonisolated struct RideSample: Equatable, Sendable {
    var s: Double
    var speed: Double
    var snapped: Bool
    var position: Coordinates
    var nowMs: Double
    /// When the fix behind this sample was taken; the sample may repeat a stale one.
    var fixMs: Double?
}

/// Collects what the ride itself says about the vehicle: when it left, where it stopped, where it went.
nonisolated final class RideObserver {
    private static let atStopMeters = 30.0
    private static let boardedMeters = 60.0
    private static let vehicleSpeed = 4.0
    private static let nearStopMeters = 60.0
    private static let dwellSpeed = 1.0
    private static let dwellMs = 8000.0
    private static let divergedMs = 30_000.0

    private(set) var boardedAtMs: Double?
    private let stops: [RideStop]
    private var lastAtBoardMs: Double?
    private var lastMs: Double?
    private var next = 1
    private var dwellMs = 0.0
    private var closest: (gap: Double, atMs: Double)?
    private var observed: [StopObservation] = []
    private var offPathSince: Double?
    private var divergedBefore: String?
    private var position: Coordinates?
    private var positionMs: Double?

    /// `stops` run from the boarding stop to the alighting one.
    init(_ stops: [RideStop]) {
        self.stops = stops
    }

    func update(_ sample: RideSample) {
        let dt = lastMs.map { sample.nowMs - $0 } ?? 0
        lastMs = sample.nowMs
        position = sample.position
        positionMs = sample.nowMs
        guard let board = stops.first else { return }
        if boardedAtMs == nil {
            if sample.s <= board.s + Self.atStopMeters { lastAtBoardMs = sample.fixMs ?? sample.nowMs }
            if sample.snapped && sample.s > board.s + Self.boardedMeters && sample.speed >= Self.vehicleSpeed {
                boardedAtMs = lastAtBoardMs ?? sample.nowMs
            }
            return
        }
        watchPath(sample)
        if sample.snapped { watchStops(sample, dt: dt) }
    }

    private func watchPath(_ sample: RideSample) {
        if sample.snapped {
            offPathSince = nil
            return
        }
        let since = offPathSince ?? sample.nowMs
        offPathSince = since
        if sample.nowMs - since >= Self.divergedMs && divergedBefore == nil {
            divergedBefore = stops.indices.contains(next) ? stops[next].key : nil
        }
    }

    private func watchStops(_ sample: RideSample, dt: Double) {
        let last = stops.count - 1
        while next < last && sample.s > stops[next].s + Self.nearStopMeters {
            observed.append(StopObservation(stop: stops[next].key, atMs: closest?.atMs ?? sample.nowMs, dwelled: dwellMs >= Self.dwellMs))
            next += 1
            dwellMs = 0
            closest = nil
        }
        guard next < last else { return }
        let gap = abs(sample.s - stops[next].s)
        guard gap <= Self.nearStopMeters else { return }
        if sample.speed < Self.dwellSpeed { dwellMs += dt }
        if closest.map({ gap <= $0.gap }) ?? true { closest = (gap, sample.nowMs) }
    }

    func evidence(ridingSinceMs: Double? = nil) -> RideEvidence {
        RideEvidence(boardedAtMs: boardedAtMs, seenAtBoardMs: lastAtBoardMs, ridingSinceMs: ridingSinceMs, stops: observed,
                     divergedBefore: divergedBefore, position: position, positionMs: positionMs)
    }
}

nonisolated struct RankedCandidate: Equatable, Sendable {
    var candidate: VehicleCandidate
    var probability: Double
}

nonisolated enum VehicleVerdict: Equatable, Sendable {
    case unknown
    case settled(VehicleCandidate)
    /// Still ambiguous, but every likely run stops where the rider gets off, so the best guess will do.
    case guess(VehicleCandidate)
    case ask([RankedCandidate])
}

nonisolated enum BoardedRun: Equatable, Sendable { case earlier, later }

nonisolated enum VehicleSwitch {
    private static let departureSigmaMs = 75_000.0
    /// A vehicle can't have been boarded this long before it left, or this long after.
    private static let boardedBeforeMs = 3 * 60_000.0
    private static let boardedAfterMs = 6 * 60_000.0
    /// Slack on a boarding bracketed by sightings rather than timed, for feed times that run off the clock.
    private static let bracketSlackMs = 60_000.0
    private static let callSigmaMs = 120_000.0
    private static let callOffMs = 8 * 60_000.0
    private static let positionSigmaM = 600.0
    private static let positionOffM = 2500.0
    private static let positionFreshMs = 120_000.0
    private static let plannedPrior = 0.7
    private static let dwellMatch = 0.5
    private static let passMatch = 0.3
    private static let passMismatch = -0.7
    private static let settledProbability = 0.8
    private static let plausibleProbability = 0.12
    private static let maxOptions = 3
    /// A departure moved by less than this has not moved.
    static let retimeMs = 30_000.0
    /// Aboard this long before the plan's run leaves: it is an earlier run.
    private static let boardedEarlyMs = 2 * 60_000.0

    private static func gauss(_ delta: Double, _ sigma: Double) -> Double { -pow(delta / sigma, 2) / 2 }

    private static func logScore(_ candidate: VehicleCandidate, _ evidence: RideEvidence, known: Set<String>, plannedTripId: String?,
                                 nowMs: Double) -> Double? {
        var score = candidate.tripId == plannedTripId ? plannedPrior : 0
        if let boardedAt = evidence.boardedAtMs {
            let late = boardedAt - candidate.departureMs
            if late < -boardedBeforeMs || late > boardedAfterMs { return nil }
            score += gauss(late, departureSigmaMs)
        } else {
            if let after = evidence.seenAtBoardMs, candidate.departureMs < after - bracketSlackMs { return nil }
            if let before = evidence.ridingSinceMs, candidate.departureMs > before + bracketSlackMs { return nil }
        }
        for seen in evidence.stops where known.contains(seen.stop) {
            guard let call = candidate.call(at: seen.stop) else {
                if seen.dwelled { return nil }
                score += passMatch
                continue
            }
            let off = seen.atMs - call.timeMs
            if abs(off) > callOffMs { return nil }
            score += gauss(off, callSigmaMs) + (seen.dwelled ? dwellMatch : passMismatch)
        }
        if let diverged = evidence.divergedBefore?.nilIfEmpty, candidate.call(at: diverged) != nil { return nil }
        if let live = candidate.position, let here = evidence.position, nowMs - live.atMs < positionFreshMs {
            let apart = Geodesy.distanceMeters(live.position, here)
            if apart > positionOffM { return nil }
            score += gauss(apart, positionSigmaM)
        }
        return score
    }

    /// The runs still possible, most likely first, with how likely each is.
    static func rank(_ set: CandidateSet, evidence: RideEvidence, plannedTripId: String?, nowMs: Double) -> [RankedCandidate] {
        let known = Set(set.known)
        let scored = set.candidates.compactMap { candidate in
            logScore(candidate, evidence, known: known, plannedTripId: plannedTripId, nowMs: nowMs).map { (candidate, $0) }
        }
        guard let top = scored.map(\.1).max() else { return [] }
        let weights = scored.map { exp($0.1 - top) }
        let total = weights.reduce(0, +)
        return zip(scored, weights).map { RankedCandidate(candidate: $0.0.0, probability: $0.1 / total) }
            .stableSorted { $0.probability > $1.probability }
    }

    /// `alightStop` is the key of the stop the rider gets off at, when its calls are known.
    static func verdict(_ ranked: [RankedCandidate], alightStop: String? = nil) -> VehicleVerdict {
        guard let best = ranked.first else { return .unknown }
        if best.probability >= settledProbability { return .settled(best.candidate) }
        let options = Array(ranked.filter { $0.probability >= plausibleProbability }.prefix(maxOptions))
        if options.count <= 1 { return .settled(best.candidate) }
        let matters = alightStop != nil && Set(options.map { $0.candidate.call(at: alightStop) != nil }).count > 1
        return matters ? .ask(options) : .guess(best.candidate)
    }

    private static func shifted(_ ms: Double?, _ deltaMs: Double) -> Double? {
        ms.map { $0 + deltaMs }.flatMap { $0.isFinite ? $0 : nil }
    }

    /// The ride once it is on `candidate`: its line, its times, and only the stops it calls at.
    static func retargetedRide(_ segment: TransitSegmentInput, candidate: VehicleCandidate, known: [String]) -> TransitSegmentInput {
        let delta = candidate.departureMs - (segment.startMs ?? .nan)
        let knownStops = Set(known)
        let callAt = { (stop: TransitStopInput) in candidate.call(at: stop.key)?.timeMs }
        let intermediateStops = segment.intermediateStops.compactMap { stop -> TransitStopInput? in
            let time = callAt(stop)
            if time == nil && knownStops.contains(stop.key) { return nil }
            var retimed = stop
            retimed.arrivalMs = time ?? shifted(stop.arrivalMs, delta)
            retimed.departureMs = time ?? shifted(stop.departureMs, delta)
            return retimed
        }
        let endMs = segment.arrivalStop.flatMap(callAt) ?? (segment.endMs ?? .nan) + delta
        var ride = segment
        ride.tripId = candidate.tripId
        ride.lineName = candidate.line
        ride.lineColor = candidate.color
        ride.lineTextColor = candidate.textColor
        ride.routeType = candidate.routeType ?? segment.routeType
        ride.headsign = candidate.headsign ?? segment.headsign
        if let realTime = candidate.realTime {
            ride.realTimeData = realTime
            ride.delay = candidate.scheduledMs.map { Int(((candidate.departureMs - $0) / 1000 + 0.5).rounded(.down)) }
        }
        ride.startMs = candidate.departureMs
        ride.endMs = endMs
        ride.duration = max(0, (endMs - candidate.departureMs) / 1000)
        ride.departureStop?.departureMs = candidate.departureMs
        ride.arrivalStop?.arrivalMs = endMs
        ride.intermediateStops = intermediateStops
        return ride
    }

    /// The ride cut short at intermediate stop `exit`: it ends there, its shape trimmed to the stop.
    static func endedAt(_ ride: TransitSegmentInput, exit: String, atMs: Double) -> TransitSegmentInput? {
        guard let at = ride.intermediateStops.firstIndex(where: { $0.key == exit }) else { return nil }
        var stop = ride.intermediateStops[at]
        guard let location = stop.location, let start = ride.startMs else { return nil }
        let line = ride.geometry.map { [$0.lng, $0.lat] }
        let distance = GeoLine.projectAlong(line, lat: location.lat, lng: location.lng)
        let geometry = GeoLine.slice(line, from: 0, to: distance).map { Coordinates(lat: $0[1], lng: $0[0]) }
        guard geometry.count >= 2 else { return nil }
        stop.arrivalMs = atMs
        stop.departureMs = atMs
        var ended = ride
        ended.intermediateStops = Array(ride.intermediateStops.prefix(at))
        ended.arrivalStop = stop
        ended.endMs = atMs
        ended.duration = max(0, (atMs - start) / 1000)
        ended.geometry = geometry
        ended.distance = distance
        return ended
    }

    /// The booked run as the feed now times it, when that moves its departure and it is still to come.
    static func liveRun(_ segment: TransitSegmentInput, set: CandidateSet, nowMs: Double) -> VehicleCandidate? {
        guard let run = set.candidates.first(where: { $0.tripId == segment.tripId }), run.departureMs > nowMs else { return nil }
        return abs(run.departureMs - (segment.startMs ?? .nan)) >= retimeMs ? run : nil
    }

    /// A run reaching `alightStop` sooner than the booked one and leaving no earlier than `readyMs`, the soonest there
    /// first.
    static func earlierRun(_ segment: TransitSegmentInput, set: CandidateSet, readyMs: Double, alightStop: String?) -> VehicleCandidate? {
        let booked = set.candidates.first { $0.tripId == segment.tripId }
        let bookedDeparture = booked?.departureMs ?? segment.startMs ?? .nan
        let alightKnown = alightStop.map(set.known.contains) ?? false
        let arrival = { (run: VehicleCandidate) in alightKnown ? run.call(at: alightStop)?.timeMs : nil }
        let bookedArrival = booked.flatMap(arrival) ?? segment.endMs ?? .nan
        let reaches = { (run: VehicleCandidate) -> Bool in
            guard alightKnown else { return run.line == segment.lineName }
            return arrival(run).map { $0 < bookedArrival } ?? false
        }
        let catchable = set.candidates.filter {
            $0.tripId != segment.tripId && $0.departureMs >= readyMs && $0.departureMs <= bookedDeparture - retimeMs && reaches($0)
        }
        return catchable.min { (arrival($0) ?? $0.departureMs) < (arrival($1) ?? $1.departureMs) }
    }

    /// How a boarding at `nowMs` squares with a ride planned to leave at `plannedMs`: an earlier run than the plan's, a
    /// run caught after the plan's was given up as missed, or nil when it is the plan's.
    static func boardedRun(plannedMs: Double, nowMs: Double, wasMissed: Bool) -> BoardedRun? {
        guard plannedMs.isFinite else { return nil }
        if plannedMs - nowMs > boardedEarlyMs { return .earlier }
        return wasMissed ? .later : nil
    }
}
