package app.parchment.lib.guidance

import app.parchment.lib.directions.LanePlan
import app.parchment.lib.directions.ManeuverKind
import kotlin.math.max

// The web's lib/guidance/lanes.ts and useLaneGuidance's window: which arrows a maneuver uses, and when to show the lanes.

private const val SHOW_METERS = 500.0
private const val SHOW_SECONDS = 30.0

/** The next turn's lanes, once it's within max(500 m, 30 s at [speed]). */
fun lanesAhead(plans: Map<Int, LanePlan>, next: NavStep?, distanceToNext: Double?, speed: Double): LanePlan? {
    if (next == null || distanceToNext == null || distanceToNext > max(SHOW_METERS, speed * SHOW_SECONDS)) return null
    return plans[next.index]
}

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
