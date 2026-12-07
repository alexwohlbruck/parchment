package app.parchment.lib.transit

import app.parchment.lib.geo.bearingDeg
import app.parchment.lib.geo.buildPolylineDistances
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.geo.snapToPolyline
import app.parchment.types.Coordinates
import app.parchment.types.RouteDetailStop
import app.parchment.types.TransitVehiclePosition
import app.parchment.types.VehicleOnRoute
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

// The web's lib/transit/route-projection.ts, and transit-route.store.ts's `vehiclesOnRoute`: a live vehicle on a
// line's stop list.

/** Placed between the stops that bracket it on the shape [coordinates] (`[lng, lat]`); null for a line of one stop. */
fun projectVehicleOnRoute(v: TransitVehiclePosition, stops: List<RouteDetailStop>, coordinates: List<List<Double>>? = null): VehicleOnRoute? {
    if (stops.size < 2) return null
    val vehicleDist = projectOntoShape(v.position.lat, v.position.lng, coordinates, stops)

    var segStart = 0
    for (i in 0 until stops.size - 1) {
        if (vehicleDist >= stops[i].distanceAlongRoute) segStart = i
    }
    val segEnd = min(segStart + 1, stops.size - 1)
    val segLen = stops[segEnd].distanceAlongRoute - stops[segStart].distanceAlongRoute
    val frac = if (segLen > 0) ((vehicleDist - stops[segStart].distanceAlongRoute) / segLen).coerceIn(0.0, 1.0) else 0.0
    val indexFraction = (segStart + frac) / max(1, stops.size - 1)

    return VehicleOnRoute(
        vehicleId = v.vehicleId,
        vehicle = v,
        nearestStopIndex = segEnd,
        fractionBetweenStops = frac,
        distanceAlongRoute = vehicleDist,
        routeFraction = indexFraction.coerceIn(0.0, 1.0),
        isForwardDirection = computeIsForward(v.bearing, stops[segStart], stops[segEnd]),
    )
}

/** Whether [vehicleBearing] runs in stop-list order; forward when the feed gives no bearing. */
fun computeIsForward(vehicleBearing: Double?, fromStop: RouteDetailStop, toStop: RouteDetailStop): Boolean {
    if (vehicleBearing == null) return true
    var diff = abs(vehicleBearing - bearingDeg(fromStop.point, toStop.point))
    if (diff > 180) diff = 360 - diff
    return diff < 90
}

/** Distance along the line in the stops' own measure, from the shape when there is one, else the nearest stop's. */
fun projectOntoShape(lat: Double, lng: Double, coordinates: List<List<Double>>?, stops: List<RouteDetailStop>): Double {
    if (coordinates != null && coordinates.size >= 2) {
        val polyline = coordinates.map { Coordinates(it[1], it[0]) }
        val distances = buildPolylineDistances(polyline)
        val fraction = snapToPolyline(Coordinates(lat, lng), polyline, distances.cumulativeDistances, distances.totalLength).fraction
        val first = stops.first().distanceAlongRoute
        val span = stops.last().distanceAlongRoute - first
        return if (span > 0) first + fraction * span else fraction * distances.totalLength
    }

    val at = Coordinates(lat, lng)
    var best = 0
    var bestD = Double.POSITIVE_INFINITY
    for (i in stops.indices) {
        val d = distanceMeters(at, stops[i].point)
        if (d < bestD) {
            bestD = d
            best = i
        }
    }
    return stops[best].distanceAlongRoute
}

/** The vehicles running the shown direction, as the timeline places them in display order. */
fun vehiclesOnRoute(
    vehicles: Iterable<TransitVehiclePosition>,
    stops: List<RouteDetailStop>,
    coordinates: List<List<Double>>?,
    reversed: Boolean,
): List<VehicleOnRoute> {
    val shown = vehicles.mapNotNull { projectVehicleOnRoute(it, stops, coordinates) }.filter { it.isForwardDirection != reversed }
    val placed = if (reversed) shown.map { it.copy(routeFraction = 1 - it.routeFraction) } else shown
    return placed.sortedBy { it.routeFraction }
}
