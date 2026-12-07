package app.parchment.lib.guidance

// The web's lib/guidance/timeline-position.ts: places a route distance on a vertical trip timeline drawn as a column of stops.

/** [s] is distance along the route; [y] the height on the timeline. */
data class TimelineAnchor(val s: Double, val y: Double)

/** Height for route distance [s], between the anchors either side of it; anchors are ordered by `s`. */
fun timelineY(anchors: List<TimelineAnchor>, s: Double): Double? {
    if (anchors.isEmpty()) return null
    if (s <= anchors[0].s) return anchors[0].y
    for (i in 1 until anchors.size) {
        val to = anchors[i]
        if (s > to.s) continue
        val from = anchors[i - 1]
        val span = to.s - from.s
        return if (span > 0) from.y + ((s - from.s) / span) * (to.y - from.y) else to.y
    }
    return anchors.last().y
}
