package app.parchment.services.library

import app.parchment.lib.api.ApiClient
import app.parchment.lib.library.CreateBookmarkParams
import app.parchment.types.Bookmark
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/** The web's bookmark requests: `/library/bookmarks`, each for an account's [server]. */
class BookmarksService(private val api: ApiClient) {
    /** Every shareable saved place, newest first, with `collectionIds`. */
    suspend fun list(server: String): List<Bookmark> = api.get("library/bookmarks", server)

    suspend fun create(server: String, params: CreateBookmarkParams, collectionIds: List<String>): Bookmark {
        val body = JsonObject(json.encodeToJsonElement(CreateBookmarkParams.serializer(), params).jsonObject + ("collectionIds" to strings(collectionIds)))
        return api.decode(api.send("POST", "library/bookmarks", body.toString(), server))
    }

    /** Null when the server deleted it: in no collection and not a frequent (204). */
    suspend fun update(server: String, id: String, changes: Map<String, JsonElement>): Bookmark? {
        val response = api.request("PUT", "library/bookmarks/$id", JsonObject(changes).toString(), server)
        if (response.status == 204 || response.body.isBlank()) return null
        return api.decode(response.body)
    }

    /** `DELETE` with a body: the server deletes the bookmark once it's in no collection and isn't a frequent. */
    suspend fun removeFromCollections(server: String, id: String, collectionIds: List<String>) {
        api.send("DELETE", "library/bookmarks/$id", buildJsonObject { put("collectionIds", strings(collectionIds)) }.toString(), server)
    }

    private companion object {
        val json = Json { explicitNulls = false }

        fun strings(values: List<String>) = JsonArray(values.map(::JsonPrimitive))
    }
}
