package app.parchment.lib.guidance

import app.parchment.lib.directions.DrivingSide
import app.parchment.lib.directions.GradientStop
import app.parchment.lib.geo.haversineMeters
import app.parchment.lib.geo.projectLatLng
import app.parchment.types.Coordinates
import kotlin.math.max

// Paint for the navigated route: one source, colour by mode per segment, the
// travelled part greyed. Rebuilt a few times a second, never per frame.

const val TRAVELLED_COLOR = "#9ca3af"
const val TRAVELLED_CASE_COLOR = "#6b7280"
const val HIDDEN_COLOR = "rgba(0, 0, 0, 0)"

/** A stretch of route distance, as where the route is laid over a bridge deck instead. */
data class RouteSpan(val start: Double, val end: Double)

/** A `step` over `line-progress`: [base] from the start, then each stop's colour from its fraction on. */
data class StepGradient(val base: String, val stops: List<GradientStop>)

/** A value per zoom for an exponential (base 2) `interpolate` over `zoom`. */
data class ZoomStop(val zoom: Double, val value: Double)

/**
 * [progressAt] maps route distance to where it falls along the drawn line, 0 to 1 (by default the route itself);
 * [hidden] stretches are left undrawn.
 */
fun routeGradient(
    route: NavRoute,
    travelled: Double,
    colorFor: (NavSegment) -> String,
    travelledColor: String,
    progressAt: ((Double) -> Double)? = null,
    hidden: List<RouteSpan> = emptyList(),
): StepGradient {
    val length = max(1.0, route.length)
    val progress = progressAt ?: { d: Double -> (d / length).coerceIn(0.0, 1.0) }
    fun colorAt(d: Double): String {
        if (hidden.any { d >= it.start && d < it.end }) return HIDDEN_COLOR
        if (d < travelled) return travelledColor
        val segment = route.segments.find { d < it.endDistance } ?: route.segments.lastOrNull()
        return segment?.let(colorFor) ?: travelledColor
    }
    val breaks = (listOf(travelled) + route.segments.map { it.startDistance } + hidden.flatMap { listOf(it.start, it.end) })
        .filter { it > 0 && it < route.length }
        .sorted()

    // `step` needs strictly ascending stops: a stop landing on its predecessor replaces it.
    var base = colorAt(0.0)
    val stops = mutableListOf<GradientStop>()
    var last = 0.0
    for (d in breaks) {
        val at = progress(d)
        val color = colorAt(d)
        if (color == (stops.lastOrNull()?.color ?: base)) continue
        when {
            at > last -> {
                stops += GradientStop(at, color)
                last = at
            }
            stops.isEmpty() -> base = color
            else -> stops[stops.lastIndex] = stops.last().copy(color = color)
        }
    }
    // MapLibre rejects a `step` without at least one stop.
    return StepGradient(base, stops.ifEmpty { listOf(GradientStop(1.0, base)) })
}

/** Route distance to `line-progress` along a line drawn apart from the route, whose own length differs from the route's. */
fun drawnProgress(line: MeasuredLine): (Double) -> Double {
    val points = line.points
    val drawn = DoubleArray(points.size)
    for (i in 1 until points.size) {
        val a = points[i - 1]
        val b = points[i]
        drawn[i] = drawn[i - 1] + haversineMeters(a.lat, a.lng, b.lat, b.lng)
    }
    val total = max(1e-6, drawn.lastOrNull() ?: 0.0)
    return progress@{ d ->
        if (points.size < 2) return@progress 0.0
        val i = segmentIndexAt(line, d)
        val c = line.cumulative
        val span = c[i + 1] - c[i]
        val t = if (span > 0) ((d - c[i]) / span).coerceIn(0.0, 1.0) else if (d >= c[i + 1]) 1.0 else 0.0
        ((drawn[i] + (drawn[i + 1] - drawn[i]) * t) / total).coerceIn(0.0, 1.0)
    }
}

/** Half a lane: a driven route without lane geometry runs in its lanes, not on the road's centre line. */
private const val HALF_LANE_METERS = 1.8

/** What is drawn: the route in its lanes where it has them, else its centreline. */
fun drawnLine(route: NavRoute): MeasuredLine = route.laneLine ?: route

/** Metres right of the drawn line the route is shown: none on a lane line, and none off the road. */
fun drawnOffsetMeters(route: NavRoute): Double {
    if (route.laneLine != null) return 0.0
    if (route.segments.isEmpty() || route.segments.any { it.mode != "driving" }) return 0.0
    return if (route.drivingSide == DrivingSide.Left) -HALF_LANE_METERS else HALF_LANE_METERS
}

/** Where the route is shown at route distance [s], so the puck rides the line drawn for it. */
fun drawnPoint(route: NavRoute, s: Double): Coordinates = pointBeside(drawnLine(route), s, drawnOffsetMeters(route))

/** The line's point at [at], moved [offset] metres to its right to sit on an offset route line. */
fun pointBeside(route: MeasuredLine, at: Double, offset: Double = 0.0): Coordinates {
    val p = pointAt(route, at)
    return if (offset != 0.0) projectLatLng(p, offset, smoothedBearingAt(route, at, 3.0) + 90, 1.0) else p
}

/** The route's offset from the road's centre to the middle of its travel lanes, in pixels at zooms 10 and 22. */
fun laneOffset(metres: Double, lat: Double): List<ZoomStop> =
    listOf(10.0, 22.0).map { ZoomStop(it, metres / metersPerPixel(it, lat)) }
