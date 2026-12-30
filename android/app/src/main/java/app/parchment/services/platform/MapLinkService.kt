package app.parchment.services.platform

import app.parchment.lib.api.ApiClient
import app.parchment.lib.links.MapLink
import java.net.URLEncoder

/** `GET /places/resolve-link`: the server follows short links and reads Google and Apple Maps links. */
class MapLinkService(private val api: ApiClient) {
    suspend fun resolve(url: String): MapLink? = runCatching {
        api.get<MapLink>("/places/resolve-link?url=" + URLEncoder.encode(url, Charsets.UTF_8.name()))
    }.getOrNull()
}
