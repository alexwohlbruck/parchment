package app.parchment.services.integrations

import app.parchment.lib.api.ApiClient
import app.parchment.lib.directions.RoutingEngine
import kotlinx.serialization.json.JsonArray

class RoutingEnginesService(private val api: ApiClient) {
    suspend fun engines(): List<RoutingEngine> = RoutingEngine.fromIntegrations(api.get<JsonArray>("integrations/configured"))
}
