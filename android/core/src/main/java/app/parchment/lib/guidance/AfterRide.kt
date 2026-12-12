package app.parchment.lib.guidance

import app.parchment.lib.transit.GuidanceSegment
import app.parchment.lib.transit.StationTransfer
import app.parchment.lib.transit.stationTransfer

// From the web's lib/guidance/after-ride.ts. What a rider does once off a ride: change to another line, walk out to
// the destination, or carry on some other way.

data class AfterRideSegment(
    val guided: GuidanceSegment,
    val duration: Double? = null,
    val lineColor: String? = null,
    val lineTextColor: String? = null,
    val arrivalStop: String? = null,
    val endLabel: String? = null,
) {
    val mode: String get() = guided.mode
}

data class NextLine(val name: String, val color: String? = null, val textColor: String? = null, val toward: String? = null)

sealed interface AfterRide {
    data class Transfer(val line: NextLine, val transfer: StationTransfer?, val walkSec: Double?) : AfterRide

    data class Walk(val seconds: Double, val to: String? = null, val exit: String? = null) : AfterRide

    data class Travel(val mode: String, val seconds: Double, val to: String? = null) : AfterRide

    data class Arrive(val to: String? = null) : AfterRide
}

private fun lineOf(ride: AfterRideSegment) = NextLine(
    name = ride.guided.lineName.orEmpty(),
    color = ride.lineColor,
    textColor = ride.lineTextColor,
    toward = ride.guided.directionLabel?.ifEmpty { null } ?: ride.guided.headsign?.ifEmpty { null },
)

/** What follows getting off the ride at [index]. */
fun afterRide(segments: List<AfterRideSegment>, index: Int): AfterRide? {
    val ride = segments.getOrNull(index)
    if (ride?.mode != "transit") return null
    val next = segments.getOrNull(index + 1) ?: return AfterRide.Arrive(ride.endLabel ?: ride.arrivalStop)
    val guided = segments.map { it.guided }
    if (next.mode == "transit") return AfterRide.Transfer(lineOf(next), stationTransfer(guided, index + 1), null)
    val then = segments.getOrNull(index + 2)
    val seconds = next.duration ?: 0.0
    if (next.mode == "walking" && then?.mode == "transit") {
        val transfer = stationTransfer(guided, index + 1)
        return AfterRide.Transfer(lineOf(then), transfer, if (transfer != null) null else seconds)
    }
    if (next.mode == "walking") return AfterRide.Walk(seconds, next.endLabel, ride.guided.exitLabel)
    return AfterRide.Travel(next.mode, seconds, next.endLabel)
}
