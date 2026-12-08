package app.parchment.services.library

import app.parchment.lib.api.ApiClient
import app.parchment.lib.identity.LibraryCrypto
import app.parchment.lib.identity.SealedRecordKind
import app.parchment.lib.library.canvasMetadata
import app.parchment.lib.library.emptyCanvasBody
import app.parchment.lib.library.hydrateCanvas
import app.parchment.types.ArchiveState
import app.parchment.types.CollectionScheme
import app.parchment.types.PublicLink
import app.parchment.types.SavedCanvas
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** What the canvas dialog saves; [scheme] only counts when creating. */
data class CanvasDraft(
    val name: String,
    val description: String? = null,
    val icon: String = "Map",
    val iconColor: String = "iris",
    val scheme: String = CollectionScheme.SERVER_KEY,
)

/** The list, create, rename, archive and delete paths of the web's canvases.service.ts. */
class CanvasesService(
    private val api: ApiClient,
    private val seedForReading: () -> ByteArray?,
    private val seedForWriting: () -> ByteArray,
) {
    suspend fun list(server: String, userId: String): List<SavedCanvas> =
        api.get<List<SavedCanvas>>("library/canvases", server).map { hydrate(it, userId) }

    suspend fun fetch(server: String, userId: String, id: String): SavedCanvas =
        hydrate(api.get<SavedCanvas>("library/canvases/$id", server), userId)

    /** The body as it goes to the server: plain for a shareable canvas, sealed for a private one. Seal off the main thread. */
    fun bodyPayload(userId: String, canvas: SavedCanvas, body: JsonObject): JsonObject =
        JsonObject(contentPayload(canvas.id, userId, body, if (canvas.isPrivate) seedForWriting() else null))

    /** `PUT` of [payload]; the answer has no body, so the caller keeps the one it sent. */
    suspend fun putBody(server: String, userId: String, canvas: SavedCanvas, payload: JsonObject, body: JsonObject): SavedCanvas {
        val saved = api.put<SavedCanvas>("library/canvases/${canvas.id}", payload.toString(), server)
        val sealed = (payload["bodyEncrypted"] as? JsonPrimitive)?.content
        return hydrate(saved.copy(scheme = canvas.scheme, body = null, bodyEncrypted = sealed), userId).copy(body = body, archivedAt = saved.archivedAt ?: canvas.archivedAt)
    }

    /**
     * `replayCreate`: a private canvas checks the identity before anything is sent, so no unnamed row is left behind;
     * then the row is minted and filled with its metadata and [body] (empty for a new canvas).
     */
    suspend fun create(server: String, userId: String, draft: CanvasDraft, body: JsonObject = emptyCanvasBody()): SavedCanvas {
        val seed = if (draft.scheme == CollectionScheme.USER_E2EE) seedForWriting() else null
        val minted = api.post<SavedCanvas>("library/canvases", buildJsonObject { put("scheme", draft.scheme) }.toString(), server)
        val payload = JsonObject(metadataPayload(minted.id, userId, draft, seed) + contentPayload(minted.id, userId, body, seed))
        val filled = api.put<SavedCanvas>("library/canvases/${minted.id}", payload.toString(), server)
        return hydrate(filled.copy(scheme = draft.scheme), userId)
    }

    /** Re-sends the metadata for the canvas's scheme; the answer has no body, so the one held is kept. */
    suspend fun rename(server: String, userId: String, canvas: SavedCanvas, draft: CanvasDraft): SavedCanvas {
        val seed = if (canvas.isPrivate) seedForWriting() else null
        val saved = api.put<SavedCanvas>("library/canvases/${canvas.id}", JsonObject(metadataPayload(canvas.id, userId, draft, seed)).toString(), server)
        return hydrate(saved.copy(scheme = canvas.scheme, body = null, bodyEncrypted = canvas.bodyEncrypted), userId).copy(body = canvas.body, archivedAt = canvas.archivedAt)
    }

    suspend fun delete(server: String, id: String) {
        api.send("DELETE", "library/canvases/$id", server = server)
    }

    suspend fun setArchived(server: String, id: String, archived: Boolean): ArchiveState =
        api.decode(api.send(if (archived) "PUT" else "DELETE", "library/canvases/$id/archive", server = server))

    /** The whole record re-packaged for [target]: envelopes with the plain fields nulled, or the reverse. */
    suspend fun changeScheme(server: String, userId: String, canvas: SavedCanvas, target: String): SavedCanvas {
        val seed = if (target == CollectionScheme.USER_E2EE) seedForWriting() else null
        val draft = CanvasDraft(canvas.name.orEmpty(), canvas.description, canvas.icon ?: "Map", canvas.iconColor ?: "iris", target)
        val payload = JsonObject(
            mapOf("targetScheme" to JsonPrimitive(target)) + metadataPayload(canvas.id, userId, draft, seed) + contentPayload(canvas.id, userId, canvas.body ?: emptyCanvasBody(), seed),
        )
        val saved = api.post<SavedCanvas>("library/canvases/${canvas.id}/change-scheme", payload.toString(), server)
        return hydrate(saved, userId).copy(archivedAt = canvas.archivedAt)
    }

    suspend fun createLink(server: String, id: String): PublicLink = api.post("library/canvases/$id/public-link", server = server)

    suspend fun revokeLink(server: String, id: String) {
        api.send("DELETE", "library/canvases/$id/public-link", server = server)
    }

    fun hydrate(canvas: SavedCanvas, userId: String): SavedCanvas = hydrateCanvas(canvas, seedForReading(), userId)

    /** Shareable sends plain text with no envelope; private sends only the envelope, nulling the plain fields. */
    private fun metadataPayload(id: String, userId: String, draft: CanvasDraft, seed: ByteArray?): Map<String, JsonElement> {
        if (seed != null) {
            val sealed = LibraryCrypto.sealRecord(SealedRecordKind.CanvasMetadata, canvasMetadata(draft.name, draft.description, draft.icon, draft.iconColor), seed, userId, id)
            return mapOf("metadataEncrypted" to JsonPrimitive(sealed), "name" to JsonNull, "description" to JsonNull, "icon" to JsonNull, "iconColor" to JsonNull)
        }
        return mapOf(
            "name" to JsonPrimitive(draft.name),
            "description" to (draft.description?.takeIf { it.isNotEmpty() }?.let(::JsonPrimitive) ?: JsonNull),
            "icon" to JsonPrimitive(draft.icon),
            "iconColor" to JsonPrimitive(draft.iconColor),
            "metadataEncrypted" to JsonNull,
        )
    }

    private fun contentPayload(id: String, userId: String, body: JsonObject, seed: ByteArray?): Map<String, JsonElement> =
        if (seed != null) mapOf("bodyEncrypted" to JsonPrimitive(LibraryCrypto.sealRecord(SealedRecordKind.CanvasBody, body, seed, userId, id)), "body" to JsonNull)
        else mapOf("body" to body, "bodyEncrypted" to JsonNull)
}
