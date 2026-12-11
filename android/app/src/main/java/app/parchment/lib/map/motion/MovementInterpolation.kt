package app.parchment.lib.map.motion

import app.parchment.lib.geo.EARTH_RADIUS_M
import app.parchment.lib.geo.bearingDeg
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.geo.projectLatLng
import app.parchment.types.Coordinates
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// The web's lib/map/motion/movement-interpolation.ts: a glide from where a marker is drawn to its newest sample, then
// dead reckoning along the sample's speed and heading for a short while.

data class Tangent(val dLat: Double, val dLng: Double)

data class MotionSample(val position: Coordinates, val speed: Double?, val heading: Double?, val timestampMs: Double)

/** Times in milliseconds on the caller's clock. */
data class MotionTrack(
    val from: Coordinates,
    val to: Coordinates,
    val segmentStart: Double,
    val segmentDuration: Double,
    val postSpeed: Double?,
    val postHeading: Double?,
    val toSampleTimestamp: Double,
    val hermiteT0: Tangent? = null,
    val hermiteT1: Tangent? = null,
)

object MovementInterpolation {
    const val STALENESS_CAP_SEC = 30.0
    const val MIN_DEAD_RECKONING_SPEED = 0.5
    private const val MIN_TWEEN_MS = 200.0
    private const val MAX_TWEEN_MS = 1000.0

    fun easeOut(u: Double): Double = when {
        u <= 0 -> 0.0
        u >= 1 -> 1.0
        else -> (1 - u).let { 1 - it * it * it }
    }

    private fun velocityVector(origin: Coordinates, speed: Double, heading: Double): Tangent {
        val rad = Math.toRadians(heading)
        return Tangent(
            Math.toDegrees(speed * cos(rad) / EARTH_RADIUS_M),
            Math.toDegrees(speed * sin(rad) / (EARTH_RADIUS_M * cos(Math.toRadians(origin.lat)))),
        )
    }

    fun hermite(p0: Coordinates, p1: Coordinates, t0: Tangent, t1: Tangent, u: Double): Coordinates {
        val uu = u.coerceIn(0.0, 1.0)
        val u2 = uu * uu
        val u3 = u2 * uu
        val h00 = 2 * u3 - 3 * u2 + 1
        val h10 = u3 - 2 * u2 + uu
        val h01 = -2 * u3 + 3 * u2
        val h11 = u3 - u2
        return Coordinates(h00 * p0.lat + h10 * t0.dLat + h01 * p1.lat + h11 * t1.dLat, h00 * p0.lng + h10 * t0.dLng + h01 * p1.lng + h11 * t1.dLng)
    }

    fun predict(track: MotionTrack, now: Double): Coordinates {
        val elapsed = now - track.segmentStart
        if (elapsed < track.segmentDuration) {
            val u = elapsed / track.segmentDuration
            if (track.hermiteT0 != null && track.hermiteT1 != null) return hermite(track.from, track.to, track.hermiteT0, track.hermiteT1, u)
            val t = easeOut(u)
            return Coordinates(track.from.lat + (track.to.lat - track.from.lat) * t, track.from.lng + (track.to.lng - track.from.lng) * t)
        }
        val sinceArrival = (elapsed - track.segmentDuration) / 1000
        if (sinceArrival > STALENESS_CAP_SEC) return track.to
        val speed = track.postSpeed
        val heading = track.postHeading
        if (speed != null && speed > MIN_DEAD_RECKONING_SPEED && heading != null) return projectLatLng(track.to, speed, heading, sinceArrival)
        return track.to
    }

    fun buildTrack(rendered: Coordinates?, previous: MotionTrack?, sample: MotionSample, now: Double): MotionTrack {
        if (rendered == null) {
            return MotionTrack(sample.position, sample.position, now, 0.0, sample.speed, sample.heading, sample.timestampMs)
        }
        var speed = sample.speed
        var heading = sample.heading
        if (previous != null && (speed == null || heading == null)) {
            val dt = (sample.timestampMs - previous.toSampleTimestamp) / 1000
            val distance = distanceMeters(previous.to, sample.position)
            if (dt >= 0.05 && distance >= 1) {
                if (speed == null) speed = distance / dt
                if (heading == null) heading = bearingDeg(previous.to, sample.position)
            }
        }
        val duration = min(max(distanceMeters(rendered, sample.position) / 5, MIN_TWEEN_MS), MAX_TWEEN_MS)
        val entrySpeed = previous?.postSpeed
        val entryHeading = previous?.postHeading
        var t0: Tangent? = null
        var t1: Tangent? = null
        if (entrySpeed != null && entryHeading != null && entrySpeed > MIN_DEAD_RECKONING_SPEED && speed != null && speed > MIN_DEAD_RECKONING_SPEED && heading != null) {
            val seconds = duration / 1000
            val a = velocityVector(rendered, entrySpeed, entryHeading)
            val b = velocityVector(sample.position, speed, heading)
            t0 = Tangent(a.dLat * seconds, a.dLng * seconds)
            t1 = Tangent(b.dLat * seconds, b.dLng * seconds)
        }
        return MotionTrack(rendered, sample.position, now, duration, speed, heading, sample.timestampMs, t0, t1)
    }
}

/** The web's marker-pace.ts: move a marker only once it has drifted half a pixel, and say how long to sleep before the next look. */
object MarkerPace {
    /** [nextMs] null: the marker has come to rest. */
    data class Step(val position: Coordinates, val move: Boolean, val nextMs: Double?)

    private const val STEP_PX = 0.5
    private const val LOOKAHEAD_MS = 400.0
    private const val MAX_SLEEP_MS = 500.0
    private const val STILL_MPS = 0.01
    private const val SETTLE_M = 0.05

    fun step(at: (Double) -> Coordinates, now: Double, drawn: Coordinates?, metersPerPixel: Double): Step {
        val ahead = at(now + LOOKAHEAD_MS)
        val position = at(now)
        val stepM = STEP_PX * max(metersPerPixel, 0.0)
        val offset = drawn?.let { distanceMeters(it, position) } ?: Double.POSITIVE_INFINITY
        val speed = distanceMeters(position, ahead) / LOOKAHEAD_MS * 1000
        if (speed < STILL_MPS) {
            val rest = drawn?.let { distanceMeters(it, ahead) } ?: Double.POSITIVE_INFINITY
            return Step(ahead, rest > SETTLE_M, null)
        }
        val move = offset >= stepM
        val remaining = if (move) stepM else stepM - offset
        return Step(position, move, min(remaining / speed * 1000, MAX_SLEEP_MS))
    }
}
