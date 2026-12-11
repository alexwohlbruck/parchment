package app.parchment.lib.directions

import app.parchment.types.Coordinates
import app.parchment.types.GeometryBounds
import app.parchment.types.MapBounds
import kotlin.math.abs
import kotlin.math.max

// The web's lib/directions/trip-bounds.ts.

/** The box around [lines] and the requested stops, which can sit off the snapped route; null when there's nothing. */
fun tripsBounds(lines: List<List<Coordinates>>, stops: List<Coordinates>): GeometryBounds? {
    val points = (lines.flatten() + stops).filter { abs(it.lat) <= 90 && abs(it.lng) <= 180 }
    if (lines.isEmpty() || points.isEmpty()) return null
    return GeometryBounds(points.minOf { it.lat }, points.minOf { it.lng }, points.maxOf { it.lat }, points.maxOf { it.lng })
}

/** The view already frames [bounds]: they sit inside it and span at least [fill] of it one way or the other. */
fun boundsFillView(bounds: GeometryBounds, view: MapBounds?, fill: Double = 0.5): Boolean {
    if (view == null) return false
    val inside = bounds.minLat >= view.south && bounds.maxLat <= view.north && bounds.minLng >= view.west && bounds.maxLng <= view.east
    if (!inside) return false
    val tall = (bounds.maxLat - bounds.minLat) / ((view.north - view.south).takeIf { it != 0.0 } ?: 1.0)
    val wide = (bounds.maxLng - bounds.minLng) / ((view.east - view.west).takeIf { it != 0.0 } ?: 1.0)
    return max(tall, wide) >= fill
}
