package app.parchment.lib.watch

/** At most this many points cross the link for a route; a watch-sized map can't show more. */
const val ROUTE_LINE_MAX_POINTS = 200

/** Every nth point of [points] (`[lng, lat]`), always keeping the last, so a long route fits a phone-link message. */
fun thinLine(points: List<List<Double>>, max: Int = ROUTE_LINE_MAX_POINTS): List<List<Double>> {
    if (points.size <= max) return points
    val stride = Math.ceil(points.size / (max - 1).toDouble()).toInt()
    val kept = points.filterIndexed { i, _ -> i % stride == 0 }
    return if ((points.size - 1) % stride == 0) kept else kept + listOf(points.last())
}
