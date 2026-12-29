package app.parchment.lib.guidance

import app.parchment.lib.directions.canonicalMode
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// Hysteresis: leaving the route needs sustained evidence, rejoining needs the
// vehicle well back inside, so a noisy fix near the line can't flap the state.

data class OffRouteInput(
    /** Perpendicular distance to the route, metres. */
    val offset: Double,
    val accuracy: Double,
    val speed: Double?,
    /** Fix course minus route bearing, degrees. */
    val courseError: Double?,
    /** Distance along the route; departure noise is ignored near the start. */
    val s: Double,
    /** Distance to the next maneuver; tolerance tightens inside its zone. */
    val distanceToManeuver: Double,
    /** Metres moved since the previous fix. */
    val moved: Double = 0.0,
    /** Fix course minus the bearing of the route just ahead of the match, which a missed turn points away from. */
    val courseErrorAhead: Double? = courseError,
)

data class OffRouteOptions(
    val minRadius: Double = 50.0,
    val accuracyMargin: Double = 15.0,
    val maneuverZone: Double = 40.0,
    val courseLimit: Double = 45.0,
    val minCourseSpeed: Double = 3.0,
    val departureGrace: Double = 40.0,
    /** Offset past which the departure grace no longer holds: that far out, the traveller isn't at the start. */
    val departureReach: Double = 250.0,
    val rejoinFraction: Double = 0.5,
    /** Strikes to leave the route; an outside fix scores two, a wrong course one. */
    val minStrikes: Int = 4,
    /** Beyond this (or the fix's own error, if wider) a fix no longer sits on the route. */
    val snapRadius: Double = 20.0,
    /** A course this far off the route's, at walking pace or faster, points somewhere else. */
    val looseCourseSpeed: Double = 2.0,
    /** Metres driven away from the route, outside [snapRadius], that count as a detour. */
    val detourDistance: Double = 60.0,
    /** Above this speed, a course [turnOffCourse] off the route's with the offset growing is a turn off it. */
    val turnOffSpeed: Double = 6.0,
    val turnOffCourse: Double = 50.0,
    val turnOffFixes: Int = 2,
)

val DEFAULT_OFF_ROUTE_OPTIONS = OffRouteOptions()

private val MODE_OFF_ROUTE_OPTIONS = mapOf(
    "driving" to DEFAULT_OFF_ROUTE_OPTIONS,
    "cycling" to DEFAULT_OFF_ROUTE_OPTIONS.copy(
        minRadius = 30.0,
        accuracyMargin = 10.0,
        maneuverZone = 25.0,
        courseLimit = 90.0,
        minCourseSpeed = 2.0,
        departureGrace = 25.0,
        departureReach = 150.0,
        snapRadius = 15.0,
        detourDistance = 40.0,
        turnOffSpeed = Double.POSITIVE_INFINITY,
    ),
    "walking" to DEFAULT_OFF_ROUTE_OPTIONS.copy(
        minRadius = 20.0,
        accuracyMargin = 8.0,
        maneuverZone = 15.0,
        // Walking course is noisy; only heading back along the route counts.
        courseLimit = 120.0,
        minCourseSpeed = 0.8,
        departureGrace = 10.0,
        departureReach = 100.0,
        minStrikes = 6,
        snapRadius = 15.0,
        looseCourseSpeed = 0.8,
        detourDistance = 30.0,
        turnOffSpeed = Double.POSITIVE_INFINITY,
    ),
)

fun offRouteOptionsFor(mode: String): OffRouteOptions = MODE_OFF_ROUTE_OPTIONS[canonicalMode(mode)] ?: DEFAULT_OFF_ROUTE_OPTIONS

/**
 * Whether the traveller has left the route. Before that, [isLoose] says the fixes have stopped agreeing with it (off to
 * the side or heading elsewhere) for a couple of fixes, so the puck shows where they really are and which way they face.
 */
class OffRouteDetector(private var options: OffRouteOptions = DEFAULT_OFF_ROUTE_OPTIONS) {
    var isOffRoute = false
        private set
    var isLoose = false
        private set
    /** Request the next fix promptly, without declaring a detour on one noisy sample. */
    val needsConfirmation: Boolean get() = divergingFixes > 0 || strikes > 0 || isLoose || isOffRoute

    private var strikes = 0
    private var rejoinStreak = 0
    private var divergingFixes = 0
    private var agreeingFixes = 0
    private var detoured = 0.0
    private var lastOffset: Double? = null
    private var turningOff = 0
    /** Closest the traveller has come to the route while inside the departure grace. */
    private var departureOffset = Double.POSITIVE_INFINITY

    fun configure(options: OffRouteOptions) {
        this.options = options
    }

    fun radius(accuracy: Double, distanceToManeuver: Double): Double {
        val base = max(options.minRadius, accuracy + options.accuracyMargin)
        return if (distanceToManeuver <= options.maneuverZone) base / 2 else base
    }

    /** Where a fix stops sitting on the route: never inside its own reported error. */
    fun snapRadius(accuracy: Double): Double = max(options.snapRadius, accuracy * SNAP_ACCURACY_SCALE + options.accuracyMargin / 3)

    fun update(input: OffRouteInput): Boolean {
        val radius = radius(input.accuracy, input.distanceToManeuver)
        val snap = snapRadius(input.accuracy)
        val diverging = diverging(input, snap)
        val turnedOff = turnedOff(input, snap)

        if (isOffRoute) {
            val back = input.offset < min(radius * options.rejoinFraction, snap) && !diverging
            rejoinStreak = if (back) rejoinStreak + 1 else 0
            if (rejoinStreak >= REJOIN_FIXES) reset()
            return isOffRoute
        }

        if (input.s < options.departureGrace && input.offset <= options.departureReach) {
            departureOffset = minOf(departureOffset, input.offset)
            // Heading away from the start isn't departure noise: the route begins behind the traveller.
            if (input.offset <= departureOffset + max(options.accuracyMargin, input.accuracy)) {
                strikes = 0
                settleLoose(false, input)
                return false
            }
        }

        settleLoose(diverging, input)

        val wrongCourse = input.courseError != null && input.speed != null &&
            input.speed > options.minCourseSpeed && abs(input.courseError) > options.courseLimit
        strikes = when {
            input.offset > radius -> strikes + 2
            wrongCourse -> strikes + 1
            else -> 0
        }

        val needed = max(options.minStrikes, (input.accuracy / 4).roundToInt())
        val detour = detoured >= options.detourDistance && input.offset > snap
        if (strikes >= needed || detour || turnedOff) {
            isOffRoute = true
            rejoinStreak = 0
        }
        return isOffRoute
    }

    /** Driving away from the line at speed on a course that isn't the route's, outside a maneuver's zone. */
    private fun turnedOff(input: OffRouteInput, snap: Double): Boolean {
        val growing = lastOffset?.let { input.offset > it + OFFSET_GROWTH } ?: false
        lastOffset = input.offset
        val course = input.courseErrorAhead
        val speed = input.speed
        val away = course != null && speed != null && speed > options.turnOffSpeed && abs(course) > options.turnOffCourse &&
            input.offset > snap && growing && input.distanceToManeuver > options.maneuverZone
        turningOff = if (away) turningOff + 1 else 0
        return turningOff >= options.turnOffFixes
    }

    /** Off to the side of the route, or moving across or against it well clear of the line. */
    private fun diverging(input: OffRouteInput, snap: Double): Boolean {
        if (input.offset > snap) return true
        val course = input.courseError ?: return false
        val speed = input.speed ?: return false
        // Right on the line the matched segment's bearing lags a turn; only a course well clear of it counts.
        val clear = input.offset > max(COURSE_CLEARANCE, input.accuracy * SNAP_ACCURACY_SCALE)
        return clear && speed > options.looseCourseSpeed && abs(course) > options.courseLimit
    }

    private fun settleLoose(diverging: Boolean, input: OffRouteInput) {
        if (diverging) {
            divergingFixes++
            agreeingFixes = 0
            detoured += input.moved
            if (divergingFixes >= LOOSE_FIXES) isLoose = true
        } else {
            agreeingFixes++
            divergingFixes = 0
            detoured = 0.0
            if (agreeingFixes >= LOOSE_FIXES) isLoose = false
        }
    }

    fun reset() {
        isOffRoute = false
        isLoose = false
        strikes = 0
        rejoinStreak = 0
        divergingFixes = 0
        agreeingFixes = 0
        detoured = 0.0
        lastOffset = null
        turningOff = 0
        departureOffset = Double.POSITIVE_INFINITY
    }

    private companion object {
        /** Fixes in a row that loosen the puck from the route, or snap it back. */
        const val LOOSE_FIXES = 2
        const val REJOIN_FIXES = 2
        const val SNAP_ACCURACY_SCALE = 1.5
        const val COURSE_CLEARANCE = 8.0
        const val OFFSET_GROWTH = 1.0
    }
}
