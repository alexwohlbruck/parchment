package app.parchment.lib.guidance

import app.parchment.lib.geo.distanceMeters
import app.parchment.types.Coordinates
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sqrt

/** A route as the swap rule compares it. */
data class ComparedRoute(val geometry: List<Coordinates>, val seconds: Double)

const val SWAP_COMPARE_METRES = 3_000.0
const val SWAP_NEAR_METRES = 20.0
const val SWAP_SHARED_FRACTION = 0.85
const val SWAP_FASTER_SECONDS = 60.0
const val SWAP_FASTER_FRACTION = 0.10
private const val SAMPLE_METRES = 25.0

/**
 * Whether the server's reroute should replace the corridor's local one already on screen (14i): it takes another way,
 * or is clearly faster, or the local route found no way back to the old one.
 */
fun shouldSwapReroute(local: ComparedRoute, server: ComparedRoute, localRejoined: Boolean): Boolean {
    if (!localRejoined) return true
    val saved = local.seconds - server.seconds
    if (saved > SWAP_FASTER_SECONDS && saved > local.seconds * SWAP_FASTER_FRACTION) return true
    return sharedFraction(server.geometry, local.geometry) < SWAP_SHARED_FRACTION
}

/** How much of [line]'s first [SWAP_COMPARE_METRES], sampled every 25 m, lies within 20 m of [other]. */
fun sharedFraction(line: List<Coordinates>, other: List<Coordinates>): Double {
    val samples = samples(line)
    if (samples.isEmpty() || other.size < 2) return 0.0
    val near = trimmed(other, SWAP_COMPARE_METRES + SAMPLE_METRES * 4)
    return samples.count { distanceToPolyline(it, near) <= SWAP_NEAR_METRES }.toDouble() / samples.size
}

private fun samples(line: List<Coordinates>): List<Coordinates> {
    if (line.isEmpty()) return emptyList()
    val out = mutableListOf(line[0])
    var walked = 0.0
    var next = SAMPLE_METRES
    for (i in 1 until line.size) {
        val a = line[i - 1]
        val b = line[i]
        val piece = distanceMeters(a, b)
        while (piece > 0 && walked + piece >= next && next <= SWAP_COMPARE_METRES) {
            val t = (next - walked) / piece
            out += Coordinates(a.lat + (b.lat - a.lat) * t, a.lng + (b.lng - a.lng) * t)
            next += SAMPLE_METRES
        }
        walked += piece
        if (walked > SWAP_COMPARE_METRES) break
    }
    return out
}

private fun trimmed(line: List<Coordinates>, metres: Double): List<Coordinates> {
    var walked = 0.0
    for (i in 1 until line.size) {
        walked += distanceMeters(line[i - 1], line[i])
        if (walked > metres) return line.subList(0, i + 1)
    }
    return line
}

private fun distanceToPolyline(p: Coordinates, line: List<Coordinates>): Double {
    val cosLat = cos(Math.toRadians(p.lat))
    var best = Double.POSITIVE_INFINITY
    for (i in 0 until line.size - 1) best = minOf(best, projectOntoSegment(line[i], line[i + 1], p, cosLat).d2)
    return sqrt(max(0.0, best)) * 111_195
}
