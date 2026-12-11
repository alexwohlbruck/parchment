package app.parchment.services.library

import app.parchment.lib.api.ApiClient
import app.parchment.lib.api.ApiException
import app.parchment.lib.library.hydrateRoute
import app.parchment.types.ArchiveState
import app.parchment.types.PublicLink
import app.parchment.lib.identity.LibraryCrypto
import app.parchment.lib.identity.SealedRecordKind
import app.parchment.lib.library.routeContent
import app.parchment.types.CollectionScheme
import app.parchment.types.SavedRoute
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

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

    /** `replayCreate`: mints the row for its id, then fills it with the sealed metadata and the content. */
    suspend fun create(server: String, userId: String, seed: ByteArray, mode: String, scheme: String, metadata: JsonObject, body: JsonObject): SavedRoute {
        val minted: SavedRoute = api.post("library/routes", buildJsonObject {
            put("mode", mode)
            put("scheme", scheme)
            put("isPublic", false)
        }.toString(), server)
        return update(server, userId, seed, minted.id, mode, scheme, metadata, body)
    }

    /** `replayUpdate` with every field: the metadata re-sealed and the content in the route's scheme. */
    suspend fun update(server: String, userId: String, seed: ByteArray, id: String, mode: String, scheme: String, metadata: JsonObject, body: JsonObject): SavedRoute {
        val fields = routeContent(body, scheme) { LibraryCrypto.sealRecord(SealedRecordKind.RouteBody, body, seed, userId, id) } + mapOf(
            "mode" to JsonPrimitive(mode),
            "metadataEncrypted" to JsonPrimitive(LibraryCrypto.sealRecord(SealedRecordKind.RouteMetadata, metadata, seed, userId, id)),
        )
        val saved: SavedRoute = api.put("library/routes/$id", JsonObject(fields).toString(), server)
        return hydrate(saved.copy(body = if (scheme == CollectionScheme.USER_E2EE) body else saved.body), userId).copy(
            name = metadata.text("name"), description = metadata.text("description"), icon = metadata.text("icon"), iconColor = metadata.text("iconColor"),
        )
    }
}

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
