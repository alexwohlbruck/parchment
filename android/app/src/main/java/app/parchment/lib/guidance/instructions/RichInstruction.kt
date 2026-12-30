package app.parchment.lib.guidance.instructions

import app.parchment.lib.directions.DrivingSide
import app.parchment.lib.directions.LanePlan
import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.guidance.CLIMB_LOOKAHEAD_METERS
import app.parchment.lib.guidance.DISMOUNT_LEAD_METERS
import app.parchment.lib.guidance.LaneSide
import app.parchment.lib.guidance.NavEdge
import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.NavStep
import app.parchment.lib.guidance.RoadLabel
import app.parchment.lib.guidance.RoadSide
import app.parchment.lib.guidance.StepCrossing
import app.parchment.lib.guidance.TURN_HAZARD_METERS
import app.parchment.lib.guidance.VerticalVia
import app.parchment.lib.guidance.angleDelta
import app.parchment.lib.guidance.bearingAt
import app.parchment.lib.guidance.cardinal
import app.parchment.lib.guidance.edgeAt
import app.parchment.lib.guidance.laneHint
import app.parchment.lib.guidance.passageInto
import app.parchment.lib.guidance.road
import app.parchment.lib.guidance.stepRoad
import app.parchment.lib.guidance.travelModeAt
import app.parchment.lib.guidance.verticalAt
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

// The web's lib/guidance/instructions/rich-instruction.ts: a route step read into a structured instruction. Words come
// later, in RichInstructionText.

data class InstructionContext(
    /** The traveller's route distance: landmarks are counted from here. */
    val from: Double,
    val speed: Double,
    val lanes: LanePlan? = null,
    val destinationSide: RoadSide? = null,
    val home: Boolean = false,
)

/** Just past the maneuver, where the road taken is read. */
private const val PAST_TURN_METERS = 8.0
private const val CROSSING_REACH_METERS = 20.0

/** How far ahead an unnamed path is named by where it leads, past its next maneuver. */
private const val LEADS_TO_METERS = 300.0
private const val ROUNDABOUT_PROBE_METERS = 10.0
private const val THROUGH_DEGREES = 25.0

/** A crossing this close before the destination is the one that reaches its side. */
private const val ARRIVAL_AFTER_CROSSING_METERS = 150.0
private const val IMMEDIATE_METERS = 40.0
private const val IMMEDIATE_SEC = 5.0

private val MOTORWAYS = setOf("motorway", "trunk")
private val PATHS = setOf("footway", "path", "pedestrian", "cycleway")
private val CROSSINGS = setOf("marked", "unmarked", "traffic_signals", "uncontrolled")

/** Unnamed road classes a walker or rider can be told to follow. */
private val FOLLOWABLE = setOf("path", "pedestrian", "cycleway", "steps", "track", "crosswalk", "railCrossing", "footbridge", "underpass", "parkPath")
private val ON_FOOT = setOf("walking", "cycling", "biking")
private val CYCLING = setOf("cycling", "biking")
private val MAJOR_ROADS = setOf("trunk", "primary", "secondary", "tertiary")

/** A turn onto a named street is told as the turn, whatever it crosses on the way. */
private val TURNING = setOf(ManeuverKind.Left, ManeuverKind.Right, ManeuverKind.SharpLeft, ManeuverKind.SharpRight, ManeuverKind.UTurn)
private val KEEPS = setOf(ManeuverKind.KeepLeft, ManeuverKind.KeepRight)
private val BEARS = KEEPS + setOf(ManeuverKind.SlightLeft, ManeuverKind.SlightRight)

private fun sideOf(kind: ManeuverKind): RoadSide? = when {
    kind.id.endsWith("left") -> RoadSide.Left
    kind.id.endsWith("right") -> RoadSide.Right
    else -> null
}

private fun roadClassAt(route: NavRoute, s: Double) = edgeAt(route, s)?.roadClass.orEmpty()

private val NavStep.name get() = instruction.road.orEmpty()

/** The road the step leads onto. Where sidewalks and paths gain their street's name, or names change along a step, this is the one place that reads them. */
fun targetRoad(route: NavRoute, step: NavStep): RoadLabel? {
    val road = stepRoad(route, step, min(route.length, step.startDistance + PAST_TURN_METERS))
    return if (road is RoadLabel.Generic && road.key !in FOLLOWABLE) null else road
}

private fun sameRoad(route: NavRoute, step: NavStep): Boolean {
    val name = step.instruction.road ?: return false
    val before = route.steps.getOrNull(step.index - 1)?.instruction ?: return false
    return before.road == name
}

private fun roundaboutAction(route: NavRoute, step: NavStep): Action {
    val entry = step.startDistance
    val exit = if (step.instruction.distance > 0) entry + step.instruction.distance else route.steps.getOrNull(step.index + 1)?.startDistance
    val through = exit != null && exit + ROUNDABOUT_PROBE_METERS < route.length &&
        abs(angleDelta(bearingAt(route, entry - ROUNDABOUT_PROBE_METERS), bearingAt(route, exit + ROUNDABOUT_PROBE_METERS))) <= THROUGH_DEGREES
    return Action.Roundabout(step.instruction.exitNumber, through)
}

/** On foot or by bike: the path's own shape, when it's stairs, a footbridge or a crossing. */
private fun pathAction(route: NavRoute, step: NavStep, kind: ManeuverKind, mode: String): Action? {
    step.ramp?.let { return Action.Ramp(it.direction, it.bridge) }
    val side = if (kind == ManeuverKind.UTurn) null else sideOf(kind)
    verticalAt(route, step.startDistance, step.startDistance + CLIMB_LOOKAHEAD_METERS)?.let { climb ->
        return when (climb.via) {
            VerticalVia.Stairs -> Action.Stairs(side, climb.floor)
            VerticalVia.Escalator -> Action.Escalator(climb.floor)
            VerticalVia.Elevator -> Action.Elevator(climb.floor)
        }
    }
    val past = edgeAt(route, step.startDistance + PAST_TURN_METERS)
    // Setting off already inside, there's nothing to enter.
    val start = route.segments.getOrNull(step.segmentIndex)?.startDistance ?: 0.0
    passageInto(edgeAt(route, max(start, step.startDistance - PAST_TURN_METERS)), past)?.let { return Action.Passage(it) }
    if (past?.roadEnvironment == "bridge" && past.roadClass.orEmpty() in PATHS) return Action.Footbridge
    // Walking steps already know their crossing; only a straight one is the crossing itself.
    if (mode == "walking") {
        val crossing = step.crossing ?: return null
        return if (kind == ManeuverKind.Straight || kind in KEEPS) crossing.asCrosswalk() else null
    }
    // Roads carry the crossing tag of junctions they pass through; only a crossing path is one to cross.
    val crossing = route.edges.firstOrNull {
        it.startDistance >= step.startDistance - 1 && it.startDistance <= step.startDistance + CROSSING_REACH_METERS &&
            it.roadClass.orEmpty() in PATHS && it.crossing?.lowercase() in CROSSINGS
    } ?: return null
    val onto = step.instruction.road
    if (onto != null && (kind in TURNING || crossing.startDistance > step.startDistance + PAST_TURN_METERS)) return null
    val signals = crossing.crossing!!.lowercase() == "traffic_signals"
    return Action.Crosswalk(signals = signals, light = signals, road = crossing.crossingName)
}

/** The road taken; a path that only carries a crossing's tag isn't the crosswalk itself. */
private fun walkedRoad(route: NavRoute, step: NavStep): RoadLabel? {
    val target = targetRoad(route, step)
    return if (target is RoadLabel.Generic && target.key == "crosswalk" && step.crossing == null) RoadLabel.Generic("path") else target
}

/** The first name ahead of [from], other than [except], through the next maneuver or some way further: a street crossed, a park entered, a road taken. */
private fun nameAhead(route: NavRoute, from: Double, except: String = ""): String? {
    val next = route.steps.firstOrNull { it.startDistance > from + PAST_TURN_METERS }
    val until = max(next?.startDistance ?: 0.0, from + LEADS_TO_METERS)
    val inPark = edgeAt(route, from + PAST_TURN_METERS)?.parkName
    fun named(name: String?) = !name.isNullOrEmpty() && name != except
    fun edgeName(e: NavEdge) = listOf(if (e.roadClass.orEmpty() in PATHS) e.crossingName else null, if (e.parkName != inPark) e.parkName else null).firstOrNull(::named)
    val edge = route.edges.firstOrNull { it.startDistance > from && it.startDistance <= until && edgeName(it) != null }
    val step = route.steps.firstOrNull { it.startDistance > from + PAST_TURN_METERS && it.startDistance <= until && named(it.name) }
    if (edge != null && (step == null || edge.startDistance <= step.startDistance)) return edgeName(edge)
    return step?.name
}

/** The park a walker steps into at the maneuver. */
private fun enteredPark(route: NavRoute, step: NavStep): Area? {
    val after = edgeAt(route, step.startDistance + PAST_TURN_METERS)
    if (after?.inPark != true || edgeAt(route, step.startDistance - PAST_TURN_METERS)?.inPark == true) return null
    return Area(after.parkName)
}

/** The plaza a walker sets off across at [s], named as the router names the way through it. */
private fun plazaAt(route: NavRoute, s: Double, name: String?): Area? {
    if (edgeAt(route, s + PAST_TURN_METERS)?.plaza != true || (s > 0 && edgeAt(route, s - PAST_TURN_METERS)?.plaza == true)) return null
    return Area(name?.ifEmpty { null })
}

private fun DrivingSide.road() = if (this == DrivingSide.Left) RoadSide.Left else RoadSide.Right
private fun nearSide(route: NavRoute) = route.drivingSide.road()
private fun farSide(route: NavRoute) = if (route.drivingSide == DrivingSide.Left) RoadSide.Right else RoadSide.Left

/** Leaving a protected lane on the near side of a major road, a turn across it is made in two crossings. */
private fun twoStage(route: NavRoute, step: NavStep, kind: ManeuverKind): Boolean {
    val far = farSide(route)
    if (kind.id != far.id && kind.id != "sharp-${far.id}") return false
    val before = edgeAt(route, step.startDistance - PAST_TURN_METERS)
    return before?.cycleway == "track" && before.cyclewaySide == nearSide(route).id && before.roadClass.orEmpty() in MAJOR_ROADS
}

/** The far side, where the road taken has its bike lane there and the rider isn't already in it. */
private fun farBikeLane(route: NavRoute, step: NavStep): RoadSide? {
    val far = farSide(route)
    val after = edgeAt(route, step.startDistance + PAST_TURN_METERS)
    val before = edgeAt(route, step.startDistance - PAST_TURN_METERS)
    return if (after?.cyclewaySide == far.id && before?.cyclewaySide != far.id) far else null
}

/** Lanes turn both ways and none goes on: the road ends at the junction. */
private fun endsAhead(plan: LanePlan): Boolean {
    val arrows = plan.lanes.flatMap { it.arrows }.toSet()
    return "through" !in arrows && arrows.any { it.endsWith("left") } && arrows.any { it.endsWith("right") }
}

private fun isExit(route: NavRoute, step: NavStep, mode: String): Boolean {
    if (mode != "driving") return false
    if (!step.instruction.exitRef.isNullOrEmpty()) return true
    return roadClassAt(route, step.startDistance - PAST_TURN_METERS) in MOTORWAYS && roadClassAt(route, step.startDistance + PAST_TURN_METERS).endsWith("_link")
}

private fun action(route: NavRoute, step: NavStep, kind: ManeuverKind, context: InstructionContext): Action {
    val mode = travelModeAt(route, step.startDistance)
    val side = sideOf(kind)
    if (kind == ManeuverKind.Arrive) return Action.Arrive(context.destinationSide, context.home)
    if (kind == ManeuverKind.Roundabout) return roundaboutAction(route, step)
    step.station?.let { return Action.Station(it) }
    if (mode in CYCLING && twoStage(route, step, kind)) return Action.TwoStage(farSide(route))
    if (mode in ON_FOOT) pathAction(route, step, kind, mode)?.let { return it }
    if (kind in BEARS && side != null && isExit(route, step, mode)) return Action.Exit(side, step.instruction.exitRef?.ifEmpty { null })
    if (kind in KEEPS) return if (sameRoad(route, step)) Action.Stay(kind) else Action.Fork(side!!)
    if ((kind == ManeuverKind.Left || kind == ManeuverKind.Right) && context.lanes?.let(::endsAhead) == true) return Action.EndOfRoad(side!!)
    if (kind == ManeuverKind.Straight && sameRoad(route, step)) return Action.Stay(kind)
    return Action.Turn(kind)
}

/** The lanes to be in, when not every lane will do. */
fun laneAdvice(plan: LanePlan): LaneAdvice? {
    val hint = laneHint(plan) ?: return null
    if (hint.count > 1) return LaneAdvice.Lanes(hint.side, hint.count)
    val index = plan.lanes.indexOfFirst { it.valid }
    val fromLeft = index + 1
    val fromRight = plan.lanes.size - index
    return when {
        fromLeft == fromRight -> LaneAdvice.Lanes(LaneSide.Middle, 1)
        fromLeft < fromRight -> LaneAdvice.Lane(RoadSide.Left, fromLeft)
        else -> LaneAdvice.Lane(RoadSide.Right, fromRight)
    }
}

fun richInstruction(route: NavRoute, step: NavStep, context: InstructionContext): RichInstruction {
    val maneuver = step.kind
    val action = action(route, step, maneuver, context)
    if (maneuver == ManeuverKind.Arrive || action is Action.Station) return RichInstruction(action, maneuver)
    val mode = travelModeAt(route, step.startDistance)
    val onFoot = mode in ON_FOOT
    var target = walkedRoad(route, step)
    val park = if (target !is RoadLabel.Named && onFoot) enteredPark(route, step) else null
    val plaza = if (onFoot) plazaAt(route, step.startDistance, step.name) else null
    val crossing = step.crossing?.takeIf { action !is Action.Crosswalk }
    if (crossing != null && target !is RoadLabel.Named) target = null
    val cycling = mode in CYCLING
    val dismount = if (cycling && step.index > 0 && action !is Action.Stairs) {
        val next = route.steps.getOrNull(step.index + 1)?.startDistance ?: Double.POSITIVE_INFINITY
        val to = min(step.startDistance + TURN_HAZARD_METERS, next - DISMOUNT_LEAD_METERS - 0.01)
        dismountAt(route, step.startDistance - DISMOUNT_LEAD_METERS, to)
    } else null
    val arrivalStep = route.steps.getOrNull(step.index + 1)
    val arrival = context.destinationSide?.takeIf {
        action is Action.Crosswalk && arrivalStep != null && arrivalStep.kind == ManeuverKind.Arrive &&
            arrivalStep.startDistance - step.startDistance <= ARRIVAL_AFTER_CROSSING_METERS
    }
    val leadsTo = when {
        plaza != null -> nameAhead(route, step.startDistance, plaza.name.orEmpty())
        onFoot && crossing == null && target !is RoadLabel.Named && action !is Action.Crosswalk -> nameAhead(route, step.startDistance)
        else -> null
    }
    val landmark = landmarkAnchor(route, step, context.from, context.speed, mode)
    val saysLight = action is Action.Crosswalk && action.signals
    var anchor = landmark?.takeUnless { saysLight && it.kind == AnchorKind.TrafficSignals }
    var said = crossing
    if (landmark?.corner == true && crossing?.first == true) {
        // A plain crosswalk is the light's "after"; one with an island or a button keeps its own words.
        if (crossing.isPlain()) said = null else anchor = null
    }
    return RichInstruction(
        action = action,
        maneuver = maneuver,
        target = target,
        toward = step.instruction.destination?.ifEmpty { null },
        anchor = anchor,
        lanes = context.lanes?.let(::laneAdvice),
        park = park,
        plaza = plaza,
        crossing = said,
        leadsTo = leadsTo,
        arrival = arrival,
        bikeLane = if (cycling) farBikeLane(route, step) else null,
        dismount = dismount,
    )
}

private fun StepCrossing.isPlain() = !unmarked && !island && !button && !diagonal && then == null && at == null

/** How the route sets off: the heading, and the road it follows. */
fun departure(route: NavRoute, step: NavStep?): RichInstruction {
    val onFoot = travelModeAt(route, 0.0) in ON_FOOT
    val target = step?.let { walkedRoad(route, it) }
    val plaza = if (onFoot) plazaAt(route, 0.0, step?.name) else null
    val except = plaza?.name ?: (target as? RoadLabel.Named)?.name.orEmpty()
    return RichInstruction(
        action = Action.Depart(cardinal(bearingAt(route, 0.0)), along = onFoot),
        maneuver = ManeuverKind.Straight,
        target = target,
        plaza = plaza,
        leadsTo = if (onFoot) nameAhead(route, 0.0, except) else null,
    )
}

/** [first] followed by [next], which comes [gap] metres later. */
fun chained(first: RichInstruction, next: RichInstruction, gap: Double, speed: Double): RichInstruction {
    val immediately = gap <= IMMEDIATE_METERS || (speed > 0.5 && gap / speed <= IMMEDIATE_SEC)
    val bare = next.copy(anchor = null, lanes = null, then = null, crossing = null, bikeLane = null, dismount = null)
    return first.copy(then = Then(bare, immediately))
}
