package app.parchment.lib.directions

import app.parchment.types.Coordinates
import app.parchment.types.Place
import java.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

// The web's lib/directions/trip-stops.ts: the stops a plan makes on the traveller's behalf, such as the rack it parks the
// bike at or the lot it leaves the car in, read by both the timeline and the map.

data class TripPlaceStop(
    val id: String,
    /** Index of the segment this stop ends. */
    val segmentIndex: Int,
    val place: JsonObject,
    val label: String,
    val point: Coordinates,
    /** When the trip reaches the stop. */
    val time: Instant?,
)

/** A segment's end and when it gets there. */
data class StopSegment(val end: SegmentEnd?, val endTime: Instant?)

private fun JsonObject.text(key: String) = (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content?.ifEmpty { null }

/** The final segment's end is the destination, a waypoint of its own: only the boundaries between segments are stops. */
fun tripPlaceStops(segments: List<StopSegment>?, fallbackLabel: String): List<TripPlaceStop> =
    segments.orEmpty().dropLast(1).mapIndexedNotNull { index, segment ->
        val end = segment.end ?: return@mapIndexedNotNull null
        val place = end.place ?: return@mapIndexedNotNull null
        val point = end.location ?: return@mapIndexedNotNull null
        val placeId = place.text("id")
        val name = (place["name"] as? JsonObject)?.text("value")
        TripPlaceStop(placeId?.let { "$index-$it" } ?: index.toString(), index, place, end.label ?: name ?: fallbackLabel, point, segment.endTime)
    }

private val lenient = Json { ignoreUnknownKeys = true; coerceInputValues = true }

/** The stop's place as the app's record, or null when it doesn't read as one. */
fun TripPlaceStop.placeRecord(): Place? = runCatching { lenient.decodeFromJsonElement(Place.serializer(), place) }.getOrNull()
