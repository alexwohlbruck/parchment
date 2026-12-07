package app.parchment.lib.guidance

import kotlin.math.roundToInt

// From the web's lib/guidance/speed-display.ts. The setting itself, `SpeedDisplay`, lives with the other preferences.

enum class Speeding { Under, Over, FarOver }

/** Over the limit at all, then by more than a tenth of it. */
fun speeding(current: Double, limit: Double?): Speeding = when {
    limit == null || current <= limit -> Speeding.Under
    current > limit * 1.1 -> Speeding.FarOver
    else -> Speeding.Over
}

val SpeedDisplay.showsLimit get() = this == SpeedDisplay.Both || this == SpeedDisplay.Limit

val SpeedDisplay.showsSpeedometer get() = this == SpeedDisplay.Both || this == SpeedDisplay.Speedometer

/** Metres per second in the traveller's units, as a dashboard shows it. */
fun displaySpeed(metersPerSecond: Double, metric: Boolean): Int = (metersPerSecond * if (metric) 3.6 else 2.236936).roundToInt()
