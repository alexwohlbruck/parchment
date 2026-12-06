package app.parchment.lib.mapmarker

import app.parchment.lib.map.camera.Rect
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min

// The web's lib/map-marker/edge-hint.ts.

data class Point(val x: Double, val y: Double)

/** Where a hint sits, and its [angle] in radians toward the off-screen point. */
data class EdgeHint(val x: Double, val y: Double, val angle: Double)

private fun Rect.contains(p: Point) = p.x >= x && p.x <= x + width && p.y >= y && p.y <= y + height

/**
 * On [area]'s edge inset by [inset], along the line from its centre toward [point]. Null while the point is
 * inside, or when the area can't hold a hint.
 */
fun edgeHint(point: Point, area: Rect, inset: Double): EdgeHint? {
    if (area.contains(point)) return null
    val halfW = area.width / 2 - inset
    val halfH = area.height / 2 - inset
    if (halfW <= 0 || halfH <= 0) return null
    val cx = area.x + area.width / 2
    val cy = area.y + area.height / 2
    val dx = point.x - cx
    val dy = point.y - cy
    val scale = min(
        if (dx != 0.0) halfW / abs(dx) else Double.POSITIVE_INFINITY,
        if (dy != 0.0) halfH / abs(dy) else Double.POSITIVE_INFINITY,
    )
    return EdgeHint(cx + dx * scale, cy + dy * scale, atan2(dy, dx))
}

fun intersectRect(a: Rect, b: Rect): Rect {
    val x = max(a.x, b.x)
    val y = max(a.y, b.y)
    return Rect(x, y, max(0.0, min(a.x + a.width, b.x + b.width) - x), max(0.0, min(a.y + a.height, b.y + b.height) - y))
}
