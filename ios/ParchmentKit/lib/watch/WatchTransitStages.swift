import Foundation

/// 31k: the transit half of the watch's own guidance, a subset of the phone's. Stages come from the watch's fixes; while a
/// ride is waited for or ridden, its stop's departures move the ride's times, and with no live run it keeps the timetable.
public nonisolated struct WatchTransitStages: Sendable {
    /// The stop whose departures are asked for: the ride's boarding stop while waiting, its alighting stop aboard.
    public struct Poll: Equatable, Sendable {
        public var index: Int
        public var riding: Bool
    }

    /// Departures from this long before the run, so one that already left still matches.
    static let lookBackMs = 10 * 60_000.0

    private var route: NavRoute?
    private var planned: [TransitSegmentInput] = []
    private var legs: [DepartureBoard.Leg?] = []
    private var rides: [[RideStop]?] = []
    private var furthestS = 0.0
    private var spoken: Set<String> = []

    public private(set) var inputs: [TransitSegmentInput] = []
    public private(set) var stage: TransitStage?
    /// Whether the polled ride's times are live: false once asked and only the timetable answered, nil before.
    public private(set) var live: Bool?

    public init() {}

    public var hasRides: Bool { rides.contains { $0 != nil } }

    /// Waiting, aboard or past the plan, turn prompts and rerouting stand back.
    public var holdsTurns: Bool {
        guard let stage else { return false }
        if case .toStop = stage { return false }
        return true
    }

    public var poll: Poll? { stage.flatMap(Poll.init(stage:)) }

    /// A new route and its segments, as at the start or after a reroute.
    public mutating func start(_ route: NavRoute, segments: [TimelineSegment]) {
        planned = segments.map(TransitSegmentInput.init)
        legs = segments.map { $0.mode == "transit" ? DepartureBoard.Leg($0) : nil }
        inputs = planned
        furthestS = 0
        spoken = []
        stage = nil
        live = nil
        self.route = route
        placeRides()
    }

    /// The stage at `puck`, and its prompt the first time each stage's event comes up.
    public mutating func track(_ puck: PuckState, nowMs: Double) -> Announcement? {
        guard let route, hasRides else { return nil }
        if puck.snapped { furthestS = max(furthestS, puck.s) }
        var reached = puck
        reached.s = max(puck.s, furthestS)
        let next = TransitProgress.stage(route, segments: inputs, rides: rides, puck: reached, nowMs: nowMs)
        if next.flatMap(Poll.init(stage:)) != poll { live = nil }
        stage = next
        guard let next, let event = TransitProgress.event(next), spoken.insert("\(next.segmentIndex):\(event.rawValue)").inserted
        else { return nil }
        let ride = inputs.indices.contains(next.segmentIndex) ? inputs[next.segmentIndex] : nil
        return .transit(TransitAnnouncement.prompt(next, event: event,
                                                   ride: ride.map { AnnouncedRide(lineName: $0.lineName, headsign: $0.headsign, directionLabel: $0.directionLabel) },
                                                   nowMs: nowMs))
    }

    /// Where and from when to ask for `poll`'s departures.
    public func query(_ poll: Poll, nowMs: Double) -> (at: Coordinates, from: Date)? {
        guard planned.indices.contains(poll.index), let leg = legs[poll.index] else { return nil }
        let ride = planned[poll.index]
        let stop = poll.riding ? ride.arrivalStop : ride.departureStop
        guard let at = stop?.location ?? (poll.riding ? nil : leg.stop), let timetabled = timetabled(ride, poll) else { return nil }
        return (at, Date(timeIntervalSince1970: (min(timetabled, nowMs) - Self.lookBackMs) / 1000))
    }

    /// `rows` from the stop, or nil when the request failed: a live booked run moves the ride by its delay, anything else
    /// leaves the timetable.
    public mutating func receive(_ rows: [NearbyDeparture]?, for poll: Poll) {
        guard planned.indices.contains(poll.index), let leg = legs[poll.index] else { return }
        let ride = planned[poll.index]
        guard let timetabled = timetabled(ride, poll) else { return }
        let run = rows.flatMap {
            DepartureBoard.booked(DepartureBoard.runs(DepartureBoard.pool($0, leg: leg), leg: leg, from: 0), tripId: ride.tripId, plannedMs: timetabled)
        }
        live = run?.realTime == true
        let shift = run.flatMap { $0.realTime ? $0.ms - ($0.scheduledMs ?? timetabled) : nil } ?? 0
        inputs[poll.index] = poll.riding ? ride.arrivingLater(by: shift) : ride.later(by: shift)
        placeRides()
    }

    private func timetabled(_ ride: TransitSegmentInput, _ poll: Poll) -> Double? {
        poll.riding ? ride.arrivalStop?.arrivalMs ?? ride.endMs : ride.departureStop?.departureMs ?? ride.startMs
    }

    private mutating func placeRides() {
        guard let route, route.segments.count == inputs.count else {
            rides = []
            return
        }
        rides = inputs.enumerated().map { i, ride in
            ride.mode == "transit" && ride.departureStop != nil ? TransitProgress.rideStops(route, segmentIndex: i, segment: ride) : nil
        }
    }
}

private nonisolated extension WatchTransitStages.Poll {
    init?(stage: TransitStage) {
        switch stage {
        case .wait(let b), .missedVehicle(let b): self.init(index: b.segmentIndex, riding: false)
        case .riding(let ride): self.init(index: ride.segmentIndex, riding: true)
        default: return nil
        }
    }
}

private nonisolated extension TransitSegmentInput {
    func later(by ms: Double) -> TransitSegmentInput {
        var ride = self
        ride.startMs = startMs.map { $0 + ms }
        ride.endMs = endMs.map { $0 + ms }
        ride.departureStop = departureStop?.later(by: ms)
        ride.arrivalStop = arrivalStop?.later(by: ms)
        ride.intermediateStops = intermediateStops.map { $0.later(by: ms) }
        return ride
    }

    func arrivingLater(by ms: Double) -> TransitSegmentInput {
        var ride = self
        ride.endMs = endMs.map { $0 + ms }
        ride.arrivalStop?.arrivalMs = arrivalStop?.arrivalMs.map { $0 + ms }
        return ride
    }
}

private nonisolated extension TransitStopInput {
    func later(by ms: Double) -> TransitStopInput {
        var stop = self
        stop.arrivalMs = arrivalMs.map { $0 + ms }
        stop.departureMs = departureMs.map { $0 + ms }
        return stop
    }
}
