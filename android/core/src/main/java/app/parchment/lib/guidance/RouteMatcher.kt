package app.parchment.lib.guidance

import app.parchment.lib.geo.bearingDeg
import app.parchment.lib.geo.distanceMeters
import app.parchment.types.Coordinates
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

// Searches only a window of route distance, so a parallel road or a loop's
// other pass can't win by being geometrically closer.

data class RouteMatch(
    /** Distance along the route of the matched point. */
    val s: Double,
    val point: Coordinates,
    /** Perpendicular distance from the fix to the route, metres. */
    val offset: Double,
    /** Route bearing at the match. */
    val bearing: Double,
    /** Fix course minus route bearing, when the fix had a usable course. */
    val courseError: Double?,
)

data class MatchWindow(val from: Double, val to: Double)

private const val DEFAULT_COURSE_WEIGHT = 0.6

/**
 * [window] limits the search in route distance (null searches the whole route), [course] is the fix's course over
 * ground, [courseWeight] the metres-equivalent cost per degree of course error, [sigma] the expected position error.
 */
fun matchToRoute(
    route: NavRoute,
    fix: Coordinates,
    window: MatchWindow? = null,
    course: Double? = null,
    courseWeight: Double = DEFAULT_COURSE_WEIGHT,
    sigma: Double? = null,
): RouteMatch? {
    val points = route.points
    val cumulative = route.cumulative
    if (points.size < 2) return null

    val from = if (window != null) segmentIndexAt(route, max(0.0, window.from)) else 0
    val to = if (window != null) segmentIndexAt(route, min(route.length, window.to)) else points.size - 2
    val scale = max(3.0, sigma ?: 5.0)
    val cosLat = cos(Math.toRadians(fix.lat))

    var best: RouteMatch? = null
    var bestCost = Double.POSITIVE_INFINITY
    for (i in from..to) {
        val a = points[i]
        val b = points[i + 1]
        val t = projectOntoSegment(a, b, fix, cosLat).t
        val point = Coordinates(a.lat + (b.lat - a.lat) * t, a.lng + (b.lng - a.lng) * t)
        val offset = distanceMeters(fix, point)
        val bearing = bearingDeg(a, b)
        val courseError = course?.let { angleDelta(bearing, it) }
        val courseCost = if (courseError == null) 0.0 else abs(courseError) * courseWeight / scale
        val cost = (offset / scale) * (offset / scale) + courseCost * courseCost
        if (best == null || cost < bestCost) {
            best = RouteMatch(cumulative[i] + (cumulative[i + 1] - cumulative[i]) * t, point, offset, bearing, courseError)
            bestCost = cost
        }
    }
    return best
}
