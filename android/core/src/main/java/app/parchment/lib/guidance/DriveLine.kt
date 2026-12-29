package app.parchment.lib.guidance

import app.parchment.lib.geo.bearingDeg
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.geo.lerpLatLng
import app.parchment.lib.geo.projectLatLng
import app.parchment.types.Coordinates
import kotlin.math.abs

/** A join spans 12 m each side of a seam. The next 6 m on either side
 * give its tangents, independent of the density of the lane vertices. */
private class DriveJoin(
    val start: Double, val end: Double,
    private val a: Coordinates, private val b: Coordinates,
    private val c: Coordinates, private val d: Coordinates,
) {
    fun at(s: Double): Coordinates {
        val t = (s - start) / (end - start)
        val ab = lerpLatLng(a, b, t)
        val bc = lerpLatLng(b, c, t)
        val cd = lerpLatLng(c, d, t)
        return lerpLatLng(lerpLatLng(ab, bc, t), lerpLatLng(bc, cd, t), t)
    }
}

private fun driveJoin(line: MeasuredLine, leg: NavSegment, s: Double, forVoice: Boolean = false): DriveJoin? {
    if (leg.mode != "driving" || s - leg.startDistance < 18 || leg.endDistance - s < 18) return null
    if (forVoice) {
        // A nearby lane shift is not evidence against a choice at this step.
        val at = pointAt(line, s)
        val incoming = bearingDeg(pointAt(line, s - 3), at)
        val outgoing = bearingDeg(at, pointAt(line, s + 3))
        if (abs(angleDelta(incoming, outgoing)) < 18) return null
    }
    val start = s - 12
    val end = s + 12
    val a = pointAt(line, start)
    val d = pointAt(line, end)
    val length = distanceMeters(a, d)
    if (length !in 19.0..25.0) return null
    val before = bearingDeg(pointAt(line, s - 18), a)
    val after = bearingDeg(d, pointAt(line, s + 18))
    val chord = bearingDeg(a, d)
    val tangentLimit = if (forVoice) 9.0 else 15.0
    val limit = if (forVoice) 12.0 else 15.0
    if (abs(angleDelta(before, after)) > tangentLimit ||
        abs(angleDelta(before, chord)) > limit || abs(angleDelta(after, chord)) > limit) return null
    val join = DriveJoin(start, end, a, projectLatLng(a, length / 3, before, 1.0),
        projectLatLng(d, length / 3, after + 180, 1.0), d)
    // Both sides must fit within one lane. Reject switchbacks and wide offsets
    // even if they happen to point in the same direction on the way out.
    var worst = 0.0
    var i = segmentIndexAt(line, start)
    while (i < line.points.size && line.cumulative[i] <= end) {
        val at = line.cumulative[i]
        if (at >= start) worst = maxOf(worst, distanceMeters(line.points[i], join.at(at)))
        if (worst > 3.8) return null
        i++
    }
    return join.takeIf { worst >= 0.12 }
}

/** Keep matching and all event distances on the original centreline. Replace
 * whole spans so that adjacent vertices never snap to different chords. */
internal fun smoothDriveLine(line: MeasuredLine, segments: List<NavSegment>): MeasuredLine {
    if (line.points.size < 3 || segments.none { it.mode == "driving" }) return line
    val points = ArrayList<Coordinates>()
    val measures = ArrayList<Double>()
    val m = line.cumulative
    var leg = 0
    var pending = 0
    for (i in 1 until line.points.lastIndex) {
        val s = m[i]
        if (measures.isNotEmpty() && s - 12 <= measures.last()) continue
        while (leg < segments.lastIndex && s > segments[leg].endDistance) leg++
        if (segments[leg].mode != "driving") continue
        val short = minOf(s - m[i - 1], m[i + 1] - s)
        if (short >= 12) continue
        val p = line.points[i]
        if (short >= 0.15 && abs(angleDelta(bearingDeg(line.points[i - 1], p), bearingDeg(p, line.points[i + 1]))) < 20) continue
        val join = driveJoin(line, segments[leg], s) ?: continue
        while (pending < m.size && m[pending] < join.start) {
            points.add(line.points[pending])
            measures.add(m[pending++])
        }
        for (j in 0..12) {
            val at = if (j == 12) join.end else join.start + j * 2.0
            points.add(join.at(at))
            measures.add(at)
        }
        while (pending < m.size && m[pending] <= join.end) pending++
    }
    if (pending == 0) return line
    while (pending < m.size) {
        points.add(line.points[pending])
        measures.add(m[pending++])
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
        val prior = previous?.instruction
        val sameRoad = (!cue.streetName.isNullOrBlank() || !cue.streetRef.isNullOrBlank()) &&
            cue.streetName == prior?.streetName && cue.streetRef == prior?.streetRef && cue.roadClass == prior?.roadClass
        val ordinary = (cue.type == "turn" || cue.type == "continue") &&
            cue.modifier in listOf("slight-left", "slight-right", "slight left", "slight right", "left", "right") &&
            cue.exitNumber == null && cue.exitRef.isNullOrBlank() && cue.destination.isNullOrBlank() && step.lanePlan == null
        if (previous != null && previous.segmentIndex == step.segmentIndex && sameRoad && ordinary &&
            driveJoin(line, segments[step.segmentIndex], step.startDistance, forVoice = true) != null) {
            kept[kept.lastIndex] = previous.copy(instruction = previous.instruction.copy(
                distance = previous.instruction.distance + cue.distance, duration = previous.instruction.duration + cue.duration
            ))
        } else kept.add(step.copy(index = kept.size))
    }
    return kept
}
