package app.parchment.lib.outdoors

import app.parchment.lib.guidance.NavRoute

/** A walk mostly on paths and tracks, where Backtrack starts recording by itself (31n). */
object TrailWalk {
    val OFF_STREET_CLASSES = setOf("path", "track", "bridleway")

    fun matches(route: NavRoute): Boolean {
        val walked = route.edges.filter { route.segments.getOrNull(it.segmentIndex)?.mode == "walking" }
        val total = walked.sumOf { it.endDistance - it.startDistance }
        val off = walked.filter { it.roadClass in OFF_STREET_CLASSES }.sumOf { it.endDistance - it.startDistance }
        return total > 0 && off / total > 0.5
    }
}
