package app.parchment.services.library

import app.parchment.lib.api.ApiClient
import app.parchment.lib.api.ApiException
import app.parchment.lib.library.hydrateRoute
import app.parchment.types.ArchiveState
import app.parchment.types.PublicLink
import app.parchment.types.SavedRoute

/** The read, archive and delete paths of the web's routes.service.ts. Each call names its account's [server]. */
class RoutesService(private val api: ApiClient, private val seedForReading: () -> ByteArray?) {
    /** The user's routes, hydrated. Throws when the server can't be read. */
    suspend fun list(server: String, userId: String): List<SavedRoute> =
        api.get<List<SavedRoute>>("library/routes", server).map { hydrate(it, userId) }

    /** Null when the server says it's gone; throws on any other failure. */
    suspend fun fetch(server: String, userId: String, id: String): SavedRoute? = try {
        hydrate(api.get<SavedRoute>("library/routes/$id", server), userId)
    } catch (e: ApiException) {
        if (e.status == 404 || e.status == 403) null else throw e
    }

    suspend fun delete(server: String, id: String) {
        api.send("DELETE", "library/routes/$id", server = server)
    }

    suspend fun setArchived(server: String, id: String, archived: Boolean): ArchiveState =
        api.decode(api.send(if (archived) "PUT" else "DELETE", "library/routes/$id/archive", server = server))

    suspend fun createLink(server: String, id: String): PublicLink = api.post("library/routes/$id/public-link", server = server)

    suspend fun revokeLink(server: String, id: String) {
        api.send("DELETE", "library/routes/$id/public-link", server = server)
    }

    fun hydrate(route: SavedRoute, userId: String): SavedRoute = hydrateRoute(route, seedForReading(), userId)
}
