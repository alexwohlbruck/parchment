package app.parchment.services.layers

import app.parchment.lib.api.ApiClient
import app.parchment.lib.layers.DefaultStateRow
import app.parchment.lib.layers.DefaultTemplates
import app.parchment.lib.layers.IntegrationDefinition

/** The layer templates, the user's state for them, and the integrations that decide which show. */
class LayersService(private val api: ApiClient) {
    suspend fun availableIntegrations(server: String): List<IntegrationDefinition> =
        api.get("integrations/available", server)

    suspend fun defaultTemplates(server: String): DefaultTemplates = api.get("library/layers/defaults", server)

    suspend fun defaultState(server: String): List<DefaultStateRow> = api.get("library/layers/default-state", server)
}
