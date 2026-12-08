package app.parchment.lib.transit.portolan

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

// The export's `portolan-layers.json` (web `lib/transit/portolan/portolan-export.ts`).

/** One ribbon layer of a feed: its spec, its class opacity before any dim, and whether it is a junction ramp. */
data class RibbonLayer(val spec: JsonObject, val opacity: JsonElement, val ramp: Boolean) {
    val id: String get() = spec.string("id")!!
    val filter: JsonElement? get() = spec["filter"]
}

/** How a basemap variant letters the network and where it slots it. */
data class PortolanTheme(
    val labelFont: JsonElement,
    val labelColor: JsonElement,
    val labelHalo: JsonElement,
    val labelHaloWidth: JsonElement,
    val ferry: JsonObject,
    /** The extruded buildings layer, when the basemap has one: solid ribbons go under it and ghosts over it. */
    val buildings: String?,
    val labelsBefore: String?,
    val ghostBefore: String?,
)

/** A feed's per-class width and opacity matches (`modeExprs`), from its `style.json`. */
data class ModeStyle(val width: JsonElement, val opacity: JsonElement)

class PortolanLayers(private val root: JsonObject, val theme: PortolanTheme) {
    private val placeholders = root["placeholders"]!!.jsonObject.mapValues { it.value.jsonPrimitive.content }
    private fun key(name: String) = placeholders.getValue(name)

    val stationSource: String = root.string("stationSource") ?: "portolan-stations"
    val stopClickLayers: List<String> = root["stopClickLayers"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
    val routeClickLayers: List<String> = root["routeClickLayers"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
    /** Deck view's `elevateLines` expressions, or null in an export from before them. */
    val elevation: JsonObject? = root["elevation"] as? JsonObject
    val transitPoiLayers: List<String> = root["transitPoi"]?.jsonObject?.get("layers")?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
    val hideTransitPoi: JsonElement? = root["transitPoi"]?.jsonObject?.get("hide")
    val occludedOpacity: Double = root["constants"]?.jsonObject?.get("occludedOpacity")?.jsonPrimitive?.double ?: 0.28

    /** The feed's ribbon layers in mount order, filled for [feed] and its class [style]. */
    fun ribbons(feed: String, style: ModeStyle): List<RibbonLayer> {
        val values = mapOf(
            key("feed") to JsonPrimitive(feed),
            key("width") to style.width,
            key("opacity") to style.opacity,
            key("ferryColor") to theme.ferry["color"],
            key("ferryWidth") to theme.ferry["width"],
            key("ferryDasharray") to theme.ferry["dasharray"],
            key("ferryOpacity") to theme.ferry["opacity"],
        ).mapValues { it.value ?: JsonNull }
        return root["ribbons"]!!.jsonArray.map { entry ->
            val filled = fillPlaceholders(entry, values, key("feed"), feed).jsonObject
            RibbonLayer(filled["spec"]!!.jsonObject, filled["opacity"]!!, filled["ramp"]!!.jsonPrimitive.boolean)
        }
    }

    /** The station symbol layers, bottom first, lettered for this basemap. */
    fun symbols(): List<JsonObject> {
        val values = mapOf(
            key("labelFont") to theme.labelFont,
            key("labelColor") to theme.labelColor,
            key("labelHalo") to theme.labelHalo,
            key("labelHaloWidth") to theme.labelHaloWidth,
        )
        return root["symbols"]!!.jsonArray.map { fillPlaceholders(it, values, key("feed"), "").jsonObject }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** The file's layers for the basemap [variantKey]; null when the file is malformed or lacks that variant. */
        fun parse(text: String, variantKey: String): PortolanLayers? = runCatching {
            val root = json.parseToJsonElement(text).jsonObject
            val index = root["variantThemes"]!!.jsonObject[variantKey]?.jsonPrimitive?.int ?: return null
            val t = root["themes"]!!.jsonArray[index].jsonObject
            PortolanLayers(
                root,
                PortolanTheme(
                    labelFont = t["labelFont"]!!,
                    labelColor = t["labelColor"]!!,
                    labelHalo = t["labelHalo"]!!,
                    labelHaloWidth = t["labelHaloWidth"]!!,
                    ferry = t["ferry"]!!.jsonObject,
                    buildings = t.string("buildings"),
                    labelsBefore = t.string("labelsBefore"),
                    ghostBefore = t.string("ghostBefore"),
                ),
            )
        }.getOrNull()
    }
}

/** `fillPlaceholders`: a string that is a placeholder becomes its value, and [feedKey] is replaced inside strings. */
fun fillPlaceholders(template: JsonElement, values: Map<String, JsonElement>, feedKey: String, feed: String): JsonElement = when (template) {
    is JsonPrimitive -> if (template.isString) {
        val s = template.content
        values[s] ?: if (feedKey in s) JsonPrimitive(s.replace(feedKey, feed)) else template
    } else template
    is JsonArray -> JsonArray(template.map { fillPlaceholders(it, values, feedKey, feed) })
    is JsonObject -> JsonObject(template.mapValues { fillPlaceholders(it.value, values, feedKey, feed) })
}

private fun JsonObject.string(key: String) = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
