package app.parchment.services.integrations

import app.parchment.lib.api.ApiClient
import app.parchment.lib.api.ServerPreset
import app.parchment.lib.layers.ConfiguredIntegration
import app.parchment.lib.onboarding.OsmCallback
import app.parchment.stores.integrations.IntegrationsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable

/**
 * Connects the user's OpenStreetMap account through the server's OAuth flow (`useOsmConnection.ts`). The sign-in runs in a
 * Custom Tab and returns on the web app's `/oauth/osm.html`, an App Link `MainActivity` hands to [callbacks]. Shared by
 * onboarding and OSM editing (26).
 */
class OsmConnectService(private val api: ApiClient, private val integrations: IntegrationsStore) {
    /** The latest callback, for the open view to consume. */
    val callbacks = MutableStateFlow<OsmCallback?>(null)

    /** Only the hosted server redirects back to a domain the app is linked to. */
    fun isOffered(server: String): Boolean = server.trimEnd('/') == ServerPreset.Production.url

    /** The OpenStreetMap sign-in page, or null when the server can't send the user back here. */
    suspend fun authorizeUrl(server: String): String? {
        val authorize = api.get<Authorize>("integrations/osm/authorize", server)
        return authorize.url.takeUnless { authorize.manualCallback == true }
    }

    suspend fun refresh(server: String) {
        runCatching { api.get<List<ConfiguredIntegration>>("integrations/configured", server) }.getOrNull()?.let(integrations::update)
    }

    @Serializable
    private data class Authorize(val url: String, val manualCallback: Boolean? = null)
}
