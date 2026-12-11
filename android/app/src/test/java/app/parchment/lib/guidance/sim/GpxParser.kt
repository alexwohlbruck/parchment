package app.parchment.lib.guidance.sim

/** The web's gpx-parser `pointAtTime`: the last point at or before [targetTime] (epoch ms), clamped to the track. */
fun pointAtTime(points: List<GpxPoint>, targetTime: Double): GpxPoint? {
    if (points.isEmpty()) return null
    if (targetTime <= points.first().time) return points.first()
    if (targetTime >= points.last().time) return points.last()
    var lo = 0
    var hi = points.size - 1
    while (lo < hi) {
        val mid = (lo + hi + 1) ushr 1
        if (points[mid].time <= targetTime) lo = mid else hi = mid - 1
    }
    return points[lo]
}
