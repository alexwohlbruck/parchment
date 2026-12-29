package app.parchment.lib.car

import androidx.car.app.navigation.model.LaneDirection
import androidx.car.app.navigation.model.Maneuver
import app.parchment.lib.directions.DrivingSide
import app.parchment.lib.directions.LanePlan
import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.directions.RouteInstruction
import app.parchment.lib.guidance.RoundaboutShape
import app.parchment.lib.guidance.arrowsUsed
import app.parchment.lib.guidance.forManeuver
import kotlin.math.roundToInt

// Guidance's steps and lanes in Android Auto's vocabulary (14h-b), from the same step the phone banner shows.

/** One arrow of a lane as [LaneDirection] takes it. */
data class CarLaneDirection(val shape: Int, val recommended: Boolean)

/** What Android Auto needs to draw a maneuver itself: its type, and a roundabout's exit number and angle. */
data class CarManeuverSpec(val type: Int, val exitNumber: Int? = null, val exitAngle: Int? = null)

/**
 * A step in Android Auto's terms. A roundabout with a known [shape] goes with its exit angle (and needs its exit
 * number); roundabouts and U-turns turn the way traffic on [side] does.
 */
fun carManeuver(instruction: RouteInstruction, kind: ManeuverKind, side: DrivingSide = DrivingSide.Right, shape: RoundaboutShape? = null): CarManeuverSpec {
    val exit = carRoundaboutExit(instruction)
    val roundabout = instruction.type == "roundabout" || instruction.type == "rotary"
    if (!roundabout || shape == null || exit == null) return CarManeuverSpec(carManeuverType(instruction, kind, side), exit?.takeIf { roundabout })
    val type = if (shape.clockwise) Maneuver.TYPE_ROUNDABOUT_ENTER_AND_EXIT_CW_WITH_ANGLE else Maneuver.TYPE_ROUNDABOUT_ENTER_AND_EXIT_CCW_WITH_ANGLE
    return CarManeuverSpec(type, exit, shape.exitAngle.roundToInt().coerceIn(1, 360))
}

/** The `Maneuver.TYPE_*` for a step; roundabouts run counter-clockwise where traffic keeps right. */
fun carManeuverType(instruction: RouteInstruction, kind: ManeuverKind, side: DrivingSide = DrivingSide.Right): Int {
    val clockwise = side == DrivingSide.Left
    val modifier = instruction.modifier.orEmpty()
    val left = "left" in modifier
    val right = "right" in modifier
    return when (instruction.type) {
        "depart" -> Maneuver.TYPE_DEPART
        "arrive", "destination" -> when {
            left -> Maneuver.TYPE_DESTINATION_LEFT
            right -> Maneuver.TYPE_DESTINATION_RIGHT
            else -> Maneuver.TYPE_DESTINATION
        }
        "roundabout", "rotary" -> when {
            carRoundaboutExit(instruction) == null -> if (clockwise) Maneuver.TYPE_ROUNDABOUT_ENTER_CW else Maneuver.TYPE_ROUNDABOUT_ENTER_CCW
            clockwise -> Maneuver.TYPE_ROUNDABOUT_ENTER_AND_EXIT_CW
            else -> Maneuver.TYPE_ROUNDABOUT_ENTER_AND_EXIT_CCW
        }
        "exit roundabout", "exit rotary" -> if (clockwise) Maneuver.TYPE_ROUNDABOUT_EXIT_CW else Maneuver.TYPE_ROUNDABOUT_EXIT_CCW
        "off ramp" -> when {
            "slight" in modifier && left -> Maneuver.TYPE_OFF_RAMP_SLIGHT_LEFT
            "slight" in modifier && right -> Maneuver.TYPE_OFF_RAMP_SLIGHT_RIGHT
            left -> Maneuver.TYPE_OFF_RAMP_NORMAL_LEFT
            else -> Maneuver.TYPE_OFF_RAMP_NORMAL_RIGHT
        }
        "on ramp" -> when {
            "sharp" in modifier && left -> Maneuver.TYPE_ON_RAMP_SHARP_LEFT
            "sharp" in modifier && right -> Maneuver.TYPE_ON_RAMP_SHARP_RIGHT
            "slight" in modifier && left -> Maneuver.TYPE_ON_RAMP_SLIGHT_LEFT
            "slight" in modifier && right -> Maneuver.TYPE_ON_RAMP_SLIGHT_RIGHT
            left -> Maneuver.TYPE_ON_RAMP_NORMAL_LEFT
            right -> Maneuver.TYPE_ON_RAMP_NORMAL_RIGHT
            else -> Maneuver.TYPE_STRAIGHT
        }
        "fork" -> if (left) Maneuver.TYPE_FORK_LEFT else if (right) Maneuver.TYPE_FORK_RIGHT else Maneuver.TYPE_STRAIGHT
        "merge" -> if (left) Maneuver.TYPE_MERGE_LEFT else if (right) Maneuver.TYPE_MERGE_RIGHT else Maneuver.TYPE_MERGE_SIDE_UNSPECIFIED
        "ferry" -> Maneuver.TYPE_FERRY_BOAT
        "new name" -> if (kind == ManeuverKind.Straight) Maneuver.TYPE_NAME_CHANGE else carManeuverType(kind, side)
        else -> carManeuverType(kind, side)
    }
}

fun carManeuverType(kind: ManeuverKind, side: DrivingSide = DrivingSide.Right): Int = when (kind) {
    ManeuverKind.Straight -> Maneuver.TYPE_STRAIGHT
    ManeuverKind.SlightLeft -> Maneuver.TYPE_TURN_SLIGHT_LEFT
    ManeuverKind.SlightRight -> Maneuver.TYPE_TURN_SLIGHT_RIGHT
    ManeuverKind.Left -> Maneuver.TYPE_TURN_NORMAL_LEFT
    ManeuverKind.Right -> Maneuver.TYPE_TURN_NORMAL_RIGHT
    ManeuverKind.SharpLeft -> Maneuver.TYPE_TURN_SHARP_LEFT
    ManeuverKind.SharpRight -> Maneuver.TYPE_TURN_SHARP_RIGHT
    ManeuverKind.KeepLeft -> Maneuver.TYPE_KEEP_LEFT
    ManeuverKind.KeepRight -> Maneuver.TYPE_KEEP_RIGHT
    ManeuverKind.UTurn -> if (side == DrivingSide.Left) Maneuver.TYPE_U_TURN_RIGHT else Maneuver.TYPE_U_TURN_LEFT
    ManeuverKind.Roundabout -> if (side == DrivingSide.Left) Maneuver.TYPE_ROUNDABOUT_ENTER_CW else Maneuver.TYPE_ROUNDABOUT_ENTER_CCW
    ManeuverKind.Arrive -> Maneuver.TYPE_DESTINATION
    ManeuverKind.Board -> Maneuver.TYPE_UNKNOWN
}

/** Android Auto needs the exit number on an enter-and-exit roundabout; it takes 1 or more. */
fun carRoundaboutExit(instruction: RouteInstruction): Int? = instruction.exitNumber?.takeIf { it >= 1 }

/** Each painted arrow's shape, as `LaneGlyph` draws it; a U-turn arrow points across to [side]'s far side. */
fun laneShape(arrow: String, side: DrivingSide = DrivingSide.Right): Int = when (arrow) {
    "through" -> LaneDirection.SHAPE_STRAIGHT
    "slight-left" -> LaneDirection.SHAPE_SLIGHT_LEFT
    "slight-right" -> LaneDirection.SHAPE_SLIGHT_RIGHT
    "left" -> LaneDirection.SHAPE_NORMAL_LEFT
    "right" -> LaneDirection.SHAPE_NORMAL_RIGHT
    "uturn" -> if (side == DrivingSide.Left) LaneDirection.SHAPE_U_TURN_RIGHT else LaneDirection.SHAPE_U_TURN_LEFT
    else -> LaneDirection.SHAPE_UNKNOWN
}

/** The approach lanes for `Step.addLane`: in a lane that leads on, the arrow the maneuver uses is recommended. */
fun carLanes(plan: LanePlan, kind: ManeuverKind, side: DrivingSide = DrivingSide.Right): List<List<CarLaneDirection>> = plan.forManeuver(kind, side == DrivingSide.Left).lanes.map { lane ->
    val used = when {
        !lane.valid -> null
        kind == ManeuverKind.UTurn && side == DrivingSide.Left && "uturn" !in lane.arrows -> "right"
        else -> arrowsUsed(lane.arrows, kind).firstOrNull()
    }
    lane.arrows.distinct().map { CarLaneDirection(laneShape(it, side), recommended = it == used) }
}
