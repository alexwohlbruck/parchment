package app.parchment.services.transit

import app.parchment.lib.api.ApiClient
import app.parchment.lib.transit.AlertQuery
import app.parchment.types.ServiceAlert
import app.parchment.types.ServiceAlertsResponse
import java.net.URLEncoder

/** `GET /transit/alerts` (`transit-alerts.service.ts`). */
class TransitAlertsService(private val api: ApiClient) {
    suspend fun alerts(query: AlertQuery): List<ServiceAlert> {
        val params = buildList {
            query.feedId?.let { add("feedId" to it) }
            if (query.routeIds.isNotEmpty()) add("routeIds" to query.routeIds.joinToString(","))
            if (query.stopIds.isNotEmpty()) add("stopIds" to query.stopIds.joinToString(","))
            if (query.tripIds.isNotEmpty()) add("tripIds" to query.tripIds.joinToString(","))
            if (query.includeUpcoming) add("includeUpcoming" to "true")
        }
        val search = params.joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, Charsets.UTF_8.name()).replace("+", "%20")}" }
        return api.get<ServiceAlertsResponse>("/transit/alerts?$search").alerts
    }
}
