package app.parchment.lib.guidance

import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.directions.RouteInstruction
import app.parchment.lib.directions.maneuverKind
import app.parchment.lib.geo.bearingDeg
import app.parchment.types.Coordinates
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

// The web's lib/guidance/walk-steps.ts. On foot, GraphHopper turns at every kink of a sidewalk and crosswalk. Steps
// that close together are one maneuver, read from the heading before and after them, with the street crossed on the
// way as a detail of it.

class WalkLine(val at: (Double) -> Coordinates, override val edges: List<NavEdge>, override val segments: List<NavSegment>) : RouteEdges

/** Steps this close after the last one, or after the crossing it starts, belong to it. */
private const val JOG_METERS = 20.0
private const val MAX_SPAN_METERS = 70.0
private const val CHORD_METERS = 25.0
private const val MIN_CHORD_METERS = 4.0
private const val STRAIGHT_DEG = 35.0
private const val SLIGHT_DEG = 60.0
private const val SHARP_DEG = 140.0
private const val UTURN_DEG = 170.0

/** Just past the maneuver, where stairs or a footbridge would start. */
private const val PAST_METERS = 8.0
private const val MAX_CROSSING_METERS = 45.0

/** Two crossings this close, from one corner to the next, are a diagonal across the junction. */
private const val DIAGONAL_GAP_METERS = 25.0

private val PATHS = setOf("footway", "path", "pedestrian", "cycleway")
private val CROSSINGS = setOf("marked", "unmarked", "traffic_signals", "uncontrolled")
private val FIXED = setOf(ManeuverKind.Arrive, ManeuverKind.Board, ManeuverKind.Roundabout)
private val FORKS = setOf(ManeuverKind.KeepLeft, ManeuverKind.KeepRight)
private val CORNER_TURNS = setOf(ManeuverKind.Left, ManeuverKind.Right, ManeuverKind.SharpLeft, ManeuverKind.SharpRight)

private fun crossingTag(e: NavEdge) = e.crossing?.lowercase()

/** A path tagged as crossing something nameless and unsignalled is most likely passing a driveway. */
private fun isCrossing(e: NavEdge) = (e.roadClass ?: "") in PATHS && (crossingTag(e) ?: "") in CROSSINGS &&
    (!e.crossingName.isNullOrEmpty() || crossingTag(e) == "traffic_signals")

private fun turnKind(delta: Double): ManeuverKind {
    val left = delta < 0
    val angle = abs(delta)
    return when {
        angle < STRAIGHT_DEG -> ManeuverKind.Straight
        angle >= UTURN_DEG -> ManeuverKind.UTurn
        angle < SLIGHT_DEG -> if (left) ManeuverKind.SlightLeft else ManeuverKind.SlightRight
        angle >= SHARP_DEG -> if (left) ManeuverKind.SharpLeft else ManeuverKind.SharpRight
        else -> if (left) ManeuverKind.Left else ManeuverKind.Right
    }
}

private fun roadName(instruction: RouteInstruction) = instruction.streetName?.ifEmpty { null } ?: instruction.streetRef?.ifEmpty { null } ?: ""

data class Crossed(val start: Double, val end: Double, val edge: NavEdge, val edges: List<NavEdge>, val names: Set<String>)

/** The crossings, each joined across islands, that start within `[from, to]`. */
fun crossingsWithin(edges: List<NavEdge>, from: Double, to: Double): List<Crossed> {
    val found = mutableListOf<Crossed>()
    var k = 0
    while (k < edges.size && edges[k].startDistance <= to) {
        if (edges[k].startDistance < from || !isCrossing(edges[k])) {
            k++
            continue
        }
        var end = edges[k].endDistance
        var i = k + 1
        while (i < edges.size && edges[i].startDistance - end <= 1 && isCrossing(edges[i])) end = edges[i++].endDistance
        val parts = edges.subList(k, i).toList()
        val names = parts.mapNotNullTo(linkedSetOf()) { it.crossingName }
        // A sidewalk carries the tag of a crossing node along it; a crosswalk is short.
        if (end - edges[k].startDistance <= MAX_CROSSING_METERS) found.add(Crossed(edges[k].startDistance, end, edges[k], parts, names))
        k = i
    }
    return found
}

private fun crossingFrom(edges: List<NavEdge>, from: Double, to: Double): Crossed? = crossingsWithin(edges, from, to).firstOrNull()

/** "Eastern Parkway" and its service road are one street to cross. */
fun sameStreet(a: String, b: String) = a.startsWith(b) || b.startsWith(a)

private fun signalled(c: Crossed) = crossingTag(c.edge) == "traffic_signals"

private data class DiagonalPartner(val name: String, val before: Boolean)

/** The other street crossed at a diagonal corner, just before or after [crossed], starting within `(from, to)`. */
private fun diagonalPartner(edges: List<NavEdge>, crossed: Crossed, road: String, from: Double, to: Double): DiagonalPartner? {
    val near = crossingsWithin(edges, max(from, crossed.start - DIAGONAL_GAP_METERS - MAX_CROSSING_METERS), min(to, crossed.end + DIAGONAL_GAP_METERS))
    for (c in near) {
        val name = c.names.firstOrNull()
        if (c.start == crossed.start || name.isNullOrEmpty() || sameStreet(name, road)) continue
        val before = c.start < crossed.start
        if ((if (before) crossed.start - c.end else c.start - crossed.end) <= DIAGONAL_GAP_METERS) return DiagonalPartner(name, before)
    }
    return null
}

private fun heading(line: WalkLine, from: Double, to: Double): Double = bearingDeg(line.at(from), line.at(max(to, from + MIN_CHORD_METERS)))

private fun tunnel(e: NavEdge?) = e?.roadEnvironment == "tunnel" && (e.roadClass ?: "") in PATHS

/** The passage, arcade, building or underpass walked into from [before] onto [past]: `building`, `arcade`, `indoor` or `underpass`. */
fun passageInto(before: NavEdge?, past: NavEdge?): String? {
    past?.passage?.let { return if (it == before?.passage) null else it }
    return if (tunnel(past) && !tunnel(before)) "underpass" else null
}

private fun covering(line: WalkLine, s: Double) = line.edges.firstOrNull { it.startDistance <= s && it.endDistance >= s }

/** Stairs, a footbridge, a passage or a park gate just past [s]: a step there says so, even going straight. */
private fun marksPath(line: WalkLine, s: Double): Boolean {
    val past = covering(line, s + PAST_METERS) ?: return false
    val before = covering(line, s - PAST_METERS)
    return past.roadClass == "steps" || (past.roadEnvironment == "bridge" && (past.roadClass ?: "") in PATHS) ||
        (past.inPark == true && before?.inPark != true) || passageInto(before, past) != null
}

/** Walking steps merged into the maneuvers a walker makes. A straight crossing of a side street, or a jog along the same street, says nothing at all. */
fun walkingSteps(steps: List<NavStep>, line: WalkLine): List<NavStep> {
    val out = mutableListOf<NavStep>()
    fun walks(step: NavStep) = line.segments.getOrNull(step.segmentIndex)?.mode == "walking"
    fun firstOfSegment(k: Int) = k == 0 || steps[k - 1].segmentIndex != steps[k].segmentIndex
    fun mergeable(k: Int) = walks(steps[k]) && !firstOfSegment(k) && steps[k].kind !in FIXED
    fun reach(step: NavStep) = crossingFrom(line.edges, step.startDistance - 1, step.startDistance + JOG_METERS)?.end ?: step.startDistance

    // Where the last maneuver told ended: crossings before it are already spoken for.
    var claimed = Double.NEGATIVE_INFINITY
    var i = 0
    while (i < steps.size) {
        if (!mergeable(i)) {
            claimed = steps[i].startDistance
            out.add(steps[i++])
            continue
        }
        val start = i
        val first = steps[i]
        var j = i
        var end = max(first.startDistance, reach(first))
        while (
            j + 1 < steps.size && mergeable(j + 1) && steps[j + 1].segmentIndex == first.segmentIndex &&
            steps[j + 1].startDistance <= end + JOG_METERS && steps[j + 1].startDistance - first.startDistance <= MAX_SPAN_METERS
        ) {
            j++
            end = max(end, reach(steps[j]))
        }
        val last = steps[j]
        val segment = line.segments[first.segmentIndex]
        val previous = steps[i - 1]
        val next = steps.getOrNull(j + 1)
        val a = first.startDistance
        val before = heading(line, maxOf(previous.startDistance, a - CHORD_METERS, segment.startDistance), a)
        val afterEnd = minOf(next?.startDistance ?: segment.endDistance, end + CHORD_METERS, segment.endDistance)
        val after = heading(line, min(end, afterEnd - MIN_CHORD_METERS), afterEnd)
        val kind = turnKind(angleDelta(before, after))
        val straight = kind == ManeuverKind.Straight

        val along = roadName(previous.instruction)
        val onto = roadName(last.instruction)
        // Doubling back: on to the crossing, over, and back the way they came on the other side.
        val back = kind == ManeuverKind.UTurn
        val crossings = crossingsWithin(line.edges, a - 1, end)
        // Crossing the street walked along, to its other side, is worth saying even going straight.
        val sideSwitch = if (straight && along.isNotEmpty()) crossings.firstOrNull { along in it.names } else null
        val crossed = sideSwitch ?: crossings.firstOrNull()
        val crossedFirst = straight || back || (crossed != null && abs(angleDelta(before, heading(line, crossed.start, crossed.end))) < STRAIGHT_DEG)
        // Crossed before turning, it's the street turned onto; after, the one left behind.
        val named = when {
            crossed == null -> ""
            sideSwitch != null && along.isNotEmpty() -> along
            !crossed.edge.crossingName.isNullOrEmpty() -> crossed.edge.crossingName!!
            straight -> ""
            crossedFirst -> onto
            else -> along
        }
        // Turning onto a street takes the walker across the one left behind; across the one turned onto is a sidewalk's tag.
        val implied = crossed != null && !crossedFirst && onto.isNotEmpty() && (named.isEmpty() || named == along || named == onto)
        val road = if (named.isNotEmpty() && (named != onto || (crossedFirst && !back))) named else ""
        val partner = if (straight && crossed != null && road.isNotEmpty()) {
            diagonalPartner(line.edges, crossed, road, claimed, (next?.startDistance ?: Double.POSITIVE_INFINITY) - 2)
        } else {
            null
        }
        val corner = if ((back || sideSwitch != null) && crossed != null && partner == null) {
            steps.subList(start, j + 1).map { roadName(it.instruction) }.firstOrNull { it.isNotEmpty() && it != along && it != onto && it != named }
        } else {
            null
        }
        val signals = crossed != null && signalled(crossed)
        val passedUnsignalled = crossingsWithin(line.edges, claimed, a - 2).any { !signalled(it) }
        // At an ordinary corner it's the crosswalk; the light only when it, not the corner, says which.
        val light = signals && (back || (sideSwitch != null && partner == null && (corner == null || passedUnsignalled)))
        val crossing = if (crossed != null && !implied) {
            StepCrossing(
                road = road.ifEmpty { null }?.let { if (partner?.before == true) partner.name else it },
                signals = signals,
                first = crossedFirst,
                then = partner?.let { if (it.before) road else it.name },
                at = corner,
                light = light,
                unmarked = crossingTag(crossed.edge) == "unmarked",
                island = crossed.edges.any { it.crossingIsland == true },
                button = crossed.edges.any { it.buttonOperated == true },
                diagonal = crossed.edges.any { it.crossingDiagonal == true },
            )
        } else {
            null
        }
        val lightSide = if (signals && kind in CORNER_TURNS) (if (crossedFirst) LightSide.After else LightSide.Before) else null
        val special = marksPath(line, a) || marksPath(line, end)
        i = j + 1
        val ghKind = last.kind
        // A lone fork between unnamed paths is a choice to make; on a street it's a sidewalk's kink.
        if (start == j && ghKind in FORKS && onto.isEmpty()) {
            claimed = end
            out.add(if (crossing?.road != null) last.copy(crossing = crossing) else last)
            continue
        }
        // Straight on, a new name or a side street crossed is no maneuver.
        if (straight && !special && sideSwitch == null && (along.isNotEmpty() || crossing == null)) continue
        claimed = end

        val unchanged = start == j && ghKind == kind && crossing == null
        out.add(
            last.copy(
                startDistance = a,
                instruction = last.instruction.copy(
                    type = if (straight) "continue" else "turn",
                    modifier = if (back) "u-turn" else kind.id,
                    coordinate = first.instruction.coordinate,
                    distance = steps.subList(start, j + 1).sumOf { it.instruction.distance },
                    text = if (unchanged) last.instruction.text else "",
                ),
                crossing = crossing ?: last.crossing,
                lightSide = lightSide ?: last.lightSide,
            ),
        )
    }
    return out.mapIndexed { index, step -> step.copy(index = index) }
}
