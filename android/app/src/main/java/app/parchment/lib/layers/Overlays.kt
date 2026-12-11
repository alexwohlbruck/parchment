package app.parchment.lib.layers

import java.time.LocalDate
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive

/** The style metadata key naming each slot's before-layer. */
const val SLOTS_METADATA = "parchment:slots"

/** An overlay's template placeholders filled in, as the server's `resolveProxyUrls` does. */
fun resolveOverlayPlaceholders(configuration: String, server: String, today: LocalDate): String {
    val base = server.trimEnd('/')
    return configuration
        .replace("{PROXY_URL}", "$base/proxy")
        .replace("{SERVER_URL}", base)
        .replace("{YESTERDAY}", today.minusDays(1).toString())
}

/** The style layer id an overlay configuration draws as. */
fun overlayLayerId(configuration: JsonObject) = configuration["id"]?.jsonPrimitive?.content

/** A layer the map adds at runtime with its source, unless the style already has it, below [below] (on top when null). */
data class RuntimeLayer(val layer: JsonObject, val sourceId: String, val source: JsonObject?, val below: String?) {
    val id: String get() = overlayLayerId(layer)!!

    /** The layer's JSON, shown or hidden. */
    fun json(visible: Boolean): JsonObject {
        val layout = (layer["layout"] as? JsonObject).orEmpty() + ("visibility" to JsonPrimitive(if (visible) "visible" else "none"))
        return JsonObject(layer + ("layout" to JsonObject(layout)))
    }
}

/** Each slot's anchor, the first layer of the next slot, from the style's metadata. */
fun slotAnchors(style: JsonObject): Map<String, String> =
    ((style["metadata"] as? JsonObject)?.get(SLOTS_METADATA) as? JsonObject).orEmpty()
        .mapNotNull { (slot, anchor) -> (anchor as? JsonPrimitive)?.takeIf { it.isString }?.let { slot to it.content } }
        .toMap()

/**
 * Each overlay as a layer below its slot's anchor (on top without one), in the given order. A layer's inline source
 * goes under its own id and is carried by the first layer naming it; a layer naming a source neither [styleSources]
 * nor an earlier overlay has is left out.
 */
fun runtimeOverlays(overlays: List<JsonObject>, anchors: Map<String, String>, styleSources: Set<String>): List<RuntimeLayer> {
    val sources = styleSources.toMutableSet()
    val ids = mutableSetOf<String>()
    return overlays.mapNotNull { configuration ->
        val id = overlayLayerId(configuration)?.takeIf { it !in ids } ?: return@mapNotNull null
        val (sourceId, source) = when (val source = configuration["source"]) {
            is JsonObject -> {
                val sourceId = source["id"]?.jsonPrimitive?.content ?: return@mapNotNull null
                sourceId to JsonObject(source - "id" - "generateId").takeIf { sourceId !in sources }
            }
            is JsonPrimitive -> (source.content.takeIf { it in sources } ?: return@mapNotNull null) to null
            else -> return@mapNotNull null
        }
        ids += id
        sources += sourceId
        RuntimeLayer(
            layer = JsonObject(configuration - "slot" + ("source" to JsonPrimitive(sourceId))),
            sourceId = sourceId,
            source = source,
            below = configuration["slot"]?.jsonPrimitive?.content?.let(anchors::get),
        )
    }
}

/** The style with each overlay spliced in where [runtimeOverlays] would add it, for an overlay the built style must carry. */
fun withOverlays(style: JsonObject, overlays: List<JsonObject>, visible: (layerId: String) -> Boolean): JsonObject {
    if (overlays.isEmpty()) return style
    val sources = (style["sources"] as? JsonObject).orEmpty().toMutableMap()
    val layers = (style["layers"] as? JsonArray).orEmpty().toMutableList()
    for (layer in runtimeOverlays(overlays, slotAnchors(style), sources.keys)) {
        layer.source?.let { sources[layer.sourceId] = it }
        val at = layer.below?.let { below -> layers.indexOfFirst { (it as? JsonObject)?.let(::overlayLayerId) == below } }?.takeIf { it >= 0 } ?: layers.size
        layers.add(at, layer.json(visible(layer.id)))
    }
    return JsonObject(style + mapOf("sources" to JsonObject(sources), "layers" to JsonArray(layers as List<JsonElement>)))
}
