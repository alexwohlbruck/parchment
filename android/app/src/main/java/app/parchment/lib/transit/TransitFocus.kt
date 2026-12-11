package app.parchment.lib.transit

import app.parchment.types.TimelineSegment
import app.parchment.types.TransitVehiclePosition
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

// The web's lib/transit/transit-focus.ts: what the map keeps lit while a transit itinerary is open, the lines each
// leg rides and the vehicles the rider is actually catching.

data class FocusedStop(val stopId: String, val name: String, val lat: Double, val lng: Double)

/** One transit leg, in the terms the vehicle feed is keyed by: ids are feed-local. */
data class FocusedLeg(
    val segmentIndex: Int,
    val feedId: String,
    /** The leg's line plus its interchangeable alternates (the 4 and the 5), which must both stay lit. */
    val routeIds: List<String>,
    /** The run the rider is booked on; null until something can name it. */
    val tripId: String?,
    /** Every stop the leg calls at, ends included. */
    val stops: List<FocusedStop>,
    /** `#rrggbb`, or null for a feed that publishes none. */
    val color: String?,
    val shortName: String?,
    val longName: String?,
)

private fun JsonObject.obj(key: String) = this[key] as? JsonObject
private fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull
private fun JsonObject.finite(key: String) = (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull?.takeIf { it.isFinite() }

/** Feed-local id, or null when there is nothing to strip. */
private fun local(id: String?): String? = id?.ifEmpty { null }?.let { splitFeedId(it).second.ifEmpty { null } }

private fun focusedStop(json: JsonObject): FocusedStop? {
    val stopId = local(json.str("id")) ?: return null
    val location = json.obj("location") ?: return null
    val lat = location.finite("lat") ?: return null
    val lng = location.finite("lng") ?: return null
    return FocusedStop(stopId, json.str("name") ?: "", lat, lng)
}

/**
 * The transit legs of a trip. A leg whose route has no feed prefix is dropped: an unprefixed id addresses whichever
 * feed is first, and lighting the wrong agency's line is worse than lighting none.
 */
fun focusedLegs(segments: List<TimelineSegment>?): List<FocusedLeg> = segments.orEmpty().mapIndexedNotNull { segmentIndex, seg ->
    if (seg.mode != "transit") return@mapIndexedNotNull null
    val td = seg.transitDetails ?: return@mapIndexedNotNull null
    val route = td.obj("route") ?: return@mapIndexedNotNull null
    val routeId = route.str("id")?.ifEmpty { null } ?: return@mapIndexedNotNull null
    val (feedId, localId) = splitFeedId(routeId)
    if (feedId.isEmpty() || localId.isEmpty()) return@mapIndexedNotNull null

    val alternates = (td["routeOptions"] as? JsonArray).orEmpty().mapNotNull { local((it as? JsonObject)?.str("id")) }
    val color = route.str("color") ?: td.str("color")
    FocusedLeg(
        segmentIndex = segmentIndex,
        feedId = feedId,
        routeIds = (listOf(localId) + alternates).distinct(),
        tripId = local(td.obj("trip")?.str("id")),
        stops = (td["stops"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(::focusedStop) },
        color = color?.ifEmpty { null }?.let(::routeHex),
        shortName = route.str("shortName") ?: td.str("shortName"),
        longName = route.str("longName"),
    )
}

/** The legs' lines grouped by the feed that publishes them. */
fun routeIdsByFeed(legs: List<FocusedLeg>): Map<String, List<String>> {
    val byFeed = linkedMapOf<String, LinkedHashSet<String>>()
    for (leg in legs) byFeed.getOrPut(leg.feedId) { linkedSetOf() }.addAll(leg.routeIds)
    return byFeed.mapValues { it.value.toList() }
}

/** GTFS-RT prefixes a vehicle's trip with its feed; the boards do not. */
fun localTripId(vehicle: TransitVehiclePosition): String? {
    val tripId = vehicle.tripId?.ifEmpty { null } ?: return null
    val prefix = "${vehicle.feedId}_"
    return if (tripId.startsWith(prefix)) tripId.substring(prefix.length) else tripId
}

/**
 * The vehicles the rider is catching, one per leg, matched by the run's trip id. Empty when no leg can be matched:
 * the whole line's service is not the fallback, since it hides the rider's train among the rest.
 */
fun yourVehicleIds(legs: List<FocusedLeg>, vehicles: Iterable<TransitVehiclePosition>): Set<String> {
    val wanted = mutableMapOf<String, MutableSet<String>>()
    for (leg in legs) {
        val trip = leg.tripId ?: continue
        wanted.getOrPut(leg.feedId) { mutableSetOf() } += trip
    }
    if (wanted.isEmpty()) return emptySet()
    return vehicles.filter { v -> wanted[v.feedId]?.any { isRun(it, v) } == true }.mapTo(linkedSetOf()) { it.vehicleId }
}

private fun isRun(tripId: String, vehicle: TransitVehiclePosition): Boolean {
    val full = vehicle.tripId ?: return false
    val local = localTripId(vehicle) ?: return false
    return sameRun(tripId, local) || sameRun(tripId, full)
}

/** A board's run id (`{yyyymmdd}_{hh:mm}_{feed}_{trip}`) as the feed's own trip id, which trip updates and vehicles carry. */
fun boardRunTripId(runId: String, feedId: String): String {
    val trip = runId.replace(Regex("^\\d{8}_\\d{1,2}:\\d{2}_"), "")
    return if (trip.startsWith("${feedId}_")) trip.substring(feedId.length + 1) else trip
}
