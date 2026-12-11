package app.parchment.lib.directions

import app.parchment.router.DirectionsQuery
import app.parchment.router.Route
import app.parchment.types.SavedTripBody
import java.time.Instant
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

// The web's lib/directions/saved-trip.ts, plus reading a saved trip's body leniently.

/** Query keys that address one stored copy of a trip rather than describe it. */
private val COPY_KEYS = setOf("pt", "st")

/** The planning inputs from a trip URL's query, without any stored copy's address. A list stays a list. */
fun tripRequestQuery(query: JsonObject): JsonObject = JsonObject(
    query.filter { (key, value) -> key !in COPY_KEYS && value !is JsonNull }.mapValues { (_, value) ->
        if (value is JsonArray) JsonArray(value.filter { it is JsonPrimitive && it !is JsonNull }) else value
    },
)

/** The same way to go, between the same places, leaving at the same time. */
fun savedTripKey(request: JsonObject, segments: List<SignatureSegment>?, startTime: String): String {
    val waypoints = request.strings("wp").joinToString("|")
    return listOf(waypoints, tripSignature(segments), Instant.parse(startTime).toEpochMilli()).joinToString("#")
}

data class TripEndpoints(val from: String?, val to: String?)

/** First and last waypoint labels, for naming a trip. */
fun tripEndpoints(request: JsonObject): TripEndpoints {
    val waypoints = parseDirectionsQuery(requestDirectionsQuery(request))?.waypoints.orEmpty()
    return TripEndpoints(waypoints.firstOrNull()?.label, waypoints.lastOrNull()?.label)
}

/** The request as the router's directions query. */
fun requestDirectionsQuery(request: JsonObject) = DirectionsQuery(
    wp = request.strings("wp"),
    wpid = request.strings("wpid"),
    mode = request.strings("mode").firstOrNull(),
    sort = request.strings("sort").firstOrNull(),
    depart = request.strings("depart").firstOrNull(),
)

/** The trip page for a saved trip: its trip id, the planning query, and `st` naming this stored copy. */
fun savedTripRoute(body: SavedTripBody, savedTripId: String) =
    Route.Trip(body.tripId, requestDirectionsQuery(body.request), sig = body.request.strings("sig").firstOrNull(), st = savedTripId)

/** `{ request, trip }`, needing only the trip's id and times; null when those aren't there. */
fun parseSavedTripBody(json: JsonElement): SavedTripBody? {
    val body = json as? JsonObject ?: return null
    val request = body["request"] as? JsonObject ?: JsonObject(emptyMap())
    val trip = body["trip"] as? JsonObject ?: return null
    val id = trip.text("id") ?: return null
    val start = trip.text("startTime") ?: return null
    val end = trip.text("endTime") ?: return null
    return SavedTripBody(request, trip, id, start, end)
}

/** The body as it's sealed: `{ request, trip }`. */
fun savedTripBodyJson(body: SavedTripBody) = buildJsonObject {
    put("request", body.request)
    put("trip", body.trip)
}

/** One query value or a list of them, as strings. */
private fun JsonObject.strings(key: String): List<String> = when (val value = this[key]) {
    is JsonArray -> value.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p !is JsonNull }?.content }
    is JsonPrimitive -> if (value is JsonNull) emptyList() else listOf(value.content)
    else -> emptyList()
}

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

/** The trip's share and save title: "From to To", else "To To", else Untitled (`tripName`). */
fun tripTitle(request: JsonObject, t: app.parchment.lib.i18n.Translate): String {
    val (from, to) = tripEndpoints(request)
    return when {
        !from.isNullOrEmpty() && !to.isNullOrEmpty() -> t("library.trips.fromTo", mapOf("from" to from, "to" to to))
        !to.isNullOrEmpty() -> t("library.trips.to", mapOf("place" to to))
        else -> t("library.entities.trips.untitled")
    }
}

/** A stored trip's [savedTripKey], or null when its trip can't be read. */
fun savedTripKey(body: SavedTripBody): String? =
    tripOptionFromJson(body.trip)?.let { savedTripKey(body.request, it.signatureSegments(), body.startTime) }
