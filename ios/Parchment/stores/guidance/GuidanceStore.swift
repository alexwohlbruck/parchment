import CoreLocation
import Foundation
import Observation

/// Turn-by-turn guidance at app scope, as the web's `guidance.store.ts` for walking, cycling and driving legs: the
/// engine stepped on each fix and on a ticker, progress, rerouting, handoffs and arrival. It lives outside any view, so
/// it keeps guiding in the background.
@Observable
final class GuidanceStore {
    static let shared = GuidanceStore()

    /// One guided leg.
    struct Session: Equatable {
        var trip: TripOption
        var legIndex: Int
        var segments: [TimelineSegment]
        var route: NavRoute
        var startedAt: Date
        /// The destination's name, for the arrival panel and the lock screen.
        var destination: String?
        /// Premium's richer banner, steps and speech, read once when the leg starts.
        var richGuidance = false
        /// The leg ends at the traveller's saved home.
        var headingHome = false

        var mode: String { TravelMode.canonical(segments.first?.mode ?? "walking") }
        var durations: [Double] { segments.map(\.duration) }
    }

    private(set) var session: Session?
    private(set) var puck: PuckState?
    private(set) var summary: ProgressSummary?
    private(set) var status: GuidanceStatus = .navigating
    private(set) var isOffRoute = false
    private(set) var isLocationOff = false
    private(set) var handoff: Handoff?
    private(set) var arrivedAt: Date?
    /// Lanes for each step whose approach has tagged or painted arrows, per route.
    private(set) var lanePlans: [Int: LanePlan] = [:]
    /// Bumped when guidance ends on its own, so whoever shows it can leave.
    private(set) var endedOnItsOwn = 0

    var isActive: Bool { session != nil }
    var isWaitingForLocation: Bool { session != nil && puck == nil && status != .away }
    var isSignalLost: Bool { puck?.estimated == true }

    /// The next hazard worth a chip, while navigating on the route.
    var hazardAhead: (hazard: NavHazard, distance: Double)? {
        guard let session, let puck, puck.snapped, status == .navigating else { return nil }
        return Hazards.upcomingHazard(session.route, s: puck.s, speed: puck.speed)
    }
    var nextLeg: Int? {
        guard let session else { return nil }
        return continuation != nil ? session.legIndex : LegNavigation.nextNavigableLeg(session.trip, after: session.legIndex)
    }
    /// The rest of the leg after a stop added mid-trip, followed once the stop is reached.
    private(set) var continuation: [TimelineSegment]?

    /// What the puck is drawn as for the mode underway.
    func vehicle(allow3d: Bool) -> VehicleChoice {
        let mode = session.map { session in puck.flatMap { session.route.segment(at: $0.s)?.mode } ?? session.mode } ?? "walking"
        return VehicleIndicators.drawnVehicle(VehicleIndicators.choice(GuidanceSettingsStore.shared.guidance.vehicle, travelMode: mode),
                                              allow3d: allow3d)
    }

    /// The puck for a frame drawn between ticks.
    func framePuck() -> PuckState? { engine?.sample(clock) }

    /// Announcements, sound and speech hook in here once per tick and on events.
    @ObservationIgnored var voice: GuidanceVoice? = GuidanceVoiceController.shared

    @ObservationIgnored let location = GuidanceLocationSource()
    @ObservationIgnored private let background = GuidanceBackgroundSession.shared
    @ObservationIgnored private let reroutes = RerouteService.shared
    @ObservationIgnored private let liveActivity = GuidanceLiveActivity()
    @ObservationIgnored private let preferences = NavigationPreferencesStore.shared
    @ObservationIgnored private var engine: GuidanceEngine?
    @ObservationIgnored private var ticker: Task<Void, Never>?
    @ObservationIgnored private var endTimer: Task<Void, Never>?
    @ObservationIgnored private var lastFix: Fix?
    @ObservationIgnored private var joined = false
    @ObservationIgnored private var lastRerouteAt = -Double.infinity
    @ObservationIgnored private var rerouting = false
    @ObservationIgnored private var slowFor = 0.0
    @ObservationIgnored private var lastTick: Double?
    @ObservationIgnored private var settledHandoffs: Set<Int> = []
    @ObservationIgnored private var foreground = true
    @ObservationIgnored private var locationOffSince: Date?
    @ObservationIgnored private var laneTries: [Int: Date] = [:]

    /// Re-plans while off route, at most this often.
    static let rerouteGap: TimeInterval = 10
    /// Final arrival ends guidance after this long.
    static let autoEndDelay: TimeInterval = 8
    /// Waiting at a leg end for Continue, before guidance ends.
    static let legEndTimeout: TimeInterval = 15 * 60
    /// Location turned off, before guidance ends.
    static let locationOffTimeout: TimeInterval = 30 * 60

    private var clock: Double { Date().timeIntervalSince1970 }

    init() {
        location.onFix = { [weak self] in self?.receive($0) }
        location.onAuthorizationChange = { [weak self] in self?.authorizationChanged($0) }
    }

    // MARK: Starting and stopping

    /// Starts guiding a leg: location, the background session and the lock-screen card. Permission is already settled.
    func start(trip: TripOption, legIndex: Int) {
        stop(silently: true)
        let segments = LegNavigation.segments(trip, legIndex: legIndex)
        guard !segments.isEmpty else { return }
        let route = NavRoute(segments.map(NavSegmentInput.init))
        let destination = segments.last.flatMap { ($0.end ?? $0.raw["end"])?["label"]?.stringValue }
        let next = Session(trip: trip, legIndex: legIndex, segments: segments, route: route, startedAt: .now, destination: destination,
                           richGuidance: AuthStore.shared.hasPermission(.only(.premiumNavigation)),
                           headingHome: GuidanceDisplay.endsAtHome(route.points.last, home: Self.home))
        session = next
        setLanes(from: route)
        engine = GuidanceEngine(route)
        status = .navigating
        location.start(mode: next.mode)
        background.start()
        liveActivity.start(destination: destination ?? t("guidance.arrival.destination"), mode: next.mode)
        voice?.started(next)
        GuidanceSnapshot.write(next)
        startTicker()
        #if DEBUG
        if let speed = LaunchOptions.simulate { replay(route, speed: speed) }
        #endif
    }

    /// Ends guidance and releases everything it held.
    func stop(silently: Bool = false) {
        ticker?.cancel()
        endTimer?.cancel()
        ticker = nil
        endTimer = nil
        guard session != nil else { return }
        location.stop()
        background.stop()
        liveActivity.end(immediately: true)
        voice?.stopped()
        GuidanceSnapshot.clear()
        session = nil
        engine = nil
        puck = nil
        summary = nil
        handoff = nil
        arrivedAt = nil
        lanePlans = [:]
        laneTries = [:]
        continuation = nil
        lastFix = nil
        joined = false
        isOffRoute = false
        isLocationOff = false
        rerouting = false
        slowFor = 0
        lastTick = nil
        settledHandoffs = []
        lastRerouteAt = -.infinity
        status = .navigating
    }

    /// Moves on to the next leg after arriving at a stop.
    func continueToNextLeg() {
        guard let session, let next = nextLeg else { return }
        if let rest = continuation {
            continuation = nil
            return follow(rest, in: session)
        }
        start(trip: session.trip, legIndex: next)
    }

    /// The app came to the front or went to the back: the ticker runs at 250 ms to feed the drawn frame, else at 1 s.
    func setForeground(_ isForeground: Bool) {
        foreground = isForeground
        guard session != nil else { return }
        startTicker()
        if isForeground { tick() }
    }

    private func startTicker() {
        ticker?.cancel()
        ticker = Task { [weak self] in
            while !Task.isCancelled {
                let interval = (self?.foreground ?? true) ? 250 : 1000
                try? await Task.sleep(for: .milliseconds(interval))
                self?.tick()
            }
        }
    }

    // MARK: Fixes

    private func receive(_ location: CLLocation) {
        guard let engine, session != nil else { return }
        let fix = Fix(t: location.timestamp.timeIntervalSince1970,
                      position: Coordinates(lat: location.coordinate.latitude, lng: location.coordinate.longitude),
                      accuracy: location.horizontalAccuracy,
                      speed: location.speed >= 0 ? location.speed : nil,
                      heading: location.course >= 0 ? location.course : nil)
        lastFix = fix
        if !joined { join(fix) }
        engine.pushFix(fix, now: clock)
        if isLocationOff {
            isLocationOff = false
            locationOffSince = nil
        }
        if !foreground { tick() }
    }

    /// On the first fix: follow the route, join it with a reroute, or say the traveller is away.
    private func join(_ fix: Fix) {
        guard let session else { return }
        joined = true
        switch StartCorridor.joinPlan(session.segments.map(RouteSegment.init), position: fix.position, accuracy: fix.accuracy) {
        case .onRoute: break
        case .join(let index):
            reroute(segmentIndex: index, from: fix)
        case .away:
            status = .away
        }
    }

    private func authorizationChanged(_ status: CLAuthorizationStatus) {
        guard session != nil else { return }
        if status == .denied || status == .restricted {
            isLocationOff = true
            locationOffSince = locationOffSince ?? .now
        } else if isLocationOff {
            joined = false
        }
    }

    // MARK: Progress

    private func tick() {
        guard let session, let engine else { return }
        let now = clock
        let dt = lastTick.map { now - $0 } ?? 0
        lastTick = now
        if let since = locationOffSince, Date.now.timeIntervalSince(since) > Self.locationOffTimeout { return endOnItsOwn() }
        guard let puck = engine.sample(now) else { return }
        self.puck = puck
        let summary = GuidanceDisplay.summarize(session.route, puck, durations: session.durations)
        self.summary = summary
        isOffRoute = engine.isOffRoute
        guard status != .arrived, status != .away else { return publish() }

        if isOffRoute, !rerouting, now - lastRerouteAt >= Self.rerouteGap, let index = session.route.segment(at: puck.s)?.index {
            let origin = Reroute.puckOrigin(puck)
            reroute(segmentIndex: index, from: lastFix ?? Fix(t: now, position: origin.position, accuracy: 10, speed: origin.speed,
                                                                 heading: origin.heading))
        }

        if GuidanceDisplay.hasArrived(session.route, puck, fix: lastFix, nowSec: now) { return arrive() }

        slowFor = Handoffs.slowDuration(slowFor, speed: puck.speed, dtSec: dt)
        let due = Handoffs.due(session.route, puck, session.segments.map(HandoffSegment.init), slowForSec: slowFor)
        let change = Handoffs.transition(shown: handoff, due: due, settled: settledHandoffs)
        if let settle = change.settle {
            settledHandoffs.insert(settle)
            handoff = nil
        }
        if let show = change.show {
            handoff = show
            voice?.handoff(show)
        }
        voice?.tick(self, now: now)
        publish()
    }

    /// Updates the lock-screen card from the current progress.
    private func publish() {
        guard let session else { return }
        liveActivity.update(GuidanceActivityContent.make(
            status: activityStatus, summary: summary, route: session.route, puck: puck,
            arrival: Date.now.addingTimeInterval(summary?.remainingSeconds ?? 0),
            muted: voice?.isMuted(session.mode) ?? false
        ))
    }

    private var activityStatus: GuidanceActivityAttributes.Status {
        if isLocationOff { return .locationOff }
        switch status {
        case .arrived: return .arrived
        case .away: return .away
        case .rerouting: return .rerouting
        case .navigating: return isOffRoute ? .offRoute : isSignalLost ? .signalLost : .navigating
        }
    }

    // MARK: Rerouting

    private func reroute(segmentIndex: Int, from fix: Fix) {
        guard let session, session.segments.indices.contains(segmentIndex),
              let destination = session.segments[segmentIndex].geometry.last
        else { return }
        let mode = session.segments[segmentIndex].mode
        guard Reroute.canReroute(mode) else { return }
        rerouting = true
        lastRerouteAt = clock
        status = .rerouting
        voice?.rerouting()
        let preferences = routingPreferences(for: mode)
        Task { [weak self, reroutes] in
            let fresh = try? await reroutes.reroute(position: fix.position, heading: fix.heading, speed: fix.speed,
                                                     destination: destination, mode: mode, preferences: preferences)
            guard let self, let current = self.session, current.startedAt == session.startedAt else { return }
            self.rerouting = false
            if self.status == .rerouting { self.status = .navigating }
            guard let fresh else { return }
            self.splice(fresh, at: segmentIndex, into: current)
        }
    }

    func routingPreferences(for mode: String) -> JSONValue {
        preferences.routing.forMode(mode == "cycling" ? SelectedMode.biking : mode)
    }

    /// Follows another way to the end of segment `segmentIndex`, as picked from the faster-route offer.
    func takeAlternative(_ fresh: [String: JSONValue], at segmentIndex: Int) {
        guard let session, session.segments.indices.contains(segmentIndex) else { return }
        splice(fresh, at: segmentIndex, into: session)
    }

    private func splice(_ fresh: [String: JSONValue], at segmentIndex: Int, into session: Session) {
        reshape(Reroute.splice(session.segments, replaced: segmentIndex, fresh: fresh), in: session)
    }

    /// Guides along `segments` in place of the leg's, keeping the session.
    private func reshape(_ segments: [TimelineSegment], in session: Session) {
        var current = session
        current.segments = segments
        current.route = NavRoute(segments.map(NavSegmentInput.init))
        current.destination = segments.last.flatMap { ($0.end ?? $0.raw["end"])?["label"]?.stringValue } ?? session.destination
        self.session = current
        setLanes(from: current.route)
        engine?.setRoute(current.route)
        if let lastFix { engine?.pushFix(lastFix, now: clock) }
        GuidanceSnapshot.write(current)
    }

    /// Picks up the rest of the leg after a stop: guidance from the stop on, as a fresh stretch.
    private func follow(_ segments: [TimelineSegment], in session: Session) {
        endTimer?.cancel()
        status = .navigating
        arrivedAt = nil
        handoff = nil
        settledHandoffs = []
        reshape(segments, in: session)
        if let current = self.session { voice?.started(current) }
    }

    /// Heads to `stop` first; the rest of the leg becomes the next leg.
    func addStop(_ stop: AddedStop) async -> Bool {
        guard let session, let puck, let index = session.route.segment(at: puck.s)?.index, session.segments.indices.contains(index),
              let end = session.segments[index].geometry.last, Reroute.canReroute(session.segments[index].mode)
        else { return false }
        let mode = session.segments[index].mode
        let origin = Reroute.puckOrigin(puck)
        let preferences = routingPreferences(for: mode)
        async let toStop = reroutes.reroute(position: origin.position, heading: origin.heading, speed: origin.speed,
                                            destination: stop.location, mode: mode, preferences: preferences)
        async let fromStop = reroutes.reroute(position: stop.location, heading: nil, speed: nil, destination: end, mode: mode,
                                              preferences: preferences)
        guard let to = try? await toStop, let from = try? await fromStop, self.session?.startedAt == session.startedAt,
              let current = self.session, let split = Reroute.splitAtStop(current.segments, index: index, toStop: to, fromStop: from, stop: stop)
        else { return false }
        continuation = split.continuation + (continuation ?? [])
        reshape(split.leg, in: current)
        return true
    }

    /// Heads for another bike share station: both segments meeting at `boundary` replanned around it.
    func switchDock(at boundary: Int, to station: StationSwitch) async -> Bool {
        guard let session, let puck, session.segments.indices.contains(boundary + 1),
              let end = session.segments[boundary + 1].geometry.last
        else { return false }
        let before = session.segments[boundary].mode, after = session.segments[boundary + 1].mode
        let origin = Reroute.puckOrigin(puck)
        async let into = reroutes.reroute(position: origin.position, heading: origin.heading, speed: origin.speed,
                                          destination: station.location, mode: before, preferences: routingPreferences(for: before))
        async let outOf = reroutes.reroute(position: station.location, heading: nil, speed: nil, destination: end, mode: after,
                                           preferences: routingPreferences(for: after))
        guard let toStation = try? await into, let fromStation = try? await outOf, let current = self.session,
              current.startedAt == session.startedAt
        else { return false }
        reshape(DockWatch.switchStation(current.segments, boundary: boundary, intoStation: toStation, outOfStation: fromStation,
                                        station: station), in: current)
        voice?.announce(.dockSwitch(station: station.name))
        return true
    }

    /// Ends the current ride at `lot` and walks the rest of the way.
    func parkAt(_ lot: AddedStop) async -> Bool {
        guard let session, let puck, let index = session.route.segment(at: puck.s)?.index,
              let target = Parking.destination(session.segments, index: index)
        else { return false }
        let origin = Reroute.puckOrigin(puck)
        let rideMode = target.vehicle.parking.rideMode
        async let toLot = reroutes.reroute(position: origin.position, heading: origin.heading, speed: origin.speed,
                                           destination: lot.location, mode: rideMode, preferences: routingPreferences(for: rideMode))
        async let walk = reroutes.reroute(position: lot.location, heading: nil, speed: nil, destination: target.location, mode: "walking",
                                          preferences: routingPreferences(for: "walking"))
        guard let ride = try? await toLot, let onFoot = try? await walk, let current = self.session, current.startedAt == session.startedAt
        else { return false }
        reshape(Reroute.parkAndWalk(current.segments, index: index, toLot: ride, walk: onFoot, lot: lot), in: current)
        return true
    }

    private static var home: Coordinates? {
        BookmarksStore.shared.bookmarks.first { $0.frequentType == .home }.flatMap { b in b.lat.flatMap { lat in b.lng.map { Coordinates(lat: lat, lng: $0) } } }
    }

    /// The next maneuver as rich guidance describes it, for premium travellers.
    var nextInstruction: RichInstruction? {
        guard let session, session.richGuidance, let puck, let next = summary?.next else { return nil }
        return RichInstructions.instruction(session.route, next, InstructionContext(from: puck.s, speed: puck.speed, lanes: lanePlans[next.index]))
    }

    // MARK: Lanes

    /// The next turn's lanes, once it's close enough to show (`InstructionCard.vue`).
    var lanesAhead: LanePlan? {
        guard let next = summary?.next, let distance = summary?.distanceToNext, let puck,
              distance <= max(Self.lanesShowMeters, puck.speed * Self.lanesShowSeconds) else { return nil }
        return lanePlans[next.index]
    }

    private static let lanesShowMeters = 500.0
    private static let lanesShowSeconds = 30.0
    private static let lanesLookWithin = 800.0
    private static let lanesApproach = 20.0
    private static let lanesRetry: TimeInterval = 2

    /// Reads the painted arrows before the next driving turn once its tiles are in (`useLaneGuidance.ts`).
    func lookForLanes(_ glyphsNear: (Coordinates) -> [RoadGlyph]) {
        guard let route = session?.route, let next = summary?.next, let distance = summary?.distanceToNext, distance <= Self.lanesLookWithin,
              lanePlans[next.index] == nil, TravelMode.canonical(route.segment(at: next.startDistance)?.mode ?? "") == "driving"
        else { return }
        if let last = laneTries[next.index], Date.now.timeIntervalSince(last) < Self.lanesRetry { return }
        laneTries[next.index] = .now
        let at = route.point(at: next.startDistance)
        let bearing = route.bearing(at: max(0, next.startDistance - Self.lanesApproach))
        if let plan = Lanes.lanePlan(glyphsNear(at), at: at, bearing: bearing, kind: next.instruction.kind) { lanePlans[next.index] = plan }
    }

    private func setLanes(from route: NavRoute) {
        lanePlans = Dictionary(route.steps.compactMap { step in step.lanePlan.map { (step.index, $0) } }, uniquingKeysWith: { first, _ in first })
        laneTries = [:]
    }

    // MARK: Arriving

    private func arrive() {
        status = .arrived
        arrivedAt = .now
        handoff = nil
        voice?.arrived()
        publish()
        liveActivity.end(immediately: false)
        endTimer?.cancel()
        let delay = nextLeg == nil ? Self.autoEndDelay : Self.legEndTimeout
        endTimer = Task { [weak self] in
            try? await Task.sleep(for: .seconds(delay))
            guard !Task.isCancelled else { return }
            self?.endOnItsOwn()
        }
    }

    private func endOnItsOwn() {
        stop()
        endedOnItsOwn += 1
    }

    #if DEBUG
    @ObservationIgnored private var replayTask: Task<Void, Never>?

    /// Drives the route the way a car, bike or walker would, a fix a second at `speed` times real time, bypassing
    /// Core Location.
    private func replay(_ route: NavRoute, speed: Double) {
        location.stop()
        let start = clock * 1000
        let track = RouteDrive.synthesize(route, fallbackMode: session?.mode ?? "driving", startTimeMs: start)
        let startedAt = session?.startedAt
        replayTask?.cancel()
        replayTask = Task { [weak self] in
            var elapsed = 0.0
            while !Task.isCancelled, let point = SimPoint.at(track, timeMs: start + elapsed * 1000) {
                guard let self, self.session?.startedAt == startedAt else { return }
                self.receive(CLLocation(coordinate: CLLocationCoordinate2D(latitude: point.lat, longitude: point.lng), altitude: 0,
                                        horizontalAccuracy: 5, verticalAccuracy: 5, course: point.heading ?? -1, speed: point.speed,
                                        timestamp: Date()))
                if point.timeMs >= (track.last?.timeMs ?? 0) { return }
                elapsed += speed
                try? await Task.sleep(for: .seconds(1))
            }
        }
    }
    #endif
}

/// What the voice layer hears from guidance.
@MainActor
protocol GuidanceVoice: AnyObject {
    func started(_ session: GuidanceStore.Session)
    func stopped()
    func tick(_ store: GuidanceStore, now: Double)
    func rerouting()
    func arrived()
    func handoff(_ handoff: Handoff)
    func announce(_ announcement: Announcement)
    func isMuted(_ mode: String) -> Bool
}
