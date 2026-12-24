package app.parchment.lib.guidance.sim

import app.parchment.lib.guidance.MotionSample
import app.parchment.lib.guidance.RideFix
import app.parchment.lib.guidance.RideObservation
import app.parchment.lib.guidance.RideStart
import app.parchment.lib.guidance.RideStop
import app.parchment.lib.guidance.RideTick
import app.parchment.lib.guidance.RideTrace
import app.parchment.lib.guidance.RideTraceRecorder
import app.parchment.lib.guidance.RideVehicleStop
import app.parchment.lib.guidance.Vec3
import app.parchment.lib.guidance.decodeRideTrace
import java.util.Random

private const val MOTION_HZ = 25.0
private const val TRAIN_SPEED = 10.0

/** When a train actually reaches a stop and leaves it; leaving on arrival runs straight through. */
data class Visit(val arrive: Double, val depart: Double)

/** The train standing between stations, as at a signal. */
data class Hold(val from: Double, val to: Double)

data class TrainAt(val s: Double, val still: Boolean)

/** A ride as it really went: where the train was at each moment, and whether it stood still. */
class SyntheticRide(val stops: List<RideStop>, private val visits: List<Visit>, private val holds: List<Hold> = emptyList()) {
    fun at(t: Double): TrainAt {
        if (t <= visits[0].depart) return TrainAt(stops[0].s, true)
        for (k in 0 until visits.size - 1) {
            if (t <= visits[k].depart) return TrainAt(stops[k].s, visits[k].depart > visits[k].arrive)
            val next = visits[k + 1]
            if (t >= next.arrive) continue
            val inRun = holds.filter { it.from >= visits[k].depart && it.to <= next.arrive }
            if (inRun.any { t >= it.from && t < it.to }) return TrainAt(sAt(k, inRun, t), true)
            return TrainAt(sAt(k, inRun, t), false)
        }
        return TrainAt(stops.last().s, true)
    }

    private fun sAt(k: Int, holds: List<Hold>, t: Double): Double {
        val held = holds.sumOf { (minOf(t, it.to) - it.from).coerceAtLeast(0.0) }
        val moving = visits[k + 1].arrive - visits[k].depart - holds.sumOf { it.to - it.from }
        val f = (t - visits[k].depart - held) / moving
        return stops[k].s + f * (stops[k + 1].s - stops[k].s)
    }

    /**
     * A trace as the app would record this ride from [from] to [to]: motion at 25 Hz unless [motion] is off, and a tick
     * each second with whatever fix, feed report and predicted calls the lambdas give. It goes through the recorder and
     * back, so a test replays exactly what a device file would hold.
     */
    fun trace(
        from: Double,
        to: Double,
        realtime: Boolean = false,
        motion: Boolean = true,
        fix: (Double, TrainAt) -> RideFix? = { _, _ -> null },
        report: (Double) -> RideVehicleStop? = { null },
        calls: (Double) -> Map<String, Double>? = { null },
        known: Set<String> = emptySet(),
    ): RideTrace {
        val lines = mutableListOf<String>()
        val recorder = RideTraceRecorder(lines::add)
        recorder.begin(stops, RideStart(at(from).s, from), realtime)
        val random = Random(7)
        var sampleT = from
        var t = from
        while (t <= to) {
            while (motion && sampleT <= t) {
                val speed = if (at(sampleT).still) 0.0 else TRAIN_SPEED
                recorder.motion(MotionSample(sampleT / 1000, syntheticAcceleration(sampleT / 1000, speed, random::nextDouble), Vec3(0.0, 0.0, 0.0)))
                sampleT += 1000 / MOTION_HZ
            }
            val truth = at(t)
            val predicted = calls(t)
            recorder.tick(RideTick(RideObservation(t, fix(t, truth), null, null, report(t)), predicted, if (predicted != null) known else emptySet()))
            t += 1000
        }
        return decodeRideTrace(lines.asSequence())!!
    }
}
