package app.parchment.lib.guidance

import app.parchment.lib.directions.ManeuverKind
import kotlin.math.min

// The web's lib/guidance/turn-callout.ts: the bubble pinned to the next turn, with its arrow and the road it turns
// onto, on the side it turns to.

enum class RoadSide(val id: String) { Left("left"), Right("right") }

data class TurnCallout(
    /** Route distance of the turn. */
    val at: Double,
    val side: RoadSide,
    val kind: ManeuverKind,
    val road: RoadLabel,
)

private val LEFT = setOf(ManeuverKind.Left, ManeuverKind.SlightLeft, ManeuverKind.SharpLeft, ManeuverKind.KeepLeft, ManeuverKind.UTurn)

/** Just past the turn, where the road class of an unnamed road is read. */
private const val PAST_TURN_METERS = 5.0

fun turnCallout(route: NavRoute, step: NavStep): TurnCallout = TurnCallout(
    at = step.startDistance,
    side = if (step.kind in LEFT) RoadSide.Left else RoadSide.Right,
    kind = step.kind,
    road = roadPastTurn(route, step),
)

/** The road a step leads onto. */
fun roadPastTurn(route: NavRoute, step: NavStep): RoadLabel = stepRoad(route, step, min(route.length, step.startDistance + PAST_TURN_METERS))
