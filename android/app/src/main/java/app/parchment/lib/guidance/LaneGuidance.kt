package app.parchment.lib.guidance

import app.parchment.lib.directions.LanePlan
import app.parchment.types.Coordinates
import kotlin.math.max

// The web's useLaneGuidance and InstructionCard's lane window: which lanes each driving turn wants, and when to show them.

/** Read the lanes once the turn is this close, so its tiles are in. */
private const val LOOK_WITHIN_METERS = 800.0
private const val APPROACH_METERS = 20.0
private const val RETRY_MS = 2_000L
private const val SHOW_METERS = 500.0
private const val SHOW_SECONDS = 30.0

/** The next turn's lanes, once it's within max(500 m, 30 s at [speed]). */
fun lanesAhead(plans: Map<Int, LanePlan>, next: NavStep?, distanceToNext: Double?, speed: Double): LanePlan? {
    if (next == null || distanceToNext == null || distanceToNext > max(SHOW_METERS, speed * SHOW_SECONDS)) return null
    return plans[next.index]
}

/** A route's lane plans: the planner's, plus those read from the arrows painted before each driving turn. */
class LaneWatch(private val route: NavRoute) {
    var plans: Map<Int, LanePlan> = routeLanePlans(route)
        private set
    private val tried = mutableMapOf<Int, Long>()

    /** Where to read the arrows before [next], at most every 2 s until a plan forms; null when not now. */
    fun lookAt(next: NavStep, distanceToNext: Double, nowMs: Long): Coordinates? {
        if (distanceToNext > LOOK_WITHIN_METERS || next.index in plans || travelModeAt(route, next.startDistance) != "driving") return null
        val last = tried[next.index]
        if (last != null && nowMs - last < RETRY_MS) return null
        tried[next.index] = nowMs
        return pointAt(route, next.startDistance)
    }

    /** Forms [next]'s plan from the [glyphs] read at [at]; true when one did. */
    fun settle(next: NavStep, at: Coordinates, glyphs: List<RoadGlyph>): Boolean {
        if (next.index in plans) return false
        val bearing = bearingAt(route, max(0.0, next.startDistance - APPROACH_METERS))
        val plan = lanePlan(glyphs, at, bearing, next.kind) ?: return false
        plans = plans + (next.index to plan)
        return true
    }
}
