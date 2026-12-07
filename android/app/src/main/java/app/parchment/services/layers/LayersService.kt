package app.parchment.services.layers

import app.parchment.lib.api.ApiClient

/**
 * The layer templates, the user's state for them, and the integrations that decide which show. Each
 * returns the server's JSON as received, which is what the caches store.
 */
class LayersService(private val api: ApiClient) {
    /** Public: the server's integrations, plus the user's own when signed in. */
    suspend fun configuredIntegrations(server: String): String = api.send("GET", "integrations/configured", server = server)

    /** Public: signed out, only the imagery templates and their group. */
    suspend fun defaultTemplates(server: String): String = api.send("GET", "library/layers/defaults", server = server)

    suspend fun defaultState(server: String): String = api.send("GET", "library/layers/default-state", server = server)
}
