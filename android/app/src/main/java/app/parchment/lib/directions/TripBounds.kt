package app.parchment.lib.directions

import app.parchment.lib.map.camera.Rect
import app.parchment.types.Coordinates
import app.parchment.types.GeometryBounds
import kotlin.math.abs
import kotlin.math.max

// The web's lib/directions/trip-bounds.ts.

/** The box around [lines] and the requested stops, which can sit off the snapped route; null when there's nothing. */
fun tripsBounds(lines: List<List<Coordinates>>, stops: List<Coordinates>): GeometryBounds? {
    val points = (lines.flatten() + stops).filter { abs(it.lat) <= 90 && abs(it.lng) <= 180 }
    if (lines.isEmpty() || points.isEmpty()) return null
    return GeometryBounds(points.minOf { it.lat }, points.minOf { it.lng }, points.maxOf { it.lat }, points.maxOf { it.lng })
}

/**
 * The view already frames a trip whose on-screen box is [box]: it sits inside the visible [view] and spans at least [fill]
 * of it one way or the other. Both are in screen pixels, so a pitched camera's horizon doesn't count as framing.
 */
fun boxFillsView(box: Rect, view: Rect, fill: Double = 0.5): Boolean {
    val inside = box.x >= view.x && box.y >= view.y && box.x + box.width <= view.x + view.width && box.y + box.height <= view.y + view.height
    if (!inside) return false
    val tall = box.height / (view.height.takeIf { it != 0.0 } ?: 1.0)
    val wide = box.width / (view.width.takeIf { it != 0.0 } ?: 1.0)
    return max(tall, wide) >= fill
}
