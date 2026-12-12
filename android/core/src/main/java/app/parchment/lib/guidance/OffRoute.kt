package app.parchment.lib.guidance

import app.parchment.lib.directions.canonicalMode
import kotlin.math.abs
import kotlin.math.max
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
    ),
)

fun offRouteOptionsFor(mode: String): OffRouteOptions = MODE_OFF_ROUTE_OPTIONS[canonicalMode(mode)] ?: DEFAULT_OFF_ROUTE_OPTIONS

class OffRouteDetector(private var options: OffRouteOptions = DEFAULT_OFF_ROUTE_OPTIONS) {
    var isOffRoute = false
        private set
    private var strikes = 0
    private var rejoinStreak = 0
    /** Closest the traveller has come to the route while inside the departure grace. */
    private var departureOffset = Double.POSITIVE_INFINITY

    fun configure(options: OffRouteOptions) {
        this.options = options
    }

    fun radius(accuracy: Double, distanceToManeuver: Double): Double {
        val base = max(options.minRadius, accuracy + options.accuracyMargin)
        return if (distanceToManeuver <= options.maneuverZone) base / 2 else base
    }

    fun update(input: OffRouteInput): Boolean {
        val radius = radius(input.accuracy, input.distanceToManeuver)

        if (isOffRoute) {
            rejoinStreak = if (input.offset < radius * options.rejoinFraction) rejoinStreak + 1 else 0
            if (rejoinStreak >= 2) reset()
            return isOffRoute
        }

        if (input.s < options.departureGrace && input.offset <= options.departureReach) {
            departureOffset = minOf(departureOffset, input.offset)
            // Heading away from the start isn't departure noise: the route begins behind the traveller.
            if (input.offset <= departureOffset + max(options.accuracyMargin, input.accuracy)) {
                strikes = 0
                return false
            }
        }

        val wrongCourse = input.courseError != null && input.speed != null &&
            input.speed > options.minCourseSpeed && abs(input.courseError) > options.courseLimit
        strikes = when {
            input.offset > radius -> strikes + 2
            wrongCourse -> strikes + 1
            else -> 0
        }

        val needed = max(options.minStrikes, (input.accuracy / 4).roundToInt())
        if (strikes >= needed) {
            isOffRoute = true
            rejoinStreak = 0
        }
        return isOffRoute
    }

    fun reset() {
        isOffRoute = false
        strikes = 0
        rejoinStreak = 0
        departureOffset = Double.POSITIVE_INFINITY
    }
}
