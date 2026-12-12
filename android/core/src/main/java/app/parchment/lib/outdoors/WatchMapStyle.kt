package app.parchment.lib.outdoors

import app.parchment.lib.guidance.NavRoute
import kotlinx.serialization.Serializable

/** The watch map's two looks (31n): the everyday map, or contours, hillshade and trails. */
@Serializable
enum class WatchMapStyle {
    standard, outdoors;

    /**
     * The raster variant to draw: `outdoors-dark`, or its `-ft` copy for imperial units, since contour labels are baked
     * into the tiles. Falls back to the metric copy, then to [standard], when the server lacks one.
     */
    fun variant(variants: List<String>, dark: Boolean, imperial: Boolean, standard: String): String {
        if (this == WatchMapStyle.standard) return standard
        val base = if (dark) "outdoors-dark" else "outdoors-light"
        val wanted = if (imperial) listOf("$base-ft", base) else listOf(base)
        return wanted.firstOrNull { it in variants } ?: standard
    }

    companion object {
        val OFF_STREET_CLASSES = setOf("path", "track", "bridleway")

        /** Outdoors for a walk that's mostly on paths and tracks, where the everyday map shows little. */
        fun forTrip(route: NavRoute): WatchMapStyle? {
            val walked = route.edges.filter { route.segments.getOrNull(it.segmentIndex)?.mode == "walking" }
            val total = walked.sumOf { it.endDistance - it.startDistance }
            val off = walked.filter { it.roadClass in OFF_STREET_CLASSES }.sumOf { it.endDistance - it.startDistance }
            return if (total > 0 && off / total > 0.5) outdoors else null
        }
    }
}
