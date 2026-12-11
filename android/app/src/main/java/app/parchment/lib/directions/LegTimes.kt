package app.parchment.lib.directions

import app.parchment.types.TripOption
import java.time.Instant

// The web's lib/directions/leg-times.ts.

/** When the trip reaches each intermediate stop, by waypoint index: the end of leg N is stop N + 1. */
fun legHandoffTimes(trip: TripOption?): Map<Int, Instant> {
    val handoffs = linkedMapOf<Int, Instant>()
    val segments = trip?.segments ?: return handoffs
    for (segment in segments) handoffs[segment.legIndex + 1] = segment.endTime
    segments.lastOrNull()?.let { handoffs.remove(it.legIndex + 1) }
    return handoffs
}
