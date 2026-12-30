package app.parchment.lib.timeline

import app.parchment.types.LocationHistoryFlightEnd
import app.parchment.types.LocationHistorySegment

/** A flight's ends as its row names them: the airport code, or the city where there is no airport. */
data class TimelineFlight(val from: String, val to: String) {
    companion object {
        private fun label(end: LocationHistoryFlightEnd?) = end?.code?.takeIf { it.isNotEmpty() } ?: end?.name?.takeIf { it.isNotEmpty() }

        fun of(segment: LocationHistorySegment): TimelineFlight? {
            val from = label(segment.flight?.from) ?: return null
            val to = label(segment.flight?.to) ?: return null
            return TimelineFlight(from, to)
        }
    }
}
