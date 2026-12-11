package app.parchment.lib.layers

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// The web's lib/layers/editor/import.ts: a pasted Mapbox Studio or Maputnik style as layers to pick, each stitched
// back together with its source inlined.

private val SUPPORTED_KINDS = setOf("fill", "line", "symbol", "circle", "heatmap", "fill-extrusion", "raster", "hillshade", "background")

/** [warnings] are keys under `layers.editor.import.warnings`. */
data class ImportCandidate(val id: String, val name: String, val kind: String, val importable: Boolean, val warnings: List<String>,
                           val configuration: JsonObject)

data class ParsedStyle(val name: String?, val candidates: List<ImportCandidate>, val singleLayer: Boolean)

/** [key] is under `layers.editor.import.errors`. */
class StyleParseError(val key: String) : Exception(key)

private fun usesMapboxProtocol(source: JsonObject) = (source["url"].text() ?: "").startsWith("mapbox://") ||
    (source["tiles"] as? JsonArray).orEmpty().any { it.text()?.startsWith("mapbox://") == true }

private fun warnings(layer: JsonObject, source: JsonObject?): List<String> {
    val warnings = mutableListOf<String>()
    if (source == null) warnings += "missingSource" else if (usesMapboxProtocol(source)) warnings += "mapboxProtocol"
    val layout = (layer["layout"] as? JsonObject).orEmpty()
    val paint = (layer["paint"] as? JsonObject).orEmpty()
    if (layout["icon-image"] != null || paint.keys.any { it.endsWith("-pattern") }) warnings += "spriteImage"
    if (layout["text-font"] != null) warnings += "customFont"
    if (layer["type"].text() !in SUPPORTED_KINDS) warnings += "unsupportedType"
    return warnings
}

private fun candidate(layer: JsonObject, sources: JsonObject): ImportCandidate {
    val sourceId = layer["source"].text() ?: ""
    val source = if (sourceId.isEmpty()) null else sources[sourceId] as? JsonObject
    val warnings = warnings(layer, source)
    val configuration = layer.toMutableMap()
    if (source != null) configuration["source"] = JsonObject(source + ("id" to JsonPrimitive(sourceId))) else configuration.remove("source")
    return ImportCandidate(
        id = layer["id"].text() ?: sourceId.ifEmpty { "layer" },
        name = layer["id"].text() ?: "Imported layer",
        kind = layer["type"].text() ?: "unknown",
        importable = source != null && "unsupportedType" !in warnings,
        warnings = warnings,
        configuration = JsonObject(configuration),
    )
}

fun parseStyleDocument(text: String): ParsedStyle {
    val parsed = runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: throw StyleParseError("invalidJson")
    val layers = parsed["layers"] as? JsonArray
    if (layers != null) {
        val sources = parsed["sources"] as? JsonObject ?: JsonObject(emptyMap())
        val candidates = layers.mapNotNull { it as? JsonObject }.filter { it["type"].text() != "background" }.map { candidate(it, sources) }
        if (candidates.isEmpty()) throw StyleParseError("noLayers")
        return ParsedStyle(parsed["name"].text(), candidates, singleLayer = false)
    }
    if (parsed["type"].text() != null) return ParsedStyle(null, listOf(candidate(parsed, JsonObject(emptyMap()))), singleLayer = true)
    throw StyleParseError("notAStyle")
}

/** A chosen layer as a draft, keeping the style's own layer id, which its filters are written against. */
fun candidateToDraft(candidate: ImportCandidate): LayerDraft =
    LayerDraft.fromLayer(JsonObject(mapOf("name" to JsonPrimitive(candidate.name), "configuration" to candidate.configuration))).copy(layerId = candidate.id)
