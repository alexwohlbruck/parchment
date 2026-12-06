package app.parchment.services.layers

import app.parchment.lib.api.ApiClient
import app.parchment.lib.layers.DefaultStateRow
import app.parchment.lib.layers.DefaultTemplates
import app.parchment.lib.layers.ConfiguredIntegration

/** The layer templates, the user's state for them, and the integrations that decide which show. */
class LayersService(private val api: ApiClient) {
    /** Public: the server's integrations, plus the user's own when signed in. */
    suspend fun configuredIntegrations(server: String): List<ConfiguredIntegration> =
        api.get("integrations/configured", server)

    /** Public: signed out, only the imagery templates and their group. */
    suspend fun defaultTemplates(server: String): DefaultTemplates = api.get("library/layers/defaults", server)

    suspend fun defaultState(server: String): List<DefaultStateRow> = api.get("library/layers/default-state", server)
}
