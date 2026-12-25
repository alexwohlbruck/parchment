package app.parchment.lib.car

import app.parchment.lib.directions.canonicalMode
import app.parchment.lib.guidance.legDestination
import app.parchment.types.TimelineSegment
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Android Auto and CarPlay guide drives alone: every part of the trip by car. */
fun isCarTrip(segments: List<TimelineSegment>): Boolean =
    segments.isNotEmpty() && segments.all { canonicalMode(it.mode) == "driving" }

/** Whether the car guides the phone's session: a drive, or free roam by car. */
fun carGuides(segments: List<TimelineSegment>, roamMode: String?): Boolean =
    if (roamMode != null) canonicalMode(roamMode) == "driving" else isCarTrip(segments)

/** Where the phone's trip came from: guidance under way, or a plan on show (route options or a step preview). */
enum class PhoneTripSource { Guidance, Plan }

data class PhoneTrip(val source: PhoneTripSource, val segments: List<TimelineSegment>)

/** The phone's trip the car should know about: guidance first, then a preview, then the trip Directions shows. */
fun phoneTrip(guiding: List<TimelineSegment>?, previewing: List<TimelineSegment>?, planned: List<TimelineSegment>?): PhoneTrip? =
    guiding?.takeIf { it.isNotEmpty() }?.let { PhoneTrip(PhoneTripSource.Guidance, it) }
        ?: (previewing ?: planned)?.takeIf { it.isNotEmpty() }?.let { PhoneTrip(PhoneTripSource.Plan, it) }

/** Driving directions to offer in place of the phone's trip; [key] names it, so a dismissal sticks. */
data class CarReplanOffer(val key: String, val place: CarPlace)

/** The offer for a phone trip that isn't a drive, unless it was dismissed; [unnamed] titles a destination with no name. */
fun carReplanOffer(trip: PhoneTrip?, dismissed: Set<String>, unnamed: String): CarReplanOffer? {
    if (trip == null || isCarTrip(trip.segments)) return null
    val point = trip.segments.lastOrNull { it.geometry.isNotEmpty() }?.geometry?.last() ?: return null
    val key = "${trip.source.name}:${"%.4f".format(java.util.Locale.ROOT, point.lat)},${"%.4f".format(java.util.Locale.ROOT, point.lng)}"
    if (key in dismissed) return null
    val title = legDestination(trip.segments) ?: unnamed
    return CarReplanOffer(key, CarPlace(id = key, title = title, subtitle = null, coordinates = point))
}

/** The phone's routing preferences for a drive the car guides: straight to the door, never parking and walking. */
fun carRouting(routing: JsonObject): JsonObject =
    JsonObject(routing + CAR_ROUTING)

private val CAR_ROUTING: Map<String, JsonElement> =
    mapOf("useKnownParkingLocations" to JsonPrimitive(false), "useKnownVehicleLocations" to JsonPrimitive(false))
