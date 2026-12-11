package app.parchment.lib.directions

// The web's lib/directions/chart-geometry.ts.

data class ChartPoint(val lng: Double, val lat: Double, val elevation: Double?)

/** A line's `[lng, lat]` vertices and their elevations as the points an elevation chart plots. */
fun chartGeometry(geometry: List<Pair<Double, Double>>, elevation: List<Double?>? = null): List<ChartPoint> =
    geometry.mapIndexed { i, (lng, lat) -> ChartPoint(lng, lat, elevation?.getOrNull(i)) }
