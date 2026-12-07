package app.parchment.lib.transit

import app.parchment.lib.geo.bearingDeg
import app.parchment.lib.geo.distanceMeters
import app.parchment.types.Coordinates
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

// The web's lib/transit/vehicle-motion.ts: how far, and how fast, a live vehicle may coast between GPS fixes.

data class VehicleFix(val lngLat: Coordinates, val timestampMs: Long)

/** A fix reduced to metres travelled along the vehicle's path. */
data class PathFix(val dist: Double, val timestampMs: Long)

enum class FixCorrection { Glide, Hold, Jump }

const val FIX_HISTORY = 3
const val HIGH_CONFIDENCE = 0.8
const val LOW_CONFIDENCE = 0.3
const val MAX_HOLD_M = 200.0

/** Slowest step over fastest step at which two steps count as the same speed. */
private const val SPEED_AGREEMENT = 0.6
private const val MEASURED_ALPHA = 0.3
private const val UNREPORTED_ALPHA = 0.6
private const val ARRIVAL_ALPHA = 0.6

fun pushFix(history: List<VehicleFix>, fix: VehicleFix): List<VehicleFix> = (history + fix).takeLast(FIX_HISTORY)

/** Free-space fixes measured along the line from the first fix to the last. */
fun alongTrack(fixes: List<VehicleFix>): List<PathFix> {
    if (fixes.size < 2) return fixes.map { PathFix(0.0, it.timestampMs) }
    val origin = fixes.first().lngLat
    val heading = bearingDeg(origin, fixes.last().lngLat)
    return fixes.map { PathFix(signedProgress(origin, it.lngLat, heading), it.timestampMs) }
}

/** Metres from [from] to [to], projected onto [headingDeg]; negative is behind. */
fun signedProgress(from: Coordinates, to: Coordinates, headingDeg: Double): Double {
    val d = distanceMeters(from, to)
    if (d == 0.0) return 0.0
    return d * cos(Math.toRadians(bearingDeg(from, to) - headingDeg))
}

/** Multiplier on dead-reckoning speed: none until a second fix, full trust only when the last three agree. */
fun fixConfidence(fixes: List<PathFix>): Double {
    val recent = fixes.takeLast(FIX_HISTORY)
    if (recent.size < 2) return 0.0
    val speeds = mutableListOf<Double>()
    for (i in 1 until recent.size) {
        val dt = (recent[i].timestampMs - recent[i - 1].timestampMs) / 1000.0
        if (dt <= 0) return LOW_CONFIDENCE
        speeds += (recent[i].dist - recent[i - 1].dist) / dt
    }
    if (speeds.size < FIX_HISTORY - 1) return LOW_CONFIDENCE
    val slowest = speeds.minOf { it }
    if (slowest <= 0) return LOW_CONFIDENCE
    return if (slowest / speeds.maxOf { it } >= SPEED_AGREEMENT) HIGH_CONFIDENCE else LOW_CONFIDENCE
}

/** Speed between the last two fixes, or null when they are too close in time. */
fun measuredSpeed(fixes: List<PathFix>): Double? {
    if (fixes.size < 2) return null
    val a = fixes[fixes.size - 2]
    val b = fixes.last()
    val dt = (b.timestampMs - a.timestampMs) / 1000.0
    if (dt <= 1) return null
    return max(0.0, (b.dist - a.dist) / dt)
}

/** Speed that reaches the next stop at its predicted arrival, timed from the fix. */
fun arrivalSpeed(distToStopM: Double, fixMs: Long, arrivalMs: Long): Double? {
    val seconds = (arrivalMs - fixMs) / 1000.0
    if (seconds <= 2 || distToStopM <= 0) return null
    return distToStopM / seconds
}

/** Smoothed speed for the next coast: a TripUpdate arrival beats GPS deltas. */
fun nextSpeed(previous: Double, arrival: Double?, measured: Double?, feedReportsSpeed: Boolean, maxSpeed: Double): Double {
    val speed = when {
        arrival != null -> ARRIVAL_ALPHA * arrival + (1 - ARRIVAL_ALPHA) * previous
        measured != null -> {
            val alpha = if (feedReportsSpeed) MEASURED_ALPHA else UNREPORTED_ALPHA
            alpha * measured + (1 - alpha) * previous
        }
        else -> previous
    }
    return min(speed, maxSpeed)
}

/** A fix behind the rendered vehicle is waited out rather than reversed toward, unless too far behind to wait for. */
fun correctionFor(progressM: Double): FixCorrection = when {
    progressM >= 0 -> FixCorrection.Glide
    -progressM <= MAX_HOLD_M -> FixCorrection.Hold
    else -> FixCorrection.Jump
}
