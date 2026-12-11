package app.parchment.lib.timeline

import app.parchment.types.Coordinates
import app.parchment.types.LocationHistoryEntry

/** The open Timeline's range as the map draws it, built once per answer. */
data class TimelineDrawing(val paths: List<Path>, val stops: List<Coordinates>) {
    data class Path(val mode: String, val points: List<Coordinates>)

    val isEmpty: Boolean get() = paths.isEmpty() && stops.isEmpty()

    /** Every stop and path point, for the camera. */
    val points: List<Coordinates> get() = stops + paths.flatMap { it.points }

    companion object {
        fun of(entries: List<LocationHistoryEntry>) = TimelineDrawing(
            paths = entries.mapNotNull { (it as? LocationHistoryEntry.Segment)?.segment?.takeIf { s -> s.geometry.size >= 2 }?.let { s -> Path(s.mode, s.geometry) } },
            stops = entries.mapNotNull { (it as? LocationHistoryEntry.Stop)?.stop?.coordinate },
        )
    }
}
