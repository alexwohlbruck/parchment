import Foundation
import Observation
import os
import ParchmentKit
import WatchKit

/// 31k: turn-by-turn run on the watch itself, a subset of the phone's `GuidanceStore` over the same engine. It publishes
/// 31c's `WatchGuidanceState`, so the guidance screens render it as they render the phone's.
@Observable
final class WatchGuidanceSession {
    static let shared = WatchGuidanceSession()

    /// A leg to guide: the watch's own plan, or a route the phone handed over.
    struct Trip {
        var segments: [TimelineSegment]
        var destination: String
        var planId: String?
        var startedAt: Date
        /// Backtrack's way back (31n): never rerouted by the server, never handed to the phone.
        var retrace = false
        /// Heights along the trip, for the trip page's profile (31n).
        var profile: RouteElevation?
    }

    private(set) var state: WatchGuidanceState?
    private(set) var voice: WatchVoice = .taps
    private(set) var battery = WatchGuidancePolicy.Battery.normal
    /// Off the route with no connection: which way the route lies.
    private(set) var backToRoute: BackToRoute?
    /// The compass, for turning the back-to-route arrow.
    private(set) var heading: Double?
    /// The watch took over from a phone that went out of reach.
    private(set) var tookOver = false
    /// The route as the phone link carries it, for a hand-off.
    private(set) var route: WatchGuideRoute?
    /// The steps still ahead, for the trip page's Steps.
    private(set) var steps: [WatchRoute.Step] = []
    /// Metres along the trip so far, for the profile's position.
    private(set) var along: Double = 0

    var isActive: Bool { trip != nil }
    var profile: RouteElevation? { trip?.profile }
    var mode: String {
        guard let segments = trip?.segments else { return "walking" }
        return segments.contains { $0.mode == "transit" } ? "transit" : segments.first.map { TravelMode.canonical($0.mode) } ?? "walking"
    }

    @ObservationIgnored private(set) var trip: Trip?
    @ObservationIgnored private var nav: NavRoute?
    /// Set when the trip starts, for Backtrack to record a walk on trails.
    @ObservationIgnored private(set) var isTrailWalk = false
    @ObservationIgnored private var engine: GuidanceEngine?
    @ObservationIgnored private var announcer: Announcer?
    @ObservationIgnored private let location = GuideLocation()
    @ObservationIgnored private let speech = GuideVoice()
    @ObservationIgnored private let settings = WatchGuidanceSettings.shared
    @ObservationIgnored private var ticker: Task<Void, Never>?
    @ObservationIgnored private var cue: WatchGuidanceState.Cue?
    @ObservationIgnored private var routeCount = 0
    @ObservationIgnored private var muted = false
    @ObservationIgnored private var rerouting = false
    @ObservationIgnored private var offline = false
    @ObservationIgnored private var lastRerouteAt = Date.distantPast
    @ObservationIgnored private var arrived = false
    /// One segment giving way to the next: park, unlock a bike, get in the car.
    @ObservationIgnored private var segmentHandoff: Handoff?
    @ObservationIgnored private var settledHandoffs: Set<Int> = []
    @ObservationIgnored private var slowFor = 0.0
    /// The announcer and the arrival check can both say it; it's said once.
    @ObservationIgnored private var arrivalAnnounced = false
    @ObservationIgnored private var lastFix: Fix?
    @ObservationIgnored private var cadence = GpsCadence()
    @ObservationIgnored private var stages = WatchTransitStages()
    @ObservationIgnored private var poller: Task<Void, Never>?
    @ObservationIgnored private var polling: WatchTransitStages.Poll?
    @ObservationIgnored private let log = Logger(subsystem: "app.parchment.watch", category: "guidance")
    #if DEBUG
    @ObservationIgnored private var replayer: Task<Void, Never>?
    #endif

    /// Off route, a new route is asked for at most this often.
    static let rerouteGap: TimeInterval = 10
    static let rerouteTimeout: TimeInterval = 10

    init() {
        location.onFix = { [weak self] fix in
            #if DEBUG
            guard !Self.replaying else { return }
            #endif
            self?.lastFix = fix
            self?.engine?.pushFix(fix, now: Date.now.timeIntervalSince1970)
        }
        location.onHeading = { [weak self] in self?.heading = $0 }
        WKInterfaceDevice.current().isBatteryMonitoringEnabled = true
    }

    // MARK: Starting and stopping

    /// `at`: metres along the trip to start from, for a trip restored after a relaunch.
    func start(_ next: Trip, tookOver: Bool = false, muted: Bool = false, at along: Double? = nil) {
        stop()
        trip = next
        self.tookOver = tookOver
        self.muted = muted
        arrived = false
        arrivalAnnounced = false
        follow(next.segments)
        if let along {
            engine?.relocate(along, t: Date.now.timeIntervalSince1970)
            self.along = along
            saveSnapshot()
        }
        isTrailWalk = nav.map(TrailWalk.matches) ?? false
        updateBattery(starting: true)
        location.start(mode: mode)
        #if DEBUG
        replayIfAsked()
        #endif
        Task { await WatchNotifications.prepareCues() }
        // Publish before returning so clearing the phone mirror during takeover never closes the turn screen.
        tick()
        ticker = Task { [weak self] in
            while !Task.isCancelled {
                do { try await Task.sleep(for: .seconds(1)) } catch { return }
                self?.tick()
            }
        }
        log.debug("guiding on the watch: \(next.segments.count) segments, took over \(tookOver)")
    }

    /// Ends at once, without a word: End on the watch or the phone, or guidance moving to the phone.
    func stop() {
        #if DEBUG
        replayer?.cancel()
        replayer = nil
        #endif
        ticker?.cancel()
        ticker = nil
        poller?.cancel()
        poller = nil
        polling = nil
        WatchFiles.remove(Self.snapshotFile)
        guard trip != nil else { return }
        isTrailWalk = false
        location.stop()
        speech.stop()
        WatchNotifications.clearCues()
        GuidanceGlance.publish(nil)
        trip = nil
        nav = nil
        engine = nil
        announcer = nil
        state = nil
        route = nil
        steps = []
        along = 0
        savedAlong = 0
        cue = nil
        backToRoute = nil
        rerouting = false
        offline = false
        lastFix = nil
        cadence.reset()
        stages = WatchTransitStages()
        lastRerouteAt = .distantPast
    }

    func setVoice(_ next: WatchVoice) {
        settings.voice = next
        muted = false
        refreshVoice()
        publish()
    }

    /// Mute on the trip page: silent for this trip.
    func toggleMute() {
        muted.toggle()
        refreshVoice()
        publish()
    }

    /// Where the trip has got to, for a hand-off.
    var progress: WatchProgress {
        let puck = engine?.sample(Date.now.timeIntervalSince1970)
        return WatchProgress(legIndex: 0, stepIndex: puck?.stepIndex ?? 0, distanceAlong: puck?.s ?? 0)
    }

    /// What the phone needs to take this trip over without asking the server.
    var handoff: WatchHandoff? {
        guard let trip, let route else { return nil }
        return WatchHandoff(route: route, planId: trip.planId, progress: progress, muted: muted, voice: voice,
                            startedAt: Int64(trip.startedAt.timeIntervalSince1970 * 1000))
    }

    // MARK: Following a route

    private func follow(_ segments: [TimelineSegment]) {
        guard var trip else { return }
        let built = NavRoute(segments.map(NavSegmentInput.init))
        trip.segments = segments
        self.trip = trip
        nav = built
        if let engine { engine.setRoute(built) } else { engine = GuidanceEngine(built) }
        if let announcer { announcer.setRoute(built) } else { announcer = Announcer(built, destination: built.points.last) }
        if let lastFix { engine?.pushFix(lastFix, now: Date.now.timeIntervalSince1970) }
        stages.start(built, segments: segments)
        segmentHandoff = nil
        settledHandoffs = []
        slowFor = 0
        along = 0
        savedAlong = 0
        routeCount += 1
        saveSnapshot()
        route = WatchGuideRoutes.make(segments, route: built, routeId: "watch-\(Int(trip.startedAt.timeIntervalSince1970))-\(routeCount)",
                                      planId: trip.planId)
        if !arrived, let start = announcer?.start() { announce(start) }
    }

    // MARK: Progress

    private func tick() {
        guard let nav, let engine, !arrived else { return }
        updateBattery()
        let now = Date.now
        guard let puck = engine.sample(now.timeIntervalSince1970) else { return publish() }
        if let prompt = stages.track(puck, nowMs: now.timeIntervalSince1970 * 1000) { announce(prompt) }
        pollDepartures()
        let holding = stages.holdsTurns
        if holding || !engine.isOffRoute {
            offline = false
            backToRoute = nil
        }
        if !holding, !engine.isOffRoute { announcer?.update(puck).forEach(announce) }
        let summary = GuidanceDisplay.summarize(nav, puck, durations: trip?.segments.map(\.duration) ?? [])
        updateCadence(nav, puck, distanceToManeuver: summary.distanceToNext)
        if GuidanceDisplay.hasArrived(nav, puck, fix: lastFix, nowSec: now.timeIntervalSince1970) { return arrive() }
        if let segments = trip?.segments { updateHandoff(nav, puck, segments: segments, holding: holding) }
        if trip?.retrace == true, engine.isOffRoute { offline = true }
        if !holding, trip?.retrace != true, engine.isOffRoute, !rerouting, now.timeIntervalSince(lastRerouteAt) >= Self.rerouteGap {
            Task { await reroute(nav, puck) }
        }
        if !holding, offline, engine.isOffRoute, let position = lastFix?.position {
            backToRoute = BackToRoute.toward(nav, from: position, s: puck.s)
        }
        publish(puck)
    }

    /// As the phone: near a segment's end, or stopped close to it, the card says what to do next, once.
    private func updateHandoff(_ nav: NavRoute, _ puck: PuckState, segments: [TimelineSegment], holding: Bool) {
        slowFor = Handoffs.slowDuration(slowFor, speed: puck.speed, dtSec: 1)
        let due = holding ? nil : Handoffs.due(nav, puck, segments.map(HandoffSegment.init), slowForSec: slowFor)
        let change = Handoffs.transition(shown: segmentHandoff, due: due, settled: settledHandoffs)
        if let settle = change.settle {
            settledHandoffs.insert(settle)
            segmentHandoff = nil
        }
        if let show = change.show {
            segmentHandoff = show
            announce(.handoff(show))
        }
    }

    private func arrive() {
        arrived = true
        WatchFiles.remove(Self.snapshotFile)
        location.stop()
        announce(.arrived(side: nav.flatMap { Announcer.destinationSide($0, $0.points.last) }))
        publish()
    }

    // MARK: Restoring

    private static let snapshotFile = "guidance-trip.json"
    @ObservationIgnored private var savedAlong = 0.0

    private func saveSnapshot() {
        guard let trip, !trip.retrace else { return }
        WatchFiles.write(WatchTripSnapshot(segments: trip.segments, destination: trip.destination, planId: trip.planId,
                                           startedAt: trip.startedAt, muted: muted, distanceAlong: along, writtenAt: .now),
                         to: Self.snapshotFile)
    }

    /// The trip a relaunch cut short, when there's one recent enough to carry on.
    static func resumable(now: Date = .now) -> WatchTripSnapshot? {
        WatchFiles.read(WatchTripSnapshot.self, from: snapshotFile).flatMap { $0.isResumable(now: now) ? $0 : nil }
    }

    // MARK: Transit

    /// While a ride is waited for or ridden, its stop's departures every 30 s.
    private func pollDepartures() {
        let next = stages.poll
        guard next != polling else { return }
        poller?.cancel()
        polling = next
        guard let next else { return }
        poller = Task { [weak self] in
            while !Task.isCancelled {
                await self?.refreshDepartures(next)
                try? await Task.sleep(for: .milliseconds(DepartureBoard.refreshMs))
            }
        }
    }

    private func refreshDepartures(_ poll: WatchTransitStages.Poll) async {
        guard let query = stages.query(poll, nowMs: Date.now.timeIntervalSince1970 * 1000) else { return }
        let rows = try? await TransitDeparturesService.near(query.at, n: 20, from: query.from, api: WatchSessionStore.shared.api)
        guard !Task.isCancelled, polling == poll else { return }
        stages.receive(rows, for: poll)
        publish()
    }

    // MARK: Rerouting

    /// From the fix and heading to the end of the segment underway, as the phone reroutes; one retry on a dropped
    /// connection. With none, guidance keeps the route and points back to it.
    private func reroute(_ from: NavRoute, _ puck: PuckState) async {
        guard let trip, let index = from.segment(at: puck.s)?.index, trip.segments.indices.contains(index),
              let destination = trip.segments[index].geometry.last, Reroute.canReroute(trip.segments[index].mode),
              let fix = lastFix else { return }
        rerouting = true
        if !offline { announce(.reroute) }
        publish(puck)
        defer {
            rerouting = false
            lastRerouteAt = .now
            publish()
        }
        let mode = trip.segments[index].mode
        for attempt in 0..<2 {
            do {
                let fresh = try await WatchRerouteService.reroute(from: fix, to: destination, mode: mode, api: WatchSessionStore.shared.api,
                                                                  timeout: Self.rerouteTimeout)
                offline = false
                guard let fresh, nav == from, let current = self.trip else { return }
                speech.stop()
                log.debug("rerouted on attempt \(attempt + 1)")
                follow(Reroute.splice(current.segments, replaced: index, fresh: fresh))
                return
            } catch where error.networkErrorKind.isRetriable {
                if attempt == 1 { offline = true }
            } catch {
                return
            }
        }
    }

    // MARK: Taps and voice

    private func announce(_ announcement: Announcement) {
        if case .arrived = announcement {
            guard !arrivalAnnounced else { return }
            arrivalAnnounced = true
        }
        cue = WatchCues.cue(announcement).map { WatchGuidanceState.Cue(kind: $0.kind, turn: $0.turn, id: "watch:\(routeCount):\($0.id)") }
        guard voice != .off else { return }
        if let cue, let haptic = WatchHaptic(cue), WatchContextStore.shared.context?.settings.haptics ?? true { tap(haptic, cue: cue, announcement) }
        if voice == .all, SpeechDelivery.isSpoken(.all, announcement) {
            log.debug("say \(Phrases.text(announcement, metric: self.metric), privacy: .public)")
            speech.speak(Phrases.text(announcement, metric: metric), urgent: SpeechDelivery.isUrgent(announcement))
        }
    }

    /// Spike S2 couldn't be settled on the simulator, so a backgrounded app taps through a notification (31k's fallback).
    private func tap(_ haptic: WatchHaptic, cue: WatchGuidanceState.Cue, _ announcement: Announcement) {
        let delivery = WatchCueDelivery.route(cue.kind, app: WatchDevice.appState)
        log.debug("cue \(cue.id, privacy: .public): \(haptic.rawValue, privacy: .public) by \(String(describing: delivery), privacy: .public)")
        switch delivery {
        case .haptic:
            WatchDevice.play(haptic)
        case .notification:
            let headline = cue.kind == .arrive ? t("guidance.banner.arrived") : Phrases.text(announcement, metric: metric)
            Task { await WatchNotifications.cue(headline, id: cue.id) }
        case .none:
            break
        }
    }

    private func refreshVoice() {
        let next = muted ? .off : WatchGuidancePolicy.voice(chosen: settings.voice, headphones: speech.hasHeadphones, battery: battery)
        if voice == .all, next != .all { speech.stop() }
        voice = next
    }

    // MARK: Battery and cadence

    private func updateBattery(starting: Bool = false) {
        let level = WKInterfaceDevice.current().batteryLevel
        let next = WatchGuidancePolicy.battery(percent: level < 0 ? nil : Int((level * 100).rounded()))
        defer { refreshVoice() }
        guard next != battery else { return }
        battery = next
        if !starting, next == .critical { WatchGuide.shared.batteryCritical() }
    }

    /// The phone's `GpsCadence`, with walking slowed to a fix every 4 s while saving battery.
    private func updateCadence(_ route: NavRoute, _ puck: PuckState, distanceToManeuver: Double?) {
        let travelMode = GuidanceDisplay.travelMode(route, puck.s)
        let precise = cadence.update(GpsCadence.Input(t: Date.now.timeIntervalSince1970, tracking: puck.snapped && !rerouting, mode: travelMode,
                                                      speed: puck.speed, distanceToManeuver: distanceToManeuver))
        let floor = WatchGuidancePolicy.minFixInterval(mode: travelMode, battery: battery).map { Int($0 * 1000) } ?? 0
        let interval = max(precise, floor)
        engine?.setFixInterval(ms: interval)
        location.setInterval(ms: interval, speed: puck.speed)
    }

    // MARK: Publishing

    private var metric: Bool { WatchContextStore.shared.context?.settings.units != .imperial }

    private func publish(_ puck: PuckState? = nil) {
        guard let nav, let trip, let engine else { return }
        let puck = puck ?? engine.sample(Date.now.timeIntervalSince1970)
        let summary = puck.map {
            TransitProgress.summarize(nav, $0, segments: stages.inputs, durations: trip.segments.map(\.duration), nowMs: Date.now.timeIntervalSince1970 * 1000)
        }
        let holding = stages.holdsTurns
        let status = WatchLocalGuidance.status(arrived: arrived, rerouting: rerouting && !offline, offRoute: engine.isOffRoute && !holding,
                                               signalLost: puck?.estimated == true)
        let ahead = nav.steps.filter { $0.index > (puck?.stepIndex ?? -1) }.map {
            WatchRoute.Step(id: $0.index, maneuver: $0.instruction.kind.rawValue, text: $0.instruction.text, distance: $0.instruction.distance)
        }
        if ahead != steps { steps = ahead }
        if let s = puck?.s, abs(s - along) >= 5 {
            if abs(s - savedAlong) >= WatchTripSnapshot.progressStep { savedAlong = s; saveSnapshot() }
            along = s
        }
        state = WatchLocalGuidance.state(.init(route: nav, puck: puck, summary: summary, destination: trip.destination, mode: mode, status: status,
                                               muted: voice == .off, cue: cue, metric: metric, now: .now, transit: stages,
                                               handoff: segmentHandoff))
        if trip.retrace, let next = ahead.first, next.maneuver != ManeuverKind.arrive.rawValue { state?.road = next.text }
        GuidanceGlance.publish(state)
        cue = nil
    }

    #if DEBUG
    /// Fixes fed straight to the engine, for a fixture walk with no location service.
    func push(_ fix: Fix) {
        lastFix = fix
        engine?.pushFix(fix, now: fix.t)
    }

    /// The location session still runs, so the trip carries on in the background, but its fixes are dropped.
    private static var replaying: Bool { UserDefaults.standard.double(forKey: "watch-replay") > 0 }

    /// `-watch-replay <m/s>`: walks the route being guided, following each reroute from where it starts.
    /// `-watch-replay-detour <m>` leaves the first route there at right angles until a reroute comes; `-watch-replay-from <m>`
    /// starts that far along, as after a relaunch.
    private func replayIfAsked() {
        let speed = UserDefaults.standard.double(forKey: "watch-replay")
        guard speed > 0 else { return }
        let detourAt = UserDefaults.standard.object(forKey: "watch-replay-detour") != nil ? UserDefaults.standard.double(forKey: "watch-replay-detour") : nil
        let from = UserDefaults.standard.double(forKey: "watch-replay-from")
        replayer = Task { [weak self] in
            var s = from
            var following = 0
            var detour: (from: Coordinates, heading: Double, out: Double)?
            var detoured = false
            while !Task.isCancelled, let self, let nav = self.nav, !self.arrived {
                if following != self.routeCount {
                    if following != 0 { s = 0; detour = nil }
                    following = self.routeCount
                }
                var position = nav.point(at: s)
                var heading = nav.bearing(at: s)
                if let current = detour {
                    detour?.out += speed
                    position = Geodesy.offset(current.from, meters: current.out, headingDeg: current.heading)
                    heading = current.heading
                } else if let detourAt, !detoured, s >= detourAt {
                    detoured = true
                    detour = (position, (heading + 90).truncatingRemainder(dividingBy: 360), 0)
                    self.log.debug("replay: leaving the route at \(Int(s)) m")
                } else {
                    s = min(nav.length, s + speed)
                }
                self.push(Fix(t: Date.now.timeIntervalSince1970, position: position, accuracy: 5, speed: speed, heading: heading))
                try? await Task.sleep(for: .seconds(1))
            }
        }
    }
    #endif
}
