package app.parchment.lib.guidance

import app.parchment.lib.directions.Lane
import app.parchment.lib.directions.LanePlan
import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.geo.METERS_PER_DEGREE
import app.parchment.types.Coordinates
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// The web's lib/guidance/lanes.ts: which lanes lead where at an upcoming turn, read from the turn arrows painted on the
// approach (the basemap's road glyphs, from OSM turn:lanes).

/** [direction] is the compass bearing the arrow reads along. */
data class RoadGlyph(val glyph: String, val direction: Double, val position: Coordinates)

enum class LaneSide(val id: String) { Left("left"), Right("right"), Middle("middle") }

/** "right two", "left", "middle": which lanes to use. */
data class LaneHint(val side: LaneSide, val count: Int)

private val ARROWS = mapOf(
    "road-arrow-left" to listOf("left"),
    "road-arrow-through" to listOf("through"),
    "road-arrow-right" to listOf("right"),
    "road-arrow-left-through" to listOf("left", "through"),
    "road-arrow-through-right" to listOf("through", "right"),
    "road-arrow-left-right" to listOf("left", "right"),
    "road-arrow-slight-left" to listOf("slight-left"),
    "road-arrow-slight-right" to listOf("slight-right"),
    "road-arrow-uturn" to listOf("uturn"),
)

/** Arrows are painted this far back from the stop line, at most. */
private const val BEFORE_METERS = 90.0
private const val PAST_METERS = 8.0
private const val ACROSS_METERS = 14.0
private const val SAME_HEADING_DEG = 35.0

/** Arrows this close across the road are one lane. */
private const val SAME_LANE_METERS = 1.6

/** One row of arrows: painted this close along the road, facing the same way. */
private const val ROW_DEPTH_METERS = 6.0
private const val ROW_HEADING_DEG = 10.0

/**
 * The arrows a maneuver can use, best first: a lane leads on when it has an arrow from the first group any lane has. A
 * bend onto the road ahead uses the through lanes, not the ones turning off.
 */
fun laneArrowTiers(kind: ManeuverKind): List<List<String>> = when (kind) {
    ManeuverKind.Left, ManeuverKind.SharpLeft -> listOf(listOf("left"))
    ManeuverKind.Right, ManeuverKind.SharpRight -> listOf(listOf("right"))
    ManeuverKind.SlightLeft -> listOf(listOf("slight-left"), listOf("through"), listOf("left"))
    ManeuverKind.SlightRight -> listOf(listOf("slight-right"), listOf("through"), listOf("right"))
    ManeuverKind.KeepLeft -> listOf(listOf("slight-left", "left"), listOf("through"))
    ManeuverKind.KeepRight -> listOf(listOf("slight-right", "right"), listOf("through"))
    ManeuverKind.UTurn -> listOf(listOf("uturn", "left"))
    else -> listOf(listOf("through"))
}

/** The arrows of a lane that the best group it shares with the maneuver names. */
fun arrowsUsed(arrows: List<String>, kind: ManeuverKind): List<String> {
    val tier = laneArrowTiers(kind).firstOrNull { t -> arrows.any { it in t } } ?: return emptyList()
    return arrows.filter { it in tier }
}

private class Placed(val glyph: RoadGlyph, val arrows: List<String>, val along: Double, val across: Double)

/** Metres along and across the approach heading, right positive. */
private fun place(origin: Coordinates, bearing: Double, glyph: RoadGlyph, arrows: List<String>): Placed {
    val east = (glyph.position.lng - origin.lng) * cos(Math.toRadians(origin.lat)) * METERS_PER_DEGREE
    val north = (glyph.position.lat - origin.lat) * METERS_PER_DEGREE
    val rad = Math.toRadians(bearing)
    return Placed(glyph, arrows, east * sin(rad) + north * cos(rad), east * cos(rad) - north * sin(rad))
}

/** The lanes on the approach to a maneuver at [at], reached heading [bearing], or null where fewer than two lanes are painted with arrows. */
fun lanePlan(glyphs: List<RoadGlyph>, at: Coordinates, bearing: Double, kind: ManeuverKind): LanePlan? {
    val near = glyphs
        .mapNotNull { g ->
            val arrows = ARROWS[g.glyph] ?: return@mapNotNull null
            if (abs(angleDelta(g.direction, bearing)) > SAME_HEADING_DEG) null else place(at, bearing, g, arrows)
        }
        .filter { it.along <= PAST_METERS && it.along >= -BEFORE_METERS && abs(it.across) <= ACROSS_METERS }
        .sortedByDescending { it.along }

    // The row nearest the stop line only: a divided crossroad paints a second row, at another angle, that must not fill
    // in this one's lanes.
    val first = near.firstOrNull() ?: return null
    val row = near.filter {
        first.along - it.along <= ROW_DEPTH_METERS && abs(angleDelta(it.glyph.direction, first.glyph.direction)) <= ROW_HEADING_DEG
    }
    val lanes = mutableListOf<Placed>()
    for (g in row) if (lanes.none { abs(it.across - g.across) < SAME_LANE_METERS }) lanes += g
    if (lanes.size < 2) return null
    lanes.sortBy { it.across }

    val tier = laneArrowTiers(kind).firstOrNull { t -> lanes.any { l -> l.arrows.any { it in t } } } ?: return null
    val valid = lanes.indices.filter { i -> lanes[i].arrows.any { it in tier } }
    val pick = when {
        "left" in kind.id || kind == ManeuverKind.UTurn -> valid.first()
        "right" in kind.id -> valid.last()
        else -> valid[(valid.size - 1) / 2]
    }
    return LanePlan(lanes.mapIndexed { i, l -> Lane(l.arrows, valid = i in valid, recommended = i == pick) })
}

/** Which lanes to use, when not all of them work. */
fun laneHint(plan: LanePlan): LaneHint? {
    val valid = plan.lanes.indices.filter { plan.lanes[it].valid }
    if (valid.size == plan.lanes.size) return null
    val side = when {
        valid.firstOrNull() == 0 -> LaneSide.Left
        valid.lastOrNull() == plan.lanes.size - 1 -> LaneSide.Right
        else -> LaneSide.Middle
    }
    return LaneHint(side, valid.size)
}
