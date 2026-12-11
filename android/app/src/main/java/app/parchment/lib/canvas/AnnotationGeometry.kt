package app.parchment.lib.canvas

import app.parchment.lib.measure.TURF_EARTH_RADIUS_M
import app.parchment.lib.measure.destination
import app.parchment.types.Coordinates
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

// The web's lib/canvas/annotation-geometry.ts and annotation-tools.ts.

const val CIRCLE_STEPS = 64
private const val DOODLE_TOLERANCE = 0.00002
private const val SNAP_DEGREES = 15.0
private const val MERCATOR_R = 6_378_137.0

val TOOL_MINIMUM = mapOf(
    "pin" to 1, "line" to 2, "route" to 2, "polygon" to 3, "rectangle" to 3, "circle" to 2,
    "isochrone" to 1, "doodle" to 2, "text" to 1, "note" to 1,
)

val TOOL_AUTOCOMPLETES = setOf("pin", "rectangle", "circle", "text", "note")

const val DEFAULT_NOTE_COLOR = "citrine"

fun isTextTool(tool: String) = tool == "text" || tool == "note"

private val AREA_TOOLS = setOf("polygon", "rectangle", "circle", "isochrone")

fun isAreaTool(tool: String) = tool in AREA_TOOLS

fun isComplete(tool: String, count: Int) = count >= (TOOL_MINIMUM[tool] ?: 1)

/** What Add point does at the crosshair (`crosshairAction`), named on the button. */
enum class CrosshairAction { AddPoint, Close, SetCenter, SetRadius, StartHere }

fun crosshairAction(tool: String, placed: Int, closes: Boolean): CrosshairAction = when {
    tool == "polygon" && closes -> CrosshairAction.Close
    tool == "circle" -> if (placed == 0) CrosshairAction.SetCenter else CrosshairAction.SetRadius
    tool == "isochrone" -> CrosshairAction.StartHere
    else -> CrosshairAction.AddPoint
}

/** `turf.toMercator`. */
fun toMercator(p: Position): Position {
    val lng = p[0]
    val lat = p[1].coerceIn(-89.99999, 89.99999)
    return listOf(MERCATOR_R * lng * PI / 180, MERCATOR_R * ln(tan(PI / 4 + lat * PI / 360)))
}

/** `turf.toWgs84`. */
fun toWgs84(p: Position): Position =
    listOf(p[0] * 180 / PI / MERCATOR_R, (PI / 2 - 2 * atan(exp(-p[1] / MERCATOR_R))) * 180 / PI)

/** A point [t] of the way from [a] to [b] along the line that's straight in Web Mercator. */
fun mercatorLerp(a: Position, b: Position, t: Double): Position {
    val (ax, ay) = toMercator(a)
    val (bx, by) = toMercator(b)
    return toWgs84(listOf(ax + (bx - ax) * t, ay + (by - ay) * t))
}

/** Three positions: a baseline then its depth, at any angle. Two: opposite corners of an upright one. */
fun rectangleRing(positions: List<Position>): List<Position> {
    val a = positions[0]
    val b = positions[1]
    val c = positions.getOrNull(2)
    if (c == null) return listOf(listOf(a[0], a[1]), listOf(b[0], a[1]), listOf(b[0], b[1]), listOf(a[0], b[1]), listOf(a[0], a[1]))
    val (ax, ay) = toMercator(a)
    val (bx, by) = toMercator(b)
    val (cx, cy) = toMercator(c)
    val length = hypot(bx - ax, by - ay).takeIf { it != 0.0 } ?: 1.0
    val ux = (bx - ax) / length
    val uy = (by - ay) / length
    val nx = -uy
    val ny = ux
    val depth = (cx - bx) * nx + (cy - by) * ny
    return listOf(
        listOf(ax, ay), listOf(bx, by), listOf(bx + nx * depth, by + ny * depth), listOf(ax + nx * depth, ay + ny * depth), listOf(ax, ay),
    ).map(::toWgs84)
}

private fun coord(p: Position) = Coordinates(p[1], p[0])
private fun pos(c: Coordinates): Position = listOf(c.lng, c.lat)

/** `turf.distance` in metres. */
fun turfDistance(a: Position, b: Position): Double {
    val dLat = Math.toRadians(b[1] - a[1])
    val dLng = Math.toRadians(b[0] - a[0])
    val h = sin(dLat / 2).pow(2) + sin(dLng / 2).pow(2) * cos(Math.toRadians(a[1])) * cos(Math.toRadians(b[1]))
    return 2 * atan2(sqrt(h), sqrt(1 - h)) * TURF_EARTH_RADIUS_M
}

/** `turf.bearing`. */
fun turfBearing(a: Position, b: Position): Double {
    val lat1 = Math.toRadians(a[1])
    val lat2 = Math.toRadians(b[1])
    val dLng = Math.toRadians(b[0] - a[0])
    return Math.toDegrees(atan2(sin(dLng) * cos(lat2), cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLng)))
}

/** `turf.circle(center, radius, { steps: 64 })`'s closed ring. */
fun circlePositions(center: Position, radiusMeters: Double): List<Position> {
    val ring = (0 until CIRCLE_STEPS).map { pos(destination(coord(center), radiusMeters, it * -360.0 / CIRCLE_STEPS)) }
    return ring + listOf(ring.first())
}

private fun niceRadius(meters: Double): Double {
    if (meters <= 0) return meters
    val magnitude = 10.0.pow(floor(log10(meters)))
    return listOf(1.0, 2.0, 2.5, 5.0, 10.0).map { it * magnitude }.minBy { kotlin.math.abs(it - meters) }
}

private fun snapAlong(from: Position, cursor: Position): Position {
    val snapped = Math.round(turfBearing(from, cursor) / SNAP_DEGREES) * SNAP_DEGREES
    return pos(destination(coord(from), turfDistance(from, cursor), snapped))
}

/** Where a tap lands with a hardware keyboard's Shift held: round angles, squares, round radii. */
fun constrainPosition(tool: String, positions: List<Position>, cursor: Position): Position {
    if (tool == "rectangle" && positions.size == 1) return snapAlong(positions[0], cursor)
    if (tool == "rectangle" && positions.size == 2) {
        val (ax, ay) = toMercator(positions[0])
        val (bx, by) = toMercator(positions[1])
        val length = hypot(bx - ax, by - ay)
        if (length == 0.0) return cursor
        val nx = -(by - ay) / length
        val ny = (bx - ax) / length
        val (cx, cy) = toMercator(cursor)
        val depth = (cx - bx) * nx + (cy - by) * ny
        val square = (if (depth == 0.0) 1.0 else sign(depth)) * length
        return toWgs84(listOf(bx + nx * square, by + ny * square))
    }
    if (tool == "circle" && positions.size == 1) {
        val centre = positions[0]
        return pos(destination(coord(centre), niceRadius(turfDistance(centre, cursor)), turfBearing(centre, cursor)))
    }
    if (tool == "line" || tool == "polygon" || tool == "route") {
        val from = positions.lastOrNull() ?: return cursor
        return snapAlong(from, cursor)
    }
    return cursor
}

/** `turf.simplify` with `highQuality`: Douglas–Peucker on planar degrees. */
fun simplifyPath(points: List<Position>, tolerance: Double): List<Position> {
    if (points.size <= 2) return points
    val sq = tolerance * tolerance
    val keep = BooleanArray(points.size)
    keep[0] = true
    keep[points.size - 1] = true
    fun segDist(p: Position, a: Position, b: Position): Double {
        var x = a[0]
        var y = a[1]
        var dx = b[0] - x
        var dy = b[1] - y
        if (dx != 0.0 || dy != 0.0) {
            val t = ((p[0] - x) * dx + (p[1] - y) * dy) / (dx * dx + dy * dy)
            if (t > 1) { x = b[0]; y = b[1] } else if (t > 0) { x += dx * t; y += dy * t }
        }
        dx = p[0] - x
        dy = p[1] - y
        return dx * dx + dy * dy
    }
    fun step(first: Int, last: Int) {
        var max = sq
        var index = -1
        for (i in first + 1 until last) {
            val d = segDist(points[i], points[first], points[last])
            if (d > max) { index = i; max = d }
        }
        if (index < 0) return
        keep[index] = true
        if (index - first > 1) step(first, index)
        if (last - index > 1) step(index, last)
    }
    step(0, points.size - 1)
    return points.filterIndexed { i, _ -> keep[i] }
}

/** A freehand stroke tidied: simplified, one pass of Chaikin, simplified again. */
fun smoothStroke(positions: List<Position>): List<Position> {
    if (positions.size < 3) return positions
    val simplified = simplifyPath(positions, DOODLE_TOLERANCE)
    if (simplified.size < 3) return simplified
    val smoothed = mutableListOf(simplified[0])
    for (i in 0 until simplified.size - 1) {
        val (ax, ay) = simplified[i]
        val (bx, by) = simplified[i + 1]
        smoothed += listOf(ax + (bx - ax) * 0.25, ay + (by - ay) * 0.25)
        smoothed += listOf(ax + (bx - ax) * 0.75, ay + (by - ay) * 0.75)
    }
    smoothed += simplified.last()
    return simplifyPath(smoothed, DOODLE_TOLERANCE / 2)
}

/** Rounded to [places], as the web rounds a saved camera. */
internal fun roundTo(value: Double, places: Int): Double {
    val scale = 10.0.pow(places)
    return (value * scale).roundToLong() / scale
}
