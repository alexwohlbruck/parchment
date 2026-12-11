package app.parchment.lib.library

import app.parchment.lib.identity.LibraryCrypto
import app.parchment.lib.identity.SealedRecordKind
import app.parchment.types.SavedCanvas
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

// The web's services/library/canvas-envelope.ts (`hydrateCanvas`), lib/canvas/canvas-body.ts (`emptyCanvasBody`)
// and the canvases persistence rule (13a).

fun emptyCanvasBody(): JsonObject = JsonObject(mapOf("layers" to JsonArray(emptyList()), "annotations" to JsonArray(emptyList())))

/**
 * A shareable canvas passes through with an empty body when it has none. A private one opens both envelopes; with no
 * identity, or either failing, it's marked undecryptable. Without a signed-in user it's left as it is.
 */
fun hydrateCanvas(canvas: SavedCanvas, seed: ByteArray?, userId: String?): SavedCanvas {
    if (!canvas.isPrivate) return if (canvas.body == null) canvas.copy(body = emptyCanvasBody()) else canvas
    if (userId == null) return canvas
    if (seed == null) return canvas.copy(undecryptable = true)
    var hydrated = canvas
    canvas.metadataEncrypted?.let { envelope ->
        val metadata = runCatching { LibraryCrypto.openRecord(SealedRecordKind.CanvasMetadata, envelope, seed, userId, canvas.id).jsonObject }.getOrNull()
        hydrated = if (metadata == null) hydrated.copy(undecryptable = true) else hydrated.copy(
            name = metadata.text("name") ?: hydrated.name,
            description = metadata.text("description") ?: hydrated.description,
            icon = metadata.text("icon") ?: hydrated.icon,
            iconColor = metadata.text("iconColor") ?: hydrated.iconColor,
        )
    }
    canvas.bodyEncrypted?.let { envelope ->
        val body = runCatching { LibraryCrypto.openRecord(SealedRecordKind.CanvasBody, envelope, seed, userId, canvas.id).jsonObject }.getOrNull()
        hydrated = if (body == null) hydrated.copy(undecryptable = true) else hydrated.copy(body = body)
    }
    return if (hydrated.body == null) hydrated.copy(body = emptyCanvasBody()) else hydrated
}

/** As it may be written to disk: a private canvas keeps only its envelopes, never its opened name or body. */
fun persistableCanvas(canvas: SavedCanvas): SavedCanvas =
    if (canvas.isPrivate) canvas.copy(name = null, description = null, icon = null, iconColor = null, body = null) else canvas

/** How many layers its stack holds. */
fun canvasLayerCount(canvas: SavedCanvas): Int = (canvas.body?.get("layers") as? JsonArray)?.size ?: 0

/** The metadata a canvas seals or sends: absent fields left out, as `JSON.stringify` drops `undefined`. */
fun canvasMetadata(name: String, description: String?, icon: String?, iconColor: String?): JsonObject = buildJsonObject {
    put("name", name)
    description?.takeIf { it.isNotEmpty() }?.let { put("description", it) }
    icon?.let { put("icon", it) }
    iconColor?.let { put("iconColor", it) }
}

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
