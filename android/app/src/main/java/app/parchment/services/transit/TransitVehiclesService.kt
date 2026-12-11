package app.parchment.services.transit

import app.parchment.lib.api.ApiClient
import app.parchment.lib.api.queryString
import app.parchment.types.RouteShapeResponse
import app.parchment.types.RouteVehiclesResponse
import app.parchment.types.TransitVehiclePosition

/** How often a view following live vehicles refreshes them (`VEHICLE_POLL_MS`). */
const val VEHICLE_POLL_MS = 5_000L

/** `transit-vehicles.service.ts` and `transit-shapes.service.ts`: every vehicle on a set of lines, and a line's shape. */
class TransitVehiclesService(private val api: ApiClient) {
    suspend fun vehiclesOnRoutes(feedId: String, routeIds: List<String>): List<TransitVehiclePosition> {
        if (feedId.isEmpty() || routeIds.isEmpty()) return emptyList()
        return api.get<RouteVehiclesResponse>("/transit/route-vehicles?" + queryString("routeIds" to routeIds.joinToString(","), "feedId" to feedId)).vehicles
    }

    suspend fun shape(feedId: String, routeId: String): List<List<Double>> =
        api.get<RouteShapeResponse>("/transit/shapes?" + queryString("feedId" to feedId, "routeId" to routeId)).coordinates
}
