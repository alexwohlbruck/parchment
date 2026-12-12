package app.parchment.lib.guidance.sim

import app.parchment.lib.geo.projectLatLng
import app.parchment.types.Coordinates
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

// The web's dev/gpx-simulator/fix-model.ts: ground truth → what a phone reports. Correlated position error,
// wandering accuracy, dropouts, bad fixes, noisy speed and course.

/** The web's gpx-parser `GpxPoint`: [time] in epoch ms, [speed] m/s, [heading] degrees or null. */
data class GpxPoint(val lat: Double, val lng: Double, val time: Double, val altitude: Double? = null, val speed: Double, val heading: Double?) {
    val position get() = Coordinates(lat, lng)
}

data class FixModel(
    val intervalMs: Double,
    /** Steady-state position error, metres (1σ per axis). */
    val sigma: Double,
    /** Correlation time of the error, seconds. */
    val correlationSec: Double,
    val latencyMs: Double,
    val dropoutChance: Double,
    val spikeChance: Double,
)

val REALISTIC_FIX_MODEL = FixModel(intervalMs = 1000.0, sigma = 4.0, correlationSec = 8.0, latencyMs = 300.0, dropoutChance = 0.03, spikeChance = 0.02)

data class NoisyFix(val lat: Double, val lng: Double, val accuracy: Double, val speed: Double?, val heading: Double?)

/** Deterministic PRNG (mulberry32), bit-for-bit the web's, so a seeded run replays the same fixes. */
fun createRandom(seed: Int): () -> Double {
    var a = seed
    return {
        a += 0x6d2b79f5
        var t = a
        t = (t xor (t ushr 15)) * (t or 1)
        t = t xor (t + (t xor (t ushr 7)) * (t or 61))
        ((t xor (t ushr 14)).toLong() and 0xffffffffL) / 4294967296.0
    }
}

private fun gaussian(random: () -> Double): Double {
    val u = max(1e-12, random())
    return sqrt(-2 * ln(u)) * cos(2 * PI * random())
}

class FixNoise(private val model: FixModel, seed: Int = 1) {
    private var east = 0.0
    private var north = 0.0
    private val random = createRandom(seed)

    /** null when this fix is dropped. */
    fun next(truth: GpxPoint, dtSec: Double): NoisyFix? {
        val rho = exp(-dtSec / model.correlationSec)
        val drive = sqrt(1 - rho * rho) * model.sigma
        east = rho * east + drive * gaussian(random)
        north = rho * north + drive * gaussian(random)
        if (random() < model.dropoutChance) return null

        val spike = if (random() < model.spikeChance) 4 else 1
        val e = east + (spike - 1) * model.sigma * gaussian(random)
        val n = north + (spike - 1) * model.sigma * gaussian(random)
        val position = projectLatLng(truth.position, hypot(e, n), Math.toDegrees(atan2(e, n)), 1.0)

        val speed = max(0.0, truth.speed + 0.3 * gaussian(random))
        return NoisyFix(
            lat = position.lat,
            lng = position.lng,
            accuracy = max(3.0, model.sigma * spike * (1.2 + 0.3 * random())),
            speed = speed,
            heading = if (speed > 1 && truth.heading != null) (truth.heading + 4 * gaussian(random) + 360) % 360 else null,
        )
    }
}
