package app.parchment.lib.layers

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

// The web's lib/layers/editor/style-spec-catalogue.ts, read from the JSON scripts/export-native-style-catalogue.ts
// writes into assets: the style properties worth a control, grouped into sections per layer type.

data class StyleProperty(
    val key: String,
    /** `paint` or `layout`. */
    val bag: String,
    val section: String,
    /** `color`, `number`, `range`, `select`, `boolean`, `text`, `point`, `numbers` or `strings`. */
    val control: String,
    val label: String,
    val hint: String?,
    val default: JsonElement?,
    val min: Double?,
    val max: Double?,
    val step: Double?,
    val options: List<String>,
)

class StyleCatalogue(json: JsonObject) {
    val sourceKinds: List<String> = strings(json["sourceKinds"])
    private val kindsBySource = (json["layerKindsBySource"] as? JsonObject).orEmpty().mapValues { strings(it.value) }
    private val sectionsByKind = (json["sections"] as? JsonObject).orEmpty().mapValues { strings(it.value) }
    private val propertiesByKind = (json["properties"] as? JsonObject).orEmpty().mapValues { (_, list) ->
        (list as? JsonArray).orEmpty().mapNotNull { element ->
            val o = element as? JsonObject ?: return@mapNotNull null
            StyleProperty(
                key = o["key"].text() ?: return@mapNotNull null,
                bag = o["bag"].text() ?: return@mapNotNull null,
                section = o["section"].text() ?: return@mapNotNull null,
                control = o["control"].text() ?: return@mapNotNull null,
                label = o["label"].text() ?: o["key"].text()!!,
                hint = o["hint"].text(),
                default = o["default"],
                min = o["min"].number(),
                max = o["max"].number(),
                step = o["step"].number(),
                options = strings(o["options"]),
            )
        }
    }

    /** Which layer types make sense on a source type. */
    fun layerKinds(source: String) = kindsBySource[source].orEmpty()

    fun sections(kind: String) = sectionsByKind[kind].orEmpty()

    fun properties(kind: String, section: String) = propertiesByKind[kind].orEmpty().filter { it.section == section }

    companion object {
        private fun strings(value: JsonElement?) = (value as? JsonArray).orEmpty().mapNotNull { it.text() }

        @Volatile
        private var loaded: StyleCatalogue? = null

        /** Reads the exported catalogue: the app's asset, or the file in tests. */
        @Volatile
        var read: () -> String = { "{}" }
            set(value) {
                field = value
                loaded = null
            }

        /** Parsed at its first use, which is the layer editor's: not every start needs it. */
        val shared: StyleCatalogue get() = loaded ?: load(read()).also { loaded = it }

        fun load(text: String) = StyleCatalogue(Json.parseToJsonElement(text) as JsonObject)
    }
}

/** A value a control can't show: an expression (an array led by an operator) or a stops function. */
fun isExpression(value: JsonElement?) = when (value) {
    is JsonArray -> value.firstOrNull().text() != null
    is JsonObject -> "stops" in value
    else -> false
}

/** The layer type that will draw a GeoJSON document: polygons fill, lines line, points circle, by majority. */
fun inferLayerKind(document: JsonElement): String? {
    val counts = linkedMapOf<String, Int>()
    fun tally(geometry: JsonElement?) {
        val o = geometry as? JsonObject ?: return
        val type = o["type"].text() ?: return
        if (type == "GeometryCollection") {
            (o["geometries"] as? JsonArray).orEmpty().forEach(::tally)
            return
        }
        val kind = when {
            "Polygon" in type -> "fill"
            "LineString" in type -> "line"
            "Point" in type -> "circle"
            else -> return
        }
        counts[kind] = (counts[kind] ?: 0) + 1
    }
    fun visit(node: JsonElement) {
        val o = node as? JsonObject ?: return
        val features = o["features"] as? JsonArray
        when {
            features != null -> features.forEach(::visit)
            o["geometry"] is JsonObject -> tally(o["geometry"])
            else -> tally(o)
        }
    }
    visit(document)
    return counts.entries.sortedByDescending { it.value }.firstOrNull()?.key
}
