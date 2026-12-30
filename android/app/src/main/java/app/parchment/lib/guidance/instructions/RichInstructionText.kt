package app.parchment.lib.guidance.instructions

import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.guidance.CrossingWay
import app.parchment.lib.guidance.FloorChange
import app.parchment.lib.guidance.LaneSide
import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.NavStep
import app.parchment.lib.guidance.RoadLabel
import app.parchment.lib.guidance.inline
import app.parchment.lib.guidance.stepText
import app.parchment.lib.i18n.Translate

// The rich half of the web's lib/guidance/instructions/instruction-text.ts: the spoken form of a structured
// instruction, and the banner's short forms.

/** A distance in words, as "250 feet". */
typealias DistanceWords = (meters: Double) -> String

private const val K = "guidance.rich"
private const val MAX_ORDINAL = 8
private const val SAY_PUSH_DISTANCE_METERS = 30.0

private val TURNS_INTO_PLAZA = setOf(ManeuverKind.Left, ManeuverKind.Right, ManeuverKind.SharpLeft, ManeuverKind.SharpRight, ManeuverKind.UTurn)
private val TURNS = TURNS_INTO_PLAZA + setOf(ManeuverKind.SlightLeft, ManeuverKind.SlightRight)

private val Action.onto get() = this is Action.Turn || this is Action.EndOfRoad || this is Action.Fork || this is Action.Roundabout || this is Action.TwoStage
private val Action.crossesPlaza get() = this is Action.Turn || this is Action.Stay || this is Action.Fork || this is Action.Depart

/** Actions the banner names over the road they lead onto. */
private val Action.ownTitle get() = this is Action.Crosswalk || this is Action.Station
private val Action.signposted get() = this is Action.Fork || this is Action.Stay || this is Action.Exit
private val Action.decides get() = this is Action.Fork || this is Action.Stay || this is Action.Exit

/** "second", or in Spanish "segundo"/"segunda" by the noun's gender. */
private fun ordinal(n: Int, feminine: Boolean, t: Translate): String? =
    if (n in 1..MAX_ORDINAL) t("$K.ordinals.${if (feminine) "f" else "m"}.$n") else null

private fun roadText(road: RoadLabel, t: Translate) = when (road) {
    is RoadLabel.Named -> road.name
    is RoadLabel.Generic -> t("$K.roads.${road.key}")
}

private fun maneuverWords(kind: ManeuverKind, t: Translate) = t("guidance.voice.maneuvers.${kind.id}")

private fun headingWords(action: Action.Depart, t: Translate) = t("guidance.voice.headings.${action.heading.id}")

/** [bare] inside a turn, where the corner already says which crosswalk. */
private fun crossingText(crossing: CrossingWay, road: String?, signals: Boolean, t: Translate, bare: Boolean = false): String {
    fun way(key: String, named: Map<String, String> = emptyMap()) =
        t("$K.crossings.$key${if (road != null) "Road" else ""}", named + (road?.let { mapOf("road" to it) } ?: emptyMap()))
    val at = crossing.at
    val then = crossing.then
    return when {
        crossing.diagonal -> t("$K.crossings.diagonal")
        crossing.button -> way("button")
        crossing.island -> way(if (signals) "median" else "island")
        crossing.unmarked -> if (bare && road != null) t("$K.crossings.carefully", mapOf("road" to road)) else way("unmarked")
        then != null && road != null -> t("$K.crossings.then", mapOf("road" to road, "next" to then))
        at != null -> way(if (crossing.light) "atLight" else "at", mapOf("street" to at))
        bare && road != null && !crossing.light -> t("$K.crossings.bare", mapOf("road" to road))
        else -> {
            val key = if (crossing.light) "crosswalkSignals" else "crosswalk"
            if (road != null) t("$K.${key}Road", mapOf("road" to road)) else t("$K.$key")
        }
    }
}

private fun Action.Crosswalk.text(t: Translate, bare: Boolean = false) = crossingText(this, road, signals, t, bare)
private fun app.parchment.lib.guidance.StepCrossing.text(t: Translate, bare: Boolean = false) = crossingText(this, road, signals, t, bare)

/** "Take the stairs up on your left", "Take the escalator down to the platform", "Take the elevator to level 2". */
private fun climbText(kind: String, floor: FloorChange, side: String?, t: Translate): String {
    val destination = floor.to?.id ?: if (floor.level != null) "level" else null
    val way = if (kind == "elevator" && destination == "level") null else floor.direction?.id
    val text = if (kind == "stairs") {
        val where = if (destination != null) "ahead" else side ?: "ahead"
        t(if (way != null) "$K.stairs.$way.$where" else "$K.stairs.$where")
    } else {
        t("$K.$kind.${way ?: "ahead"}")
    }
    return if (destination != null) t("$K.floorTo.$destination", mapOf("action" to text, "level" to floor.level.orEmpty())) else text
}

private fun stationText(action: Action.Station, t: Translate): String {
    val visit = action.visit
    val key = "$K.station.${if (visit.exit) "exit" else "enter"}"
    val args = listOfNotNull(visit.ref?.let { "ref" to it }, visit.name?.let { "name" to it }).toMap()
    if (visit.ref != null) return t(if (visit.name != null) "$key.refName" else "$key.ref", args)
    return if (visit.name != null) t("$key.name", args) else t("$key.plain")
}

private fun baseAction(action: Action, maneuver: ManeuverKind, t: Translate): String = when (action) {
    is Action.Turn, is Action.Stay -> maneuverWords(maneuver, t)
    is Action.Fork -> t("$K.fork.${action.side.id}")
    is Action.EndOfRoad -> t("$K.endOfRoad.${action.side.id}")
    is Action.Exit -> action.number?.let { t("$K.exitNumber", mapOf("number" to it)) } ?: t("$K.exit.${action.side.id}")
    is Action.Roundabout -> when {
        action.through -> t("$K.roundaboutThrough")
        action.exit == null -> t("guidance.voice.maneuvers.roundabout")
        else -> ordinal(action.exit, feminine = true, t)?.let { t("$K.roundabout", mapOf("ordinal" to it)) }
            ?: t("$K.roundaboutExit", mapOf("exit" to action.exit.toString()))
    }
    is Action.Stairs -> climbText("stairs", action.floor, action.side?.id, t)
    is Action.Escalator -> climbText("escalator", action.floor, null, t)
    is Action.Elevator -> climbText("elevator", action.floor, null, t)
    is Action.Station -> stationText(action, t)
    Action.Footbridge -> t("$K.footbridge")
    is Action.Ramp -> t("$K.ramp.${if (action.bridge) "bridge" else action.direction?.id ?: "ahead"}")
    is Action.Passage -> if (maneuver == ManeuverKind.Straight) {
        t("$K.passage.${action.passage}")
    } else {
        t("$K.intoPassage.${action.passage}", mapOf("action" to maneuverWords(maneuver, t)))
    }
    is Action.TwoStage -> t("$K.twoStage.${action.side.id}")
    is Action.Crosswalk -> action.text(t)
    is Action.Arrive -> when {
        action.home -> t(action.side?.let { "$K.homeSide.${it.id}" } ?: "$K.home")
        else -> t(action.side?.let { "guidance.voice.arrivedSide.${it.id}" } ?: "guidance.voice.arrived")
    }
    is Action.Depart -> t("guidance.voice.head", mapOf("heading" to headingWords(action, t)))
}

/** "Walk your bike through the plaza for 250 feet", "Carry your bike up the stairs". */
fun dismountText(dismount: Dismount, t: Translate, distance: DistanceWords? = null): String {
    if (dismount.place == DismountPlace.Stairs) return t("$K.dismount.carry.${dismount.direction?.id ?: "any"}")
    val place = t("$K.dismount.places.${dismount.place.id}")
    return if (distance != null && dismount.meters >= SAY_PUSH_DISTANCE_METERS) {
        t("$K.dismount.walkFor", mapOf("place" to place, "distance" to distance(dismount.meters)))
    } else {
        t("$K.dismount.walk", mapOf("place" to place))
    }
}

/** The instruction itself, with its road, signs and the street crossed on the way: "Take exit 12 toward Brooklyn". */
fun actionText(instruction: RichInstruction, t: Translate, distance: DistanceWords? = null): String {
    var text = crossedText(instruction, t)
    instruction.bikeLane?.let { text = t("$K.bikeLane.${it.id}", mapOf("action" to text)) }
    instruction.dismount?.let { text = t("guidance.voice.then", mapOf("action" to text, "next" to inline(dismountText(it, t, distance)))) }
    return instruction.arrival?.let { t("$K.thenArrive.${it.id}", mapOf("action" to text)) } ?: text
}

private fun crossedText(instruction: RichInstruction, t: Translate): String {
    val crossing = instruction.crossing ?: return maneuverText(instruction, t)
    val cross = crossing.text(t, bare = true)
    if (!crossing.first) return t("$K.crossAfter", mapOf("action" to maneuverText(instruction, t), "crossing" to inline(cross)))
    val road = (instruction.target as? RoadLabel.Named)?.name
    // Crossed the street it then heads back along: doubling back to cross at the corner.
    val text = when {
        instruction.maneuver == ManeuverKind.UTurn && crossing.road == null ->
            road?.let { t("$K.headBack", mapOf("road" to it)) } ?: t("$K.headBackUnnamed")
        road != null && road == crossing.road -> t("$K.ontoIt", mapOf("action" to maneuverText(instruction.copy(target = null), t)))
        else -> maneuverText(instruction, t)
    }
    return t("$K.crossFirst", mapOf("crossing" to cross, "action" to inline(text)))
}

/** What the banner leads with: the road taken, else the maneuver in words. */
fun bannerTitle(instruction: RichInstruction, t: Translate): String {
    val target = instruction.target
    return if (target is RoadLabel.Named && !instruction.action.ownTitle) target.name else maneuverText(instruction, t)
}

/** "Cross Foley Square", "Turn left across the plaza", "Head south across Foley Square toward Duane Street". */
private fun plazaText(instruction: RichInstruction, plaza: Area, t: Translate): String {
    val action = instruction.action
    val unnamed = if (plaza.name != null) "" else "Unnamed"
    val name = plaza.name?.let { mapOf("plaza" to it) } ?: emptyMap()
    val text = when {
        action is Action.Depart -> t("$K.headAcrossPlaza$unnamed", name + ("heading" to headingWords(action, t)))
        instruction.maneuver in TURNS_INTO_PLAZA -> t("$K.acrossPlaza$unnamed", name + ("action" to maneuverWords(instruction.maneuver, t)))
        else -> t("$K.crossPlaza$unnamed", name)
    }
    return instruction.leadsTo?.let { t("$K.toward", mapOf("action" to text, "destination" to it)) } ?: text
}

/** A walker's corner light, said within the turn: "Turn right before the light onto Rogers Avenue". */
private fun saysCorner(instruction: RichInstruction) =
    instruction.anchor?.corner == true && instruction.action is Action.Turn && instruction.plaza == null && instruction.park == null

private fun maneuverText(instruction: RichInstruction, t: Translate): String {
    val action = instruction.action
    val maneuver = instruction.maneuver
    val target = instruction.target
    val toward = instruction.toward
    val leadsTo = instruction.leadsTo
    instruction.plaza?.let { if (action.crossesPlaza) return plazaText(instruction, it, t) }
    val road = target?.let { roadText(it, t) }
    if (action is Action.Depart && action.along && leadsTo != null) {
        return if (road != null) t("$K.headAlongToward", mapOf("road" to road, "destination" to leadsTo)) else t("$K.headToward", mapOf("destination" to leadsTo))
    }
    if (action is Action.Depart && road != null) {
        return t(if (action.along) "$K.headAlong" else "guidance.voice.headOn", mapOf("heading" to headingWords(action, t), "road" to road))
    }
    val park = instruction.park
    if (park != null && action is Action.Turn) {
        if (maneuver == ManeuverKind.Straight) return park.name?.let { t("$K.enterPark", mapOf("park" to it)) } ?: t("$K.enterParkUnnamed")
        val base = baseAction(action, maneuver, t)
        return park.name?.let { t("$K.intoPark", mapOf("action" to base, "park" to it)) } ?: t("$K.intoParkUnnamed", mapOf("action" to base))
    }
    if (action is Action.Turn && maneuver == ManeuverKind.Straight && target is RoadLabel.Generic) {
        return leadsTo?.let { t("$K.followPathToward", mapOf("destination" to it)) } ?: t("$K.followPath")
    }
    if (action is Action.Fork && leadsTo != null && toward == null) return t("$K.forkToward.${action.side.id}", mapOf("destination" to leadsTo))
    if (action is Action.Stay && road != null) return t("$K.stay", mapOf("action" to baseAction(action, maneuver, t), "road" to road))
    if (toward != null && action.signposted) {
        if (action is Action.Exit) return t("$K.toward", mapOf("action" to baseAction(action, maneuver, t), "destination" to toward))
        return t("$K.followSigns", mapOf("action" to maneuverWords(maneuver, t), "destination" to toward))
    }
    if (maneuver == ManeuverKind.Board && target is RoadLabel.Named) return t("guidance.voice.maneuvers.boardAt", mapOf("stop" to target.name))
    val corner = instruction.anchor?.relation?.takeIf { saysCorner(instruction) }
    val base = baseAction(action, maneuver, t).let { if (corner != null) t("$K.cornerLight.${corner.id}", mapOf("action" to it)) else it }
    val onto = road != null && action.onto && !(action is Action.Roundabout && action.through)
    if (onto && leadsTo != null && target is RoadLabel.Generic) return t("$K.ontoToward", mapOf("action" to base, "road" to road!!, "destination" to leadsTo))
    if (onto) return t("guidance.voice.onto", mapOf("action" to base, "road" to road!!))
    val destination = toward ?: leadsTo
    return if (destination != null && action is Action.Turn) t("$K.toward", mapOf("action" to base, "destination" to destination)) else base
}

private fun lanesText(lanes: LaneAdvice, t: Translate): String = when (lanes) {
    is LaneAdvice.Lane -> if (lanes.ordinal == 1) {
        t("$K.lanes.edge.${lanes.from.id}")
    } else {
        t("$K.lanes.nth.${lanes.from.id}", mapOf("ordinal" to ordinal(lanes.ordinal, feminine = false, t).orEmpty()))
    }
    is LaneAdvice.Lanes -> {
        val n = mapOf("n" to lanes.count.toString())
        when {
            lanes.side == LaneSide.Middle -> t(if (lanes.count > 1) "$K.lanes.middleMany" else "$K.lanes.middle", n)
            lanes.count == 2 -> t("$K.lanes.either.${lanes.side.id}", n)
            else -> t("$K.lanes.any.${lanes.side.id}", n)
        }
    }
}

/** The action as an infinitive, for "Use the right lane to turn right". */
private fun infinitive(instruction: RichInstruction, t: Translate): String? {
    val action = instruction.action
    val usable = action is Action.Turn || action is Action.Fork || action is Action.EndOfRoad || action is Action.Stay || action is Action.Exit
    if (!usable || instruction.maneuver == ManeuverKind.Arrive) return null
    instruction.plaza?.let { return inline(plazaText(instruction.copy(leadsTo = null), it, t)) }
    val base = t(if (action is Action.Exit) "$K.infinitive.exit" else "$K.infinitive.${instruction.maneuver.id}")
    val target = instruction.target
    return if (target != null && action.onto) t("guidance.voice.onto", mapOf("action" to base, "road" to roadText(target, t))) else base
}

/** The landmark on its own, as the banner shows it: "At the second light". */
fun anchorText(anchor: Anchor, t: Translate): String {
    val nth = anchor.ordinal ?: 1
    if (anchor.relation != AnchorRelation.Past && anchor.kind == AnchorKind.TrafficSignals && nth > 1) {
        return t("$K.anchors.${anchor.relation.id}Ordinal", mapOf("ordinal" to ordinal(nth, feminine = false, t).orEmpty()))
    }
    return t("$K.anchors.${anchor.relation.id}.${anchor.kind.id}")
}

/**
 * The full spoken instruction: landmark, lanes, action, and what follows. [lanes] off at the turn, where lane advice is
 * too late; without [distance], how far to push a bike goes unsaid.
 */
fun voiceText(instruction: RichInstruction, t: Translate, lanes: Boolean = true, distance: DistanceWords? = null): String {
    val advice = instruction.lanes
    val verb = if (lanes && advice != null) infinitive(instruction, t) else null
    var text = if (verb != null && advice != null) {
        t("$K.useLanes", mapOf("lanes" to lanesText(advice, t), "action" to verb))
    } else {
        actionText(instruction, t, distance)
    }
    val anchor = instruction.anchor
    if (anchor != null && !saysCorner(instruction)) {
        text = when {
            anchor.relation == AnchorRelation.Past -> t("$K.past", mapOf("action" to inline(text)))
            anchor.kind == AnchorKind.Overpass -> t("$K.underOverpass", mapOf("action" to inline(text)))
            else -> t("$K.anchored", mapOf("anchor" to anchorText(anchor, t), "action" to inline(text)))
        }
    }
    val then = instruction.then ?: return text
    val next = inline(actionText(then.instruction, t))
    if (then.immediately && then.instruction.action.decides && instruction.maneuver in TURNS && instruction.action is Action.Turn && anchor == null) {
        return t("$K.afterTurning.${instruction.maneuver.id}", mapOf("action" to next))
    }
    return t(if (then.immediately) "$K.thenImmediately" else "guidance.voice.then", mapOf("action" to text, "next" to next))
}

/** The banner's second line: the street crossed, the landmark, else the exit or where the signs point. */
fun bannerCue(instruction: RichInstruction, t: Translate): String? {
    val action = instruction.action
    val toward = instruction.toward
    instruction.anchor?.takeIf { it.corner }?.let { return anchorText(it, t) }
    instruction.crossing?.let { return it.text(t, bare = true) }
    if (action is Action.TwoStage) return t("$K.cues.twoStage")
    instruction.anchor?.let { return anchorText(it, t) }
    instruction.bikeLane?.let { return t("$K.cues.bikeLane.${it.id}") }
    if (instruction.dismount != null) return t("$K.cues.dismount")
    if (action is Action.Exit && action.number != null) {
        return toward?.let { t("$K.cues.exitToward", mapOf("number" to action.number, "destination" to it)) } ?: t("$K.cues.exit", mapOf("number" to action.number))
    }
    if (action is Action.Roundabout && action.exit != null && !action.through) return t("$K.cues.roundaboutExit", mapOf("exit" to action.exit.toString()))
    return toward?.let { t("$K.cues.toward", mapOf("destination" to it)) }
}

/** A step as the steps panel lists it: in rich words for premium travellers, else the router's. */
fun listedStepText(route: NavRoute, step: NavStep, rich: Boolean, t: Translate): String =
    if (rich && step.kind != ManeuverKind.Arrive) actionText(richInstruction(route, step, InstructionContext(step.startDistance, 0.0)), t)
    else stepText(step.instruction, t)
