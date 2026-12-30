package app.parchment.lib.location

import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.geo.projectLatLng
import app.parchment.lib.guidance.angleDelta
import app.parchment.types.Coordinates
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ln

/** Signed metres to the right of travel, in each direction's own frame. Used only for drawing. */
data class RoadLanes(
    val forward: List<Double>,
    val backward: List<Double>,
    val width: Double,
    val forwardTurnOnly: Set<Int> = emptySet(),
    val backwardTurnOnly: Set<Int> = emptySet(),
)

/** A drivable road's line; [oneway] is 1 along it, -1 against it, 0 both ways (OpenMapTiles' `oneway`). */
data class Road(val points: List<Coordinates>, val oneway: Int = 0, val lanes: RoadLanes? = null)

/** Where the car is drawn on the road it was matched to, facing along it. */
data class RoadSnap(val position: Coordinates, val bearing: Double, val offset: Double, val lanes: RoadLanes? = null, val forward: Boolean = true)

private val DRIVABLE = setOf("motorway", "trunk", "primary", "secondary", "tertiary", "minor", "service", "busway")
private val OFF_STREET = setOf("parking_aisle", "driveway", "drive-through", "emergency_access")

/** Whether an OpenMapTiles `transportation` feature is a street the puck may snap to: never a parking aisle. */
fun isDrivableRoad(roadClass: String?, service: String?): Boolean = roadClass in DRIVABLE && service !in OFF_STREET

data class RoadMatchOptions(
    /** Below this the car is parked or crawling through a lot: it stays on its road only if it barely left it. */
    val snapSpeed: Double = 3.0,
    val minRadius: Double = 12.0,
    val maxRadius: Double = 30.0,
    /** How far a stopped car may drift off its road, or as far as its fixes are uncertain. */
    val holdRadius: Double = 10.0,
    val headingSigma: Double = 25.0,
    /** Bonus for staying on the road the car was on, or one joined to it: a parallel road needs to be clearly better. */
    val continuityBonus: Double = ln(4.0),
)

/**
 * A lightweight HMM-style matcher over the roads near the car: each candidate scores on its distance from the fix,
 * how well its direction agrees with the course, and whether it continues the road the car was last matched to.
 * Nothing near enough leaves the puck where the fixes put it, as in a car park or off-road.
 */
class RoadMatcher(private val options: RoadMatchOptions = RoadMatchOptions()) {
    private var last: RoadSnap? = null
    private var lastAt = 0.0

    fun reset() {
        last = null
    }

    fun match(at: TrackedPosition, roads: List<Road>): RoadSnap? {
        val previous = last?.takeIf { at.t - lastAt <= CONTINUITY_SEC }
        val moving = at.speed >= options.snapSpeed
        if (!moving && previous == null) return unsnap()
        val spread = maxOf(at.sigma, at.accuracy)
        val sigma = spread.coerceIn(MIN_SIGMA, MAX_SIGMA)
        val radius = (1.5 * spread).coerceIn(options.minRadius, options.maxRadius)
        val course = if (moving) at.heading else previous?.bearing ?: at.heading
        val expected = previous?.let { projectLatLng(it.position, at.speed, it.bearing, at.t - lastAt) }

        var best: Scored? = null
        for (road in roads) {
            val continues = previous != null && passesNear(road, previous.position)
            if (!moving && !continues) continue
            val reach = when {
                !moving -> spread.coerceIn(options.holdRadius, options.maxRadius)
                continues -> options.maxRadius
                else -> radius
            }
            for (i in 0 until road.points.size - 1) {
                val candidate = score(road, i, at.position, course, sigma, reach, expected, continues) ?: continue
                if (best == null || candidate.score > best.score) best = candidate
            }
        }
        val match = best ?: return unsnap()
        val snap = if (at.estimated && moving && previous != null) {
            pastBend(match, previous, at.position, roads) ?: match.snap
        } else match.snap
        last = snap
        lastAt = at.t
        return snap
    }

    private fun unsnap(): RoadSnap? {
        last = null
        return null
    }

    private class Scored(val snap: RoadSnap, val score: Double, val road: Road, val segment: Int, val forward: Boolean)

    /**
     * A dead-reckoned course is the old tangent. Scoring that course can keep winning at the same
     * segment end forever, even as the car travels past it. Advance only onto the adjacent segment
     * of that line, when there is no junction and the projection actually lies beyond the bend.
     */
    private fun pastBend(match: Scored, previous: RoadSnap, fix: Coordinates, roads: List<Road>): RoadSnap? {
        val road = match.road
        val points = road.points
        val step = if (match.forward) 1 else -1
        val vertex = if (match.forward) match.segment + 1 else match.segment
        val next = points.getOrNull(vertex + step) ?: return null
        val corner = points[vertex]
        if (distanceMeters(match.snap.position, corner) > 0.05) return null
        val before = project(points[vertex - step], corner, previous.position) ?: return null
        if (distanceMeters(previous.position, before.first) > JOINED_METERS) return null
        val (point, bearing) = project(corner, next, fix) ?: return null
        if (abs(angleDelta(match.snap.bearing, bearing)) > 45.0) return null
        val offset = distanceMeters(point, fix)
        if (offset >= match.snap.offset || distanceMeters(point, corner) < 1.0) return null
        if (roads.any { it !== road && passesNear(it, corner) }) return null
        return match.snap.copy(position = point, bearing = bearing, offset = offset)
    }

    private fun score(road: Road, i: Int, fix: Coordinates, course: Double?, sigma: Double, radius: Double, expected: Coordinates?, continues: Boolean): Scored? {
        val a = road.points[i]
        val b = road.points[i + 1]
        val (point, along) = project(a, b, fix) ?: return null
        val offset = distanceMeters(point, fix)
        if (offset > radius) return null
        val direction = travelDirection(along, road.oneway, course) ?: return null
        var score = -0.5 * (offset / sigma) * (offset / sigma)
        if (course != null) {
            val turn = angleDelta(direction, course) / options.headingSigma
            score -= 0.5 * turn * turn
        }
        if (expected != null) {
            val jump = distanceMeters(expected, point) / JUMP_SIGMA
            score -= 0.5 * jump * jump
        }
        if (continues) score += options.continuityBonus
        return Scored(RoadSnap(point, direction, offset, road.lanes, direction == along), score, road, i, direction == along)
    }

    /** The way a car may travel this segment closest to its course; null when neither is near it, or a one-way runs against it. */
    private fun travelDirection(along: Double, oneway: Int, course: Double?): Double? {
        val reverse = (along + 180) % 360
        val allowed = when (oneway) {
            1 -> listOf(along)
            -1 -> listOf(reverse)
            else -> listOf(along, reverse)
        }
        if (course == null) return allowed.first()
        val nearest = allowed.minBy { abs(angleDelta(it, course)) }
        return nearest.takeIf { abs(angleDelta(it, course)) <= MAX_COURSE_ERROR }
    }

    private fun passesNear(road: Road, point: Coordinates): Boolean = (0 until road.points.size - 1).any { i ->
        val near = project(road.points[i], road.points[i + 1], point) ?: return@any false
        distanceMeters(near.first, point) <= JOINED_METERS
    }

    private companion object {
        const val CONTINUITY_SEC = 5.0
        const val MIN_SIGMA = 5.0
        const val MAX_SIGMA = 20.0
        const val JUMP_SIGMA = 20.0
        const val JOINED_METERS = 4.0
        const val MAX_COURSE_ERROR = 60.0
    }
}

/** The point on segment [a]–[b] nearest [p], and the segment's bearing; null for a zero-length segment. */
private fun project(a: Coordinates, b: Coordinates, p: Coordinates): Pair<Coordinates, Double>? {
    val (dx, dy) = metresBetween(a, b)
    val len2 = dx * dx + dy * dy
    if (len2 < 1e-6) return null
    val (px, py) = metresBetween(a, p)
    val t = ((px * dx + py * dy) / len2).coerceIn(0.0, 1.0)
    val bearing = (Math.toDegrees(atan2(dx, dy)) + 360) % 360
    return offset(a, dx * t, dy * t) to bearing
}
