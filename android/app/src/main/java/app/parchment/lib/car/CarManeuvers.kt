package app.parchment.lib.car

import androidx.car.app.navigation.model.LaneDirection
import androidx.car.app.navigation.model.Maneuver
import app.parchment.lib.directions.LanePlan
import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.directions.RouteInstruction
import app.parchment.lib.guidance.arrowsUsed

// Guidance's steps and lanes in Android Auto's vocabulary (14h-b), from the same step the phone banner shows.

/** One arrow of a lane as [LaneDirection] takes it. */
data class CarLaneDirection(val shape: Int, val recommended: Boolean)

/** The `Maneuver.TYPE_*` for a step, right-hand traffic: roundabouts counter-clockwise. */
fun carManeuverType(instruction: RouteInstruction, kind: ManeuverKind): Int {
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
        "roundabout", "rotary" ->
            if (instruction.exitNumber != null) Maneuver.TYPE_ROUNDABOUT_ENTER_AND_EXIT_CCW else Maneuver.TYPE_ROUNDABOUT_ENTER_CCW
        "exit roundabout", "exit rotary" -> Maneuver.TYPE_ROUNDABOUT_EXIT_CCW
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
        "new name" -> if (kind == ManeuverKind.Straight) Maneuver.TYPE_NAME_CHANGE else carManeuverType(kind)
        else -> carManeuverType(kind)
    }
}

fun carManeuverType(kind: ManeuverKind): Int = when (kind) {
    ManeuverKind.Straight -> Maneuver.TYPE_STRAIGHT
    ManeuverKind.SlightLeft -> Maneuver.TYPE_TURN_SLIGHT_LEFT
    ManeuverKind.SlightRight -> Maneuver.TYPE_TURN_SLIGHT_RIGHT
    ManeuverKind.Left -> Maneuver.TYPE_TURN_NORMAL_LEFT
    ManeuverKind.Right -> Maneuver.TYPE_TURN_NORMAL_RIGHT
    ManeuverKind.SharpLeft -> Maneuver.TYPE_TURN_SHARP_LEFT
    ManeuverKind.SharpRight -> Maneuver.TYPE_TURN_SHARP_RIGHT
    ManeuverKind.KeepLeft -> Maneuver.TYPE_KEEP_LEFT
    ManeuverKind.KeepRight -> Maneuver.TYPE_KEEP_RIGHT
    ManeuverKind.UTurn -> Maneuver.TYPE_U_TURN_LEFT
    ManeuverKind.Roundabout -> Maneuver.TYPE_ROUNDABOUT_ENTER_CCW
    ManeuverKind.Arrive -> Maneuver.TYPE_DESTINATION
    ManeuverKind.Board -> Maneuver.TYPE_UNKNOWN
}

/** Android Auto needs the exit number on an enter-and-exit roundabout; it takes 1 or more. */
fun carRoundaboutExit(instruction: RouteInstruction): Int? = instruction.exitNumber?.takeIf { it >= 1 }

/** Each painted arrow's shape, as `LaneGlyph` draws it. */
fun laneShape(arrow: String): Int = when (arrow) {
    "through" -> LaneDirection.SHAPE_STRAIGHT
    "slight-left" -> LaneDirection.SHAPE_SLIGHT_LEFT
    "slight-right" -> LaneDirection.SHAPE_SLIGHT_RIGHT
    "left" -> LaneDirection.SHAPE_NORMAL_LEFT
    "right" -> LaneDirection.SHAPE_NORMAL_RIGHT
    "uturn" -> LaneDirection.SHAPE_U_TURN_LEFT
    else -> LaneDirection.SHAPE_UNKNOWN
}

/** The approach lanes for `Step.addLane`: in a lane that leads on, the arrow the maneuver uses is recommended. */
fun carLanes(plan: LanePlan, kind: ManeuverKind): List<List<CarLaneDirection>> = plan.lanes.map { lane ->
    val used = if (lane.valid) arrowsUsed(lane.arrows, kind).firstOrNull() else null
    lane.arrows.map { CarLaneDirection(laneShape(it), recommended = it == used) }
}

/** The turn card's green by day, as Google Maps draws it. */
val CAR_TURN_CARD_DAY = 0xFF137333.toInt()

/** The turn card's green by night. */
val CAR_TURN_CARD_NIGHT = 0xFF0D652D.toInt()
