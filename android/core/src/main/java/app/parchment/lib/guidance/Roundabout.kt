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

/** [step]'s roundabout, from the route's own approach and exit, or null for any other step. */
fun roundaboutShape(route: NavRoute, step: NavStep): RoundaboutShape? {
    if (step.kind != ManeuverKind.Roundabout) return null
    val entry = step.startDistance
    val exit = if (step.instruction.distance > 0) entry + step.instruction.distance
    else route.steps.getOrNull(step.index + 1)?.startDistance ?: return null
    val into = bearingAt(route, max(0.0, entry - ROUNDABOUT_PROBE_METERS))
    val out = bearingAt(route, min(route.length, exit + ROUNDABOUT_PROBE_METERS))
    val clockwise = route.drivingSide == DrivingSide.Left
    return RoundaboutShape(roundaboutExitAngle(angleDelta(into, out), clockwise), clockwise)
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
