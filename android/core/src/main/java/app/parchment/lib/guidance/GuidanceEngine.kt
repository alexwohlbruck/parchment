package app.parchment.lib.guidance

import app.parchment.lib.geo.bearingDeg
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.geo.projectLatLng
import app.parchment.types.Coordinates
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

// Fuses fixes and motion into the vehicle's position on the route. Times are
// epoch seconds, as on the web.

data class Fix(
    val t: Double,
    val position: Coordinates,
    val accuracy: Double,
    val speed: Double?,
    val heading: Double?,
)

data class PuckState(
    val position: Coordinates,
    val bearing: Double,
    val s: Double,
    val speed: Double,
    val snapped: Boolean,
    val stepIndex: Int,
    /** No usable fix lately: placed by dead reckoning. */
    val estimated: Boolean,
    /** Still on the route, but drawn where the fixes are and facing their course: they've stopped agreeing with it. */
    val loose: Boolean = false,
)

/** Where to draw the puck: on the route as drawn while it rides it, else where the fixes put it. */
fun PuckState.shownAt(route: NavRoute): Coordinates = if (snapped && !loose) drawnPoint(route, s) else position

data class PressureReading(val t: Double, val hPa: Double)

data class EngineDiagnostics(
    val lastFix: Fix?,
    /** The latest fix as delivered, however inaccurate. */
    val rawFix: Fix?,
    val lastMatch: RouteMatch?,
    val accepted: Boolean,
    val still: Boolean,
    /** Motion sensors alone; null without them. */
    val sensorStill: Boolean?,
    val sigma: Double,
    val estimated: Boolean,
    /** Steps per second; null without a steady walk. */
    val cadence: Double?,
    val stride: Double,
    /** When the last motion sample came in; null before any. */
    val motionAt: Double?,
    /** The latest barometer reading; null without one. */
    val pressure: PressureReading?,
)

data class EngineOptions(
    /** Overrides the jerk noise each mode profile sets; the rest tunes the filter. */
    val filter: FilterOptions = DEFAULT_FILTER_OPTIONS,
    val jerkSigma: Double? = null,
    /** Below this reported speed (m/s) a fix counts as stationary; null takes the mode's. */
    val stillSpeed: Double? = null,
    val maxAccuracy: Double = 50.0,
)

private const val CORRECTION_TIME_CONSTANT = 0.6
private const val BACKWARD_TOLERANCE = 25.0
/** Fraction of speed the puck keeps while the estimate catches up from behind. */
private const val CATCH_UP_CREEP = 0.35
/** A fix this good anchors what the traveller can have reached since. */
private const val TRUSTED_ACCURACY = 25.0
/** Coarser than this, a fix says nothing worth folding in. */
private const val COARSE_LIMIT = 1000.0
private const val REACH_MARGIN = 20.0
/** Without a usable fix for this long, or this many requested intervals, the signal is lost. */
private const val LOSS_AFTER_SEC = 5.0
private const val LOSS_AFTER_INTERVALS = 2.5
/** The car's speedometer counts for coasting while it's this fresh. */
private const val CAR_SPEED_FRESH_SEC = 3.0
private const val STRIDE_LEARN_SEC = 10.0
/** A fix's course is trusted above this speed, m/s; looser below it once the fixes have left the route's line. */
private const val COURSE_SPEED = 3.0
/** How far past the match the route's own heading is read, so a missed turn shows as a wrong course. */
private const val AHEAD_METRES = 30.0
private const val LOOSE_COURSE_SPEED = 1.0

private data class Anchor(val t: Double, val s: Double, val sigma: Double)

private data class GoodFix(val t: Double, val s: Double, val v: Double)

private data class StrideMark(val t: Double, val s: Double)

private data class Reach(val lo: Double, val hi: Double)

private data class OffRoutePosition(val from: Coordinates, val at: Double, val correction: Coordinates)

class GuidanceEngine(route: NavRoute, private val options: EngineOptions = EngineOptions()) {
    var navRoute: NavRoute = route
        private set

    private val filterOptions = options.jerkSigma?.let { options.filter.copy(jerkSigma = it) } ?: options.filter
    private var filter: AlongRouteFilter? = null
    private val heading = HeadingFilter()
    private val offRoute = OffRouteDetector()
    private val yaw = YawRateEstimator()
    private val stillness = StillnessDetector()
    private val pedometer = Pedometer()
    private val relocation = RelocationVote()

    private var correction = 0.0
    private var correctionAt = 0.0
    private var renderedS = 0.0
    private var renderedAt: Double? = null
    private var stillFixes = 0
    private var stillSpeed = options.stillSpeed ?: modeProfile(route.segments.firstOrNull()?.mode ?: "driving").stillSpeed
    private var lastFix: Fix? = null
    private var rawFix: Fix? = null
    private var heldS: Double? = null
    private var lastMatch: RouteMatch? = null
    private var lastAccepted = true
    private var offRoutePosition: OffRoutePosition? = null
    /** Where the puck was last drawn, which a puck leaving the route's line eases from. */
    private var drawnAt: Coordinates? = null

    private var trustedFix: Fix? = null
    private var anchor: Anchor? = null
    private var lastGood: GoodFix? = null
    private var strideMark: StrideMark? = null
    private var fixIntervalSec = 1.0
    private var clock = Double.NEGATIVE_INFINITY
    private var estimated = false
    private var motionAt: Double? = null
    private var pressure: PressureReading? = null
    private var carSpeed: Pair<Double, Double>? = null

    val isOffRoute: Boolean get() = offRoute.isOffRoute

    /** The fixes have stopped agreeing with the route, so the puck shows the real position and course. */
    val isLoose: Boolean get() = offRoute.isLoose

    val needsRouteConfirmation: Boolean get() = offRoute.needsConfirmation

    val diagnostics: EngineDiagnostics
        get() = EngineDiagnostics(
            lastFix = lastFix,
            rawFix = rawFix,
            lastMatch = lastMatch,
            accepted = lastAccepted,
            still = stillFixes >= 2,
            sensorStill = stillness.isStill(),
            sigma = filter?.positionSigma ?: 0.0,
            estimated = estimated,
            cadence = pedometer.cadence(clock),
            stride = pedometer.stride,
            motionAt = motionAt,
            pressure = pressure,
        )

    /** Steps counted after [from] up to [to], seconds. */
    fun stepsBetween(from: Double, to: Double): Int = pedometer.stepsBetween(from, to)

    /** How often fixes were asked for; a gap is only a loss once several are overdue. */
    fun setFixInterval(ms: Double) {
        fixIntervalSec = ms / 1000
    }

    fun pushMotion(sample: MotionSample) {
        motionAt = sample.t
        sample.pressure?.let { pressure = PressureReading(sample.t, it) }
        stillness.push(sample)
        pedometer.push(sample)
        heading.integrate(sample.t, yaw.push(sample))
    }

    /** The car's own speedometer, m/s at [t], which carries the estimate through a tunnel at the car's real pace. */
    fun pushCarSpeed(t: Double, speed: Double) {
        carSpeed = t to speed
    }

    /** [now] is the wall-clock time the fix is handled; fixes arrive late. */
    fun pushFix(fix: Fix, now: Double = fix.t) {
        val at = max(now, fix.t)
        rawFix = fix
        advance(at)
        if (fix.accuracy > options.maxAccuracy) return nudge(fix)
        if (!reachable(fix)) return considerRelocation(fix, now)
        relocation.reset()

        val match = match(fix) ?: return

        val off = checkOffRoute(fix, match)
        lastFix = fix
        lastMatch = match
        estimated = false
        lastAccepted = true
        when {
            off -> updateOffRoute(fix)
            offRoute.isLoose -> {
                updateOnRoute(fix, match, at)
                trackRaw(fix)
            }
            else -> {
                offRoutePosition = null
                updateOnRoute(fix, match, at)
            }
        }
        settle(fix)
    }

    private fun checkOffRoute(fix: Fix, match: RouteMatch): Boolean {
        val step = navRoute.steps.getOrNull(stepIndexAt(navRoute, match.s) + 1)
        offRoute.configure(offRouteOptionsFor(segmentAt(navRoute, match.s)?.mode ?: "driving"))
        return offRoute.update(
            OffRouteInput(
                offset = match.offset,
                accuracy = fix.accuracy,
                speed = fix.speed,
                courseError = fix.heading?.let { angleDelta(match.bearing, it) },
                s = match.s,
                distanceToManeuver = step?.let { it.startDistance - match.s } ?: Double.POSITIVE_INFINITY,
                moved = lastFix?.let { distanceMeters(it.position, fix.position) } ?: 0.0,
                courseErrorAhead = fix.heading?.let { angleDelta(bearingAhead(match.s), it) },
            ),
        )
    }

    private fun bearingAhead(s: Double): Double {
        val to = min(navRoute.length, s + AHEAD_METRES)
        if (to - s < 1) return bearingAt(navRoute, s)
        return bearingDeg(pointAt(navRoute, s), pointAt(navRoute, to))
    }

    /** The filter's window: around the prediction, never past what the traveller can have reached. */
    private fun match(fix: Fix): RouteMatch? {
        val predicted = filter?.predict(fix.t)
        val reach = reach(fix.t)
        val margin = 2 * fix.accuracy
        val window = when {
            predicted != null -> {
                val ahead = if (reach != null) max(predicted.s, reach.hi) else predicted.s + max(200.0, 10 * predicted.v)
                MatchWindow(predicted.s - 50 - margin, ahead + margin)
            }
            reach != null -> MatchWindow(reach.lo - margin, reach.hi + margin)
            else -> null
        }
        return matchToRoute(navRoute, fix.position, window = window, course = courseOf(fix), sigma = fix.accuracy)
    }

    private fun courseOf(fix: Fix, minSpeed: Double = COURSE_SPEED): Double? = if (fix.speed != null && fix.speed > minSpeed) fix.heading else null

    private fun settle(fix: Fix) {
        val f = filter
        lastGood = GoodFix(fix.t, f?.state?.s ?: lastGood?.s ?: 0.0, f?.state?.v ?: fix.speed ?: 0.0)
        estimated = false
        // A fix the filter gated out can't anchor reach, or later fixes are searched for around the stale estimate.
        if (!lastAccepted) return
        if (fix.accuracy > TRUSTED_ACCURACY && trustedFix != null) return
        trustedFix = fix
        if (f == null || offRoute.isOffRoute) return
        val s = f.state.s
        anchor = Anchor(fix.t, s, max(fix.accuracy, f.positionSigma))
        learnStride(fix.t, s)
    }

    private fun learnStride(t: Double, s: Double) {
        val mark = strideMark
        if (segmentAt(navRoute, s)?.mode != "walking" || mark == null || s < mark.s || t - mark.t > 3 * STRIDE_LEARN_SEC) {
            strideMark = StrideMark(t, s)
            return
        }
        if (t - mark.t < STRIDE_LEARN_SEC) return
        pedometer.learnStride(s - mark.s, pedometer.stepsBetween(mark.t, t))
        strideMark = StrideMark(t, s)
    }

    /** Route distances the traveller can be between at [t], given the last trusted fix. */
    private fun reach(t: Double): Reach? {
        val a = anchor ?: return null
        val dt = max(0.0, t - a.t)
        val slack = a.sigma + REACH_MARGIN
        return Reach(a.s - plausibleSpeed(navRoute, a.s) * dt - slack, reachAhead(navRoute, a.s, dt) + slack)
    }

    /** Whether the fix lies within travelling distance of the last trusted one. */
    private fun reachable(fix: Fix): Boolean {
        val trusted = trustedFix ?: return true
        val from = anchor?.s ?: 0.0
        val range = reachAhead(navRoute, from, max(0.0, fix.t - trusted.t)) - from
        return distanceMeters(trusted.position, fix.position) - trusted.accuracy - fix.accuracy <= range + REACH_MARGIN
    }

    private fun considerRelocation(fix: Fix, now: Double) {
        if (fix.accuracy > TRUSTED_ACCURACY) return
        if (isAwayFromRoute(fix)) return stray(fix)
        val speed = plausibleSpeed(navRoute, anchor?.s ?: 0.0)
        if (!relocation.offer(fix, speed)) return
        relocation.reset()
        filter = null
        anchor = null
        trustedFix = null
        offRoute.reset()
        offRoutePosition = null
        pushFix(fix, now)
    }

    /** Out of reach and far from every part of the route: no glitch along it, the traveller has left it. */
    private fun isAwayFromRoute(fix: Fix): Boolean {
        val nearest = matchToRoute(navRoute, fix.position, sigma = fix.accuracy) ?: return false
        return nearest.offset > offRoute.radius(fix.accuracy, Double.POSITIVE_INFINITY)
    }

    /** Counts toward leaving the route without moving the estimate along it. */
    private fun stray(fix: Fix) {
        relocation.reset()
        val match = match(fix) ?: return
        if (!checkOffRoute(fix, match)) return
        lastFix = fix
        lastMatch = match
        estimated = false
        lastAccepted = true
        updateOffRoute(fix)
        settle(fix)
    }

    /** A coarse fix may only pull the estimate within its own uncertainty, and within reach. */
    private fun nudge(fix: Fix) {
        val f = filter
        if (f == null || offRoute.isOffRoute || fix.accuracy > COARSE_LIMIT) return
        val s = f.state.s
        val reach = reach(fix.t)
        val from = max(reach?.lo ?: 0.0, s - fix.accuracy)
        val to = min(reach?.hi ?: navRoute.length, s + fix.accuracy)
        if (to <= from) return
        val match = matchToRoute(navRoute, fix.position, window = MatchWindow(from, to), sigma = fix.accuracy) ?: return
        if (match.offset > fix.accuracy) return
        f.nudge(max(fix.t, f.time), match.s, fix.accuracy)
        confine(f, fix.t)
    }

    private fun confine(f: AlongRouteFilter, t: Double) {
        val reach = reach(t)
        val limit = if (estimated) estimateLimit() else Double.POSITIVE_INFINITY
        f.confine(reach?.lo ?: Double.NEGATIVE_INFINITY, min(reach?.hi ?: Double.POSITIVE_INFINITY, limit))
    }

    /** How far an estimate may run without a fix confirming it. */
    private fun estimateLimit(): Double = maneuverLimit(navRoute, lastGood?.s ?: 0.0)

    private fun isLost(t: Double): Boolean {
        val last = lastGood ?: return false
        return t - last.t > max(LOSS_AFTER_SEC, LOSS_AFTER_INTERVALS * fixIntervalSec)
    }

    /** While the signal is lost, carry the estimate on by steps, stillness or a settling speed. */
    private fun advance(t: Double) {
        clock = max(clock, t)
        estimated = isLost(t)
        val f = filter
        val last = lastGood
        if (!estimated || f == null || last == null || t <= f.time) return
        val s = f.state.s
        val coast = coastSpeed(
            CoastInput(
                mode = segmentAt(navRoute, s)?.mode ?: "driving",
                speed = last.v,
                lostFor = t - last.t,
                stepSpeed = pedometer.speed(t),
                still = stillness.isStill(),
                tunnel = edgeAt(navRoute, s)?.roadEnvironment == "tunnel",
                carSpeed = carSpeed?.takeIf { t - it.first <= CAR_SPEED_FRESH_SEC }?.second,
                maxSpeed = plausibleSpeed(navRoute, s),
            ),
        )
        f.coast(t, coast.speed, coast.sigma)
        confine(f, t)
    }

    private fun updateOnRoute(fix: Fix, match: RouteMatch, now: Double) {
        val before = if (filter != null) renderTarget(now) else null
        val mode = segmentAt(navRoute, match.s)?.mode ?: "driving"
        val profile = modeProfile(mode)
        filter?.setJerkSigma(options.jerkSigma ?: profile.jerkSigma)
        stillSpeed = options.stillSpeed ?: profile.stillSpeed

        val still = isStill(fix)
        val sigma = max(3.0, fix.accuracy)
        val existing = filter
        val f = when {
            existing == null -> AlongRouteFilter(FilterSeed(match.s, fix.speed ?: 0.0, fix.t, fix.accuracy), filterOptions).also {
                filter = it
                renderedS = match.s
            }
            still && existing.agrees(fix.t, match.s, sigma) -> existing.also {
                it.hold(fix.t)
                lastAccepted = true
            }
            else -> existing.also {
                val stepSpeed = if (mode == "walking" && fix.accuracy > TRUSTED_ACCURACY) pedometer.speed(fix.t) else null
                lastAccepted = it.update(FilterFix(fix.t, match.s, sigma, stepSpeed ?: fix.speed))
            }
        }
        confine(f, fix.t)

        if (before != null) {
            // Carry the visual position across the update; the gap then decays.
            correction = before - f.predict(now).s
            correctionAt = now
        }
        if (!offRoute.isLoose) heading.correct(match.bearing, 1.0)
    }

    private fun updateOffRoute(fix: Fix) {
        trackRaw(fix)
        filter = null
    }

    /** Follows the fixes themselves, easing from where the puck was drawn so it never jumps. */
    private fun trackRaw(fix: Fix) {
        courseOf(fix, LOOSE_COURSE_SPEED)?.let { heading.correct(it, if (offRoutePosition == null) 1.0 else 0.3) }
        val rendered = if (offRoutePosition != null) offRoutePoint(fix.t) else drawnAt ?: fix.position
        offRoutePosition = OffRoutePosition(
            from = fix.position,
            at = fix.t,
            correction = Coordinates(rendered.lat - fix.position.lat, rendered.lng - fix.position.lng),
        )
    }

    private fun offRoutePoint(t: Double): Coordinates {
        val state = offRoutePosition
        val fix = lastFix
        if (state == null || fix == null) return fix?.position ?: navRoute.points[0]
        val dt = (t - state.at).coerceIn(0.0, 5.0)
        val decay = exp(-dt / CORRECTION_TIME_CONSTANT)
        val bearing = heading.value
        val base = if (fix.speed != null && fix.speed > 0.7 && bearing != null) projectLatLng(state.from, fix.speed, bearing, dt) else state.from
        return Coordinates(base.lat + state.correction.lat * decay, base.lng + state.correction.lng * decay)
    }

    private fun isStill(fix: Fix): Boolean {
        val sensorStill = stillness.isStill()
        val still = if (fix.speed != null) fix.speed < stillSpeed && sensorStill != false else sensorStill == true
        stillFixes = if (still) stillFixes + 1 else 0
        return stillFixes >= 2
    }

    private fun renderTarget(t: Double): Double {
        val f = filter ?: return renderedS
        val predicted = f.predict(t).s
        val decay = exp(-max(0.0, t - correctionAt) / CORRECTION_TIME_CONSTANT)
        return predicted + correction * decay
    }

    /** Pins the puck at [s] while fixes can't place it; null lets fixes drive it again. */
    fun hold(s: Double?) {
        heldS = s
    }

    val holding: Boolean get() = heldS != null

    /** Puts the puck at [s] at [t], as when the traveller says where they are; fixes refine it from there. */
    fun relocate(s: Double, t: Double) {
        heldS = null
        offRoute.reset()
        offRoutePosition = null
        relocation.reset()
        filter = AlongRouteFilter(FilterSeed(s, 0.0, t, TRUSTED_ACCURACY), filterOptions)
        anchor = Anchor(t, s, TRUSTED_ACCURACY)
        trustedFix = null
        lastGood = GoodFix(t, s, 0.0)
        correction = 0.0
        renderedS = s
        renderedAt = null
    }

    /** The puck for the frame rendered at [t]. */
    fun sample(t: Double): PuckState? {
        advance(t)
        heldS?.let { return puckAt(it, 0.0) }
        val puck = when {
            offRoute.isOffRoute && offRoutePosition != null -> rawPuck(t, onRoute = false)
            else -> {
                val f = filter ?: return null
                val snapped = snappedPuck(f, t)
                if (offRoute.isLoose && offRoutePosition != null) rawPuck(t, onRoute = true) else snapped
            }
        }
        drawnAt = puck.position
        return puck
    }

    /** Where the fixes put the traveller, facing their own course; progress along the route stays where it was. */
    private fun rawPuck(t: Double, onRoute: Boolean): PuckState = PuckState(
        position = offRoutePoint(t),
        bearing = heading.value ?: 0.0,
        s = renderedS,
        speed = lastFix?.speed ?: 0.0,
        snapped = onRoute,
        stepIndex = stepIndexAt(navRoute, renderedS),
        estimated = estimated,
        loose = onRoute,
    )

    private fun snappedPuck(f: AlongRouteFilter, t: Double): PuckState {
        val speed = f.predict(t).v
        val limit = min(navRoute.length, if (estimated) estimateLimit() else Double.POSITIVE_INFINITY)
        var s = min(limit, renderTarget(t))
        // Small backward corrections slow the puck instead of reversing it.
        if (s < renderedS && s > renderedS - BACKWARD_TOLERANCE) {
            val dt = renderedAt?.let { (t - it).coerceIn(0.0, 0.1) } ?: 0.0
            s = min(limit, renderedS + speed * CATCH_UP_CREEP * dt)
        }
        renderedS = s
        renderedAt = t
        return puckAt(s, speed)
    }

    private fun puckAt(s: Double, speed: Double): PuckState = PuckState(
        position = drawnPoint(navRoute, s),
        bearing = smoothedBearingAt(drawnLine(navRoute), s, max(5.0, speed * 0.75)),
        s = s,
        speed = speed,
        snapped = true,
        stepIndex = stepIndexAt(navRoute, s),
        estimated = estimated,
    )

    /** Swap in a new route (reroute) keeping the vehicle's speed. */
    fun setRoute(route: NavRoute) {
        // Leaving the route discards the along-road filter. Seed the replacement
        // from the accepted GPS sample, never a stopped vehicle at epoch zero.
        val speed = filter?.state?.v ?: lastFix?.speed ?: 0.0
        val t = filter?.time ?: lastFix?.t ?: clock
        navRoute = route
        filter = null
        heldS = null
        offRoute.reset()
        offRoutePosition = null
        relocation.reset()
        anchor = null
        strideMark = null
        correction = 0.0
        renderedS = 0.0
        renderedAt = null
        lastMatch = null
        lastFix?.let { fix ->
            matchToRoute(route, fix.position, sigma = fix.accuracy)?.let { match ->
                lastMatch = match
                filter = AlongRouteFilter(FilterSeed(match.s, speed, t, fix.accuracy), filterOptions)
                renderedS = match.s
            }
        }
        lastGood = lastGood?.copy(s = renderedS)
    }
}
