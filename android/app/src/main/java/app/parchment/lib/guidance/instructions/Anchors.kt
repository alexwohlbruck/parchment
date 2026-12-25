package app.parchment.lib.guidance.instructions

import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.guidance.LightSide
import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.NavStep
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

// The web's lib/guidance/instructions/anchors.ts: the landmark to hang a maneuver on, never one that could be mistaken
// for another nearby.

/** A light this far before the turn, or this far past its node, is the turn's own. */
private const val AT_BEFORE_METERS = 25.0
private const val AT_PAST_METERS = 10.0

/** Two lights this close read as one: neither can be named alone. */
private const val CLUSTER_METERS = 50.0
private const val MAX_ORDINAL = 3

/** Too close to the traveller to count: they may be stopped at it. */
private const val NEAR_METERS = 8.0

/** How far before the turn an "after" landmark may be, in seconds of travel, within bounds. */
private const val AFTER_SEC = 8.0
private val AFTER_WALKING = 15.0 to 40.0
private val AFTER_DRIVING = 60.0 to 150.0
private const val MIN_STRETCH_METERS = 15.0
private const val PAST_REACH_METERS = 100.0
private const val PAST_CLEARANCE_METERS = 40.0
private const val PAST_TURN_WITHIN_METERS = 200.0

private val CONTROLS = setOf("traffic_signals", "stop", "give_way")
private val WALKING_TURNS = setOf(ManeuverKind.Left, ManeuverKind.Right, ManeuverKind.SharpLeft, ManeuverKind.SharpRight)

private fun score(anchor: Anchor, turn: Double) = anchor.kind.salience + anchor.relation.weight - abs(turn - anchor.s) / 100

private fun afterWindow(mode: String, speed: Double): Double {
    val (low, high) = if (mode == "walking") AFTER_WALKING else AFTER_DRIVING
    return min(high, max(low, speed * AFTER_SEC))
}

private fun isolated(points: List<Double>, s: Double) = points.none { it != s && abs(it - s) < CLUSTER_METERS }

private fun ahead(points: List<Double>, from: Double, turn: Double) = points.filter { it > from + NEAR_METERS && it <= turn + AT_PAST_METERS }

/** A light the turn is at, counted from the traveller, or the light just before it. */
private fun lightAnchor(lights: List<Double>, from: Double, turn: Double, reach: Double): Anchor? {
    val ahead = ahead(lights, from, turn)
    val last = ahead.lastOrNull() ?: return null
    if (!isolated(lights, last)) return null
    val countable = ahead.all { isolated(lights, it) } && ahead.size <= MAX_ORDINAL
    if (last >= turn - AT_BEFORE_METERS) return if (countable) Anchor(AnchorKind.TrafficSignals, AnchorRelation.At, last, ahead.size) else null
    if (turn - last > reach || !countable) return null
    return Anchor(AnchorKind.TrafficSignals, AnchorRelation.After, last, ahead.size)
}

private fun pointAnchor(kind: AnchorKind, points: List<Double>, from: Double, turn: Double, reach: Double): Anchor? {
    val ahead = ahead(points, from, turn)
    val last = ahead.lastOrNull() ?: return null
    if (!isolated(points, last)) return null
    if (last >= turn - AT_BEFORE_METERS) return if (kind == AnchorKind.RailCrossing) null else Anchor(kind, AnchorRelation.At, last)
    // "After the stop sign" means the next one; with others before it, it names the wrong one.
    return if (turn - last <= reach && ahead.size == 1) Anchor(kind, AnchorRelation.After, last) else null
}

private class Stretch(val kind: AnchorKind, val start: Double, var end: Double)

/** Bridges and tunnels that end just before the turn. */
private fun stretchAnchors(route: NavRoute, from: Double, turn: Double, reach: Double): List<Anchor> {
    val anchors = mutableListOf<Anchor>()
    var stretch: Stretch? = null
    fun close() {
        val r = stretch
        if (r != null && r.end - r.start >= MIN_STRETCH_METERS && r.end > from && r.end <= turn - 5 && turn - r.end <= reach) {
            anchors += Anchor(r.kind, AnchorRelation.After, r.end)
        }
        stretch = null
    }
    for (edge in route.edges) {
        if (edge.startDistance > turn) break
        val kind = when (edge.roadEnvironment) {
            "bridge" -> AnchorKind.Bridge
            "tunnel" -> AnchorKind.Tunnel
            else -> null
        }
        stretch?.let { if (kind != it.kind || edge.startDistance - it.end > 1) close() }
        if (kind == null) continue
        val current = stretch
        if (current != null) current.end = edge.endDistance else stretch = Stretch(kind, edge.startDistance, edge.endDistance)
    }
    close()
    return anchors
}

/** Where the route comes out from under each overpass. */
private fun overpassEnds(route: NavRoute, until: Double): List<Double> {
    val ends = mutableListOf<Double>()
    var open = false
    for (edge in route.edges) {
        if (edge.startDistance > until) break
        if (!edge.overpass.isNullOrEmpty()) {
            if (open && edge.startDistance - ends.last() <= 1) ends[ends.lastIndex] = edge.endDistance else ends += edge.endDistance
            open = true
        } else {
            open = false
        }
    }
    return ends
}

/** The overpass just passed before the turn, when it's the only one between the traveller and the turn. */
private fun overpassAnchor(route: NavRoute, from: Double, turn: Double, reach: Double): Anchor? {
    val end = overpassEnds(route, turn + AT_PAST_METERS).filter { it > from + NEAR_METERS }.singleOrNull() ?: return null
    return if (end <= turn - 5 && turn - end <= reach) Anchor(AnchorKind.Overpass, AnchorRelation.After, end) else null
}

/** The controlled intersection just ahead of the traveller, when the turn is beyond it. */
private fun pastAnchor(controls: List<Double>, from: Double, turn: Double): Anchor? {
    val next = controls.firstOrNull { it > from + NEAR_METERS } ?: return null
    if (next - from > PAST_REACH_METERS || turn - next > PAST_TURN_WITHIN_METERS) return null
    if (next > turn - AT_BEFORE_METERS - PAST_CLEARANCE_METERS) return null
    val beyond = controls.any { it > next + CLUSTER_METERS && it < turn - AT_BEFORE_METERS }
    return if (beyond) null else Anchor(AnchorKind.Intersection, AnchorRelation.Past, next)
}

/** On foot, a turn at a signalled corner says which side of the light: crossing the street ahead first, or not. */
private fun cornerLight(step: NavStep, light: Anchor?): Anchor? {
    // A street crossed after turning already says the order.
    if (step.kind !in WALKING_TURNS || step.crossing?.first == false) return null
    val atLight = if (light?.relation == AnchorRelation.At) (if (step.crossing?.first == true) AnchorRelation.After else AnchorRelation.Before) else null
    val side = when (step.lightSide) {
        LightSide.After -> AnchorRelation.After
        LightSide.Before -> AnchorRelation.Before
        null -> atLight
    } ?: return null
    return Anchor(AnchorKind.TrafficSignals, side, light?.s ?: step.startDistance, corner = true)
}

/** The most salient unambiguous landmark for [step], seen from route distance [from]. */
fun landmarkAnchor(route: NavRoute, step: NavStep, from: Double, speed: Double, mode: String): Anchor? {
    val turn = step.startDistance
    val reach = afterWindow(mode, speed)
    fun positions(kind: String) = route.hazards.filter { it.kind == kind && it.startDistance <= turn + CLUSTER_METERS }.map { it.startDistance }
    val walking = mode == "walking"

    // A walker passes a light at every corner, so only the one they turn at.
    val light = lightAnchor(positions("traffic_signals"), from, turn, reach)
    val candidates = listOfNotNull(
        if (walking) cornerLight(step, light) else light,
        if (walking) null else pointAnchor(AnchorKind.Stop, positions("stop"), from, turn, reach),
        if (walking) null else pointAnchor(AnchorKind.GiveWay, positions("give_way"), from, turn, reach),
        pointAnchor(AnchorKind.RailCrossing, positions("rail_crossing"), from, turn, reach),
    ) + stretchAnchors(route, from, turn, reach) + listOfNotNull(
        overpassAnchor(route, from, turn, reach),
        if (walking) null else pastAnchor(route.hazards.filter { it.kind in CONTROLS }.map { it.startDistance }, from, turn),
    )
    return candidates.fold(null as Anchor?) { best, a -> if (best == null || score(a, turn) > score(best, turn)) a else best }
}
