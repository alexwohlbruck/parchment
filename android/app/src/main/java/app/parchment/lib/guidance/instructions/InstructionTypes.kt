package app.parchment.lib.guidance.instructions

import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.guidance.Cardinal
import app.parchment.lib.guidance.CrossingWay
import app.parchment.lib.guidance.FloorChange
import app.parchment.lib.guidance.LaneSide
import app.parchment.lib.guidance.RoadLabel
import app.parchment.lib.guidance.RoadSide
import app.parchment.lib.guidance.StationVisit
import app.parchment.lib.guidance.StepCrossing
import app.parchment.lib.guidance.Vertical

// The web's lib/guidance/instructions/instruction.types.ts: an instruction as parts, so the generator never builds a
// sentence.

enum class AnchorKind(val id: String, val salience: Double) {
    TrafficSignals("traffic_signals", 3.0),
    Stop("stop", 3.0),
    Tunnel("tunnel", 2.5),
    GiveWay("give_way", 2.0),
    RailCrossing("rail_crossing", 2.0),
    Bridge("bridge", 2.0),
    Overpass("overpass", 2.0),
    Intersection("intersection", 1.0),
}

/** `At`: the maneuver is at it; `After`: it's passed just before; `Past`: an intersection to go through first. */
enum class AnchorRelation(val id: String, val weight: Double) { At("at", 2.0), Before("before", 2.0), After("after", 1.0), Past("past", 0.5) }

/** A landmark the traveller sees just before the maneuver; [ordinal] counts lights from the traveller. */
/** [corner]: a light at the corner a walker turns at, said within the turn: "Turn right before the light". */
data class Anchor(val kind: AnchorKind, val relation: AnchorRelation, val s: Double, val ordinal: Int? = null, val corner: Boolean = false)

sealed interface Action {
    data class Turn(val maneuver: ManeuverKind) : Action
    data class Fork(val side: RoadSide) : Action
    data class EndOfRoad(val side: RoadSide) : Action

    /** Straight on or keeping to one side, without leaving the road. */
    data class Stay(val maneuver: ManeuverKind) : Action
    data class Exit(val side: RoadSide, val number: String? = null) : Action
    data class Roundabout(val exit: Int?, val through: Boolean) : Action
    data class Stairs(val side: RoadSide?, val floor: FloorChange = FloorChange()) : Action
    data class Escalator(val floor: FloorChange = FloorChange()) : Action
    data class Elevator(val floor: FloorChange = FloorChange()) : Action
    data object Footbridge : Action
    data class Ramp(val direction: Vertical?, val bridge: Boolean) : Action

    /** [passage] is `building`, `arcade`, `indoor` or `underpass`. */
    data class Passage(val passage: String) : Action
    data class Station(val visit: StationVisit) : Action

    /** Across the road turned onto, then across the one left, from a protected lane on the near side. */
    data class TwoStage(val side: RoadSide) : Action

    /** [road] is the road crossed. */
    data class Crosswalk(
        val signals: Boolean,
        val road: String? = null,
        override val unmarked: Boolean = false,
        override val island: Boolean = false,
        override val button: Boolean = false,
        override val diagonal: Boolean = false,
        override val light: Boolean = false,
        override val at: String? = null,
        override val then: String? = null,
    ) : Action, CrossingWay

    data class Arrive(val side: RoadSide?, val home: Boolean) : Action
    data class Depart(val heading: Cardinal, val along: Boolean) : Action
}

fun StepCrossing.asCrosswalk() = Action.Crosswalk(signals, road, unmarked, island, button, diagonal, light, at, then)

enum class DismountPlace(val id: String) {
    Sidewalk("sidewalk"), Path("path"), Plaza("plaza"), Crosswalk("crosswalk"), Bridge("bridge"), Park("park"), Stairs("stairs"),
}

/** Where a rider gets off and pushes, and for how far. */
data class Dismount(val place: DismountPlace, val meters: Double, val direction: Vertical? = null)

/** Which lanes to be in: one lane by its place from an edge, or a run of lanes on one side. */
sealed interface LaneAdvice {
    data class Lane(val from: RoadSide, val ordinal: Int) : LaneAdvice
    data class Lanes(val side: LaneSide, val count: Int) : LaneAdvice
}

/** A park entered or a plaza crossed, by name where it has one. */
data class Area(val name: String? = null)

data class Then(val instruction: RichInstruction, val immediately: Boolean)

data class RichInstruction(
    val action: Action,
    /** The maneuver the action makes, for lane advice and chaining. */
    val maneuver: ManeuverKind,
    val target: RoadLabel? = null,
    /** Where the signs point. */
    val toward: String? = null,
    val anchor: Anchor? = null,
    val lanes: LaneAdvice? = null,
    val park: Area? = null,
    val plaza: Area? = null,
    /** A street crossed on foot as part of a turn. */
    val crossing: StepCrossing? = null,
    /** On foot, where a path or a departure leads: the next street or park along it. */
    val leadsTo: String? = null,
    /** The destination's side, when this crossing is the last thing before it. */
    val arrival: RoadSide? = null,
    /** The bike lane of the road taken, where it's on the far side. */
    val bikeLane: RoadSide? = null,
    val dismount: Dismount? = null,
    val then: Then? = null,
)
