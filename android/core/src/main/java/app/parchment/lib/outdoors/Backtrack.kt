package app.parchment.lib.outdoors

import app.parchment.lib.directions.RouteInstruction
import app.parchment.lib.geo.bearingDeg
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.guidance.NavSegmentInput
import app.parchment.types.Coordinates
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot

/** One kept fix of a Backtrack recording (31n). Milliseconds since 1970. */
@Serializable
data class BacktrackFix(val lat: Double, val lng: Double, val altitude: Double? = null, val t: Long) {
    val coordinates: Coordinates get() = Coordinates(lat, lng)
}

/** The path walked since *Record my path*, kept only on the watch and gone 24 hours after recording stops. */
@Serializable
data class BacktrackPath(val fixes: List<BacktrackFix> = emptyList(), val startedAt: Long, val stoppedAt: Long? = null) {
    val isRecording: Boolean get() = stoppedAt == null
    val line: List<Coordinates> get() = fixes.map { it.coordinates }
    val canRetrace: Boolean get() = fixes.size >= 2 && lineLength(line) >= MIN_DISTANCE * 2

    /** The path with [fix] kept, or null when it came under 5 s or 10 m after the last, or worse than 50 m. */
    fun record(fix: BacktrackFix, accuracy: Double): BacktrackPath? {
        if (!isRecording || accuracy > MAX_ACCURACY) return null
        val last = fixes.lastOrNull()
        if (last != null && (fix.t - last.t < INTERVAL_MS || distanceMeters(last.coordinates, fix.coordinates) < MIN_DISTANCE)) return null
        return copy(fixes = fixes + fix)
    }

    fun isExpired(nowMs: Long): Boolean = stoppedAt?.let { nowMs - it >= KEEP_FOR_MS } ?: false

    /** The way back: the recording reversed and simplified, ending where it started. */
    val retrace: List<Coordinates> get() = simplifyPath(line.reversed())

    /** Heights along the way back, when the fixes carried them. */
    val retraceProfile: RouteElevation?
        get() {
            val heights = fixes.mapNotNull { f -> f.altitude?.let { f.coordinates to it } }
            if (heights.size != fixes.size) return null
            return RouteElevation.sampled(heights.reversed())
        }

    companion object {
        const val INTERVAL_MS = 5_000L
        const val MIN_DISTANCE = 10.0
        const val MAX_ACCURACY = 50.0
        const val KEEP_FOR_MS = 24 * 3_600_000L
    }
}

const val BACKTRACK_TOLERANCE = 5.0
const val BEND_DEGREES = 45.0
const val SHARP_DEGREES = 135.0
/** Bends are measured over this far either side, so GPS jitter at a corner doesn't read as two turns. */
private const val REACH = 15.0
private const val MIN_BEND_GAP = 20.0
private const val WALKING_SPEED = 1.3

/** A bend of [degrees] (right positive) at [index] of a line. */
data class Bend(val index: Int, val degrees: Double) {
    /** The maneuver's modifier: `left`, `right`, `sharp-left` or `sharp-right`. */
    val modifier: String get() {
        val side = if (degrees > 0) "right" else "left"
        return if (abs(degrees) >= SHARP_DEGREES) "sharp-$side" else side
    }
}

fun lineLength(line: List<Coordinates>): Double = line.zipWithNext { a, b -> distanceMeters(a, b) }.sum()

/** Douglas–Peucker at [tolerance] metres, in a flat frame around the first point. */
fun simplifyPath(line: List<Coordinates>, tolerance: Double = BACKTRACK_TOLERANCE): List<Coordinates> {
    if (line.size <= 2) return line
    val origin = line.first()
    val metresPerLng = 111_320.0 * cos(Math.toRadians(origin.lat))
    val xy = line.map { (it.lng - origin.lng) * metresPerLng to (it.lat - origin.lat) * 110_540.0 }
    val keep = BooleanArray(line.size).also { it[0] = true; it[line.size - 1] = true }
    val stack = ArrayDeque(listOf(0 to line.size - 1))
    while (stack.isNotEmpty()) {
        val (first, last) = stack.removeLast()
        if (last <= first + 1) continue
        var farthest = first
        var distance = 0.0
        for (i in first + 1 until last) {
            val d = segmentDistance(xy[i], xy[first], xy[last])
            if (d > distance) { farthest = i; distance = d }
        }
        if (distance > tolerance) {
            keep[farthest] = true
            stack.addLast(first to farthest)
            stack.addLast(farthest to last)
        }
    }
    return line.filterIndexed { i, _ -> keep[i] }
}

fun bends(line: List<Coordinates>): List<Bend> {
    if (line.size < 3) return emptyList()
    val along = cumulative(line)
    val found = mutableListOf<Bend>()
    for (i in 1 until line.size - 1) {
        val before = line.indices.lastOrNull { along[it] <= along[i] - REACH } ?: 0
        val after = line.indices.firstOrNull { along[it] >= along[i] + REACH } ?: (line.size - 1)
        val turn = signedTurn(bearingDeg(line[before], line[i]), bearingDeg(line[i], line[after]))
        if (abs(turn) < BEND_DEGREES) continue
        val last = found.lastOrNull()
        if (last != null && along[i] - along[last.index] < MIN_BEND_GAP) {
            if (abs(turn) > abs(last.degrees)) found[found.size - 1] = Bend(i, turn)
            continue
        }
        found += Bend(i, turn)
    }
    return found
}

/**
 * The planner's instructions for [line]: a start, a turn at each bend, then the end. [word] turns a maneuver key
 * (`straight`, `left`, `sharp-right`, `arrive`) into the words shown.
 */
fun backtrackInstructions(line: List<Coordinates>, word: (String) -> String): List<RouteInstruction> {
    if (line.size < 2) return emptyList()
    val along = cumulative(line)
    data class Stop(val index: Int, val type: String, val modifier: String?, val key: String)
    val stops = listOf(Stop(0, "start", null, "straight")) +
        bends(line).map { Stop(it.index, "turn", it.modifier, it.modifier) } +
        Stop(line.size - 1, "destination", null, "arrive")
    return stops.mapIndexed { n, stop ->
        val distance = if (n + 1 < stops.size) along[stops[n + 1].index] - along[stop.index] else 0.0
        RouteInstruction(
            type = stop.type, text = word(stop.key), coordinate = line[stop.index], distance = distance,
            modifier = stop.modifier, duration = distance / WALKING_SPEED,
        )
    }
}

/** One walking segment along [line], as guidance takes a planned leg. */
fun backtrackSegment(line: List<Coordinates>, word: (String) -> String): NavSegmentInput =
    NavSegmentInput(mode = "walking", geometry = line, duration = lineLength(line) / WALKING_SPEED, instructions = backtrackInstructions(line, word))

private fun cumulative(line: List<Coordinates>): List<Double> =
    line.zipWithNext { a, b -> distanceMeters(a, b) }.runningFold(0.0) { acc, d -> acc + d }

private fun signedTurn(from: Double, to: Double): Double {
    var d = (to - from) % 360
    if (d > 180) d -= 360
    if (d <= -180) d += 360
    return d
}

private fun segmentDistance(p: Pair<Double, Double>, a: Pair<Double, Double>, b: Pair<Double, Double>): Double {
    val dx = b.first - a.first
    val dy = b.second - a.second
    val lengthSquared = dx * dx + dy * dy
    if (lengthSquared == 0.0) return hypot(p.first - a.first, p.second - a.second)
    val t = (((p.first - a.first) * dx + (p.second - a.second) * dy) / lengthSquared).coerceIn(0.0, 1.0)
    return hypot(p.first - (a.first + t * dx), p.second - (a.second + t * dy))
}
