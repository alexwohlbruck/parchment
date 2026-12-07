package app.parchment.lib.directions

import app.parchment.lib.search.getSearchResultName
import app.parchment.types.Coordinates
import app.parchment.types.CurrencyAmount
import app.parchment.types.Place
import app.parchment.types.PlannedWaypoint
import app.parchment.types.TimelineSegment
import app.parchment.types.TripOption
import app.parchment.types.TripsResponse
import app.parchment.types.Waypoint
import java.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

// The web's lib/directions/trip-response.ts and trips-response.ts: the planner's scored candidates as the trips the UI shows.
// Decoding is lenient: a field that's missing or the wrong type reads as absent, and every segment keeps its raw object.

private val lenient = Json { ignoreUnknownKeys = true }

private fun JsonObject.obj(key: String) = this[key] as? JsonObject

private fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun JsonObject.num(key: String) = (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull

private fun JsonObject.list(key: String) = (this[key] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()

private fun instant(value: String?, fallback: Instant): Instant = value?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: fallback

private fun coordinates(value: JsonElement?): List<Coordinates> = (value as? JsonArray).orEmpty().mapNotNull { point ->
    val o = point as? JsonObject ?: return@mapNotNull null
    Coordinates(o.num("lat") ?: return@mapNotNull null, o.num("lng") ?: return@mapNotNull null)
}

private fun mapSegment(seg: JsonObject, id: String, legIndex: Int, now: Instant): TimelineSegment {
    val mode = seg.str("mode") ?: "walking"
    val details = seg.obj("details")
    val td = details?.obj("transitDetails")
    val route = td?.obj("route")
    val start = instant(seg.str("startTime"), now)
    return TimelineSegment(
        id = id,
        legIndex = legIndex,
        mode = canonicalMode(mode),
        vehicleType = seg.obj("vehicle")?.str("type") ?: mode,
        startTime = start,
        endTime = instant(seg.str("endTime"), start),
        duration = seg.num("duration") ?: 0.0,
        distance = seg.num("distance") ?: 0.0,
        waitSeconds = seg.num("waitSeconds"),
        geometry = coordinates(seg["geometry"]),
        ownership = seg.str("ownership") ?: "personal",
        sharedMobilityDetails = details?.obj("sharedMobilityDetails"),
        lineName = td?.let { it.str("shortName")?.ifEmpty { null } ?: route?.str("shortName")?.ifEmpty { null } ?: route?.str("longName") },
        lineColor = td?.let { it.str("color")?.ifEmpty { null } ?: route?.str("color") },
        lineTextColor = td?.let { it.str("textColor")?.ifEmpty { null } ?: route?.str("textColor") },
        lineLongName = route?.str("longName"),
        headsign = td?.let { it.str("headsign")?.ifEmpty { null } ?: it.obj("trip")?.str("headsign") },
        directionLabel = td?.str("directionLabel"),
        routeType = route?.str("type"),
        transitDetails = td,
        end = seg.obj("end"),
        raw = seg,
    )
}

/** Multimodal segments flatten into their parts. */
private fun flattenSegments(segments: List<JsonObject>, now: Instant): List<TimelineSegment> = segments.flatMap { segment ->
    val index = segment.num("segmentIndex")?.toInt() ?: 0
    val leg = segment.num("legIndex")?.toInt() ?: 0
    val parts = segment.obj("details")?.list("multimodalSegments")
    if (!parts.isNullOrEmpty()) {
        parts.mapIndexed { i, part -> mapSegment(part, "segment-$index-$i", part.num("legIndex")?.toInt() ?: leg, now) }
    } else {
        listOf(mapSegment(segment, "segment-$index", leg, now))
    }
}

/** Gives each leg's last segment the place of the stop it ends at, which the planner only knows by coordinates. */
private fun withLegEndPlaces(segments: List<TimelineSegment>, places: List<Place?>): List<TimelineSegment> =
    segments.mapIndexed { i, seg ->
        val place = places.getOrNull(seg.legIndex + 1)
        val lastOfLeg = segments.getOrNull(i + 1)?.legIndex != seg.legIndex
        val hasPlace = seg.end?.get("place").let { it != null && it !is JsonNull }
        if (place == null || shareableWaypointId(place.id) == null || !lastOfLeg || hasPlace) seg
        else seg.copy(end = JsonObject(seg.end.orEmpty() + ("place" to lenient.encodeToJsonElement(Place.serializer(), place))))
    }

/** One scored candidate as the trip the UI shows; [places] holds each stop's place, by index. */
fun mapCandidate(candidate: JsonObject, idx: Int, places: List<Place?> = emptyList(), now: Instant = Instant.now()): TripOption {
    val trip = candidate.obj("trip") ?: JsonObject(emptyMap())
    val stats = trip.obj("tripStats")
    val segments = trip.list("segments")
    val first = segments.firstOrNull()
    val rank = (candidate["rank"] as? JsonPrimitive)?.intOrNull ?: (idx + 1)
    val start = instant(trip.str("earliestStartTime"), now)
    return TripOption(
        id = "${trip.str("requestId")?.ifEmpty { null } ?: "trip-${now.toEpochMilli()}"}-$idx",
        mode = canonicalMode(first?.str("mode") ?: "walking"),
        vehicleType = first?.obj("vehicle")?.str("type") ?: "walking",
        totalDuration = stats?.num("totalDuration") ?: 0.0,
        totalDistance = stats?.num("totalDistance") ?: 0.0,
        segments = withLegEndPlaces(flattenSegments(segments, now), places),
        startTime = start,
        endTime = instant(trip.str("latestEndTime"), start),
        isRecommended = rank == 1,
        rank = rank,
        cost = stats?.obj("totalCost")?.let { c -> c.num("value")?.takeIf { it != 0.0 }?.let { CurrencyAmount(it, c.str("currency") ?: "USD") } },
        co2Emissions = stats?.num("totalCo2"),
        departureProfile = trip["departureProfile"],
        vehicleInHand = trip["vehicleInHand"],
    )
}

/** The planner's answer for [waypoints], as the trips the panel lists. */
fun tripsResponse(data: JsonObject, waypoints: List<Waypoint>, now: Instant = Instant.now()): TripsResponse {
    val candidates = data.list("trips")
    val trips = candidates.mapIndexed { i, c -> mapCandidate(c, i, waypoints.map { it.place }, now) }
    val serverWaypoints = data.obj("request")?.list("waypoints").orEmpty()
    val firstTrip = candidates.firstOrNull()?.obj("trip")
    return TripsResponse(
        trips = trips,
        waypoints = waypoints.mapIndexedNotNull { i, wp ->
            val point = wp.point ?: return@mapIndexedNotNull null
            PlannedWaypoint(
                id = "wp-$i",
                coordinate = point,
                name = wp.place?.let(::getSearchResultName)?.ifEmpty { null } ?: serverWaypoints.getOrNull(i)?.str("label").orEmpty(),
                place = wp.place,
            )
        },
        earliestStart = instant(firstTrip?.str("earliestStartTime"), now),
        latestEnd = instant(firstTrip?.str("latestEndTime"), now.plusSeconds(3600)),
        metadata = data["metadata"],
    )
}

