import CoreLocation
import Foundation
import Observation
import ParchmentKit
import UIKit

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
        /// Started from free roam, which arriving offers to go back to.
        var roamMode: FreeMode?
        /// Segments travelled before a reshape dropped them from `segments`, for the live timeline.
        var passedSegments: [TimelineSegment] = []

        var mode: String { TravelMode.canonical(segments.first?.mode ?? "walking") }
        var destinationPlace: Place? { segments.last.flatMap { ($0.end ?? $0.raw["end"])?["place"]?.decode(Place.self) } }
        var durations: [Double] { segments.map(\.duration) }
    }

    private(set) var session: Session?
    private(set) var puck: PuckState?
    private(set) var summary: ProgressSummary?
    private(set) var status: GuidanceStatus = .navigating
    private(set) var isOffRoute = false
    private(set) var isLocationOff = false
    /// Set while the traveller should turn round: facing away at the start, or heading the wrong way.
    private(set) var turnAround: TurnAroundCue?
    private(set) var handoff: Handoff?
    private(set) var arrivedAt: Date?
    /// Where the rider is on a transit ride: to the stop, waiting, aboard or past the plan.
    private(set) var transit: TransitStage?
    /// Where on the ride the rider is reckoned to be, for when fixes can't say.
    private(set) var rideEstimate: RideEstimate?
    /// Moving a missed ride onto a later run.
    private(set) var rebooking = false
    /// Lanes for each step whose approach has tagged or painted arrows, per route.
    private(set) var lanePlans: [Int: LanePlan] = [:]
    /// Bumped when guidance ends on its own, so whoever shows it can leave.
    private(set) var endedOnItsOwn = 0
    /// The place to show when guidance ended on its own after the last leg's arrival.
    private(set) var endedAtPlace: Place?

    /// Free roam: guidance with no destination, along the path ahead.
    struct Roam: Equatable {
        var mode: FreeMode
        var horizon: NavRoute?
        var startedAt: Date
        var travelledMeters = 0.0
    }

    private(set) var roam: Roam?

    var isActive: Bool { session != nil || roam != nil }
    var isWaitingForLocation: Bool { isActive && puck == nil && status != .away }
    /// The line the engine follows: the route, or in free roam the path ahead.
    var followed: NavRoute? { session?.route ?? roam?.horizon }
    var travelMode: String? { session?.mode ?? roam?.mode.rawValue }
    var isSignalLost: Bool { puck?.estimated == true }
    /// Check on asynchronous completions too, even between ticks.
    var hasRoutingPosition: Bool { !isLocationOff && !isSignalLost && engine?.isLost(clock) != true }

    /// The next hazard worth a chip, while navigating on the route.
    var hazardAhead: (hazard: NavHazard, distance: Double)? {
        guard let route = followed, let puck, puck.snapped, status == .navigating else { return nil }
        return Hazards.upcomingHazard(route, s: puck.s, speed: puck.speed)
    }
    var nextLeg: Int? {
        guard let session else { return nil }
        return continuation != nil ? session.legIndex : LegNavigation.nextNavigableLeg(session.trip, after: session.legIndex)
    }
    /// The rest of the leg after a stop added mid-trip, followed once the stop is reached.
    private(set) var continuation: [TimelineSegment]?

    /// What the puck is drawn as for the mode underway.
    func vehicle(allow3d: Bool) -> VehicleChoice {
        let mode = session.map { session in puck.flatMap { session.route.segment(at: $0.s)?.mode } ?? session.mode } ?? travelMode ?? "walking"
        return VehicleIndicators.drawnVehicle(VehicleIndicators.choice(GuidanceSettingsStore.shared.guidance.vehicle, travelMode: mode),
                                              allow3d: allow3d)
    }

    /// The puck for a frame drawn between ticks.
    func framePuck() -> PuckState? { isLocationOff ? puck : engine?.sample(clock) }
    private(set) var measuredSpeed = MeasuredSpeed()
    /// When the last fix was taken, in seconds.
    var lastFixTime: Double? { lastFix?.t }

    /// Announcements, sound and speech hook in here once per tick and on events.
    @ObservationIgnored var voice: GuidanceVoice? = GuidanceVoiceController.shared

    @ObservationIgnored let location = GuidanceLocationSource()
    @ObservationIgnored private let motion = GuidanceMotionSource()
    let stationGuide = StationGuideStore()
    @ObservationIgnored private let background = GuidanceBackgroundSession.shared
    @ObservationIgnored private let reroutes = RerouteService.shared
    @ObservationIgnored private let corridor = TripCorridor()
    @ObservationIgnored private var corridorCheckedAt = -Double.infinity
    @ObservationIgnored private let liveActivity = GuidanceLiveActivity()
    @ObservationIgnored private let preferences = NavigationPreferencesStore.shared
    @ObservationIgnored private var engine: GuidanceEngine?
    @ObservationIgnored private var ticker: Task<Void, Never>?
    @ObservationIgnored private var endTimer: Task<Void, Never>?
    @ObservationIgnored private var lastFix: Fix?
    @ObservationIgnored private let fixGate = FixGate()
    @ObservationIgnored private var joined = false
    @ObservationIgnored private var lastRerouteAt = -Double.infinity
    @ObservationIgnored private var rerouting = false
    @ObservationIgnored private var slowFor = 0.0
    @ObservationIgnored private var lastTick: Double?
    @ObservationIgnored private var settledHandoffs: Set<Int> = []
    @ObservationIgnored private var foreground = true
    @ObservationIgnored private var locationOffSince: Date?
    @ObservationIgnored private var laneTries: [Int: Date] = [:]
    @ObservationIgnored private var hazardWatch = HazardWatch()
    @ObservationIgnored private(set) var transitInputs: [TransitSegmentInput] = []
    @ObservationIgnored private var stationSegments: [StationGuidance.Segment] = []
    /// The phone's front-back tilt, degrees: 0 flat, 90 upright.
    @ObservationIgnored private var tilt: Double?
    @ObservationIgnored private var facingFilter = FacingFilter()
    @ObservationIgnored private var turnAroundWatch: TurnAroundWatch?
    @ObservationIgnored private var lastFacing: (t: Double, facing: Facing?)?
    @ObservationIgnored private var rides: [[RideStop]?] = []
    @ObservationIgnored private var furthestS = 0.0
    @ObservationIgnored private var spokenTransit: Set<String> = []
    @ObservationIgnored private var ride: (segment: Int, estimator: RideEstimator)?
    @ObservationIgnored private var alightWatch = AlightWatch()
    /// The feed's latest on the run being ridden: where it is, and its times at the `known` stops.
    @ObservationIgnored private var rideRun: (segment: Int, run: VehicleCandidate, known: Set<String>)?
    /// Debug builds: a recorder for each ride, so real rides can be replayed in tests.
    @ObservationIgnored var rideTraces: (() -> RideTraceRecorder?)?
    @ObservationIgnored private var rideTrace: RideTraceRecorder?
    @ObservationIgnored private var gpsCadence = GpsCadence()
    /// Rides whose boarding has been squared with the plan.
    @ObservationIgnored private var boarded: Set<Int> = []
    @ObservationIgnored private var lastRoamPosition: Coordinates?
    @ObservationIgnored private var horizonPending = false
    @ObservationIgnored private var nextHorizonAt = Date.distantPast
    @ObservationIgnored private let defaults = UserDefaults.standard

    /// Re-plans while off route, at most this often.
    static let rerouteGap: TimeInterval = 10
    /// How often the corridor is checked against the route ahead.
    static let corridorCheckGap: TimeInterval = 30
    /// Farther than this from the server's route, the driver has gone on past where it leaves the local one.
    private static let serverRouteReachMetres = 60.0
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
        motion.onSample = { [weak self] sample, linear in
            guard self?.isLocationOff == false else { return }
            self?.engine?.pushMotion(sample, linearAcceleration: linear)
            self?.rideTrace?.motion(sample)
            let up = sample.accelWithGravity
            self?.tilt = atan2(up.y, up.z) * 180 / .pi
        }
        stationGuide.onStep = { [weak self] in self?.voice?.announce(.stationStep(text: $0)) }
        WatchLinkService.shared.alertActivity = { [weak self] in self?.liveActivity.alert($0) }
        #if DEBUG
        rideTraces = RideTraceFiles.open
        #endif
    }

    // MARK: Starting and stopping

    /// Starts guiding a leg: location, the background session and the lock-screen card. Permission is already settled.
    func start(trip: TripOption, legIndex: Int) {
        stop(silently: true)
        fixGate.reset()
        endedAtPlace = nil
        let segments = LegNavigation.segments(trip, legIndex: legIndex)
        guard !segments.isEmpty else { return }
        let route = NavRoute(segments.map(NavSegmentInput.init))
        let destination = segments.last.flatMap { ($0.end ?? $0.raw["end"])?["label"]?.stringValue }
        let next = Session(trip: trip, legIndex: legIndex, segments: segments, route: route, startedAt: .now, destination: destination,
                           richGuidance: AuthStore.shared.hasPermission(.only(.premiumNavigation)),
                           headingHome: GuidanceDisplay.endsAtHome(route.points.last, home: Self.home))
        session = next
        TripMemoryService.record(trip, segments: segments)
        setLanes(from: route)
        placeRides(next)
        engine = GuidanceEngine(route)
        turnAroundWatch = TurnAroundWatch()
        status = .navigating
        location.start(mode: next.mode)
        motion.start()
        background.start()
        liveActivity.start(destination: destination ?? t("guidance.arrival.destination"), mode: next.mode)
        voice?.started(next)
        GuidanceSnapshot.write(next)
        corridor.clear()
        corridor.follow(route, s: 0)
        corridorCheckedAt = clock
        startTicker()
        #if DEBUG
        if let speed = DeveloperSettings.shared.replaySpeed { replay(route, speed: speed) }
        #endif
    }

    /// Ends guidance and releases everything it held.
    func stop(silently: Bool = false) {
        ticker?.cancel()
        endTimer?.cancel()
        ticker = nil
        endTimer = nil
        guard isActive else { return }
        location.stop()
        motion.stop()
        stationGuide.reset()
        background.stop()
        liveActivity.end(immediately: true)
        WatchLinkService.shared.guidanceEnded()
        voice?.stopped()
        GuidanceSnapshot.clear()
        RoutePrefetchService.shared.stop()
        corridor.clear()
        session = nil
        roam = nil
        engine = nil
        puck = nil
        summary = nil
        turnAround = nil
        turnAroundWatch = nil
        handoff = nil
        arrivedAt = nil
        lanePlans = [:]
        laneTries = [:]
        continuation = nil
        transit = nil
        transitInputs = []
        rides = []
        furthestS = 0
        spokenTransit = []
        leaveRide()
        rideRun = nil
        boarded = []
        gpsCadence.reset()
        lastFix = nil
        measuredSpeed = MeasuredSpeed()
        joined = false
        isOffRoute = false
        isLocationOff = false
        locationOffSince = nil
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
        guard isActive else { return }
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
        guard isActive, self.location.authorization != .denied, self.location.authorization != .restricted else { return }
        let fix = Fix(t: location.timestamp.timeIntervalSince1970,
                      position: Coordinates(lat: location.coordinate.latitude, lng: location.coordinate.longitude),
                      accuracy: location.horizontalAccuracy,
                      speed: location.speed >= 0 ? location.speed : nil,
                      heading: location.course >= 0 ? location.course : nil)
        if TravelMode.canonical(session?.route.segment(at: puck?.s ?? 0)?.mode ?? travelMode ?? "") == "driving",
           !(-0.25...5).contains(clock - fix.t) { return }
        if engine?.consumeFrozenDrivingFix(fix, now: clock) == true {
            tick()
            return
        }
        guard plausible(fix) else { return }
        measuredSpeed.push(fix, uncertainty: location.speedAccuracy, now: clock)
        lastFix = fix
        WatchLinkService.shared.trackPhone(fix.position)
        guard let engine else { return extendHorizon() }
        if !joined { join(fix) }
        engine.pushFix(fix, now: clock)
        if isLocationOff {
            isLocationOff = false
            locationOffSince = nil
        }
        if !foreground { tick() }
    }

    /// The gate knows how cars move; a ride's estimate and a walk's own filter want even the rough fixes it turns away.
    private func plausible(_ fix: Fix) -> Bool {
        let mode = session.map { $0.route.segment(at: puck?.s ?? 0)?.mode ?? $0.mode } ?? roam?.mode.rawValue ?? "driving"
        if TravelMode.canonical(mode) == "driving" { return fixGate.push(fix).moved }
        fixGate.reset()
        return true
    }

    /// On the first fix: follow the route, join it with a reroute, or say the traveller is away.
    private func join(_ fix: Fix) {
        guard let session else { return }
        joined = true
        switch StartCorridor.joinPlan(session.segments.map(RouteSegment.init), position: fix.position, accuracy: fix.accuracy) {
        case .onRoute: break
        case .join(let index):
            reroute(segmentIndex: index, from: fix, local: false)
        case .away:
            status = .away
        }
    }

    private func authorizationChanged(_ status: CLAuthorizationStatus) {
        guard isActive else { return }
        if status == .denied || status == .restricted {
            measuredSpeed = MeasuredSpeed()
            isLocationOff = true
            locationOffSince = locationOffSince ?? .now
        } else if isLocationOff {
            joined = false
        }
    }

    // MARK: Progress

    private func tick() {
        if roam != nil { return refreshRoam() }
        guard let session, let engine else { return }
        let now = clock
        let dt = lastTick.map { now - $0 } ?? 0
        lastTick = now
        if let since = locationOffSince, Date.now.timeIntervalSince(since) > Self.locationOffTimeout { return endOnItsOwn() }
        guard !isLocationOff else { return publish() }
        guard let puck = engine.sample(now) else { return }
        self.puck = puck
        let summary = TransitProgress.summarize(session.route, puck, segments: transitInputs, durations: session.durations,
                                                nowMs: Date.now.timeIntervalSince1970 * 1000)
        self.summary = summary
        isOffRoute = engine.isOffRoute
        turnAround = !puck.estimated && puck.snapped && status != .away && status != .arrived ? updateTurnAround(session.route, puck) : nil
        guard status != .arrived, status != .away else { return publish() }
        if puck.estimated, GuidanceDisplay.travelMode(session.route, puck.s) == "driving" {
            updateCadence(session.route, puck, distanceToManeuver: summary.distanceToNext)
            return publish()
        }
        RoutePrefetchService.shared.update(route: session.route, s: puck.s, mode: session.route.segment(at: puck.s)?.mode ?? session.mode,
                                           zoom: WindowRegistry.shared.guidanceScope.map.engine?.cameraState?.zoom)
        if now - corridorCheckedAt > Self.corridorCheckGap {
            corridorCheckedAt = now
            corridor.follow(session.route, s: puck.s)
        }

        if isOffRoute, !puck.estimated, stationGuide.shown == nil, !rerouting, now - lastRerouteAt >= Self.rerouteGap,
           let fix = lastFix, let index = session.route.segment(at: puck.s)?.index {
            reroute(segmentIndex: index, from: fix)
        }

        if rides.contains(where: { $0 != nil }) {
            updateTransit(session.route, puck)
            let span = session.route.segment(at: puck.s)
            stationGuide.update(stationSegments, stage: transit, current: span.map { ($0.index, puck.s - $0.startDistance) },
                                engine: engine, nowMs: now * 1000)
        }
        updateCadence(session.route, puck, distanceToManeuver: summary.distanceToNext)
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
        if !turnsMuted, !isOffRoute, status == .navigating { voice?.tick(self, now: now) }
        publish()
    }

    private func updateTurnAround(_ route: NavRoute, _ puck: PuckState) -> TurnAroundCue? {
        guard var watch = turnAroundWatch else { return nil }
        let compass = compassReading
        let heading = StartMotion.travellerHeading(HeadingSources(course: lastFix?.heading, speed: lastFix?.speed,
                                                                  compass: compass.heading, compassAccuracy: compass.accuracy))
        let routeBearing = route.smoothedBearing(at: puck.s, window: Self.startBearingWindow)
        let raised = watch.update(TravelPose(mode: route.segment(at: puck.s)?.mode ?? "driving", speed: lastFix?.speed, heading: heading,
                                             routeBearing: routeBearing, s: puck.s, t: clock))
        turnAroundWatch = watch
        guard watch.active else { return nil }
        let road: String? = if case .named(let name, _) = GuidanceDisplay.roadLabel(route, puck.s) { name } else { nil }
        let cue = TurnAroundCue(heading: Cardinal(bearing: routeBearing), road: road)
        if raised { voice?.announce(.turnAround(heading: cue.heading, road: cue.road)) }
        return cue
    }

    /// Metres either side of the puck the route's bearing is measured over.
    private static let startBearingWindow = 20.0

    /// Turn prompts say nothing aboard, at the stop or inside a station.
    private var turnsMuted: Bool {
        if case .toStop = transit { return stationGuide.shown != nil }
        return transit != nil || stationGuide.shown != nil
    }

    /// Which way the traveller faces this frame (`facing.service.ts`): the compass leads on foot.
    func facing(at t: Double) -> Facing? {
        if let last = lastFacing, abs(t - last.t) < Self.frameSec { return last.facing }
        let facing = sampleFacing(at: t)
        lastFacing = (t, facing)
        return facing
    }

    private func sampleFacing(at t: Double) -> Facing? {
        guard !isLocationOff, let session, let puck = engine?.sample(t) else {
            facingFilter.reset()
            return nil
        }
        let course: Double? = if let fix = lastFix, let heading = fix.heading, let speed = fix.speed, speed >= StartMotion.minCourseSpeed,
                                 t - fix.t <= Self.courseMaxAgeSec { heading } else { nil }
        return facingFilter.update(FacingInput(
            routeBearing: VehicleIndicators.headingKnown(snapped: puck.snapped, speed: puck.speed) ? puck.bearing : nil,
            course: course, speed: puck.speed, mode: session.route.segment(at: puck.s)?.mode ?? "driving",
            compass: compassReading
        ), t: t)
    }

    private var compassReading: CompassReading {
        #if DEBUG
        if location.heading == nil, let fake = LaunchOptions.heading {
            return CompassReading(heading: fake.degrees, accuracy: fake.accuracy, tilt: tilt)
        }
        #endif
        return CompassReading(heading: location.heading?.degrees, accuracy: location.heading?.accuracy, tilt: tilt)
    }

    /// A course older than this no longer says which way the traveller is going.
    private static let courseMaxAgeSec = 4.0
    /// The camera and the marker ask within one frame; they share its facing (`FRAME_SEC`).
    private static let frameSec = 0.008

    /// Moves the station walk on a step, from its Next button.
    func nextStationStep() {
        stationGuide.next(nowMs: Date.now.timeIntervalSince1970 * 1000)
    }

    /// Updates the lock-screen card from the current progress.
    private func publish() {
        if let roam { return publishRoam(roam) }
        guard let session else { return }
        var content = GuidanceActivityContent.make(
            status: activityStatus, summary: summary, route: session.route, puck: puck,
            arrival: Date.now.addingTimeInterval(summary?.remainingSeconds ?? 0),
            muted: voice?.isMuted(session.mode) ?? false, destination: session.destination, metric: AppStore.shared.unitSystem == .metric
        )
        if let puck { content.progress = GuidanceActivityProgress.route(travelled: puck.s, length: session.route.length) }
        content.stepProgress = GuidanceActivityProgress.step(distanceToNext: summary?.distanceToNext, next: summary?.next, steps: session.route.steps)
        if let transit {
            GuidanceActivityContent.addTransit(&content, stage: transit, segments: transitInputs, worded: status == .navigating,
                                               nowMs: Date.now.timeIntervalSince1970 * 1000)
        }
        if let handoff, status == .navigating { GuidanceActivityContent.addHandoff(&content, handoff) }
        liveActivity.update(content)
        let then = summary?.then.map {
            ($0.instruction.kind.rawValue, GuidanceText.nextRoad(session.route, $0, s: puck?.s ?? 0, destination: session.destination))
        }
        WatchLinkService.shared.publishGuidance(content, destination: session.destination ?? t("guidance.arrival.destination"), mode: session.mode,
                                                then: content.handoff == nil ? then : nil,
                                                lanes: turnAround == nil && content.handoff == nil ? lanesAhead : nil)
        WatchLinkService.shared.publishRoute(session, stepIndex: puck?.stepIndex ?? 0)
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

    /// A driving reroute shows the corridor's route at once, then the server's, which knows the traffic and speed limits (14i).
    private func reroute(segmentIndex: Int, from fix: Fix, local allowLocal: Bool = true) {
        guard let session, session.segments.indices.contains(segmentIndex),
              let destination = session.segments[segmentIndex].geometry.last
        else { return }
        let mode = session.segments[segmentIndex].mode
        guard Reroute.canReroute(mode) else { return }
        rerouting = true
        lastRerouteAt = clock
        status = .rerouting
        voice?.rerouting()
        let fromS = puck?.s ?? 0
        let preferences = routingPreferences(for: mode)
        Task { [weak self, reroutes, corridor] in
            let local = allowLocal ? await CorridorReroute.patch(route: session.route, index: segmentIndex, segment: session.segments[segmentIndex],
                                                                 fromS: fromS, fix: fix, destination: destination, reroute: corridor.reroute) : nil
            guard let self else { return }
            defer {
                if self.session?.startedAt == session.startedAt {
                    self.rerouting = false
                    if self.status == .rerouting { self.status = .navigating }
                }
            }
            guard self.hasRoutingPosition, let original = self.session, original.startedAt == session.startedAt, original.route == session.route,
                  self.status == .rerouting, !allowLocal || self.engine?.isOffRoute == true else { return }
            let usedLocal = local != nil && self.stillOn(local, requestedAt: fix)
            if usedLocal, let local {
                self.splice(local, at: segmentIndex, into: original)
                self.status = .navigating
            }
            guard let shown = self.session?.route else { return }
            let origin = self.lastFix ?? fix
            let fresh = try? await reroutes.reroute(position: origin.position, heading: origin.heading, speed: origin.speed,
                                                     destination: destination, mode: mode, preferences: preferences)
            guard self.hasRoutingPosition, let fresh, let current = self.session, current.startedAt == session.startedAt, current.route == shown,
                  self.status == .rerouting || self.status == .navigating,
                  !allowLocal || usedLocal || self.engine?.isOffRoute == true,
                  mode != "driving" || self.stillOn(fresh, requestedAt: origin) else { return }
            self.splice(fresh, at: usedLocal ? 0 : segmentIndex, into: current)
        }
    }

    /// Updates are requested at the GPS fix itself. A reply can arrive after
    /// the driver has passed the suggested turn, even without a local route.
    private func stillOn(_ fresh: [String: JSONValue]?, requestedAt origin: Fix) -> Bool {
        guard let fresh else { return false }
        let geometry = Coordinates.list(fresh["geometry"])
        guard geometry.count >= 2 else { return false }
        guard let lastFix, lastFix.t > origin.t else { return true }
        let line = NavRoute([NavSegmentInput(mode: "driving", geometry: geometry)])
        guard let offset = RouteMatcher.match(line, lastFix.position)?.offset else { return false }
        return offset <= max(Self.serverRouteReachMetres, lastFix.accuracy)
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
        reshape(Reroute.splice(session.segments, replaced: segmentIndex, fresh: fresh), in: session, passed: segmentIndex)
    }

    /// Guides along `segments` in place of the leg's, keeping the session; the first `passed` old segments are behind.
    private func reshape(_ segments: [TimelineSegment], in session: Session, passed: Int = 0) {
        var current = session
        current.passedSegments += session.segments.prefix(passed)
        current.segments = segments
        current.route = NavRoute(segments.map(NavSegmentInput.init))
        current.destination = segments.last.flatMap { ($0.end ?? $0.raw["end"])?["label"]?.stringValue } ?? session.destination
        self.session = current
        setLanes(from: current.route)
        placeRides(current)
        engine?.setRoute(current.route)
        turnAroundWatch = TurnAroundWatch()
        if let lastFix { engine?.pushFix(lastFix, now: clock) }
        corridor.follow(current.route, s: 0)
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
        guard hasRoutingPosition, let session, let puck, let index = session.route.segment(at: puck.s)?.index, session.segments.indices.contains(index),
              let end = session.segments[index].geometry.last, Reroute.canReroute(session.segments[index].mode)
        else { return false }
        let mode = session.segments[index].mode
        let origin = Reroute.puckOrigin(puck)
        let preferences = routingPreferences(for: mode)
        async let toStop = reroutes.reroute(position: origin.position, heading: origin.heading, speed: origin.speed,
                                            destination: stop.location, mode: mode, preferences: preferences)
        async let fromStop = reroutes.reroute(position: stop.location, heading: nil, speed: nil, destination: end, mode: mode,
                                              preferences: preferences)
        guard let to = try? await toStop, let from = try? await fromStop, hasRoutingPosition, self.session?.startedAt == session.startedAt,
              let current = self.session, let split = Reroute.splitAtStop(current.segments, index: index, toStop: to, fromStop: from, stop: stop)
        else { return false }
        continuation = split.continuation + (continuation ?? [])
        reshape(split.leg, in: current, passed: index)
        return true
    }

    /// Follows another transit plan from segment `from` on, as picked from the better-itinerary offer.
    func takeItinerary(_ fresh: [TimelineSegment], from: Int) {
        guard let session else { return }
        reshape(Reroute.adoptItinerary(session.segments, from: from, fresh: fresh), in: session, passed: from)
    }

    /// Heads for another bike share station: both segments meeting at `boundary` replanned around it.
    func switchDock(at boundary: Int, to station: StationSwitch) async -> Bool {
        guard hasRoutingPosition, let session, let puck, session.segments.indices.contains(boundary + 1),
              let end = session.segments[boundary + 1].geometry.last
        else { return false }
        let before = session.segments[boundary].mode, after = session.segments[boundary + 1].mode
        let origin = Reroute.puckOrigin(puck)
        async let into = reroutes.reroute(position: origin.position, heading: origin.heading, speed: origin.speed,
                                          destination: station.location, mode: before, preferences: routingPreferences(for: before))
        async let outOf = reroutes.reroute(position: station.location, heading: nil, speed: nil, destination: end, mode: after,
                                           preferences: routingPreferences(for: after))
        guard let toStation = try? await into, let fromStation = try? await outOf, hasRoutingPosition, let current = self.session,
              current.startedAt == session.startedAt
        else { return false }
        reshape(DockWatch.switchStation(current.segments, boundary: boundary, intoStation: toStation, outOfStation: fromStation,
                                        station: station), in: current, passed: boundary)
        voice?.announce(.dockSwitch(station: station.name))
        return true
    }

    /// Ends the current ride at `lot` and walks the rest of the way.
    func parkAt(_ lot: AddedStop) async -> Bool {
        guard hasRoutingPosition, let session, let puck, let index = session.route.segment(at: puck.s)?.index,
              let target = Parking.destination(session.segments, index: index)
        else { return false }
        let origin = Reroute.puckOrigin(puck)
        let rideMode = target.vehicle.parking.rideMode
        async let toLot = reroutes.reroute(position: origin.position, heading: origin.heading, speed: origin.speed,
                                           destination: lot.location, mode: rideMode, preferences: routingPreferences(for: rideMode))
        async let walk = reroutes.reroute(position: lot.location, heading: nil, speed: nil, destination: target.location, mode: "walking",
                                          preferences: routingPreferences(for: "walking"))
        guard let ride = try? await toLot, let onFoot = try? await walk, let current = self.session, current.startedAt == session.startedAt,
              current.route == session.route, hasRoutingPosition, status == .navigating
        else { return false }
        reshape(Reroute.parkAndWalk(current.segments, index: index, toLot: ride, walk: onFoot, lot: lot), in: current, passed: index)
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

    // MARK: Transit

    private func placeRides(_ session: Session) {
        transitInputs = session.segments.map(TransitSegmentInput.init)
        stationSegments = session.segments.map(StationGuidance.Segment.init)
        rides = transitInputs.enumerated().map { i, segment in
            segment.mode == "transit" ? TransitProgress.rideStops(session.route, segmentIndex: i, segment: segment) : nil
        }
        furthestS = 0
        transit = nil
        leaveRide()
    }

    /// The stage from the furthest point reached, and its prompt once per stage (`updateTransit`).
    private func updateTransit(_ route: NavRoute, _ puck: PuckState) {
        furthestS = max(furthestS, puck.s)
        let nowMs = Date.now.timeIntervalSince1970 * 1000
        var reached = puck
        reached.s = furthestS
        let before = transit
        let stage = trackRide(route, TransitProgress.stage(route, segments: transitInputs, rides: rides, puck: reached, nowMs: nowMs),
                              reached, nowMs: nowMs)
        if stage != transit { transit = stage }
        if case .riding(let ride) = stage, puck.snapped, rideEstimate?.fresh != false {
            Task { await board(ride.segmentIndex, before: before, nowMs: nowMs) }
        }
        guard let stage, let event = TransitProgress.event(stage), spokenTransit.insert("\(stage.segmentIndex):\(event.rawValue)").inserted
        else { return }
        let segment = transitInputs.indices.contains(stage.segmentIndex) ? transitInputs[stage.segmentIndex] : nil
        let ride = segment.map { AnnouncedRide(lineName: $0.lineName, headsign: $0.headsign, directionLabel: $0.directionLabel) }
        voice?.announce(.transit(TransitAnnouncement.prompt(stage, event: event, ride: ride, nowMs: nowMs)))
        if TransitAnnouncement.isPressing(event) {
            if foreground { UINotificationFeedbackGenerator().notificationOccurred(.warning) } else { liveActivity.alert(TransitStageText.headline(stage, nowMs: nowMs) ?? "") }
        }
    }

    /// Moves a missed boarding onto the line's next run, or the run at `departureMs`, re-timing the rest of the leg.
    func catchNextRun(departureMs: Double? = nil) async -> Bool {
        guard case .missedVehicle(let missed) = transit, !rebooking, let session, session.segments.indices.contains(missed.segmentIndex)
        else { return false }
        rebooking = true
        defer { rebooking = false }
        let index = missed.segmentIndex
        let next = { (i: Int, min: Double) async -> Double? in
            await TransitDeparturesService.nextRun(DepartureBoard.Leg(session.segments[i]), after: min)
        }
        var departure = departureMs
        if departure == nil { departure = await next(index, max(missed.departureMs + 60_000, clock * 1000)) }
        guard let departure else { return false }
        var leg = session.trip
        leg.segments = session.segments
        guard var moved = await TripRebooking.change(leg, segment: index, to: departure, next: next),
              let current = self.session, current.startedAt == session.startedAt
        else { return false }
        // The timetable gives a time, not a run: the old id would name the vehicle that left.
        var ride = TransitSegmentInput(moved.segments[index])
        ride.tripId = nil
        moved.segments[index].ride(ride)
        retime(moved.segments, in: current)
        spokenTransit = spokenTransit.filter { !$0.hasPrefix("\(index):") }
        return true
    }

    /// Rides `candidate` on segment `index` in place of the planned run, re-timing what follows.
    func retargetRide(_ index: Int, candidate: VehicleCandidate, known: [String]) async {
        guard let session, transitInputs.indices.contains(index), transitInputs[index].tripId != candidate.tripId else { return }
        await rideRun(index, candidate: candidate, known: known, in: session)
    }

    /// Rides `candidate` on segment `index` only as far as `exit`, then walks the rest of the way along `walk`.
    func rideToExit(_ index: Int, candidate: VehicleCandidate, known: [String], exit: EarlyExit, walk: [String: JSONValue]) {
        guard let session, session.segments.indices.contains(index),
              let ride = VehicleSwitch.endedAt(VehicleSwitch.retargetedRide(TransitSegmentInput(session.segments[index]), candidate: candidate,
                                                                            known: known), exit: exit.stop, atMs: exit.timeMs),
              let leg = Reroute.alightEarly(session.segments, index: index, ride: ride, walk: walk)
        else { return }
        reshape(leg, in: session)
        spokenTransit = []
    }

    /// Moves the booked run on segment `index` to the times the feed now predicts for it.
    func retimeRide(_ index: Int, candidate: VehicleCandidate, known: [String]) async {
        guard let session, transitInputs.indices.contains(index), transitInputs[index].tripId == candidate.tripId else { return }
        spokenTransit.remove("\(index):\(TransitEvent.missedVehicle.rawValue)")
        await rideRun(index, candidate: candidate, known: known, in: session)
    }

    private func rideRun(_ index: Int, candidate: VehicleCandidate, known: [String], in session: Session) async {
        var segments = session.segments
        segments[index].ride(VehicleSwitch.retargetedRide(TransitSegmentInput(segments[index]), candidate: candidate, known: known))
        await retimeAfter(index, segments, in: session)
    }

    /// The rider is aboard ride `index`. Caught before the plan has it leaving, or after it was given up as missed, they
    /// are on another run than the plan's: it left now.
    private func board(_ index: Int, before: TransitStage?, nowMs: Double) async {
        guard boarded.insert(index).inserted, let session, session.segments.indices.contains(index) else { return }
        var wasMissed = false
        if case .missedVehicle = before { wasMissed = true }
        guard let run = VehicleSwitch.boardedRun(plannedMs: session.segments[index].startTime.timeIntervalSince1970 * 1000, nowMs: nowMs,
                                                 wasMissed: wasMissed)
        else { return }
        var segments = session.segments
        var ride = TransitSegmentInput(segments[index])
        if run == .earlier { ride.tripId = nil }
        segments[index].ride(ride)
        segments[index].shift(by: nowMs - segments[index].startTime.timeIntervalSince1970 * 1000)
        spokenTransit.remove("\(index):\(TransitEvent.missedVehicle.rawValue)")
        await retimeAfter(index, segments, in: session)
    }

    /// Re-times everything after ride `index` from when it now gets in.
    private func retimeAfter(_ index: Int, _ segments: [TimelineSegment], in session: Session) async {
        let timed = await TripRebooking.cascade(segments, after: index) { i, min in
            await TransitDeparturesService.nextRun(DepartureBoard.Leg(segments[i]), after: min)
        }
        guard let current = self.session, current.startedAt == session.startedAt else { return }
        retime(timed, in: current)
    }

    /// New times for the same way: the route and progress stand, the rides are placed again.
    private func retime(_ segments: [TimelineSegment], in session: Session) {
        var current = session
        current.segments = segments
        self.session = current
        transitInputs = segments.map(TransitSegmentInput.init)
        rides = transitInputs.enumerated().map { i, segment in
            segment.mode == "transit" ? TransitProgress.rideStops(current.route, segmentIndex: i, segment: segment) : nil
        }
        leaveRide()
        GuidanceSnapshot.write(current)
    }

    /// Aboard and out of sight, the ride estimate stands in for the puck; leaving the vehicle moves guidance on.
    private func trackRide(_ route: NavRoute, _ stage: TransitStage?, _ puck: PuckState, nowMs: Double) -> TransitStage? {
        guard let engine else { return stage }
        let diagnostics = engine.diagnostics
        let fixAge = diagnostics.lastFix.map { nowMs - $0.t * 1000 }
        guard let stage, let index = Aboard.segment(stage, puckSegment: route.segment(at: puck.s)?.index, fixAgeMs: fixAge),
              route.segments.indices.contains(index), let stops = rides[index], let alightS = stops.last?.s
        else {
            leaveRide()
            return stage
        }
        let estimator: RideEstimator
        if let ride, ride.segment == index {
            estimator = ride.estimator
        } else {
            let start = Aboard.rideStart(stage, stops: stops, puckS: puck.s, nowMs: nowMs)
            let realtime = transitInputs[index].realTimeData == true
            estimator = RideEstimator(stops, start: start, realtime: realtime)
            ride = (index, estimator)
            rideTrace = rideTraces?()
            rideTrace?.begin(stops, start: start, realtime: realtime)
        }
        let span = route.segments[index]
        let raw = diagnostics.rawFix
        let fix = raw.flatMap { RideEstimator.rideFix(route, ride: span, fix: $0, clockOffsetMs: 0) }
        let live = rideRun.flatMap { $0.segment == index ? $0 : nil }
        let calls = live.flatMap { $0.run.realTime == true ? Dictionary($0.run.calls.map { ($0.stop, $0.timeMs) }, uniquingKeysWith: { a, _ in a }) : nil }
        if let calls, let live { estimator.retime(calls, known: live.known, now: nowMs) }
        let seen = live?.run.position
        let vehicle = seen.flatMap { seen in
            seen.estimated ? nil : RideEstimator.rideFix(route, ride: span, fix: Fix(t: seen.atMs / 1000, position: seen.position,
                                                                                     accuracy: RideEstimator.vehicleAccuracy, speed: nil, heading: nil),
                                                         clockOffsetMs: 0)
        }
        let report = seen.flatMap { seen in
            seen.stop.flatMap { stop in seen.status.map { RideVehicleStop(t: seen.atMs, stop: stop, status: $0) } }
        }
        let observation = RideObservation(now: nowMs, fix: fix, still: diagnostics.sensorStill, vehicle: vehicle, vehicleStop: report)
        rideTrace?.tick(RideTick(observation: observation, calls: calls, known: live?.known ?? []))
        let estimate = estimator.update(observation)
        if estimate != rideEstimate { rideEstimate = estimate }
        engine.hold(estimate.fresh ? nil : estimate.shownS)
        let judged = RideEstimator.estimatedStage(
            estimate.fresh ? stage : TransitProgress.stage(route, segments: transitInputs, rides: rides,
                                                           puck: RideEstimator.estimatedPuck(puck, estimate), nowMs: nowMs),
            estimate
        )
        let off = alightWatch.update(AlightSignals(
            nowMs: nowMs, alighting: judged?.ride?.alighting ?? false,
            offLine: AlightWatch.offLineNear(fix, speed: raw?.speed, alightS: alightS, nowMs: nowMs),
            walking: diagnostics.cadence != nil
        ))
        guard off else { return judged }
        alight(index)
        var reached = puck
        reached.s = furthestS
        return TransitProgress.stage(route, segments: transitInputs, rides: rides, puck: reached, nowMs: nowMs)
    }

    /// The rider is off ride `index`: guidance moves on to what follows it.
    func alight(_ index: Int) {
        guard let route = session?.route, route.segments.indices.contains(index + 1), transitInputs.indices.contains(index),
              transitInputs[index].mode == "transit" else { return }
        furthestS = max(furthestS, route.segments[index + 1].startDistance)
        leaveRide()
        engine?.relocate(furthestS, t: clock)
        if transit?.segmentIndex == index { transit = nil }
    }

    /// Asks aloud which vehicle the rider is on.
    func askWhichVehicle(_ index: Int) {
        guard transitInputs.indices.contains(index) else { return }
        voice?.announce(.vehicleQuestion(vehicle: RouteType.key(transitInputs[index].routeType.map { .planner($0) })))
    }

    /// The feed's latest on the run being ridden on `segment`.
    func observeRideRun(segment: Int, run: VehicleCandidate, known: Set<String>) {
        rideRun = (segment, run, known)
    }

    private func leaveRide() {
        alightWatch.reset()
        rideTrace?.end()
        rideTrace = nil
        guard ride != nil else { return }
        ride = nil
        rideEstimate = nil
        engine?.hold(nil)
    }

    /// Fixes as often as the moment needs: every second near a turn or a stop, less while cruising or riding far.
    private func updateCadence(_ route: NavRoute, _ puck: PuckState, distanceToManeuver: Double?) {
        let ride = transit?.ride.map { GpsCadence.Ride(stopsLeft: $0.stopsLeft, remaining: $0.remaining) }
        let interval = gpsCadence.update(GpsCadence.Input(
            t: clock, tracking: !puck.estimated && puck.snapped && status == .navigating, mode: GuidanceDisplay.travelMode(route, puck.s),
            speed: puck.speed, distanceToManeuver: distanceToManeuver, ride: ride
        ))
        engine?.setFixInterval(ms: interval)
        location.setInterval(ms: interval, speed: puck.speed)
    }

    // MARK: Free roam

    /// The mode free roam offers, the last one picked.
    var freeMode: FreeMode {
        defaults.string(forKey: "free-roam-mode").flatMap(FreeRoam.freeMode(for:)) ?? .driving
    }

    /// Drops whatever guidance was following and roams free from here.
    func startRoam(_ mode: FreeMode) {
        stop(silently: true)
        fixGate.reset()
        endedAtPlace = nil
        defaults.set(mode.rawValue, forKey: "free-roam-mode")
        roam = Roam(mode: mode, startedAt: .now)
        hazardWatch = HazardWatch()
        lastRoamPosition = nil
        nextHorizonAt = .distantPast
        status = .navigating
        location.start(mode: mode.rawValue)
        background.start()
        liveActivity.start(destination: t("guidance.free.title.\(mode.rawValue)"), mode: mode.rawValue)
        startTicker()
        extendHorizon()
    }

    func setFreeMode(_ mode: FreeMode) {
        guard var current = roam, current.mode != mode else { return }
        defaults.set(mode.rawValue, forKey: "free-roam-mode")
        current.mode = mode
        roam = current
        location.start(mode: mode.rawValue)
        nextHorizonAt = .distantPast
        extendHorizon()
    }

    /// Turns free roam into guidance to `stop`.
    func headTo(_ stop: AddedStop, placeId: String? = nil) async -> Bool {
        guard let mode = roam?.mode, let from = roamOrigin(),
              let fresh = try? await reroutes.reroute(position: from.position, heading: from.heading, speed: from.speed,
                                                      destination: stop.location, mode: mode.rawValue,
                                                      preferences: routingPreferences(for: mode.rawValue)),
              roam != nil
        else { return false }
        var end = stop.end
        if let placeId, case .object(var fields) = end {
            fields["place"] = .object(["id": .string(placeId)])
            end = .object(fields)
        }
        let fix = lastFix
        start(trip: FreeRoam.trip([FreeRoam.segment(fresh, mode: mode, end: end)], mode: mode), legIndex: 0)
        session?.roamMode = mode
        if let fix { engine?.pushFix(fix, now: clock) }
        return true
    }

    private func refreshRoam() {
        guard !isLocationOff, var current = roam else { return }
        let puck = engine?.sample(clock)
        if FreeRoam.needsHorizon(current.horizon, puck: puck, mode: current.mode) { extendHorizon() }
        guard let line = current.horizon, let puck else { return publish() }
        self.puck = puck
        summary = FreeRoam.roamProgress(line, puck: puck)
        if puck.estimated {
            lastRoamPosition = nil
            return publish()
        }
        current.travelledMeters += FreeRoam.odometerAdvance(from: lastRoamPosition, position: puck.position, speed: puck.speed)
        lastRoamPosition = puck.position
        roam = current
        if let ahead = hazardWatch.update(line, puck: puck) { voice?.announce(.hazard(ahead.hazard, distance: ahead.distance)) }
        publish()
    }

    /// Where the path ahead starts: the puck once there is one, else the latest fix.
    private func roamOrigin() -> (position: Coordinates, heading: Double?, speed: Double?)? {
        guard !isLocationOff else { return nil }
        if let puck = engine?.sample(clock) {
            guard !puck.estimated else { return nil }
            let origin = Reroute.puckOrigin(puck)
            return (origin.position, origin.heading, origin.speed)
        }
        return lastFix.map { ($0.position, $0.heading, $0.speed) }
    }

    private static let horizonGap: TimeInterval = 3
    private static let horizonRetry: TimeInterval = 10

    /// Plans the path ahead toward a point straight on, or draws a straight line when there's no road to plan along.
    private func extendHorizon() {
        guard let mode = roam?.mode, !horizonPending, Date.now >= nextHorizonAt, let from = roamOrigin() else { return }
        let heading = from.heading ?? 0
        horizonPending = true
        nextHorizonAt = .now.addingTimeInterval(Self.horizonGap)
        Task { [weak self, reroutes] in
            guard let self else { return }
            var segment: NavSegmentInput?
            do {
                let fresh = try await reroutes.reroute(position: from.position, heading: from.heading, speed: from.speed,
                                                       destination: FreeRoam.horizonTarget(from.position, heading: heading, mode: mode),
                                                       mode: mode.rawValue, preferences: self.routingPreferences(for: mode.rawValue))
                segment = fresh.map { FreeRoam.horizonSegment(NavSegmentInput(FreeRoam.segment($0, mode: mode)), mode: mode) }
            } catch {
                self.nextHorizonAt = .now.addingTimeInterval(Self.horizonRetry)
            }
            self.horizonPending = false
            guard self.hasRoutingPosition, self.roam?.mode == mode else { return }
            if segment == nil, self.roam?.horizon != nil { return }
            let line = NavRoute([segment ?? FreeRoam.straightSegment(from.position, heading: heading, mode: mode)])
            self.roam?.horizon = line
            if let engine = self.engine {
                engine.setRoute(line)
            } else {
                self.engine = GuidanceEngine(line)
                if let fix = self.lastFix { self.engine?.pushFix(fix, now: self.clock) }
            }
            self.voice?.following(line)
        }
    }

    private func publishRoam(_ roam: Roam) {
        guard let line = roam.horizon else { return }
        var content = GuidanceActivityContent.make(status: activityStatus, summary: summary, route: line, puck: puck, arrival: .now,
                                                   muted: voice?.isMuted(roam.mode.rawValue) ?? false, metric: AppStore.shared.unitSystem == .metric)
        content.road = puck.flatMap { GuidanceText.road(GuidanceDisplay.roadLabel(line, $0.s)) }
        content.remaining = DurationFormat.long(Date.now.timeIntervalSince(roam.startedAt))
        liveActivity.update(content)
        WatchLinkService.shared.publishGuidance(content, destination: t("guidance.free.title.\(roam.mode.rawValue)"), mode: roam.mode.rawValue)
    }

    // MARK: Lanes

    /// The next turn's lanes, once it's close enough to show (`InstructionCard.vue`).
    var lanesAhead: LanePlan? {
        guard let next = summary?.next, let distance = summary?.distanceToNext, let puck,
              Lanes.showsAhead(distance: distance, speed: puck.speed) else { return nil }
        return lanePlans[next.index].flatMap { Lanes.actionable($0, next.instruction.kind) }
    }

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
        let place = status == .arrived && nextLeg == nil ? session?.destinationPlace : nil
        stop()
        endedAtPlace = place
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
            var noise = FixNoise(.realistic, seed: UInt32.random(in: 1...UInt32.max))
            let model = FixModel.realistic
            while !Task.isCancelled, let point = SimPoint.at(track, timeMs: start + elapsed * 1000) {
                guard let self, self.session?.startedAt == startedAt else { return }
                var truth = SimPoint.at(track, timeMs: start + elapsed * 1000 - model.latencyMs * speed) ?? point
                truth.speed *= speed
                if let fix = noise.next(truth, dtSec: model.intervalMs / 1000 * speed) {
                    self.receive(CLLocation(
                        coordinate: CLLocationCoordinate2D(latitude: fix.position.lat, longitude: fix.position.lng), altitude: 0,
                        horizontalAccuracy: fix.accuracy, verticalAccuracy: 5, course: fix.heading ?? -1, speed: fix.speed ?? -1,
                        timestamp: Date(timeIntervalSinceNow: -model.latencyMs / 1000)))
                }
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
    /// Free roam's path ahead, which has no prompts of its own.
    func following(_ route: NavRoute)
    func isMuted(_ mode: String) -> Bool
}
