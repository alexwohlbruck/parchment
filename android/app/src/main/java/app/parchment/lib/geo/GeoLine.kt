package app.parchment.lib.geo

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

// From the web's lib/geo/geo-line.ts and earth.ts.

const val EARTH_RADIUS_M = 6_371_000.0

/** Great-circle distance in metres (turf's haversine). */
fun haversineMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
    val dLat = Math.toRadians(lat2 - lat1)
    val dLng = Math.toRadians(lng2 - lng1)
    val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2)
    return 2 * EARTH_RADIUS_M * asin(sqrt(a))
}

/** Flat-earth metres in a degree of longitude at the equator, and in a degree of latitude, as the projections use. */
const val METERS_PER_DEGREE = 111_320.0
private const val METERS_PER_DEGREE_LAT = 110_540.0

/** The clamped fraction along segment [a]–[b] (`[lng, lat]`) nearest the point, and the squared metres off it. */
private fun projectOnSegment(a: List<Double>, b: List<Double>, lat: Double, lng: Double, scaleLat: Double): Pair<Double, Double> {
    val kx = METERS_PER_DEGREE * cos(Math.toRadians(scaleLat))
    val dx = (b[0] - a[0]) * kx
    val dy = (b[1] - a[1]) * METERS_PER_DEGREE_LAT
    val px = (lng - a[0]) * kx
    val py = (lat - a[1]) * METERS_PER_DEGREE_LAT
    val len2 = dx * dx + dy * dy
    val t = if (len2 > 0) ((px * dx + py * dy) / len2).coerceIn(0.0, 1.0) else 0.0
    val ddx = px - t * dx
    val ddy = py - t * dy
    return t to ddx * ddx + ddy * ddy
}

/** Metres from the point to the nearest point on the line, scaled at the point's latitude (`stopShapeDistances`). */
fun distanceToLine(coords: List<List<Double>>, lat: Double, lng: Double): Double =
    sqrt(coords.zipWithNext().minOfOrNull { (a, b) -> projectOnSegment(a, b, lat, lng, lat).second } ?: Double.POSITIVE_INFINITY)

/** Metres along the line of its point nearest the given one (`projectAlong`). */
fun projectAlong(coords: List<List<Double>>, lat: Double, lng: Double): Double {
    var cumulative = 0.0
    var best = Double.POSITIVE_INFINITY
    var along = 0.0
    for ((a, b) in coords.zipWithNext()) {
        val length = haversineMeters(a[1], a[0], b[1], b[0])
        val (t, d2) = projectOnSegment(a, b, lat, lng, a[1])
        if (d2 < best) {
            best = d2
            along = cumulative + length * t
        }
        cumulative += length
    }
    return along
}

/** The part of the line between two distances along it, both cut ends interpolated; empty when the span is (`sliceAlong`). */
fun sliceAlong(coords: List<List<Double>>, from: Double, to: Double): List<List<Double>> {
    if (coords.size < 2 || to <= from) return emptyList()
    fun lerp(a: List<Double>, b: List<Double>, f: Double) = listOf(a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f)
    val out = mutableListOf<List<Double>>()
    var cumulative = 0.0
    for ((a, b) in coords.zipWithNext()) {
        val length = haversineMeters(a[1], a[0], b[1], b[0])
        val end = cumulative + length
        if (end > from && cumulative < to) {
            if (out.isEmpty()) out += if (length > 0) lerp(a, b, maxOf(0.0, (from - cumulative) / length)) else a
            if (end >= to) {
                out += if (length > 0) lerp(a, b, minOf(1.0, (to - cumulative) / length)) else b
                return out
            }
            out += b
        }
        cumulative = end
    }
    return out
}
