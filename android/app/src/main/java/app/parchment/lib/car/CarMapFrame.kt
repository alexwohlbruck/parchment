package app.parchment.lib.car

// Where the car map's camera puts its focus, inside the areas the host leaves clear of its cards.

/** A host-reported area of the car surface, in surface pixels. */
data class CarArea(val left: Int, val top: Int, val right: Int, val bottom: Int)

/** Whether a point falls inside [this]; with no area known, everywhere does. */
fun CarArea?.contains(x: Float, y: Float): Boolean = this == null || (x >= left && x < right && y >= top && y < bottom)

/** Map padding (left, top, right, bottom) that keeps the camera's focus inside [area] of a [width]×[height] surface. */
fun carMapPadding(width: Int, height: Int, area: CarArea?): IntArray {
    if (area == null || area.right <= area.left || area.bottom <= area.top) return intArrayOf(0, 0, 0, 0)
    return intArrayOf(area.left, area.top, (width - area.right).coerceAtLeast(0), (height - area.bottom).coerceAtLeast(0))
}

/**
 * Map padding that centres [area] horizontally and puts the camera's focus [focal] of the way down it (`frameCamera`'s
 * focal point), on a [width]×[height] surface.
 */
fun carFollowPadding(width: Int, height: Int, area: CarArea, focal: Double): IntArray {
    val desired = area.top + focal * (area.bottom - area.top)
    val top = (2 * desired - height).toInt().coerceAtLeast(0)
    val bottom = (height - 2 * desired).toInt().coerceAtLeast(0)
    return intArrayOf(area.left, top, (width - area.right).coerceAtLeast(0), bottom)
}

/** The HUD follows the currently visible corner. Stable bounds reserve room for hidden controls too. */
fun carHudArea(width: Int, height: Int, stable: CarArea?, visible: CarArea?): CarArea {
    val current = visible?.takeIf {
        maxOf(0, it.left) < minOf(width, it.right) && maxOf(0, it.top) < minOf(height, it.bottom)
    }
    return carSafeArea(width, height, null, current ?: stable)
}

/** Host controls can appear after the navigation card. Honour both rectangles and discard stale bounds on resize. */
fun carSafeArea(width: Int, height: Int, stable: CarArea?, visible: CarArea?): CarArea {
    val full = CarArea(0, 0, width, height)
    fun CarArea.inside(other: CarArea?): CarArea? {
        if (other == null) return null
        return CarArea(maxOf(left, other.left), maxOf(top, other.top), minOf(right, other.right), minOf(bottom, other.bottom))
            .takeIf { it.right > it.left && it.bottom > it.top }
    }
    val clear = full.inside(visible) ?: full
    return clear.inside(stable) ?: clear
}

/**
 * Ressel pans the target to the clear area's centre, but perspective still
 * converges at the physical screen centre. Aim the road's vanishing point
 * directly above the target. Both dimensions use surface pixels.
 */
fun resselFollowBearing(course: Double, pitch: Double, height: Int, padding: IntArray): Double {
    if (height <= 0 || pitch == 0.0 || padding[0] == padding[2]) return course
    val dx = (padding[0] - padding[2]) * 0.5
    val focal = height / (2 * kotlin.math.tan(0.6435 / 2)) // Ressel default vertical field of view
    val offset = kotlin.math.atan2(dx * kotlin.math.sin(Math.toRadians(pitch)), focal)
    return (course - Math.toDegrees(offset) + 360) % 360
}
