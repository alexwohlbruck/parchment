package app.parchment.lib.measure

import app.parchment.lib.geo.haversineMeters
import app.parchment.types.Coordinates
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

// The web's lib/measure/measure.ts.

enum class MeasureSystem { Metric, Imperial }

private const val ONE_MILE_M = 1609.344
private const val ONE_FOOT_M = 0.3048
private const val ONE_YARD_M = 0.9144
private const val ONE_KM_M = 1000.0
private const val ONE_SQ_MI_M2 = ONE_MILE_M * ONE_MILE_M
private const val ONE_SQ_FT_M2 = ONE_FOOT_M * ONE_FOOT_M
private const val ONE_KM2_M2 = 1_000_000.0
private const val ONE_ACRE_M2 = 4046.8564224

/** Turf 7's earth radius, which `turf.area` and `turf.circle` use, so areas match the web's to the digit. */
const val TURF_EARTH_RADIUS_M = 6_371_008.8

/** A unit a readout can be cycled to, with the factor from metres (or square metres) and its symbol. */
enum class MeasureUnit(val perUnit: Double, val symbol: String) {
    Feet(ONE_FOOT_M, "ft"), Yards(ONE_YARD_M, "yd"), Miles(ONE_MILE_M, "mi"), Meters(1.0, "m"), Kilometers(ONE_KM_M, "km"),
    SquareFeet(ONE_SQ_FT_M2, "ft²"), Acres(ONE_ACRE_M2, "ac"), SquareMiles(ONE_SQ_MI_M2, "mi²"), SquareMeters(1.0, "m²"), SquareKilometers(ONE_KM2_M2, "km²"),
}

val DISTANCE_UNITS = mapOf(
    MeasureSystem.Imperial to listOf(MeasureUnit.Feet, MeasureUnit.Yards, MeasureUnit.Miles),
    MeasureSystem.Metric to listOf(MeasureUnit.Meters, MeasureUnit.Kilometers),
)

val AREA_UNITS = mapOf(
    MeasureSystem.Imperial to listOf(MeasureUnit.SquareFeet, MeasureUnit.Acres, MeasureUnit.SquareMiles),
    MeasureSystem.Metric to listOf(MeasureUnit.SquareMeters, MeasureUnit.SquareKilometers),
)

/** `Intl.NumberFormat` with the given fraction digits, rounding half away from zero as it does. */
private fun formatNumber(value: Double, minFraction: Int, maxFraction: Int, locale: Locale): String =
    NumberFormat.getNumberInstance(locale).apply {
        minimumFractionDigits = minFraction
        maximumFractionDigits = maxFraction
        roundingMode = RoundingMode.HALF_UP
    }.format(value)

/** A distance in the unit that suits its size: ft or m until a mile or a kilometre, then mi or km. */
fun formatMeasureDistance(meters: Double, system: MeasureSystem, locale: Locale): String {
    if (meters == 0.0) return "0"
    if (system == MeasureSystem.Imperial) {
        val mi = meters / ONE_MILE_M
        val ft = meters / ONE_FOOT_M
        return when {
            meters >= ONE_MILE_M -> "${formatNumber(mi, 0, if (mi >= 10) 1 else 2, locale)} mi"
            ft >= 1 -> "${formatNumber(ft, 0, if (ft >= 100) 0 else 1, locale)} ft"
            else -> "${formatNumber(meters, 1, 1, locale)} m"
        }
    }
    val km = meters / ONE_KM_M
    return when {
        meters >= ONE_KM_M -> "${formatNumber(km, 0, if (km >= 10) 1 else 2, locale)} km"
        meters >= 1 -> "${formatNumber(meters, 0, if (meters >= 100) 0 else 1, locale)} m"
        else -> "${formatNumber(meters, 2, 2, locale)} m"
    }
}

/** An area in the unit that suits its size: ft², ac, mi² in imperial; m² until a km² in metric. */
fun formatMeasureArea(squareMeters: Double, system: MeasureSystem, locale: Locale): String {
    if (squareMeters == 0.0) return "0"
    if (system == MeasureSystem.Imperial) {
        val sqMi = squareMeters / ONE_SQ_MI_M2
        val ac = squareMeters / ONE_ACRE_M2
        val sqFt = squareMeters / ONE_SQ_FT_M2
        return when {
            squareMeters >= ONE_SQ_MI_M2 -> "${formatNumber(sqMi, 0, if (sqMi >= 0.1) 2 else 4, locale)} mi²"
            squareMeters >= ONE_ACRE_M2 -> "${formatNumber(ac, 0, if (ac >= 10) 1 else 2, locale)} ac"
            sqFt >= 1 -> "${formatNumber(sqFt, 0, if (sqFt >= 1000) 0 else 1, locale)} ft²"
            else -> "${formatNumber(squareMeters, 2, 2, locale)} m²"
        }
    }
    val sqKm = squareMeters / ONE_KM2_M2
    return when {
        squareMeters >= ONE_KM2_M2 -> "${formatNumber(sqKm, 0, if (sqKm >= 1) 2 else 4, locale)} km²"
        squareMeters >= 1 -> "${formatNumber(squareMeters, 0, if (squareMeters >= 10_000) 0 else 1, locale)} m²"
        else -> "${formatNumber(squareMeters, 2, 2, locale)} m²"
    }
}

/** The index into [DISTANCE_UNITS] of the unit [formatMeasureDistance] picks. */
fun smartDistanceUnitIndex(meters: Double, system: MeasureSystem): Int =
    if (system == MeasureSystem.Imperial) { if (meters >= ONE_MILE_M) 2 else 0 } else { if (meters >= ONE_KM_M) 1 else 0 }

/** The index into [AREA_UNITS] of the unit [formatMeasureArea] picks. */
fun smartAreaUnitIndex(squareMeters: Double, system: MeasureSystem): Int = when {
    system == MeasureSystem.Metric -> if (squareMeters >= ONE_KM2_M2) 1 else 0
    squareMeters >= ONE_SQ_MI_M2 -> 2
    squareMeters >= ONE_ACRE_M2 -> 1
    else -> 0
}

/** A distance or area in a fixed [unit], as a cycled readout shows it. */
fun formatMeasureInUnit(value: Double, unit: MeasureUnit, locale: Locale): String {
    if (value == 0.0) return "0"
    val v = value / unit.perUnit
    val maxFraction = when (unit) {
        MeasureUnit.Miles, MeasureUnit.Kilometers, MeasureUnit.Acres -> if (v >= 10) 1 else 2
        MeasureUnit.SquareMiles, MeasureUnit.SquareKilometers -> if (v >= 1) 2 else 4
        MeasureUnit.Feet, MeasureUnit.Yards, MeasureUnit.Meters -> if (v >= 100) 0 else 1
        MeasureUnit.SquareFeet, MeasureUnit.SquareMeters -> if (v >= 1000) 0 else 1
    }
    return "${formatNumber(v, 0, maxFraction, locale)} ${unit.symbol}"
}

/** The great-circle length of a path, in metres. */
fun pathLengthMeters(points: List<Coordinates>): Double =
    points.zipWithNext().sumOf { (a, b) -> haversineMeters(a.lat, a.lng, b.lat, b.lng) }

fun circleCircumferenceMeters(radiusMeters: Double) = 2 * PI * radiusMeters

fun circleAreaSquareMeters(radiusMeters: Double) = PI * radiusMeters * radiusMeters

/** Turf's spherical area of a closed `[lng, lat]` ring, signed by winding. */
fun ringArea(ring: List<Coordinates>): Double {
    val n = ring.size - 1
    if (n <= 2) return 0.0
    var total = 0.0
    for (i in 0 until n) {
        val lower = ring[i]
        val middle = ring[if (i + 1 == n) 0 else i + 1]
        val upper = ring[if (i + 2 >= n) (i + 2) % n else i + 2]
        total += (Math.toRadians(upper.lng) - Math.toRadians(lower.lng)) * sin(Math.toRadians(middle.lat))
    }
    return total * TURF_EARTH_RADIUS_M * TURF_EARTH_RADIUS_M / 2
}

/** `turf.area` of a polygon: its outer ring less its holes. */
fun polygonRingsArea(rings: List<List<Coordinates>>): Double {
    if (rings.isEmpty()) return 0.0
    return abs(ringArea(rings[0])) - rings.drop(1).sumOf { abs(ringArea(it)) }
}

/** The area a measurement encloses, closing the ring when it's open. */
fun polygonAreaSquareMeters(points: List<Coordinates>): Double {
    if (points.size < 3) return 0.0
    val ring = if (points.first() == points.last()) points else points + points.first()
    return polygonRingsArea(listOf(ring))
}

data class ScreenPoint(val x: Double, val y: Double)

fun distancePx(a: ScreenPoint, b: ScreenPoint) = hypot(b.x - a.x, b.y - a.y)

/** A tap on the map: where it landed and the screen point it was at. */
data class MeasureClick(val at: Coordinates, val point: ScreenPoint)

/** Where a coordinate is on screen, or null when it isn't. */
typealias Project = (Coordinates) -> ScreenPoint?

/** How close, in pixels, a tap must be to an edge to insert, to the first point to close, and to a vertex to count as it. */
data class MeasureThresholds(val insertPx: Double, val closePx: Double, val vertexPx: Double)

private const val VERTEX_NEAR_DP = 8.0

/** A cursor's thresholds (the web's), for taps that started with a mouse. */
val POINTER_THRESHOLDS = MeasureThresholds(12.0, 12.0, VERTEX_NEAR_DP)

/** A fingertip covers more than a cursor, so edges and the first point pick up from further away. */
val TOUCH_THRESHOLDS = MeasureThresholds(16.0, 22.0, VERTEX_NEAR_DP)

fun MeasureThresholds.scaled(density: Float) = MeasureThresholds(insertPx * density, closePx * density, vertexPx * density)

/** A closed path repeats its first point at the end. */
fun isClosedPath(points: List<Coordinates>): Boolean {
    if (points.size < 3) return false
    val first = points.first()
    val last = points.last()
    return abs(first.lng - last.lng) < 1e-9 && abs(first.lat - last.lat) < 1e-9
}

private data class SegmentHit(val distancePx: Double, val t: Double)

private fun pointToSegment(point: ScreenPoint, start: ScreenPoint, end: ScreenPoint): SegmentHit {
    val dx = end.x - start.x
    val dy = end.y - start.y
    val lenSq = dx * dx + dy * dy
    if (lenSq == 0.0) return SegmentHit(distancePx(point, start), 0.0)
    val t = (((point.x - start.x) * dx + (point.y - start.y) * dy) / lenSq).coerceIn(0.0, 1.0)
    return SegmentHit(distancePx(point, ScreenPoint(start.x + t * dx, start.y + t * dy)), t)
}

data class SegmentInsert(val segmentIndex: Int, val point: Coordinates)

/** The nearest segment within [thresholdPx] of the tap, with the tap's projection onto it. */
fun findSegmentToInsert(points: List<Coordinates>, click: MeasureClick, project: Project, thresholdPx: Double): SegmentInsert? {
    var best: Pair<SegmentInsert, Double>? = null
    for (i in 0 until points.size - 1) {
        val start = project(points[i]) ?: continue
        val end = project(points[i + 1]) ?: continue
        val hit = pointToSegment(click.point, start, end)
        if (hit.distancePx <= thresholdPx && (best == null || hit.distancePx < best.second)) {
            val a = points[i]
            val b = points[i + 1]
            best = SegmentInsert(i, Coordinates(a.lat + hit.t * (b.lat - a.lat), a.lng + hit.t * (b.lng - a.lng))) to hit.distancePx
        }
    }
    return best?.first
}

/** Whether a tap is near enough the first of 3 or more points to close the loop. */
fun shouldCloseLoop(points: List<Coordinates>, click: MeasureClick, project: Project, thresholdPx: Double): Boolean {
    if (points.size < 3) return false
    val first = project(points[0]) ?: return false
    return distancePx(click.point, first) <= thresholdPx
}

private const val CIRCLE_STEPS = 64

/** `turf.destination` on turf's sphere. */
fun destination(origin: Coordinates, meters: Double, bearingDeg: Double): Coordinates {
    val lat1 = Math.toRadians(origin.lat)
    val lng1 = Math.toRadians(origin.lng)
    val bearing = Math.toRadians(bearingDeg)
    val d = meters / TURF_EARTH_RADIUS_M
    val lat2 = asin(sin(lat1) * cos(d) + cos(lat1) * sin(d) * cos(bearing))
    val lng2 = lng1 + atan2(sin(bearing) * sin(d) * cos(lat1), cos(d) - sin(lat1) * sin(lat2))
    return Coordinates(Math.toDegrees(lat2), Math.toDegrees(lng2))
}

/** `turf.circle(center, radius, { steps: 64 })`'s closed ring. */
fun circleRing(center: Coordinates, radiusMeters: Double): List<Coordinates> {
    val ring = (0 until CIRCLE_STEPS).map { destination(center, radiusMeters, it * -360.0 / CIRCLE_STEPS) }
    return ring + ring.first()
}
