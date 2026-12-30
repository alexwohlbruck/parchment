import Foundation

// The web's `lib/guidance/guidance-engine.ts`: fuses fixes and motion into the traveller's position on the route.
// Times are seconds on one clock (the web uses epoch seconds).

public nonisolated struct Fix: Equatable, Sendable {
    /// Seconds, when the fix was taken.
    public var t: Double
    public var position: Coordinates
    /// Metres, 1σ.
    public var accuracy: Double
    /// m/s.
    public var speed: Double?
    /// Course over ground, degrees.
    public var heading: Double?

    public init(t: Double, position: Coordinates, accuracy: Double, speed: Double? = nil, heading: Double? = nil) {
        self.t = t
        self.position = position
        self.accuracy = accuracy
        self.speed = speed
        self.heading = heading
    }
}

public nonisolated struct PuckState: Equatable, Sendable {
    public var position: Coordinates
    public var bearing: Double
    public var s: Double
    public var speed: Double
    /// `s` places the traveller on the route. While the fixes diverge from it, `position` and `bearing` are still theirs.
    public var snapped: Bool
    public var stepIndex: Int
    /// No usable fix lately: placed by dead reckoning.
    public var estimated: Bool
}

public nonisolated struct EngineDiagnostics: Sendable {
    public var lastFix: Fix?
    /// The latest fix as delivered, however inaccurate.
    public var rawFix: Fix?
    public var lastMatch: RouteMatch?
    public var accepted: Bool
    public var still: Bool
    /// Motion sensors alone; nil without them.
    public var sensorStill: Bool?
    public var sigma: Double
    public var estimated: Bool
    /// Steps per second; nil without a steady walk.
    public var cadence: Double?
    public var stride: Double
    /// When the last motion sample came in.
    public var motionAt: Double?
    /// The latest barometer reading.
    public var pressure: (t: Double, hPa: Double)?
}

public nonisolated struct EngineOptions: Sendable {
    /// Filter tuning; its jerk noise, when given, overrides the mode's.
    public var filter: AlongRouteFilter.Options?
    /// Below this reported speed (m/s) a fix counts as stationary; the mode's by default.
    public var stillSpeed: Double?
    public var maxAccuracy = 50.0

    public init() {}
}

public nonisolated final class GuidanceEngine {
    private static let correctionTimeConstant = 0.6
    private static let backwardTolerance = 25.0
    /// Fraction of speed the puck keeps while the estimate catches up from behind.
    private static let catchUpCreep = 0.35
    /// A fix this good anchors what the traveller can have reached since.
    private static let trustedAccuracy = 25.0
    /// Coarser than this, a fix says nothing worth folding in.
    private static let coarseLimit = 1000.0
    private static let reachMargin = 20.0
    /// Without a usable fix for this long, or this many requested intervals, the signal is lost.
    private static let lossAfterSec = 5.0
    private static let lossAfterIntervals = 2.5
    /// The car's speedometer counts for coasting while it's this fresh.
    private static let carSpeedFreshSec = 3.0
    private static let strideLearnSec = 10.0
    /// How far past the match the route's own heading is read, so a missed turn shows as a wrong course.
    private static let aheadMetres = 30.0

    private struct Anchor {
        var t: Double
        var s: Double
        var sigma: Double
    }

    public private(set) var route: NavRoute
    private let options: EngineOptions
    private var filter: AlongRouteFilter?
    private var heading = HeadingFilter()
    private var offRoute = OffRouteDetector()
    private var yaw = YawRateEstimator()
    private var stillness = StillnessDetector()
    private var pedometer = Pedometer()
    private var relocation = RelocationVote()

    private var correction = 0.0
    private var correctionAt = 0.0
    private var renderedS = 0.0
    private var renderedAt: Double?
    private var stillFixes = 0
    private var stillSpeed: Double
    private var lastFix: Fix?
    private var rawFix: Fix?
    private var heldS: Double?
    private var lastMatch: RouteMatch?
    private var lastAccepted = true
    private var offRoutePosition: (from: Coordinates, at: Double, correction: Coordinates)?

    private var trustedFix: Fix?
    private var anchor: Anchor?
    private var lastGood: (t: Double, s: Double, v: Double)?
    private var strideMark: (t: Double, s: Double)?
    private var fixIntervalSec = 1.0
    private var clock = -Double.infinity
    private var estimated = false
    private var frozenPosition = false
    private var coastStopped = false
    private var drivingMotion = DrivingMotion()
    private var motionAt: Double?
    private var pressure: (t: Double, hPa: Double)?
    private var carSpeed: (t: Double, speed: Double)?

    public init(_ route: NavRoute, options: EngineOptions = EngineOptions()) {
        self.route = route
        self.options = options
        stillSpeed = options.stillSpeed ?? ModeProfile.of(route.segments.first?.mode ?? "driving").stillSpeed
    }

    public var isOffRoute: Bool { offRoute.isOffRoute }

    public var diagnostics: EngineDiagnostics {
        EngineDiagnostics(
            lastFix: lastFix, rawFix: rawFix, lastMatch: lastMatch, accepted: lastAccepted, still: stillFixes >= 2,
            sensorStill: stillness.isStill(), sigma: filter?.positionSigma ?? 0, estimated: estimated,
            cadence: pedometer.cadence(clock), stride: pedometer.stride, motionAt: motionAt, pressure: pressure
        )
    }

    /// Steps counted after `from` up to `to`, seconds.
    public func stepsBetween(_ from: Double, _ to: Double) -> Int {
        pedometer.stepsBetween(from, to)
    }

    /// How often fixes were asked for; a gap is only a loss once several are overdue.
    public func setFixInterval(ms: Int) {
        fixIntervalSec = Double(ms) / 1000
    }

    public func pushMotion(_ sample: MotionSample, linearAcceleration: Vec3? = nil) {
        if let linearAcceleration { drivingMotion.push(sample, linear: linearAcceleration) }
        motionAt = sample.t
        if let hPa = sample.pressure { pressure = (sample.t, hPa) }
        stillness.push(sample)
        pedometer.push(sample)
        heading.integrate(sample.t, yawRate: yaw.push(sample))
    }

    /// The car's own speedometer, m/s at `t`, which carries the estimate through a tunnel at the car's real pace.
    public func pushCarSpeed(t: Double, speed: Double) {
        guard (0...70).contains(speed), t.isFinite, t > (carSpeed?.t ?? -.infinity) else { return }
        carSpeed = (t, speed)
    }

    private func vehicleSpeed(at t: Double) -> Double? {
        guard let carSpeed, (0...Self.carSpeedFreshSec).contains(t - carSpeed.t) else { return nil }
        return carSpeed.speed
    }

    /// Run before the position gate, speedometer and watch. Re-stamped copies of a
    /// moving fix must not anchor progress. Vibration alone cannot contradict a reported stop.
    public func consumeFrozenDrivingFix(_ fix: Fix, now: Double) -> Bool {
        guard let lastFix, let lastGood, fix.t - lastFix.t >= 0.5,
              route.segment(at: lastGood.s)?.mode == "driving", lastFix.accuracy <= Self.trustedAccuracy,
              Geodesy.distanceMeters(lastFix.position, fix.position) <= (frozenPosition ? 2 : 0.3) else { return false }
        let vehicle = vehicleSpeed(at: now)
        if let vehicle, vehicle < 1 { return false }
        if vehicle == nil, let speed = fix.speed, speed < 1, (drivingMotion.speed(at: now) ?? 0) < 4 { return false }
        let moving = vehicle.map { $0 >= 3 } ?? ((lastFix.speed ?? 0) >= 5 && stillness.sustainedMotion(at: now))
        guard frozenPosition || moving else { return false }
        frozenPosition = true
        lastAccepted = false
        advance(now)
        return true
    }

    /// `now` is when the fix is handled, seconds; fixes arrive late.
    public func pushFix(_ fix: Fix, now: Double? = nil) {
        let now = now ?? fix.t
        let at = max(now, fix.t)
        if consumeFrozenDrivingFix(fix, now: at) { return }
        rawFix = fix
        advance(at)
        if fix.accuracy > options.maxAccuracy { return nudge(fix) }
        if !reachable(fix) { return considerRelocation(fix, now: now) }
        relocation.reset()

        guard let match = match(fix) else { return }
        let recovering = estimated && fix.accuracy <= Self.trustedAccuracy && route.segment(at: match.s)?.mode == "driving"
        let isOff = checkOffRoute(fix, match)
        if recovering, !isOff, !offRoute.isDiverging, match.offset <= max(12, fix.accuracy) {
            // The car may have stopped while coasting. Start from the confirmed
            // location instead of forcing GPS to catch up with the prediction.
            filter = nil
            correction = 0
        }
        frozenPosition = false
        coastStopped = false
        lastFix = fix
        lastMatch = match
        estimated = false
        lastAccepted = true
        if isOff {
            updateOffRoute(fix)
        } else {
            if offRoute.isDiverging { trackFree(fix) } else { offRoutePosition = nil }
            updateOnRoute(fix, match, now: at)
        }
        settle(fix)
    }

    private func checkOffRoute(_ fix: Fix, _ match: RouteMatch) -> Bool {
        let nextIndex = route.stepIndex(at: match.s) + 1
        let step = nextIndex < route.steps.count ? route.steps[nextIndex] : nil
        offRoute.options = OffRouteOptions.of(route.segment(at: match.s)?.mode ?? "driving")
        return offRoute.update(OffRouteInput(
            offset: match.offset, accuracy: fix.accuracy, speed: fix.speed,
            courseError: fix.heading.map { Bearing.delta(match.bearing, $0) }, s: match.s,
            distanceToManeuver: step.map { $0.startDistance - match.s } ?? .infinity,
            travelled: travelled(to: fix),
            courseErrorAhead: fix.heading.map { Bearing.delta(bearingAhead(match.s), $0) }
        ))
    }

    private func bearingAhead(_ s: Double) -> Double {
        let to = min(route.length, s + Self.aheadMetres)
        if to - s < 1 { return route.bearing(at: s) }
        return Geodesy.bearingDeg(route.point(at: s), route.point(at: to))
    }

    /// Metres moved since the last fix: the reported speed over the gap, else the straight line.
    private func travelled(to fix: Fix) -> Double {
        guard let last = lastFix, fix.t > last.t else { return 0 }
        let dt = min(5, fix.t - last.t)
        if let speed = fix.speed { return speed < stillSpeed ? 0 : speed * dt }
        return min(Geodesy.distanceMeters(last.position, fix.position), DeadReckoning.plausibleSpeed(route, lastMatch?.s ?? 0) * dt)
    }

    /// The filter's window: around the prediction, never past what the traveller can have reached.
    private func match(_ fix: Fix) -> RouteMatch? {
        let predicted = filter?.predict(fix.t)
        let reach = reach(fix.t)
        let margin = 2 * fix.accuracy
        var window: (from: Double, to: Double)?
        if let predicted {
            let ahead = reach.map { max(predicted.s, $0.hi) } ?? predicted.s + max(200, 10 * predicted.v)
            let from = estimated && route.segment(at: anchor?.s ?? 0)?.mode == "driving"
                ? min(anchor?.s ?? predicted.s, predicted.s) : predicted.s
            window = (from - 50 - margin, ahead + margin)
        } else if let reach {
            window = (reach.lo - margin, reach.hi + margin)
        }
        return RouteMatcher.match(route, fix.position, window: window,
                                  course: (fix.speed ?? 0) > 3 ? fix.heading : nil, sigma: fix.accuracy)
    }

    private func settle(_ fix: Fix) {
        lastGood = (fix.t, filter?.state.s ?? lastGood?.s ?? 0, filter?.state.v ?? fix.speed ?? 0)
        estimated = false
        // A fix the filter gated out can't anchor reach, or later fixes are searched for around the stale estimate.
        guard lastAccepted else { return }
        if route.segment(at: lastGood?.s ?? 0)?.mode == "driving" { drivingMotion.accept(fix) }
        if fix.accuracy > Self.trustedAccuracy && trustedFix != nil { return }
        trustedFix = fix
        guard let filter, !offRoute.isOffRoute else { return }
        let s = filter.state.s
        anchor = Anchor(t: fix.t, s: s, sigma: max(fix.accuracy, filter.positionSigma))
        learnStride(fix.t, s)
    }

    private func learnStride(_ t: Double, _ s: Double) {
        guard route.segment(at: s)?.mode == "walking", let mark = strideMark, s >= mark.s, t - mark.t <= 3 * Self.strideLearnSec else {
            strideMark = (t, s)
            return
        }
        if t - mark.t < Self.strideLearnSec { return }
        pedometer.learnStride(distance: s - mark.s, steps: pedometer.stepsBetween(mark.t, t))
        strideMark = (t, s)
    }

    /// Route distances the traveller can be between at `t`, given the last trusted fix.
    private func reach(_ t: Double) -> (lo: Double, hi: Double)? {
        guard let anchor else { return nil }
        let dt = max(0, t - anchor.t)
        let slack = anchor.sigma + Self.reachMargin
        return (anchor.s - DeadReckoning.plausibleSpeed(route, anchor.s) * dt - slack,
                DeadReckoning.reachAhead(route, anchor.s, seconds: dt) + slack)
    }

    /// Whether the fix lies within travelling distance of the last trusted one.
    private func reachable(_ fix: Fix) -> Bool {
        guard let trusted = trustedFix else { return true }
        let from = anchor?.s ?? 0
        let range = DeadReckoning.reachAhead(route, from, seconds: max(0, fix.t - trusted.t)) - from
        return Geodesy.distanceMeters(trusted.position, fix.position) - trusted.accuracy - fix.accuracy <= range + Self.reachMargin
    }

    private func considerRelocation(_ fix: Fix, now: Double) {
        guard fix.accuracy <= Self.trustedAccuracy else { return }
        if isAwayFromRoute(fix) { return stray(fix) }
        let speed = DeadReckoning.plausibleSpeed(route, anchor?.s ?? 0)
        guard relocation.offer(fix, maxSpeed: speed) else { return }
        relocation.reset()
        filter = nil
        anchor = nil
        trustedFix = nil
        offRoute.reset()
        offRoutePosition = nil
        pushFix(fix, now: now)
    }

    /// Out of reach and far from every part of the route: no glitch along it, the traveller has left it.
    private func isAwayFromRoute(_ fix: Fix) -> Bool {
        guard let nearest = RouteMatcher.match(route, fix.position, sigma: fix.accuracy) else { return false }
        return nearest.offset > offRoute.radius(accuracy: fix.accuracy, distanceToManeuver: .infinity)
    }

    /// Counts toward leaving the route without moving the estimate along it.
    private func stray(_ fix: Fix) {
        relocation.reset()
        guard let match = match(fix), checkOffRoute(fix, match) else { return }
        frozenPosition = false
        coastStopped = false
        lastFix = fix
        lastMatch = match
        estimated = false
        lastAccepted = true
        updateOffRoute(fix)
        settle(fix)
    }

    /// A coarse fix may only pull the estimate within its own uncertainty, and within reach.
    private func nudge(_ fix: Fix) {
        guard var filter, !offRoute.isOffRoute, fix.accuracy <= Self.coarseLimit else { return }
        let s = filter.state.s
        let reach = reach(fix.t)
        let from = max(reach?.lo ?? 0, s - fix.accuracy)
        let to = min(reach?.hi ?? route.length, s + fix.accuracy)
        guard to > from else { return }
        guard let match = RouteMatcher.match(route, fix.position, window: (from, to), sigma: fix.accuracy),
              match.offset <= fix.accuracy else { return }
        filter.nudge(t: max(fix.t, filter.time), s: match.s, sigma: fix.accuracy)
        confine(&filter, fix.t)
        self.filter = filter
    }

    private func confine(_ filter: inout AlongRouteFilter, _ t: Double) {
        let reach = reach(t)
        let limit = estimated ? estimateLimit() : .infinity
        filter.confine(reach?.lo ?? -.infinity, min(reach?.hi ?? .infinity, limit))
    }

    /// How far an estimate may run without a fix confirming it.
    private func estimateLimit() -> Double {
        let s = lastGood?.s ?? 0
        guard let span = route.segment(at: s), span.mode == "driving" else { return DeadReckoning.maneuverLimit(route, s) }
        let turn = route.steps.first { $0.startDistance > s }?.startDistance ?? route.length
        return max(s, min(turn, span.endDistance) - 1)
    }

    public func isLost(_ t: Double) -> Bool {
        guard let last = lastGood else { return false }
        if route.segment(at: last.s)?.mode == "driving" { return frozenPosition || t - last.t > max(2.5, 1.5 * fixIntervalSec) }
        return t - last.t > max(Self.lossAfterSec, Self.lossAfterIntervals * fixIntervalSec)
    }

    /// While the signal is lost, carry the estimate on by steps, stillness or a settling speed.
    private func advance(_ t: Double) {
        clock = max(clock, t)
        estimated = isLost(t)
        guard estimated, var filter, let last = lastGood, t > filter.time else { return }
        let s = filter.state.s
        let mode = route.segment(at: s)?.mode ?? "driving"
        let tunnel = route.edge(at: s)?.roadEnvironment == "tunnel"
        let sensor = mode == "driving" ? motionAt.flatMap { (0...1).contains(t - $0) ? stillness.isStill() : nil } : stillness.isStill()
        let driving = mode == "driving"
        let vehicle = driving ? vehicleSpeed(at: t) : nil
        let inertial = driving && vehicle == nil ? drivingMotion.speed(at: t) : nil
        let speed = driving ? (lastFix?.speed ?? last.v) : last.v
        let coast = DeadReckoning.coastSpeed(.init(
            mode: mode, speed: speed, lostFor: t - last.t,
            stepSpeed: pedometer.speed(t), still: sensor, tunnel: tunnel,
            carSpeed: vehicle,
            maxSpeed: DeadReckoning.plausibleSpeed(route, s), inertialSpeed: inertial
        ))
        // Vibration alone must never restart a stopped car. Bound drift even
        // where the road continues for a long distance without a maneuver.
        if driving && coast.speed <= 0.3 { coastStopped = true }
        filter.coast(t, speed: driving && coastStopped ? 0 : coast.speed, speedSigma: coast.sigma)
        if driving {
            let range = vehicle != nil ? 4000.0 : (tunnel ? 3200.0 : 600.0)
            filter.confine(last.s, max(s, last.s + range))
        }
        confine(&filter, t)
        self.filter = filter
    }

    private func updateOnRoute(_ fix: Fix, _ match: RouteMatch, now: Double) {
        let before = filter != nil ? renderTarget(now) : nil
        let mode = route.segment(at: match.s)?.mode ?? "driving"
        let profile = ModeProfile.of(mode)
        filter?.setJerkSigma(options.filter?.jerkSigma ?? profile.jerkSigma)
        stillSpeed = options.stillSpeed ?? profile.stillSpeed

        let still = isStill(fix)
        let sigma = max(3, fix.accuracy)
        var next: AlongRouteFilter
        if var current = filter {
            if still && current.agrees(t: fix.t, s: match.s, sigma: sigma) {
                current.hold(fix.t)
                lastAccepted = true
            } else {
                let stepSpeed = mode == "walking" && fix.accuracy > Self.trustedAccuracy ? pedometer.speed(fix.t) : nil
                lastAccepted = current.update(t: fix.t, s: match.s, sigma: sigma, speed: stepSpeed ?? fix.speed)
            }
            next = current
        } else {
            next = AlongRouteFilter(s: match.s, v: fix.speed ?? 0, t: fix.t, sigma: fix.accuracy, options: options.filter ?? .init())
            renderedS = match.s
        }
        confine(&next, fix.t)
        filter = next

        if let before {
            // Carry the visual position across the update; the gap then decays.
            correction = before - next.predict(now).s
            correctionAt = now
        }
        if offRoutePosition == nil { heading.correct(match.bearing, gain: 1) }
    }

    private func updateOffRoute(_ fix: Fix) {
        trackFree(fix)
        filter = nil
    }

    /// Draws the traveller at their fix on their own course, eased from where the puck was.
    private func trackFree(_ fix: Fix) {
        if (fix.speed ?? 0) > offRoute.options.looseSpeed, let course = fix.heading {
            heading.correct(course, gain: offRoutePosition == nil ? 1 : 0.3)
        }
        let rendered = offRoutePosition != nil ? offRoutePoint(fix.t) : (renderedAt != nil ? RouteLine.drawnPoint(route, renderedS) : fix.position)
        offRoutePosition = (fix.position, fix.t,
                            Coordinates(lat: rendered.lat - fix.position.lat, lng: rendered.lng - fix.position.lng))
    }

    private func offRoutePoint(_ t: Double) -> Coordinates {
        guard let state = offRoutePosition, let fix = lastFix else { return lastFix?.position ?? route.points.first ?? Coordinates(lat: 0, lng: 0) }
        let dt = min(5, max(0, t - state.at))
        let decay = exp(-dt / Self.correctionTimeConstant)
        let base: Coordinates
        if let speed = fix.speed, speed > 0.7, let bearing = heading.value {
            base = Geodesy.project(state.from, speedMps: speed, headingDeg: bearing, seconds: dt)
        } else {
            base = state.from
        }
        return Coordinates(lat: base.lat + state.correction.lat * decay, lng: base.lng + state.correction.lng * decay)
    }

    private func isStill(_ fix: Fix) -> Bool {
        let sensorStill = motionAt.flatMap { abs($0 - fix.t) <= 1 ? stillness.isStill() : nil }
        let still = fix.speed.map { $0 < stillSpeed && sensorStill != false } ?? (sensorStill == true)
        stillFixes = still ? stillFixes + 1 : 0
        return stillFixes >= 2
    }

    private func renderTarget(_ t: Double) -> Double {
        guard let filter else { return renderedS }
        let decay = exp(-max(0, t - correctionAt) / Self.correctionTimeConstant)
        return filter.predict(t).s + correction * decay
    }

    /// Pins the puck at `s` while fixes can't place it; nil lets fixes drive it again.
    public func hold(_ s: Double?) {
        heldS = s
    }

    public var holding: Bool { heldS != nil }

    /// Puts the puck at `s` at `t`, as when the traveller says where they are; fixes refine it from there.
    public func relocate(_ s: Double, t: Double) {
        let sigma = Self.trustedAccuracy
        heldS = nil
        frozenPosition = false
        coastStopped = false
        drivingMotion = DrivingMotion()
        offRoute.reset()
        offRoutePosition = nil
        relocation.reset()
        filter = AlongRouteFilter(s: s, v: 0, t: t, sigma: sigma, options: options.filter ?? .init())
        anchor = Anchor(t: t, s: s, sigma: sigma)
        trustedFix = nil
        lastGood = (t, s, 0)
        correction = 0
        renderedS = s
        renderedAt = nil
    }

    /// The puck for the frame drawn at `t`.
    public func sample(_ t: Double) -> PuckState? {
        advance(t)
        if let heldS { return puck(at: heldS, speed: 0) }
        if offRoute.isOffRoute, offRoutePosition != nil {
            return PuckState(position: offRoutePoint(t), bearing: heading.value ?? 0, s: renderedS, speed: lastFix?.speed ?? 0,
                             snapped: false, stepIndex: route.stepIndex(at: renderedS), estimated: estimated)
        }
        guard let filter else { return nil }

        let speed = filter.predict(t).v
        let limit = min(route.length, estimated ? estimateLimit() : .infinity)
        var s = min(limit, renderTarget(t))
        // Small backward corrections slow the puck instead of reversing it.
        if s < renderedS && s > renderedS - Self.backwardTolerance {
            let dt = renderedAt.map { min(0.1, max(0, t - $0)) } ?? 0
            s = min(limit, renderedS + speed * Self.catchUpCreep * dt)
        }
        renderedS = s
        renderedAt = t
        if offRoute.isDiverging, offRoutePosition != nil {
            // Still placed along the route for progress, but drawn where the fixes are.
            return PuckState(position: offRoutePoint(t), bearing: heading.value ?? puck(at: s, speed: speed).bearing, s: s, speed: speed,
                             snapped: true, stepIndex: route.stepIndex(at: s), estimated: estimated)
        }
        return puck(at: s, speed: speed)
    }

    private func puck(at s: Double, speed: Double) -> PuckState {
        PuckState(
            position: RouteLine.drawnPoint(route, s),
            bearing: RouteLine.drawnLine(route).smoothedBearing(at: s, window: max(5, speed * 0.75)),
            s: s, speed: speed, snapped: true, stepIndex: route.stepIndex(at: s), estimated: estimated
        )
    }

    /// Swaps in a new route (a reroute), keeping the traveller's speed.
    public func setRoute(_ route: NavRoute) {
        let speed = filter?.state.v ?? 0
        let t = filter?.time ?? 0
        self.route = route
        filter = nil
        heldS = nil
        frozenPosition = false
        coastStopped = false
        drivingMotion = DrivingMotion()
        offRoute.reset()
        offRoutePosition = nil
        relocation.reset()
        anchor = nil
        strideMark = nil
        correction = 0
        renderedS = 0
        if let lastFix, let match = RouteMatcher.match(route, lastFix.position, sigma: lastFix.accuracy) {
            filter = AlongRouteFilter(s: match.s, v: speed, t: t, sigma: lastFix.accuracy, options: options.filter ?? .init())
            renderedS = match.s
        }
        if let good = lastGood { lastGood = (good.t, renderedS, good.v) }
    }
}
