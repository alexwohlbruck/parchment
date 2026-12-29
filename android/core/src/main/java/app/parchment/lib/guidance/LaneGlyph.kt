package app.parchment.lib.guidance

import app.parchment.lib.directions.Lane
import app.parchment.lib.directions.ManeuverKind

// From the web's lib/guidance/lane-glyph.ts.

/** One arrow of a lane as an SVG path for a 24×24 box; [mirrored] arrows are drawn flipped horizontally. */
data class LaneStroke(val arrow: String, val d: String, val mirrored: Boolean, val lit: Boolean)

// Drawn from one shared stem; left arrows mirror the right ones.
private val PATHS = mapOf(
    "through" to "M12 21V4M8 8l4-4 4 4",
    "right" to "M12 21v-3.5a4.5 4.5 0 0 1 4.5-4.5H20M17 9.5l3.5 3.5-3.5 3.5",
    "slight-right" to "M12 21v-4l6.5-6.5M14 10.5h4.5V15",
    "uturn" to "M12 21V10a3.5 3.5 0 0 0-7 0v5M2.5 12.5 5 15l2.5-2.5",
)

/** One lane's arrows as strokes off a shared stem, the ones the maneuver uses lit and drawn last. */
fun laneStrokes(lane: Lane, kind: ManeuverKind): List<LaneStroke> {
    val used = if (lane.valid) arrowsUsed(lane.arrows, kind) else emptyList()
    val lit = used
    return lane.arrows
        .distinct().mapNotNull { arrow ->
            val mirrored = arrow == "left" || arrow == "slight-left"
            val key = if (mirrored) arrow.replace("left", "right") else arrow
            LaneStroke(arrow, PATHS[key] ?: return@mapNotNull null, mirrored, arrow in lit)
        }
        .sortedBy { it.lit }
}
