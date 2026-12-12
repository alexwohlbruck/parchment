package app.parchment.lib.widgets

import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.transit.splitFeedId
import app.parchment.types.Coordinates
import app.parchment.types.TimelineSegment
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** What guidance has been used for, for widgets: the mode last taken to each destination (Leave by) and the lines ridden lately (Line status). */
@Serializable
data class TripMemory(
    /** Newest first. */
    val destinations: List<RememberedDestination> = emptyList(),
    /** Newest first. */
    val rides: List<Ride> = emptyList(),
) {
    @Serializable
    data class RememberedDestination(val lat: Double, val lng: Double, val mode: String, val atMs: Long)

    @Serializable
    data class Ride(val line: WatchedLine, val atMs: Long)

    /** Notes a trip guidance started: where to, in which mode, on which lines. */
    fun record(destination: Coordinates, mode: String, lines: List<WatchedLine>, nowMs: Long): TripMemory {
        val keys = lines.map { it.key }.toSet()
        return TripMemory(
            destinations = (listOf(RememberedDestination(destination.lat, destination.lng, mode, nowMs)) +
                destinations.filterNot { distanceMeters(Coordinates(it.lat, it.lng), destination) < SAME_PLACE_M }).take(DESTINATIONS_KEPT),
            rides = lines.map { Ride(it, nowMs) } + rides.filter { it.line.key !in keys && nowMs - it.atMs < RIDES_KEPT_MS },
        )
    }

    /** The mode last taken to [destination], else null. */
    fun modeTo(destination: Coordinates): String? =
        destinations.firstOrNull { distanceMeters(Coordinates(it.lat, it.lng), destination) < SAME_PLACE_M }?.mode

    /** The lines ridden in the last two weeks, newest first. */
    fun recentLines(nowMs: Long): List<WatchedLine> = rides.filter { nowMs - it.atMs < RIDES_KEPT_MS }.map { it.line }

    companion object {
        /** A destination this close to one gone to before is the same place. */
        const val SAME_PLACE_M = 200.0
        const val RIDES_KEPT_MS = 14 * 86_400_000L
        private const val DESTINATIONS_KEPT = 50
    }
}

/** The line a transit segment rides, in the colours the trip card draws it. */
fun watchedLine(segment: TimelineSegment): WatchedLine? {
    val id = ((segment.transitDetails?.get("route") as? JsonObject)?.get("id") as? JsonPrimitive)?.content ?: return null
    val (feed, route) = splitFeedId(id)
    return WatchedLine(feed.ifEmpty { null }, route, segment.lineLongName.orEmpty(), WidgetBullet(segment.lineName.orEmpty(), segment.lineColor, segment.lineTextColor, segment.lineShape))
}
