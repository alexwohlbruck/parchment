package app.parchment.services.transit

import app.parchment.lib.api.ApiClient
import app.parchment.lib.api.ApiException
import app.parchment.lib.transit.portolan.PortolanRouteRef
import app.parchment.types.ResolvedTransitRoute
import app.parchment.types.RouteDetail
import app.parchment.types.ServiceAtStops
import app.parchment.types.TripStopTime
import app.parchment.types.TripStopsResponse
import java.net.URLEncoder
import kotlinx.coroutines.CancellationException

/** `transit-routes.service.ts`: a line, which of its stops are served now, and one run's calls. */
class TransitRoutesService(private val api: ApiClient) {
    private val resolved = mutableMapOf<String, Pair<String, String>?>()

    /**
     * `resolveRouteRef`: the (feedId, routeId) a map bullet names, or null when no feed claims it there. A "no such
     * route" answer is cached per bullet key; a request that never got an answer is asked again next time.
     */
    suspend fun resolveRoute(ref: PortolanRouteRef): Pair<String, String>? {
        if (ref.key in resolved) return resolved[ref.key]
        val params = listOfNotNull("routeId" to ref.routeId, "lat" to ref.lat.toString(), "lng" to ref.lng.toString(), ref.mode?.let { "mode" to it })
        val answer = try {
            api.get<ResolvedTransitRoute?>("/transit/resolve-route?" + query(*params.toTypedArray()))
                ?.let { r -> r.feedId?.ifEmpty { null }?.let { f -> r.routeId?.ifEmpty { null }?.let { f to it } } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            null
        } catch (_: Exception) {
            return null
        }
        resolved[ref.key] = answer
        return answer
    }

    suspend fun routeDetail(feedId: String, routeId: String): RouteDetail =
        api.get("/transit/route-detail?" + query("feedId" to feedId, "routeId" to routeId))

    suspend fun serviceAtStops(feedId: String, stopIds: List<String>): ServiceAtStops =
        api.get("/transit/service-at-stops?" + query("feedId" to feedId, "stopIds" to stopIds.joinToString(",")))

    suspend fun tripStops(feedId: String, tripId: String): List<TripStopTime> =
        api.get<TripStopsResponse>("/transit/trip-stops?" + query("feedId" to feedId, "tripId" to tripId)).stops

    private fun query(vararg params: Pair<String, String>) =
        params.joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, Charsets.UTF_8).replace("+", "%20")}" }
}
