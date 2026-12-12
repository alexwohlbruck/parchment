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

/** Another line at a line page's stop (`StopTransferRoute`); [via] is `station` or `transfer`. */
@Serializable
data class StopTransferRoute(
    val routeId: String,
    val routeShortName: String? = null,
    val routeLongName: String? = null,
    val routeType: Int? = null,
    val routeColor: String? = null,
    val routeTextColor: String? = null,
    val agencyName: String? = null,
    val via: String? = null,
)

/** A stop on a line (`RouteDetailStop`). [parentStation] is what GTFS-RT alerts name. */
@Serializable
data class RouteDetailStop(
    val stopId: String,
    val stopName: String = "",
    val parentStation: String? = null,
    val lat: Double,
    val lng: Double,
    val distanceAlongRoute: Double = 0.0,
    val routes: List<StopTransferRoute> = emptyList(),
) {
    val point: Coordinates get() = Coordinates(lat, lng)
}

/** A line as `/transit/route-detail` describes it, its stops in route order (`RouteDetail`). */
@Serializable
data class RouteDetail(
    val feedId: String = "",
    val routeId: String,
    val routeShortName: String? = null,
    val routeLongName: String? = null,
    val routeColor: String? = null,
    val routeTextColor: String? = null,
    val routeType: Int? = null,
    val agencyName: String? = null,
    val stops: List<RouteDetailStop> = emptyList(),
    /** `[lng, lat]` pairs, or null when the feed has no shape. */
    val coordinates: List<List<Double>>? = null,
    val relatedRouteIds: List<String> = emptyList(),
)

/** One call of a run (`TripStopTime`), ISO instants. */
@Serializable
data class TripStopTime(
    val stopId: String,
    val parentStation: String? = null,
    val arrivalTime: String? = null,
    val departureTime: String? = null,
)

@Serializable
data class TripStopsResponse(val stops: List<TripStopTime> = emptyList())

/** `/transit/resolve-route`: the feed and route a Portolan route id names near a point. */
@Serializable
data class ResolvedTransitRoute(val feedId: String? = null, val routeId: String? = null)

@Serializable
data class RouteVehiclesResponse(val vehicles: List<TransitVehiclePosition> = emptyList())

/** A route's shape as `[lng, lat]` pairs, empty when the feed has none. */
@Serializable
data class RouteShapeResponse(val coordinates: List<List<Double>> = emptyList())

/** Which lines each stop's board names now: a missing stop is unknown, an empty list is nothing running. */
@Serializable
data class ServiceAtStops(val running: Map<String, List<String>> = emptyMap(), val feedOnestopId: String? = null)

/** One run on a nearby board (`/transit/departures`). The run's id comes as `tripId`, or `trip.id` from an older server. */
data class NearbyDeparture(
    val tripId: String? = null,
    val shortName: String? = null,
    val headsign: String? = null,
    val directionId: String? = null,
    val departureTime: String? = null,
    val scheduledDepartureTime: String? = null,
    val realTime: Boolean = false,
    val cancelled: Boolean = false,
    /** Seconds; positive is late. */
    val delay: Double? = null,
)

/** A live GTFS-RT vehicle as Barrelman enriches it (`TransitVehiclePosition`); times are ISO instants. */
@Serializable
data class TransitVehiclePosition(
    val vehicleId: String,
    val tripId: String? = null,
    val routeId: String? = null,
    val feedId: String,
    val position: Coordinates,
    val bearing: Double? = null,
    val speed: Double? = null,
    val timestamp: String,
    val routeColor: String? = null,
    val routeTextColor: String? = null,
    val routeShortName: String? = null,
    /** GTFS `route_type`, as Barrelman sends it. */
    val routeType: Int? = null,
    val nextStopId: String? = null,
    val nextStopArrival: String? = null,
    /** The prior snapshot's position, so a first fetch can start moving without waiting for a second poll. */
    val previousPosition: Coordinates? = null,
    val previousTimestamp: String? = null,
)

/** A live vehicle placed on a line's stop list (`VehicleOnRoute`). */
data class VehicleOnRoute(
    val vehicleId: String,
    val vehicle: TransitVehiclePosition,
    /** The stop the vehicle is approaching. */
    val nearestStopIndex: Int,
    /** 0–1 between the stop before [nearestStopIndex] and it. */
    val fractionBetweenStops: Double,
    /** Metres, in the stops' own `distanceAlongRoute` measure. */
    val distanceAlongRoute: Double,
    /** 0–1 along the whole stop list, stops spaced evenly as the timeline draws them. */
    val routeFraction: Double,
    /** Travelling in stop-list order. */
    val isForwardDirection: Boolean,
)
