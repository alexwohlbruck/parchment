package app.parchment.lib.car

import app.parchment.lib.guidance.angleDelta
import app.parchment.lib.location.RoadSnap
import app.parchment.lib.location.TrackedPosition
import app.parchment.lib.location.metresBetween
import app.parchment.types.Coordinates
import kotlin.math.abs
import kotlin.math.asinh
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** Speeds are in km/h. Keep untagged streets as competitors so we never borrow a neighbour's limit. */
internal data class LimitWay(val points: List<Coordinates>, val oneway: Int, val forward: Double?, val backward: Double?)

private val ambiguous = setOf("conditional", "variable", "lanes", "motorcar", "motor_vehicle")
private val posted = Regex("""([0-9]{1,3}(?:\.[0-9]+)?)\s*(mph|km/h|kmh|kph)?""")

internal fun limitWay(points: List<Coordinates>, tags: Map<String, String>): LimitWay? {
    val road = carRoad(points, tags) ?: return null
    // A conditional, variable or lane-specific restriction cannot be reduced to one static sign.
    val complex = tags.keys.any { it.startsWith("maxspeed:") && it.split(':').any(ambiguous::contains) }
    fun limit(direction: String): Double? {
        if (complex) return null
        val value = tags["maxspeed:$direction"] ?: tags["maxspeed"] ?: return null
        val match = posted.matchEntire(value.trim().lowercase()) ?: return null
        val speed = match.groupValues[1].toDouble() * if (match.groupValues[2] == "mph") 1.609344 else 1.0
        return speed.takeIf { it in 3.0..250.0 }
    }
    return LimitWay(points, road.oneway, limit("forward"), limit("backward"))
}

internal fun limitTile(at: Coordinates): String {
    val x = ((at.lng + 180) / 360 * 32768).toInt().coerceIn(0, 32767)
    val y = ((1 - asinh(tan(Math.toRadians(at.lat.coerceIn(-85.05113, 85.05113)))) / Math.PI) * 16384)
        .toInt().coerceIn(0, 32767)
    return "osm_roads/15/$x/$y"
}

internal fun reliableLimitFix(track: TrackedPosition, snap: RoadSnap, ageMs: Long): Boolean =
    !track.estimated && ageMs in 0L..4_000L && track.accuracy in 0.0..12.0 && track.sigma in 0.0..12.0 &&
        snap.offset in 0.0..12.0 && (track.speed < 3 || track.heading?.let { abs(angleDelta(it, snap.bearing)) <= 30 } == true)

/** Cross the exact street geometry at the matched station, without reaching ahead to a new speed zone. */
internal fun List<LimitWay>.limitAt(snap: RoadSnap): Double? {
    val radians = Math.toRadians(snap.bearing)
    val east = sin(radians)
    val north = cos(radians)
    var best = Double.POSITIVE_INFINITY
    var next = Double.POSITIVE_INFINITY
    var answer: Double? = null
    for (way in this) {
        var nearest = Double.POSITIVE_INFINITY
        var speed: Double? = null
        val (x, y) = metresBetween(snap.position, way.points.first())
        var along = x * east + y * north
        var right = x * north - y * east
        for (i in 1 until way.points.size) {
            val (dx, dy) = metresBetween(snap.position, way.points[i])
            val end = dx * east + dy * north
            val side = dx * north - dy * east
            // Must straddle our station and align within 25 degrees. A wrong-way street can only veto.
            val length = end - along
            if (along * end <= 0 && abs(length) > 0.01 && abs(side - right) <= abs(length) * 0.4663
            ) {
                val distance = abs(right - along * (side - right) / length)
                if (distance < nearest) {
                    nearest = distance
                    speed = when {
                        length * way.oneway < 0 -> null
                        length > 0 -> way.forward
                        else -> way.backward
                    }
                }
            }
            along = end
            right = side
        }
        if (nearest < best) {
            next = best
            best = nearest
            answer = speed
        } else next = minOf(next, nearest)
    }
    return answer?.takeIf { best <= 4.0 && next - best > 3.0 }
}
