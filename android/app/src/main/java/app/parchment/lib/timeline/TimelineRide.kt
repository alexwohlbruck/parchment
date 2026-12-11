package app.parchment.lib.timeline

import app.parchment.types.LocationHistorySegment
import app.parchment.types.LocationHistoryTransitLine

/** A transit trip's lines, from the first leg's boarding stop to the last leg's alighting stop. */
data class TimelineRide(val lines: List<LocationHistoryTransitLine>, val from: String, val to: String) {
    val lineNames: String get() = lines.joinToString(", ") { it.name }

    companion object {
        fun of(segment: LocationHistorySegment): TimelineRide? {
            val legs = segment.transitLegs.takeIf { it.isNotEmpty() } ?: return null
            return TimelineRide(legs.map { it.line }, legs.first().from.name, legs.last().to.name)
        }
    }
}
