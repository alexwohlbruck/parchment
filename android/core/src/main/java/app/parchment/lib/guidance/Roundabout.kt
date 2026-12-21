package app.parchment.lib.guidance

import app.parchment.lib.directions.DrivingSide
import app.parchment.lib.directions.ManeuverGlyph
import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.directions.maneuverIcon
import app.parchment.lib.directions.roundaboutIcon
import kotlin.math.max
import kotlin.math.min

/** How far either side of the ring the approach and exit bearings are read, metres. */
private const val ROUNDABOUT_PROBE_METERS = 10.0

/**
 * A roundabout as driven: [exitAngle] is how far round the ring the exit is from the entry, 1–360° in the direction of
 * travel (90 the first right-hand exit where traffic keeps right, 180 straight on), and the ring runs [clockwise] where
 * traffic keeps left.
 */
data class RoundaboutShape(val exitAngle: Double, val clockwise: Boolean)

/** The ring angle from the turn between the road in and the road out. */
fun roundaboutExitAngle(turn: Double, clockwise: Boolean): Double {
    val angle = normalizeDeg(if (clockwise) 180 + turn else 180 - turn)
    return if (angle < 1) 360.0 else angle
}

/** [step]'s roundabout, from the route's own approach and the road it leaves the ring by, or null for any other step. */
fun roundaboutShape(route: NavRoute, step: NavStep): RoundaboutShape? {
    if (step.kind != ManeuverKind.Roundabout) return null
    val entry = step.startDistance
    val end = if (step.instruction.distance > 0) entry + step.instruction.distance
    else route.steps.getOrNull(step.index + 1)?.startDistance ?: return null
    val exit = ringExit(route, entry, min(route.length, end))
    val into = bearingAt(route, max(0.0, entry - ROUNDABOUT_PROBE_METERS))
    val out = bearingAt(route, min(route.length, exit + ROUNDABOUT_PROBE_METERS))
    val clockwise = route.drivingSide == DrivingSide.Left
    return RoundaboutShape(roundaboutExitAngle(angleDelta(into, out), clockwise), clockwise)
}

private const val RING_SCAN_METERS = 5.0
/** Turning faster than this, degrees per scan step, is still going round the ring. */
private const val RING_TURN_DEG = 7.5
/** Straight road this long after the turning means the ring is behind. */
private const val RING_CLEAR_METERS = 20.0
private const val RING_MAX_METERS = 300.0

/**
 * Where the route leaves the ring: the last turning before a straight run. A step's distance often runs on down the exit
 * road to the next instruction, so its end would read a later bend as the exit.
 */
private fun ringExit(route: NavRoute, entry: Double, end: Double): Double {
    val limit = min(end, entry + RING_MAX_METERS)
    var s = max(0.0, entry - RING_SCAN_METERS)
    var turnedAt: Double? = null
    while (s + RING_SCAN_METERS <= limit) {
        val turn = kotlin.math.abs(angleDelta(bearingAt(route, s), bearingAt(route, s + RING_SCAN_METERS)))
        if (turn > RING_TURN_DEG) turnedAt = s + RING_SCAN_METERS
        else if (turnedAt != null && s - turnedAt >= RING_CLEAR_METERS) break
        s += RING_SCAN_METERS
    }
    return turnedAt ?: limit
}

/** What a maneuver's icon shows: its kind, a roundabout's shape and exit number, and the side traffic keeps to. */
data class ManeuverLook(
    val kind: ManeuverKind,
    val shape: RoundaboutShape? = null,
    val exit: Int? = null,
    val side: DrivingSide = DrivingSide.Right,
) {
    val glyph: ManeuverGlyph get() = shape?.let { roundaboutIcon(it.exitAngle, it.clockwise) } ?: maneuverIcon(kind, side)

    /** The exit number written in the ring. */
    val ringLabel: String? get() = exit?.takeIf { kind == ManeuverKind.Roundabout && it >= 1 }?.toString()
}

/** [step]'s icon on [route]: a roundabout drawn as driven, a U-turn toward the road's middle. */
fun maneuverLook(route: NavRoute, step: NavStep): ManeuverLook =
    ManeuverLook(step.kind, roundaboutShape(route, step), step.instruction.exitNumber, route.drivingSide)
