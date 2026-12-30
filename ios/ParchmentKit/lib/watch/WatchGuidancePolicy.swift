import Foundation

/// 31k's rules for guidance on the watch: its sound, battery, who guides, and when ownership moves.
public nonisolated enum WatchGuidancePolicy {
    /// The phone out of reach this long while it guides: the watch takes over.
    public static let takeOverAfter: TimeInterval = 30
    /// The phone yields to a returning watch only when it has stayed within this many metres…
    public static let yieldRadius = 50.0
    /// …over this long.
    public static let yieldWindow: TimeInterval = 120
    /// Walking fixes this far apart while saving battery.
    public static let savingWalkInterval: TimeInterval = 4

    public enum Battery: Equatable, Sendable {
        case normal
        /// Below 20 %: taps only, sparser walking fixes.
        case saving
        /// Below 10 %: guidance goes to the phone when it's in reach.
        case critical
    }

    public static func battery(percent: Int?) -> Battery {
        guard let percent else { return .normal }
        return percent < 10 ? .critical : percent < 20 ? .saving : .normal
    }

    /// Recheck on every reconnect. The watch may already have crossed the threshold while alone.
    public static func ownerWhenLinked(battery: Battery, retrace: Bool) -> GuidanceOwner {
        if retrace { return .none }
        return battery == .critical ? .phone : .watch
    }

    /// The sound in force: the user's choice, else voice with headphones and taps without; saving battery drops voice.
    public static func voice(chosen: WatchVoice?, headphones: Bool, battery: Battery) -> WatchVoice {
        let voice = chosen ?? (headphones ? .all : .taps)
        return battery != .normal && voice == .all ? .taps : voice
    }

    /// *Guide on* before the user picks: the watch on foot and by bike, the phone in a car or on transit.
    public static func defaultOwner(_ mode: String) -> GuidanceOwner {
        switch TravelMode.canonical(mode) {
        case "walking", "cycling": .watch
        default: .phone
        }
    }

    /// *Continue on this watch* before the user picks: on for walking and cycling; the phone is usually in the car.
    public static func continuesOnWatchByDefault(_ mode: String) -> Bool {
        defaultOwner(mode) == .watch
    }

    public static func takesOver(phoneAwayFor seconds: TimeInterval, enabled: Bool) -> Bool {
        enabled && seconds >= takeOverAfter
    }

    /// The phone yields to the watch when it hasn't moved more than 50 m in the last 2 minutes: it was left behind.
    public static func phoneYields(_ track: [(at: Date, position: Coordinates)], now: Date) -> Bool {
        let recent = track.filter { now.timeIntervalSince($0.at) <= yieldWindow }
        guard let latest = recent.last else { return true }
        return recent.allSatisfy { $0.position.meters(to: latest.position) <= yieldRadius }
    }

    /// The least time between walking fixes; nil leaves the cadence to the mode.
    public static func minFixInterval(mode: String, battery: Battery) -> TimeInterval? {
        TravelMode.canonical(mode) == "walking" && battery != .normal ? savingWalkInterval : nil
    }
}

/// *Head back to the route* with no connection (E9): which way the nearest point of the route ahead lies, and how far.
public nonisolated struct BackToRoute: Equatable, Sendable {
    public var bearing: Double
    public var distance: Double

    public init(bearing: Double, distance: Double) {
        self.bearing = bearing
        self.distance = distance
    }

    public static func toward(_ route: NavRoute, from position: Coordinates, s: Double) -> BackToRoute? {
        let ahead = route.points.indices.filter { route.cumulative[$0] >= s }
        guard let nearest = ahead.min(by: { route.points[$0].meters(to: position) < route.points[$1].meters(to: position) }) else { return nil }
        let target = route.points[nearest]
        return BackToRoute(bearing: Geodesy.bearingDeg(position, target), distance: position.meters(to: target))
    }
}

/// 31c's state from the watch's own engine, worded as the phone's banner words it.
public nonisolated enum WatchLocalGuidance {
    public struct Tick {
        public var route: NavRoute
        public var puck: PuckState?
        public var summary: ProgressSummary?
        public var destination: String
        public var mode: String
        public var status: GuidanceActivityAttributes.Status
        public var muted: Bool
        public var cue: WatchGuidanceState.Cue?
        public var metric: Bool
        public var now: Date
        public var transit: WatchTransitStages?
        public var handoff: Handoff?

        public init(route: NavRoute, puck: PuckState?, summary: ProgressSummary?, destination: String, mode: String,
                    status: GuidanceActivityAttributes.Status, muted: Bool, cue: WatchGuidanceState.Cue?, metric: Bool, now: Date,
                    transit: WatchTransitStages? = nil, handoff: Handoff? = nil) {
            self.route = route
            self.puck = puck
            self.summary = summary
            self.destination = destination
            self.mode = mode
            self.status = status
            self.muted = muted
            self.cue = cue
            self.metric = metric
            self.now = now
            self.transit = transit
            self.handoff = handoff
        }
    }

    public static func state(_ tick: Tick) -> WatchGuidanceState {
        var content = GuidanceActivityContent.make(
            status: tick.status, summary: tick.summary, route: tick.route, puck: tick.puck,
            arrival: tick.now.addingTimeInterval(tick.summary?.remainingSeconds ?? 0), muted: tick.muted, destination: tick.destination,
            metric: tick.metric
        )
        if let puck = tick.puck { content.progress = GuidanceActivityProgress.route(travelled: puck.s, length: tick.route.length) }
        if let transit = tick.transit, let stage = transit.stage {
            GuidanceActivityContent.addTransit(&content, stage: stage, segments: transit.inputs,
                                               worded: tick.status != .rerouting, nowMs: tick.now.timeIntervalSince1970 * 1000)
        }
        if let handoff = tick.handoff, tick.status == .navigating { GuidanceActivityContent.addHandoff(&content, handoff) }
        let then = tick.summary?.then.map {
            ($0.instruction.kind.rawValue, GuidanceText.nextRoad(tick.route, $0, s: tick.puck?.s ?? 0, destination: tick.destination))
        }
        var state = WatchGuidanceState(content, destination: tick.destination, mode: tick.mode, then: content.transit == nil && content.handoff == nil ? then : nil,
                                       lanes: content.transit == nil && content.handoff == nil ? lanesAhead(tick) : nil, cue: tick.cue, sentAt: tick.now)
        if content.transit != nil, tick.transit?.live == false { state.scheduled = true }
        return state
    }

    /// The planner's lanes for the next turn, once it's close enough to show them, as the phone's banner does.
    static func lanesAhead(_ tick: Tick) -> LanePlan? {
        guard tick.status == .navigating, let next = tick.summary?.next, let plan = next.lanePlan, let distance = tick.summary?.distanceToNext,
              Lanes.showsAhead(distance: distance, speed: tick.puck?.speed ?? 0) else { return nil }
        return Lanes.actionable(plan, next.instruction.kind)
    }

    /// The status the card shows: rerouting while a request is out, off route while it can't be, else on the way.
    public static func status(arrived: Bool, rerouting: Bool, offRoute: Bool, signalLost: Bool) -> GuidanceActivityAttributes.Status {
        if arrived { return .arrived }
        if rerouting { return .rerouting }
        if offRoute { return .offRoute }
        return signalLost ? .signalLost : .navigating
    }
}
