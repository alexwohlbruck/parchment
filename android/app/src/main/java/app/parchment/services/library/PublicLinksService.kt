package app.parchment.services.library

import app.parchment.lib.api.ApiClient
import app.parchment.lib.api.ApiException
import app.parchment.types.PublicCanvasPage
import app.parchment.types.PublicCollectionPage
import app.parchment.types.PublicRoutePage

/** The `GET /public` resolvers: what a link shows, read without a session. Null when the link is gone (404). */
class PublicLinksService(private val api: ApiClient) {
    suspend fun collection(server: String, token: String): PublicCollectionPage? = goneAsNull { api.getPublic("public/collections/$token", server) }

    suspend fun route(server: String, token: String): PublicRoutePage? = goneAsNull { api.getPublic("public/routes/$token", server) }

    suspend fun canvas(server: String, token: String): PublicCanvasPage? = goneAsNull { api.getPublic("public/canvases/$token", server) }

    private inline fun <T> goneAsNull(fetch: () -> T): T? = try {
        fetch()
    } catch (e: ApiException) {
        if (e.status == 404) null else throw e
    }
}
