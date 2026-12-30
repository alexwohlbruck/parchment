package app.parchment.lib.guidance

import app.parchment.types.Coordinates
import java.net.URLEncoder
import java.time.Instant
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

// The query and answer of the web's services/guidance/vehicle-candidates.service.ts.

private fun iso(ms: Double) = Instant.ofEpochMilli(ms.toLong()).toString()

private fun encode(value: String) = URLEncoder.encode(value, Charsets.UTF_8.name())

/** `GET /transit/boarding-candidates`' query for [ride], or null when the ride can't be looked up. */
fun candidateQuery(ride: TransitSegmentInput, directionId: String?, earliestMs: Double? = null, latestMs: Double? = null): String? {
    val stopId = ride.departureStop?.id?.ifEmpty { null } ?: return null
    val stops = (ride.intermediateStops + listOfNotNull(ride.arrivalStop)).mapNotNull { it.id?.ifEmpty { null } }
    val departure = ride.startMs ?: return null
    val arrival = ride.endMs ?: return null
    if (stops.isEmpty()) return null
    val routes = (listOfNotNull(ride.lineName) + ride.routeOptions).filter { it.isNotEmpty() }.distinct()
    return listOfNotNull(
        "stopId" to stopId,
        "stops" to stops.joinToString(","),
        "departure" to iso(departure),
        "arrival" to iso(arrival),
        "routes" to routes.joinToString(","),
        directionId?.let { "directionId" to it },
        earliestMs?.let { "earliest" to iso(it) },
        latestMs?.let { "latest" to iso(it) },
    ).joinToString("&") { (k, v) -> "$k=${encode(v)}" }
}

private fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun JsonObject.ms(key: String) = str(key)?.let { runCatching { Instant.parse(it).toEpochMilli().toDouble() }.getOrNull() }

private fun JsonObject.list(key: String) = (this[key] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()

private fun stopStatus(wire: String?): VehicleStopStatus? = when (wire) {
    "STOPPED_AT" -> VehicleStopStatus.StoppedAt
    "INCOMING_AT" -> VehicleStopStatus.IncomingAt
    "IN_TRANSIT_TO" -> VehicleStopStatus.InTransitTo
    else -> null
}

/** The server's `BoardingCandidates` as the runs vehicle-switch weighs; a run without a time is skipped. */
fun candidateSet(json: JsonObject): CandidateSet = CandidateSet(
    known = (json["stops"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content },
    candidates = json.list("candidates").mapNotNull { c ->
        val route = c["route"] as? JsonObject
        val position = c["position"] as? JsonObject
        val lat = (position?.get("lat") as? JsonPrimitive)?.doubleOrNull
        val lng = (position?.get("lng") as? JsonPrimitive)?.doubleOrNull
        val seenAt = position?.ms("at")
        VehicleCandidate(
            tripId = c.str("tripId") ?: return@mapNotNull null,
            line = route?.str("shortName")?.ifEmpty { null } ?: route?.str("longName").orEmpty(),
            color = route?.str("color"),
            textColor = route?.str("textColor"),
            routeType = (route?.get("type") as? JsonPrimitive)?.content,
            headsign = c.str("headsign"),
            departureMs = c.ms("departureTime") ?: return@mapNotNull null,
            scheduledMs = c.ms("scheduledDepartureTime"),
            realTime = (c["realTime"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull(),
            calls = c.list("calls").mapNotNull { call -> VehicleCall(call.str("stopId") ?: return@mapNotNull null, call.ms("time") ?: return@mapNotNull null) },
            position = if (lat != null && lng != null && seenAt != null) {
                VehicleFix(Coordinates(lat, lng), seenAt, position.str("stopId"), stopStatus(position.str("status")), (position["estimated"] as? JsonPrimitive)?.booleanOrNull == true)
            } else {
                null
            },
        )
    },
)
