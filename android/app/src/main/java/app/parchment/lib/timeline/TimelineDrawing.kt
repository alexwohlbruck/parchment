package app.parchment.lib.timeline

import app.parchment.types.Coordinates
import app.parchment.types.LocationHistoryEntry

/** The open Timeline's range as the map draws it, built once per answer. */
data class TimelineDrawing(val paths: List<Path>, val stops: List<Coordinates>, val rides: List<Ride> = emptyList()) {
    data class Path(val mode: String, val points: List<Coordinates>)

    /** One transit leg, in its line's GTFS hex colour when it has one. */
    data class Ride(val color: String?, val points: List<Coordinates>)

    val isEmpty: Boolean get() = paths.isEmpty() && stops.isEmpty()

    /** Every stop and path point, for the camera. */
    val points: List<Coordinates> get() = stops + paths.flatMap { it.points }

    companion object {
        fun of(entries: List<LocationHistoryEntry>): TimelineDrawing {
            val segments = entries.mapNotNull { (it as? LocationHistoryEntry.Segment)?.segment }
            return TimelineDrawing(
                paths = segments.filter { it.geometry.size >= 2 }.map { Path(it.mode, it.geometry) },
                stops = entries.mapNotNull { (it as? LocationHistoryEntry.Stop)?.stop?.coordinate },
                rides = segments.flatMap { it.transitLegs }.filter { it.geometry.size >= 2 }.map { Ride(it.line.color, it.geometry) },
            )
        }
    }
}
