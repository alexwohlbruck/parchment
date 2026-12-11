package app.parchment.lib.mapstyle

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

// The badge a search result wears on the map, from the style export's `poi-badge-colors.json` and `poi-badge-metrics.json`
// (the web's lib/map-style/poi-badge.ts and tokens.ts), and the lettering its label borrows (lib/map/style/basemap-poi-look.ts).

/** One category's badge colours in one flavour, as CSS colours. */
@Serializable
data class PoiBadgeColors(val plate: String, val ink: String, val ring: String, val lift: String)

/** CSS pixels, except [glyphRatio], the glyph's share of the plate. */
@Serializable
data class PoiBadgeMetrics(
    val plateSize: Double = 19.0,
    val glyphRatio: Double = 0.57,
    val ringWidth: Double = 1.9,
    val liftBlur: Double = 2.2,
    val liftDrop: Double = 0.7,
)

/** Badge colours by flavour, then category id. */
class PoiBadgePalette(private val colors: Map<String, Map<String, PoiBadgeColors>>) {
    /** [category]'s colours in [flavor], falling back to `default`, then to light. */
    fun colors(category: String, flavor: String): PoiBadgeColors? {
        val byCategory = colors[flavor] ?: colors["light"] ?: return null
        return byCategory[category] ?: byCategory["default"]
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun parse(text: String): PoiBadgePalette? = runCatching {
            PoiBadgePalette(json.decodeFromString<Map<String, Map<String, PoiBadgeColors>>>(text))
        }.getOrNull()

        fun parseMetrics(text: String): PoiBadgeMetrics? = runCatching { json.decodeFromString<PoiBadgeMetrics>(text) }.getOrNull()
    }
}

/** A POI label's layout and paint properties, as style JSON. */
data class PoiLook(val layout: Map<String, JsonElement>, val paint: Map<String, JsonElement>)

private const val POI_DOTS_LAYER = "POI dots"
private const val BUILDING_LABELS_LAYER = "Building labels"
private const val RAISED_POI_SOURCE = "poi-dots-raised"

/** Per-feature or per-overlay properties, which the overlay sets itself. */
private val OWN_KEYS = setOf("icon-image", "text-field", "text-color", "symbol-sort-key", "icon-opacity", "text-opacity", "visibility")

/** The layout and paint of the style's first labelled POI badge layer, without the overlay's own keys; null when it has none. */
fun basemapPoiLook(styleJson: String): PoiLook? {
    val layers = runCatching { Json.parseToJsonElement(styleJson).jsonObject["layers"] as? JsonArray }.getOrNull() ?: return null
    val poi = layers.filterIsInstance<JsonObject>().firstOrNull { layer ->
        val id = (layer["id"] as? JsonPrimitive)?.content
        val type = (layer["type"] as? JsonPrimitive)?.content
        val sourceLayer = (layer["source-layer"] as? JsonPrimitive)?.content
        val source = (layer["source"] as? JsonPrimitive)?.content
        val layout = layer["layout"] as? JsonObject
        type == "symbol" && (sourceLayer == "poi" || source == RAISED_POI_SOURCE) &&
            id != POI_DOTS_LAYER && id != BUILDING_LABELS_LAYER && layout?.containsKey("text-field") == true
    } ?: return null
    fun own(key: String) = (poi[key] as? JsonObject).orEmpty().filterKeys { it !in OWN_KEYS }
    return PoiLook(own("layout"), own("paint"))
}
