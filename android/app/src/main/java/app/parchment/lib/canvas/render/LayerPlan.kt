package app.parchment.lib.canvas.render

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// The web's lib/canvas/render/layer-plans.ts and source-signature.ts.

/** `canvas-<key>-<canvasId>-<layerId><suffix>`: the key keeps two live renderers off each other's layers. */
fun scopedId(key: String, canvasId: String, layerId: String, suffix: String = "") = "canvas-$key-$canvasId-$layerId$suffix"

/** One style layer as style-spec JSON, with whether it shows. */
data class PlannedLayer(val id: String, val configuration: JsonObject, val visible: Boolean)

/** The sources a canvas item needs, keyed by id, and its layers bottom first, each naming a source by id. */
data class LayerPlan(val sources: Map<String, JsonObject> = emptyMap(), val layers: List<PlannedLayer> = emptyList()) {
    val isEmpty get() = layers.isEmpty()
}

val EMPTY_PLAN = LayerPlan()

fun toLayer(id: String, configuration: JsonObject, visible: Boolean) = PlannedLayer(id, JsonObject(configuration + ("id" to JsonPrimitive(id))), visible)

/** A source split by what a change costs: everything but `data` (a rebuild), and `data` (set on the live source). */
data class SourceSignature(val shape: String, val data: String)

fun sourceSignature(spec: JsonObject, data: (JsonElement?) -> String = { it?.toString().orEmpty() }): SourceSignature =
    SourceSignature(JsonObject(spec - "data").toString(), data(spec["data"]))

/**
 * Serialised data remembered against the object it came from: an inline data layer arrives as the same object on
 * every pass, and serialising megabytes only to find it unchanged is what a pass must not do.
 */
class DataSignatures {
    private var last = java.util.IdentityHashMap<JsonElement, String>()
    private var next = java.util.IdentityHashMap<JsonElement, String>()

    fun of(data: JsonElement?): String {
        if (data == null) return ""
        if (data is JsonPrimitive) return data.toString()
        val signature = next[data] ?: last[data] ?: data.toString()
        next[data] = signature
        return signature
    }

    /** Forgets what the pass just ended didn't use. */
    fun endPass() {
        last = next
        next = java.util.IdentityHashMap()
    }
}

/** Kotlin values as JSON: lists become arrays, maps objects, so expressions read like the web's. */
fun json(value: Any?): JsonElement = when (value) {
    null -> JsonNull
    is JsonElement -> value
    is String -> JsonPrimitive(value)
    is Number -> JsonPrimitive(value)
    is Boolean -> JsonPrimitive(value)
    is List<*> -> JsonArray(value.map(::json))
    is Array<*> -> JsonArray(value.map(::json))
    is Map<*, *> -> JsonObject(value.entries.associate { (k, v) -> k.toString() to json(v) })
    else -> error("Not JSON: $value")
}

fun obj(vararg pairs: Pair<String, Any?>): JsonObject = JsonObject(pairs.associate { (k, v) -> k to json(v) })
