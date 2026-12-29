package app.parchment.lib.guidance

import app.parchment.lib.geo.bearingDeg
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.geo.lerpLatLng
import app.parchment.types.Coordinates
import kotlin.math.abs

/** Sample in metres, never by vertex count. The lane service samples some
 * parts of a join centimetres apart and the next straight a block apart.
 * Only bridge a lane-sized jog between parallel stretches of the same drive. */
private fun acrossJog(line: MeasuredLine, leg: NavSegment, s: Double, point: Coordinates = pointAt(line, s)): Coordinates? {
    if (leg.mode != "driving" || s - leg.startDistance < 18 || leg.endDistance - s < 18) return null
    val a = pointAt(line, s - 12)
    val b = pointAt(line, s + 12)
    if (distanceMeters(a, b) !in 19.0..25.0) return null
    val middle = lerpLatLng(a, b, 0.5)
    if (distanceMeters(point, middle) !in 0.12..3.8) return null
    val before = bearingDeg(pointAt(line, s - 18), a)
    val after = bearingDeg(b, pointAt(line, s + 18))
    val chord = bearingDeg(a, b)
    if (abs(angleDelta(before, after)) > 9 || abs(angleDelta(before, chord)) > 12 ||
        abs(angleDelta(after, chord)) > 12) return null
    return middle
}

/** Keep matching and all event distances on the original centreline. Only
 * the displayed line, the puck and the follow bearing use this pass. */
internal fun smoothDriveLine(line: MeasuredLine, segments: List<NavSegment>): MeasuredLine {
    if (line.points.size < 3 || segments.none { it.mode == "driving" }) return line
    var leg = 0
    val points = ArrayList<Coordinates>(line.points.size)
    val measures = ArrayList<Double>(line.points.size)
    for ((i, p) in line.points.withIndex()) {
        val s = line.cumulative[i]
        while (leg < segments.lastIndex && s > segments[leg].endDistance) leg++
        val segment = segments[leg]
        val duplicate = segment.mode == "driving" && i > 0 && i < line.points.lastIndex && s - measures.last() < 0.15
        if (duplicate && distanceMeters(p, points.last()) < 0.15) continue
        // A vertex between two long straight edges cannot be a short shift.
        val short = i > 0 && i < line.points.lastIndex &&
            minOf(s - line.cumulative[i - 1], line.cumulative[i + 1] - s) < 12
        val adjusted = if (short) acrossJog(line, segment, s, p) ?: p else p
        if (duplicate && distanceMeters(adjusted, points.last()) < 0.15) continue
        points.add(adjusted)
        measures.add(s)
    }
    return measuredLine(points, measures.toDoubleArray(), line.length)
}

/** A lane polyline alone can never cancel a spoken turn. Require the same
 * named road, no sign or lane choice, and a verified jog on the routing line. */
internal fun drivingSteps(steps: List<NavStep>, line: MeasuredLine, segments: List<NavSegment>): List<NavStep> {
    val kept = mutableListOf<NavStep>()
    for (step in steps) {
        val previous = kept.lastOrNull()
        val cue = step.instruction
        val road = cue.streetName?.takeIf { it.isNotBlank() } ?: cue.streetRef
        val prior = previous?.instruction
        val sameRoad = !road.isNullOrBlank() && road == (prior?.streetName?.takeIf { it.isNotBlank() } ?: prior?.streetRef)
        val ordinary = cue.type in listOf("turn", "continue") &&
            cue.modifier in listOf("slight-left", "slight-right", "slight left", "slight right", "left", "right") &&
            cue.exitNumber == null && cue.exitRef.isNullOrBlank() && cue.destination.isNullOrBlank() && step.lanePlan == null
        if (previous != null && previous.segmentIndex == step.segmentIndex && sameRoad && ordinary &&
            acrossJog(line, segments[step.segmentIndex], step.startDistance) != null) {
            kept[kept.lastIndex] = previous.copy(instruction = previous.instruction.copy(
                distance = previous.instruction.distance + cue.distance, duration = previous.instruction.duration + cue.duration
            ))
        } else kept.add(step.copy(index = kept.size))
    }
    return kept
}
