import Foundation

// The web's `lib/guidance/ride-estimator.ts`: where a rider is along a transit ride once fixes stop coming, as
// underground. The timetable carries the estimate; sensed station dwells and fresh fixes correct it.

public nonisolated struct RideFix: Equatable, Sendable {
    /// Epoch ms on the timetable's clock.
    public var t: Double
    /// Distance along the route.
    public var s: Double
    public var accuracy: Double
    /// Metres from the fix to the line.
    public var offset: Double
}

public nonisolated struct RideObservation: Equatable, Sendable {
    public var now: Double
    public var fix: RideFix?
    /// From the motion sensors; nil without them.
    public var still: Bool?
    /// The ridden vehicle's realtime position, placed on the ride.
    public var vehicle: RideFix?

    public init(now: Double, fix: RideFix? = nil, still: Bool? = nil, vehicle: RideFix? = nil) {
        self.now = now
        self.fix = fix
        self.still = still
        self.vehicle = vehicle
    }
}

public nonisolated struct RideEstimate: Equatable, Sendable {
    public var s: Double
    /// 0–1.
    public var confidence: Double
    /// A precise fix is recent enough to follow directly.
    public var fresh: Bool
    /// Where the puck can honestly sit: the last stop reached, or a later fix.
    public var shownS: Double
    /// A fix, a sensed dwell or the vehicle's position has put the rider at the alighting stop.
    public var arrived: Bool
    /// When the vehicle reaches the alighting stop, from the timetable ahead of `s`.
    public var arrivalMs: Double?
}

public nonisolated enum RideCertainty: String, Equatable, Sendable { case live, estimated, uncertain }

public nonisolated final class RideEstimator {
    public static let preciseAccuracy = 50.0
    private static let coarseAccuracy = 1000.0
    /// A realtime vehicle position is about this good: interpolated, and seconds old.
    public static let vehicleAccuracy = 200.0
    private static let freshMs = 10_000.0
    private static let staleMs = 30_000.0
    /// Standing still this long is a station dwell, not a pause in traffic.
    public static let dwellMinMs = 12_000.0
    private static let movingMinMs = 3_000.0
    private static let atStopMeters = 40.0
    private static let dwellConfidence = 0.8
    private static let coarseConfidence = 0.6
    private static let scheduleConfidence = 0.5
    private static let lowConfidence = 0.4
    /// The estimate stops this short of the alighting stop, where the next segment begins: getting off is the rider's move.
    private static let rideEndMargin = 1.0

    private struct Trust {
        /// How far a dwell may be from a stop's expected time and still be that stop.
        var windowMs: Double
        /// Cost of a dwell matching past stops it never stopped at.
        var skipMs: Double
        /// Past a stop's expected time by this without a dwell, the vehicle ran through it.
        var runThroughMs: Double
        /// Confidence decays with this time constant after the last anchor.
        var decayMs: Double
    }

    private static let realtimeTrust = Trust(windowMs: 120_000, skipMs: 15_000, runThroughMs: 30_000, decayMs: 300_000)
    private static let scheduleTrust = Trust(windowMs: 240_000, skipMs: 45_000, runThroughMs: 60_000, decayMs: 150_000)

    private struct Timed {
        var s: Double
        var arrive: Double
        var depart: Double
    }

    private let stops: [RideStop]
    private let table: [Timed]?
    private let trust: Trust
    private var lag = 0.0
    /// Position held while the timetable can't move it: no timetable, or standing still.
    private var held: Double
    private var reached = 0
    /// The last stop a fix, dwell or vehicle position placed the rider at.
    private var confirmed: Int?
    private var lastVehicleT = -Double.infinity
    private var fixS: Double?
    private var lastFixT = -Double.infinity
    private var preciseAt = -Double.infinity
    private var anchor: (t: Double, confidence: Double)
    private var stillSince: Double?
    private var movingSince: Double?
    /// Standing at a station, at the stop it matched if any.
    private struct Dwell { var stop: Int? }
    private var dwell: Dwell?
    private var sensing = false

    public init(_ stops: [RideStop], start: (s: Double, t: Double), realtime: Bool = false) {
        self.stops = stops
        table = Self.timetable(stops)
        trust = realtime ? Self.realtimeTrust : Self.scheduleTrust
        held = start.s
        anchor = (start.t, Self.scheduleConfidence)
        reached = stopReachedAt(start.s)
        if let table { lag = start.t - Self.timeAt(table, start.s) }
    }

    /// Stop times with gaps filled in by distance, or nil when fewer than two are known.
    private static func timetable(_ stops: [RideStop]) -> [Timed]? {
        let known = stops.indices.filter { stops[$0].timeMs != nil }
        guard known.count >= 2 else { return nil }
        return stops.enumerated().map { i, stop in
            if let time = stop.timeMs { return Timed(s: stop.s, arrive: time, depart: max(time, stop.departureMs ?? time)) }
            let before = known.last { $0 < i } ?? known[0]
            let after = known.first { $0 > i } ?? known[known.count - 1]
            let (a, b) = before == after ? (known[0], known[1]) : (before, after)
            let span = stops[b].s - stops[a].s
            let f = span > 0 ? (stop.s - stops[a].s) / span : 0
            let t = stops[a].timeMs! + f * (stops[b].timeMs! - stops[a].timeMs!)
            return Timed(s: stop.s, arrive: t, depart: t)
        }
    }

    private static func positionAt(_ table: [Timed], _ t: Double) -> Double {
        if t <= table[0].depart { return table[0].s }
        for k in 0..<(table.count - 1) {
            let from = table[k], to = table[k + 1]
            if t <= from.depart { return from.s }
            if t < to.arrive { return from.s + (to.s - from.s) * (t - from.depart) / max(1, to.arrive - from.depart) }
        }
        return table[table.count - 1].s
    }

    /// When the timetable has the vehicle at `s`; at a stop, when it leaves.
    private static func timeAt(_ table: [Timed], _ s: Double) -> Double {
        for k in 0..<(table.count - 1) {
            let from = table[k], to = table[k + 1]
            if s < to.s {
                let f = to.s > from.s ? max(0, s - from.s) / (to.s - from.s) : 0
                return from.depart + f * (to.arrive - from.depart)
            }
        }
        return table[table.count - 1].arrive
    }

    public func update(_ observation: RideObservation) -> RideEstimate {
        let now = observation.now
        if let fix = observation.fix, fix.t > lastFixT, now - fix.t <= Self.staleMs {
            lastFixT = fix.t
            observeFix(fix, now: now)
        }
        if let vehicle = observation.vehicle, vehicle.t > lastVehicleT, now - vehicle.t <= Self.staleMs {
            lastVehicleT = vehicle.t
            observeCoarse(vehicle, now: now)
        }
        observeMotion(now, still: observation.still)
        let s = position(now)
        let fresh = now - preciseAt <= Self.freshMs
        let reachedAt = stopReachedAt(s)
        let passed = stops.indices.contains(reachedAt) ? stops[reachedAt].s : s
        return RideEstimate(
            s: s,
            confidence: fresh ? 1 : confidence(now),
            fresh: fresh,
            shownS: clamp(max(passed, min(s, fixS ?? -.infinity))),
            arrived: confirmed == stops.count - 1,
            arrivalMs: table.map { now + max(0, $0[$0.count - 1].arrive - Self.timeAt($0, s)) }
        )
    }

    private func position(_ now: Double) -> Double {
        guard dwell == nil, let table else { return held }
        let s = clamp(Self.positionAt(table, now - lag))
        return sensing ? min(s, awaitedStopS(table, now)) : s
    }

    /// With dwells observable, the estimate waits short of the next stop until one is sensed there or it is clearly passed.
    private func awaitedStopS(_ table: [Timed], _ now: Double) -> Double {
        var k = reached + 1
        while k < table.count && now > table[k].arrive + lag + trust.runThroughMs { k += 1 }
        return k < table.count ? stops[k].s - TransitProgress.stopPassedMeters - 1 : .infinity
    }

    private func confidence(_ now: Double) -> Double {
        if dwell?.stop != nil { return anchor.confidence }
        return anchor.confidence * exp(-max(0, now - anchor.t) / trust.decayMs)
    }

    private func observeFix(_ fix: RideFix, now: Double) {
        if fix.accuracy > Self.coarseAccuracy || fix.offset > fix.accuracy + Self.atStopMeters { return }
        if fix.accuracy <= Self.preciseAccuracy { return placeAt(clamp(fix.s), fix.t) }
        observeCoarse(fix, now: now)
    }

    /// A rough position outranks the timetable once they disagree by more than its uncertainty.
    private func observeCoarse(_ fix: RideFix, now: Double) {
        let estimate = position(now)
        if abs(estimate - fix.s) <= fix.accuracy { return }
        if let stop = nearestStop(fix.s, within: fix.accuracy) { return arriveAt(stop, fix.t, confidence: Self.coarseConfidence) }
        let s = clamp(fix.s)
        held = s
        reached = stopReachedAt(s)
        anchor = (fix.t, Self.coarseConfidence)
        if let table, dwell == nil { lag = fix.t - Self.timeAt(table, s) }
    }

    /// A precise fix: the rider is at `s` at `t`.
    private func placeAt(_ s: Double, _ t: Double) {
        preciseAt = t
        fixS = s
        held = s
        reached = stopReachedAt(s)
        confirmed = atStop(s) ?? confirmed
        anchor = (t, 1)
        if dwell != nil {
            dwell = Dwell(stop: atStop(s))
        } else if let table {
            lag = t - Self.timeAt(table, s)
        }
    }

    /// At `stop` at `t`, having just pulled in.
    private func arriveAt(_ stop: Int, _ t: Double, confidence: Double) {
        reached = stop
        confirmed = stop
        fixS = nil
        held = clamp(stops[stop].s)
        anchor = (t, confidence)
        if let table { lag = t - table[stop].arrive }
    }

    private func observeMotion(_ now: Double, still: Bool?) {
        guard let still else { return }
        sensing = true
        if still {
            movingSince = nil
            let since = stillSince ?? now
            stillSince = since
            if dwell == nil && now - since >= Self.dwellMinMs { startDwell(since) }
            return
        }
        let moving = movingSince ?? now
        movingSince = moving
        if now - moving < Self.movingMinMs { return }
        stillSince = nil
        if dwell != nil { endDwell(moving) }
    }

    private func startDwell(_ t: Double) {
        let stop = matchDwell(t)
        if let stop {
            arriveAt(stop, t, confidence: Self.dwellConfidence)
        } else {
            held = position(t)
        }
        dwell = Dwell(stop: stop)
    }

    private func endDwell(_ t: Double) {
        dwell = nil
        anchor.t = t
        if let table { lag = t - Self.timeAt(table, held) }
    }

    /// The stop a dwell starting at `t` is at. The timetable decides, realtime-adjusted where the trip has it; counting
    /// stops in order only breaks ties.
    private func matchDwell(_ t: Double) -> Int? {
        let next = reached + 1
        let estimate = position(t)
        if stops.indices.contains(reached) && estimate - stops[reached].s < Self.atStopMeters { return reached }
        if next >= stops.count { return nil }
        guard let table else { return next }
        var best: (stop: Int, cost: Double)?
        for k in next..<stops.count {
            let miss = abs(t - (table[k].arrive + lag))
            if miss > trust.windowMs { continue }
            let cost = miss + Double(k - next) * trust.skipMs
            if best.map({ cost < $0.cost }) ?? true { best = (k, cost) }
        }
        return best?.stop
    }

    private func nearestStop(_ s: Double, within: Double) -> Int? {
        var best: Int?
        for k in reached..<max(reached, stops.count) {
            let d = abs(stops[k].s - s)
            if d <= within && best.map({ d < abs(stops[$0].s - s) }) ?? true { best = k }
        }
        return best
    }

    private func atStop(_ s: Double) -> Int? {
        stops.firstIndex { abs($0.s - s) < Self.atStopMeters }
    }

    private func stopReachedAt(_ s: Double) -> Int {
        stops.lastIndex { $0.s <= s + TransitProgress.stopPassedMeters } ?? 0
    }

    private func clamp(_ s: Double) -> Double {
        let end = (stops.last?.s ?? .infinity) - Self.rideEndMargin
        return min(end, max(stops.first?.s ?? s, s))
    }

    /// A fix placed on the ride, with its time moved onto the timetable's clock.
    public static func rideFix(_ route: NavRoute, ride: NavSegment, fix: Fix, clockOffsetMs: Double) -> RideFix? {
        guard let match = RouteMatcher.match(route, fix.position, window: (ride.startDistance, ride.endDistance), sigma: fix.accuracy) else {
            return nil
        }
        return RideFix(t: fix.t * 1000 + clockOffsetMs, s: match.s, accuracy: fix.accuracy, offset: match.offset)
    }

    /// The puck transit progress should judge: the engine's while fixes are fresh, else the estimate, which can't be
    /// off the line.
    public static func estimatedPuck(_ puck: PuckState, _ estimate: RideEstimate) -> PuckState {
        guard !estimate.fresh else { return puck }
        var placed = puck
        placed.s = estimate.s
        placed.snapped = true
        return placed
    }

    /// The riding stage as the estimate can back it: off GPS, getting off now waits for the alighting stop to be
    /// confirmed, and arrival follows the estimate.
    public static func estimatedStage(_ stage: TransitStage?, _ estimate: RideEstimate) -> TransitStage? {
        guard case .riding(var ride) = stage else { return stage }
        ride.alighting = ride.alighting && (estimate.fresh || estimate.arrived)
        ride.arrivalMs = estimate.arrivalMs ?? ride.arrivalMs
        return .riding(ride)
    }

    public static func certainty(_ estimate: RideEstimate?) -> RideCertainty {
        guard let estimate, !estimate.fresh else { return .live }
        return estimate.confidence >= lowConfidence ? .estimated : .uncertain
    }
}
