package app.parchment.lib.ask

import app.parchment.lib.directions.byRank
import app.parchment.lib.directions.currentLocationWaypoint
import app.parchment.lib.directions.tripType
import app.parchment.lib.directions.typeSegment
import app.parchment.lib.geo.haversineMeters
import app.parchment.lib.library.deriveExternalIds
import app.parchment.lib.search.LocalSearch
import app.parchment.types.AskEndpoint
import app.parchment.types.AskTrip
import app.parchment.types.AttributedValue
import app.parchment.types.Coordinates
import app.parchment.types.Place
import app.parchment.types.PlaceGeometry
import app.parchment.types.TripOption
import app.parchment.types.Waypoint
import app.parchment.types.WaypointTimeConstraint
import app.parchment.types.WaypointTimeMode

// Port of the web's lib/ask/ask-trip.ts and the waypoint choice in useAskTripPreview.ts.

/** An endpoint this close to the current location is the current location. */
const val ASK_SAME_SPOT_METERS = 50.0

/** An endpoint Ask named, as the place a Directions stop expects. */
fun endpointPlace(endpoint: AskEndpoint): Place {
    val id = endpoint.placeId ?: LocalSearch.coordinatePlaceId(endpoint.lat, endpoint.lng)
    val name = endpoint.name ?: "${LocalSearch.number(endpoint.lat)}, ${LocalSearch.number(endpoint.lng)}"
    return Place(
        id = id,
        externalIds = deriveExternalIds(id),
        name = AttributedValue(name, "local"),
        geometry = AttributedValue(PlaceGeometry("point", Coordinates(endpoint.lat, endpoint.lng)), "local"),
    )
}

/** The stop an endpoint becomes: the current location for `here` or within 50 m of it, else the named place. */
fun askWaypoint(endpoint: AskEndpoint, currentLocation: Waypoint?, hereName: String): Waypoint {
    if (endpoint.here == true) return currentLocationWaypoint(endpoint.lat, endpoint.lng, hereName)
    val at = currentLocation?.point
    if (at != null && haversineMeters(at.lat, at.lng, endpoint.lat, endpoint.lng) < ASK_SAME_SPOT_METERS) return currentLocation
    return Waypoint(Coordinates(endpoint.lat, endpoint.lng), endpointPlace(endpoint))
}

/** Every stop of the trip, with each stay and an arrive-by time on the destination. */
fun askWaypoints(trip: AskTrip, currentLocation: Waypoint?, hereName: String): List<Waypoint> {
    val stops = trip.stops.orEmpty().map { via ->
        askWaypoint(via, currentLocation, hereName).let { stop ->
            via.minutes?.let { stop.copy(timeConstraint = WaypointTimeConstraint(WaypointTimeMode.DepartAfter, dwellTime = it)) } ?: stop
        }
    }
    val destination = askWaypoint(trip.to, currentLocation, hereName).let { stop ->
        val at = trip.time?.takeIf { it.mode == "arriveBy" }?.at
        if (at != null) stop.copy(timeConstraint = WaypointTimeConstraint(WaypointTimeMode.ArriveBy, time = at)) else stop
    }
    return listOf(askWaypoint(trip.from, currentLocation, hereName)) + stops + destination
}

private val PLAIN_TRANSIT = setOf("transit", "transitWalking")

private fun typeOf(trip: TripOption) = tripType(trip.segments.map { it.typeSegment() })

private fun isKind(trip: TripOption, kind: String): Boolean {
    val type = typeOf(trip)
    return when (kind) {
        "transit" -> type.iconMode == "transit"
        "biking" -> type.key == "cycling"
        else -> type.key == kind
    }
}

private fun linesOf(trip: TripOption) = trip.segments.mapNotNull { if (it.mode == "transit") it.lineName else null }

/**
 * `proposedTrip`: among trips riding the same lines (or all), the best-ranked plain transit trip for transit, else one of
 * its kind, else the first.
 */
fun proposedTrip(trips: List<TripOption>, kind: String, lines: List<String> = emptyList()): TripOption? {
    val ranked = byRank(trips) { it.rank }
    val pool = ranked.filter { lines.isNotEmpty() && linesOf(it) == lines }.ifEmpty { ranked }
    val plain = if (kind == "transit") pool.firstOrNull { typeOf(it).key in PLAIN_TRANSIT } else null
    return plain ?: pool.firstOrNull { isKind(it, kind) } ?: pool.firstOrNull()
}
