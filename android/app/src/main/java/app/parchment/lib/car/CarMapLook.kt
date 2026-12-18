package app.parchment.lib.car

// How the car map draws routes and the puck: Google Maps' driving look, by day and by night.

/** ARGB colours for one time of day. */
data class CarMapPalette(
    val route: Int,
    val routeCasing: Int,
    val alternate: Int,
    val alternateCasing: Int,
    val puck: Int,
    val puckRing: Int,
    val turnCard: Int,
)

val CAR_DAY = CarMapPalette(
    route = 0xFF1A73E8.toInt(),
    routeCasing = 0xFF185ABC.toInt(),
    alternate = 0xFFA8C7FA.toInt(),
    alternateCasing = 0xFF7BA7E8.toInt(),
    puck = 0xFF1A73E8.toInt(),
    puckRing = 0xFFFFFFFF.toInt(),
    turnCard = 0xFF137333.toInt(),
)

val CAR_NIGHT = CarMapPalette(
    route = 0xFF669DF6.toInt(),
    routeCasing = 0xFF1A4C9C.toInt(),
    alternate = 0xFF3C5A85.toInt(),
    alternateCasing = 0xFF263B5A.toInt(),
    puck = 0xFF8AB4F8.toInt(),
    puckRing = 0xFF202124.toInt(),
    turnCard = 0xFF0D652D.toInt(),
)

fun carMapPalette(dark: Boolean) = if (dark) CAR_NIGHT else CAR_DAY

/** How far along the route the puck is, 0…1, for hiding the part already driven. */
fun carRouteProgress(s: Double, length: Double): Double = if (length <= 0) 0.0 else (s / length).coerceIn(0.0, 1.0)

/** The share of a [length] m route the driven part is trimmed by at a time: every 10 m, so the style isn't rebuilt each frame. */
fun carTrimStep(length: Double): Double = if (length <= 0) 1.0 else (10.0 / length).coerceIn(1e-5, 0.05)

/** Map padding (left, top, right, bottom) that keeps the camera's focus inside [area] of a [width]×[height] surface. */
fun carMapPadding(width: Int, height: Int, area: CarArea?): IntArray {
    if (area == null || area.right <= area.left || area.bottom <= area.top) return intArrayOf(0, 0, 0, 0)
    return intArrayOf(area.left, area.top, (width - area.right).coerceAtLeast(0), (height - area.bottom).coerceAtLeast(0))
}

/** A host-reported area of the car surface, in surface pixels. */
data class CarArea(val left: Int, val top: Int, val right: Int, val bottom: Int)
