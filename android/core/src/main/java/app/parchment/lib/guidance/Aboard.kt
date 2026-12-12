package app.parchment.lib.guidance

// From the web's lib/guidance/aboard.ts.

/** No fix for this long: the traveller can't be seen, as underground. */
const val OUT_OF_SIGHT_MS = 30_000.0

/**
 * The ride the traveller is on: riding, still on the line past their stop, or gone with a vehicle that left while they
 * were out of sight. [puckSegment] is the segment the puck is in; [fixAgeMs] is null without a fix.
 */
fun aboardSegment(stage: TransitStage?, puckSegment: Int?, fixAgeMs: Double?): Int? = when (stage) {
    is TransitStage.Riding -> stage.segmentIndex
    is TransitStage.MissedStop -> stage.segmentIndex.takeIf { puckSegment == it }
    is TransitStage.MissedVehicle -> stage.segmentIndex.takeIf { fixAgeMs == null || fixAgeMs > OUT_OF_SIGHT_MS }
    else -> null
}

data class RideStart(val s: Double, val t: Double)

/** Where and when a ride's estimate starts: at the first stop on departure if the vehicle left unseen, else here and now. */
fun rideStart(stage: TransitStage, stops: List<RideStop>, puckS: Double, nowMs: Double): RideStart =
    if (stage is TransitStage.MissedVehicle) RideStart(stops[0].s, stage.departureMs) else RideStart(puckS, nowMs)
