package app.parchment.lib.geo

import app.parchment.types.Coordinates

// The web's lib/map/motion/constrained-track.ts: measuring, snapping to and walking along a vehicle's route shape.

/** Metres along the polyline at each vertex, and its whole length. Build once per shape. */
data class PolylineDistances(val cumulativeDistances: List<Double>, val totalLength: Double)

/** The nearest point on a polyline: its fraction [0, 1] of the length, and the bearing of the segment it lies on. */
data class PolylineSnap(val fraction: Double, val snapped: Coordinates, val bearing: Double)

data class PolylinePoint(val position: Coordinates, val bearing: Double)

fun buildPolylineDistances(polyline: List<Coordinates>): PolylineDistances {
    val cumulative = mutableListOf(0.0)
    for (i in 1 until polyline.size) cumulative += cumulative[i - 1] + distanceMeters(polyline[i - 1], polyline[i])
    return PolylineDistances(cumulative, cumulative.last())
}

fun snapToPolyline(position: Coordinates, polyline: List<Coordinates>, cumulativeDistances: List<Double>, totalLength: Double): PolylineSnap {
    if (polyline.size < 2 || totalLength == 0.0) return PolylineSnap(0.0, position, 0.0)
    var bestDist = Double.POSITIVE_INFINITY
    var best = PolylineSnap(0.0, polyline[0], 0.0)
    for (i in 0 until polyline.size - 1) {
        val a = polyline[i]
        val b = polyline[i + 1]
        val t = segmentFraction(position, a, b)
        val point = Coordinates(a.lat + (b.lat - a.lat) * t, a.lng + (b.lng - a.lng) * t)
        val d = distanceMeters(position, point)
        if (d < bestDist) {
            bestDist = d
            val along = cumulativeDistances[i] + (cumulativeDistances[i + 1] - cumulativeDistances[i]) * t
            best = PolylineSnap(along / totalLength, point, bearingDeg(a, b))
        }
    }
    return best.copy(fraction = best.fraction.coerceIn(0.0, 1.0))
}

/** Unscaled degrees, as the web projects: the nearest segment is then picked by true metres. */
private fun segmentFraction(p: Coordinates, a: Coordinates, b: Coordinates): Double {
    val dx = b.lng - a.lng
    val dy = b.lat - a.lat
    val lenSq = dx * dx + dy * dy
    if (lenSq == 0.0) return 0.0
    return (((p.lng - a.lng) * dx + (p.lat - a.lat) * dy) / lenSq).coerceIn(0.0, 1.0)
}

fun interpolateAlongPolyline(fraction: Double, polyline: List<Coordinates>, cumulativeDistances: List<Double>, totalLength: Double): PolylinePoint {
    if (polyline.size < 2 || totalLength == 0.0) return PolylinePoint(polyline.firstOrNull() ?: Coordinates(0.0, 0.0), 0.0)
    val target = fraction.coerceIn(0.0, 1.0) * totalLength
    var lo = 0
    var hi = polyline.size - 2
    while (lo < hi) {
        val mid = (lo + hi) ushr 1
        if (cumulativeDistances[mid + 1] < target) lo = mid + 1 else hi = mid
    }
    val segLen = cumulativeDistances[lo + 1] - cumulativeDistances[lo]
    val t = if (segLen > 0) (target - cumulativeDistances[lo]) / segLen else 0.0
    return PolylinePoint(lerpLatLng(polyline[lo], polyline[lo + 1], t), bearingDeg(polyline[lo], polyline[lo + 1]))
}

/** The vertices of [polyline] from its start up to [meters] along it. */
fun polylineStart(polyline: List<Coordinates>, meters: Double): List<Coordinates> {
    val distances = buildPolylineDistances(polyline).cumulativeDistances
    return polyline.filterIndexed { i, _ -> distances[i] <= meters }
}
