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

/**
 * The style with each overlay inserted before its slot's anchor (on top without one), in the given order.
 * A layer's inline source is added once, under its own id, and shared by every layer naming it.
 */
fun withOverlays(style: JsonObject, overlays: List<JsonObject>, visible: (layerId: String) -> Boolean): JsonObject {
    if (overlays.isEmpty()) return style
    val anchors = ((style["metadata"] as? JsonObject)?.get(SLOTS_METADATA) as? JsonObject).orEmpty()
    val sources = (style["sources"] as? JsonObject).orEmpty().toMutableMap()
    val layers = (style["layers"] as? JsonArray).orEmpty().toMutableList()
    fun indexOf(id: String) = layers.indexOfFirst { (it as? JsonObject)?.let(::overlayLayerId) == id }

    for (configuration in overlays) {
        val id = overlayLayerId(configuration) ?: continue
        if (indexOf(id) >= 0) continue
        val sourceId = when (val source = configuration["source"]) {
            is JsonObject -> {
                val sourceId = source["id"]?.jsonPrimitive?.content ?: continue
                if (sourceId !in sources) sources[sourceId] = JsonObject(source - "id" - "generateId")
                sourceId
            }
            is JsonPrimitive -> source.content.takeIf { it in sources } ?: continue
            else -> continue
        }
        val layout = (configuration["layout"] as? JsonObject).orEmpty() +
            ("visibility" to JsonPrimitive(if (visible(id)) "visible" else "none"))
        val layer = JsonObject(configuration - "slot" + ("source" to JsonPrimitive(sourceId)) + ("layout" to JsonObject(layout)))
        val slot = configuration["slot"]?.jsonPrimitive?.content
        val anchor = slot?.let { (anchors[it] as? JsonPrimitive)?.takeIf { a -> a.isString }?.content }
        val at = anchor?.let(::indexOf)?.takeIf { it >= 0 } ?: layers.size
        layers.add(at, layer)
    }
    return JsonObject(style + mapOf("sources" to JsonObject(sources), "layers" to JsonArray(layers as List<JsonElement>)))
}
