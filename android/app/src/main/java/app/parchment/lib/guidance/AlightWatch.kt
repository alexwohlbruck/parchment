package app.parchment.lib.guidance

import kotlin.math.abs

// From the web's lib/guidance/alight-watch.ts. Notices a rider has left the vehicle at the alighting stop, so guidance
// can move on to what comes next without being told.

data class AlightSignals(
    val nowMs: Double,
    /** Riding, at the alighting stop as GPS sees it or as a dwell or fix confirmed. */
    val alighting: Boolean = false,
    /** A precise fix off the line beside the alighting stop, at walking pace. */
    val offLine: Boolean = false,
    /** The pedometer counts a steady walk. */
    val walking: Boolean = false,
)

/** Off the line beside the stop this long: out of the vehicle. */
const val OFF_LINE_MS = 5_000.0

/** Walking at the stop this long: off and heading out. */
const val WALKING_MS = 8_000.0

/** At the stop this long, as a dwell or GPS confirms: the rider is off. */
const val AT_STOP_MS = 90_000.0

private const val OFF_LINE_METERS = 40.0

/** How far along the line from the alighting stop a fix still counts as beside it. */
private const val BESIDE_STOP_METERS = 300.0
private const val WALKING_SPEED = 3.0
private const val RECENT_MS = 10_000.0

/** Whether [fix] puts the rider off the line beside the alighting stop at [alightS]. */
fun offLineNear(fix: RideFix?, speed: Double?, alightS: Double, nowMs: Double): Boolean {
    if (fix == null || nowMs - fix.t > RECENT_MS || fix.accuracy > PRECISE_ACCURACY) return false
    if ((speed ?: 0.0) > WALKING_SPEED) return false
    return fix.offset > fix.accuracy + OFF_LINE_METERS && abs(alightS - fix.s) <= BESIDE_STOP_METERS
}

class AlightWatch {
    private enum class Signal { Alighting, OffLine, Walking }

    private val since = mutableMapOf<Signal, Double>()

    /** True once the rider is judged off the vehicle. */
    fun update(signals: AlightSignals): Boolean {
        fun held(key: Signal, on: Boolean): Double {
            if (!on) {
                since.remove(key)
                return 0.0
            }
            return signals.nowMs - since.getOrPut(key) { signals.nowMs }
        }
        val offLine = held(Signal.OffLine, signals.offLine)
        val alighting = held(Signal.Alighting, signals.alighting)
        val walking = held(Signal.Walking, signals.alighting && signals.walking)
        return offLine >= OFF_LINE_MS || walking >= WALKING_MS || alighting >= AT_STOP_MS
    }

    fun reset() = since.clear()
}
