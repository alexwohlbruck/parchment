package app.parchment.types

import kotlinx.serialization.Serializable

// Mirrors server/src/types/place-transit.types.ts (`TransitStopInfo`, `TransitDeparture`) and transit.types.ts
// (`ServiceAlert`). Every field the server may leave out is optional, so a partial payload still decodes.

/** A GTFS route as a departure or a stop's line list carries it. */
@Serializable
data class TransitRoute(
    val id: String,
    val shortName: String? = null,
    val longName: String? = null,
    val color: String? = null,
    val textColor: String? = null,
    /** GTFS `route_type`. */
    val type: Int? = null,
    val agencyId: String? = null,
    /** `station`, `transfer` or `nearby`, on a stop's line list; absent from an older server, meaning `station`. */
    val via: String? = null,
    /** Metres to the stop, for `nearby` lines. */
    val distanceM: Double? = null,
)

@Serializable
data class TransitTrip(
    val id: String = "",
    val shortName: String? = null,
    val headsign: String? = null,
    val directionId: Int? = null,
    val blockId: String? = null,
    val routeId: String = "",
)

@Serializable
data class TransitAgency(
    val id: String = "",
    val name: String? = null,
    val url: String? = null,
    val timezone: String? = null,
    val phone: String? = null,
)

@Serializable
data class TransitDeparture(
    val arrivalTime: String? = null,
    val departureTime: String? = null,
    val arrivalAt: String? = null,
    val departureAt: String? = null,
    /** The service date in the stop's zone, `YYYY-MM-DD`. */
    val serviceDate: String? = null,
    /** The stop's IANA zone. */
    val timezone: String? = null,
    val scheduledArrivalTime: String? = null,
    val scheduledDepartureTime: String? = null,
    /** Seconds; positive is late. */
    val delay: Int? = null,
    val realTime: Boolean? = null,
    val headsign: String? = null,
    val direction: String? = null,
    val directionLabel: String? = null,
    val stopSequence: Int? = null,
    val trip: TransitTrip = TransitTrip(),
    val route: TransitRoute,
    val agency: TransitAgency? = null,
)

/** A station reachable on foot, with what leaves from it. */
@Serializable
data class TransitTransferStation(
    val name: String,
    val feedId: String? = null,
    val stopId: String? = null,
    val lat: Double? = null,
    val lng: Double? = null,
    val feedOnestopId: String? = null,
    val departures: List<TransitDeparture> = emptyList(),
)

@Serializable
data class TransitStopInfo(
    val onestopId: String? = null,
    val onestopIds: List<String>? = null,
    val stopId: String? = null,
    val parentStation: String? = null,
    val feedId: String? = null,
    val lat: Double? = null,
    val lng: Double? = null,
    val name: String? = null,
    val code: String? = null,
    val description: String? = null,
    val timezone: String? = null,
    val wheelchairBoarding: Int? = null,
    val departures: List<TransitDeparture> = emptyList(),
    val transferStations: List<TransitTransferStation> = emptyList(),
    val windowMinutes: Int? = null,
    val hasMore: Boolean? = null,
    val routes: List<TransitRoute> = emptyList(),
)

@Serializable
data class InformedEntity(
    val agencyId: String? = null,
    val routeId: String? = null,
    val routeType: Int? = null,
    val directionId: Int? = null,
    val tripId: String? = null,
    val stopId: String? = null,
)

/** A window an alert applies in; both ends are optional ISO instants. */
@Serializable
data class AlertActivePeriod(val start: String? = null, val end: String? = null)

@Serializable
data class ServiceAlert(
    val id: String,
    val feedId: String = "",
    val cause: String = "UNKNOWN_CAUSE",
    val effect: String = "UNKNOWN_EFFECT",
    val severity: String = "UNKNOWN_SEVERITY",
    val header: String = "",
    val description: String? = null,
    val url: String? = null,
    val category: String? = null,
    val planned: Boolean? = null,
    val postedAt: String? = null,
    val updatedAt: String? = null,
    val activePeriods: List<AlertActivePeriod> = emptyList(),
    val informedEntities: List<InformedEntity> = emptyList(),
)

@Serializable
data class ServiceAlertsResponse(val alerts: List<ServiceAlert> = emptyList())
