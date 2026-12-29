package app.parchment.lib.car

import app.parchment.lib.guidance.DistanceUnit
import app.parchment.lib.guidance.bannerDistance
import kotlin.math.roundToInt

// Trip and maneuver estimates for the car's templates (14h-b): distances rounded as the phone banner rounds them, the
// time colour from how late the trip runs, and when an update is worth sending.

enum class CarTimeColor { OnTime, Late, VeryLate }

const val CAR_LATE_SECONDS = 5 * 60.0
const val CAR_VERY_LATE_SECONDS = 15 * 60.0

/** How late the arrival runs against the plan. */
fun carTimeColor(remainingSeconds: Double, plannedArrivalMs: Long?, nowMs: Long): CarTimeColor {
    plannedArrivalMs ?: return CarTimeColor.OnTime
    val delay = (nowMs + remainingSeconds * 1000 - plannedArrivalMs) / 1000
    return when {
        delay >= CAR_VERY_LATE_SECONDS -> CarTimeColor.VeryLate
        delay >= CAR_LATE_SECONDS -> CarTimeColor.Late
        else -> CarTimeColor.OnTime
    }
}

/** A distance as the banner shows it, as `Distance.create` takes it: the value and a `Distance.UNIT_*`. */
data class CarDistance(val value: Double, val unit: DistanceUnit)

fun carDistance(meters: Double, metric: Boolean): CarDistance {
    val shown = bannerDistance(meters, metric)
    return CarDistance(shown.value.toDoubleOrNull() ?: 0.0, shown.unit)
}

/** What the template shows of an estimate: a new one is sent only when this changes, not every second. */
data class CarShownEstimate(val minutes: Int, val distance: String, val color: CarTimeColor = CarTimeColor.OnTime)

fun carShownEstimate(remainingSeconds: Double, remainingMeters: Double, metric: Boolean, color: CarTimeColor = CarTimeColor.OnTime): CarShownEstimate {
    val distance = bannerDistance(remainingMeters, metric)
    return CarShownEstimate((remainingSeconds / 60).roundToInt(), "${distance.value} ${distance.unit.id}", color)
}

/** A signal-loss or recovery message must reach the cluster even while the rounded ETA stays unchanged. */
internal data class CarTripKey(val step: Int?, val lanes: Boolean, val estimate: CarShownEstimate, val rerouting: Boolean, val currentRoad: String)

/** Below this speed the time to the next maneuver comes from the trip's own pace instead. */
private const val MOVING_MPS = 1.0

/**
 * Seconds to the next maneuver for the cluster: at the current speed while moving, else the trip's remaining time
 * spread evenly over its remaining distance.
 */
fun carStepSeconds(metersToManeuver: Double, speedMps: Double, remainingMeters: Double, remainingSeconds: Double): Double = when {
    speedMps > MOVING_MPS -> metersToManeuver / speedMps
    remainingMeters > 0 -> remainingSeconds * (metersToManeuver / remainingMeters).coerceAtMost(1.0)
    else -> 0.0
}
