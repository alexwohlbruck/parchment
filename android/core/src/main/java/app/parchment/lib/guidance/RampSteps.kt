package app.parchment.lib.guidance

import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.geo.bearingDeg
import kotlin.math.abs

// The web's lib/guidance/ramp-steps.ts. A ramp that switches back and forth, as up to a bridge, gets a hairpin step
// from the router at every corner; to a walker or rider it's one instruction.

private const val HAIRPIN_DEG = 135.0
private const val CHORD_METERS = 12.0

/** Router steps this close are the corners of one hairpin. */
private const val CORNER_METERS = 20.0

/** Hairpins further apart than this are separate turns. */
private const val MAX_LEG_METERS = 150.0

/** A bridge this close to the ramp is the one it serves. */
private const val BRIDGE_REACH_METERS = 100.0
private const val MIN_RISE_METERS = 2.0

private val RAMP_PATHS = setOf("footway", "path", "cycleway")
private val ON_FOOT = setOf("walking", "cycling", "biking")

private fun roadName(step: NavStep) = step.instruction.streetName?.ifEmpty { null } ?: step.instruction.streetRef?.ifEmpty { null } ?: ""

private fun onRamp(line: WalkLine, step: NavStep): Boolean {
    val s = step.startDistance + CHORD_METERS / 2
    val edge = line.edges.firstOrNull { it.startDistance <= s && it.endDistance >= s } ?: return false
    return (edge.roadClass ?: "") in RAMP_PATHS && edge.streetName.isNullOrEmpty() && step.crossing == null && step.kind != ManeuverKind.Arrive
}

private fun isHairpin(line: WalkLine, from: Double, to: Double): Boolean {
    val before = bearingDeg(line.at(from - CHORD_METERS), line.at(from))
    val after = bearingDeg(line.at(to), line.at(to + CHORD_METERS))
    return abs(angleDelta(before, after)) >= HAIRPIN_DEG
}

/** Index of the last step of a run of switchbacks starting at [i], or -1. */
private fun rampEnd(steps: List<NavStep>, i: Int, line: WalkLine): Int {
    val first = steps[i]
    val segment = line.segments.getOrNull(first.segmentIndex)
    if ((segment?.mode ?: "") !in ON_FOOT || steps.getOrNull(i - 1)?.segmentIndex != first.segmentIndex) return -1
    fun joins(k: Int) = steps.getOrNull(k)?.let { it.segmentIndex == first.segmentIndex && onRamp(line, it) && roadName(it) == roadName(first) } == true
    var hairpins = 0
    var end = -1
    var k = i
    while (joins(k) && (end < 0 || steps[k].startDistance - steps[end].startDistance <= MAX_LEG_METERS)) {
        var corner = k
        while (joins(corner + 1) && steps[corner + 1].startDistance - steps[k].startDistance <= CORNER_METERS) corner++
        if (isHairpin(line, steps[k].startDistance, steps[corner].startDistance)) {
            hairpins++
            end = corner
        } else if (hairpins == 0) {
            return -1
        }
        k = corner + 1
    }
    return if (hairpins >= 2) end else -1
}

private fun rampShape(line: WalkLine, from: Double, to: Double): StepRamp {
    fun bridge(a: Double, b: Double) = line.edges.any { it.roadEnvironment == "bridge" && it.endDistance >= a && it.startDistance <= b }
    if (bridge(to, to + BRIDGE_REACH_METERS)) return StepRamp(Vertical.Up, bridge = true)
    if (bridge(from - BRIDGE_REACH_METERS, from)) return StepRamp(Vertical.Down, bridge = false)
    return StepRamp(climbDirection(line.edges, from, to, MIN_RISE_METERS), bridge = false)
}

fun rampSteps(steps: List<NavStep>, line: WalkLine): List<NavStep> {
    val out = mutableListOf<NavStep>()
    var i = 0
    while (i < steps.size) {
        val end = rampEnd(steps, i, line)
        if (end < 0) {
            out.add(steps[i++])
            continue
        }
        out.add(steps[i].copy(ramp = rampShape(line, steps[i].startDistance, steps[end].startDistance)))
        i = end + 1
    }
    return out.mapIndexed { index, step -> step.copy(index = index) }
}
