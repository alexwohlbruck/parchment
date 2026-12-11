package app.parchment.lib.canvas

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive

/**
 * A layer designed in the layer editor for one canvas (`saveToCanvas`): the canvas holds the layer itself, not a
 * reference to a library row, so it stays self-contained.
 */
object CanvasStyleLayer {
    fun make(id: String, fields: JsonObject): JsonObject = JsonObject(
        mapOf("id" to JsonPrimitive(id), "kind" to JsonPrimitive("style")) +
            listOf("name", "icon", "visible", "configuration", "engine").mapNotNull { key -> fields[key]?.let { key to it } },
    )

    /** The body with the layer appended, or put in place of the one with its id. */
    fun upsert(layer: JsonObject, body: JsonObject): JsonObject {
        val id = layer["id"]?.jsonPrimitive?.content
        val layers = (body["layers"] as? JsonArray).orEmpty().toMutableList<JsonElement>()
        val index = layers.indexOfFirst { (it as? JsonObject)?.get("id")?.jsonPrimitive?.content == id }
        if (index >= 0) layers[index] = layer else layers += layer
        return JsonObject(body + ("layers" to JsonArray(layers)))
    }

    /** A style layer of the canvas, as the editor reads a library row. */
    fun find(id: String, body: JsonObject?): JsonObject? = (body?.get("layers") as? JsonArray).orEmpty()
        .mapNotNull { it as? JsonObject }
        .firstOrNull { it["id"]?.jsonPrimitive?.content == id && it["kind"]?.jsonPrimitive?.content == "style" }
}
