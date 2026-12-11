package app.parchment.lib.canvas

import java.text.NumberFormat
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

// The web's lib/canvas/feature-inspection.ts.

sealed interface InspectedValue {
    val text: String

    data class Text(override val text: String) : InspectedValue
    data class Number(override val text: String) : InspectedValue
    data class Link(override val text: String, val href: String) : InspectedValue
}

data class InspectedRow(val key: String, val label: String, val value: InspectedValue)

data class InspectedFeature(val title: String?, val rows: List<InspectedRow>)

val INSPECTABLE_KINDS = setOf("data", "library", "style", "collection")

private val TITLE_KEYS = listOf("name", "title", "label")
private val HIDDEN_KEYS = setOf(
    "id", "fid", "ogc_fid", "objectid", "cartodb_id", "globalid", "shape_area", "shape_length", "shape_leng", "parchment",
    "styleurl", "stylehash", "stylemaphash", "marker-color", "marker-size", "marker-symbol", "stroke", "stroke-width",
    "stroke-opacity", "fill", "fill-opacity", "icon", "iconpack", "iconcolor", "visibility", "tessellate", "extrude",
)
private val UNGROUPED_KEY = Regex("year|code|zip|postal|fips|phone|ref|^id|_id$", RegexOption.IGNORE_CASE)
private const val MAX_ROWS = 40

fun isHiddenProperty(key: String) = key.lowercase() in HIDDEN_KEYS || key.startsWith("_") || key.startsWith("@")

fun propertyLabel(key: String): String {
    val words = key.replace(Regex("([a-z\\d])([A-Z])"), "$1 $2").replace(Regex("[_\\-.:]+"), " ").trim().lowercase()
    return if (words.isEmpty()) key else words[0].uppercaseChar() + words.substring(1)
}

private fun linkValue(text: String): InspectedValue? {
    if (Regex("^https?://\\S+$", RegexOption.IGNORE_CASE).matches(text)) {
        val shown = text.replace(Regex("^https?://(www\\.)?", RegexOption.IGNORE_CASE), "").removeSuffix("/")
        return InspectedValue.Link(shown, text)
    }
    if (Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$").matches(text)) return InspectedValue.Link(text, "mailto:$text")
    return null
}

fun formatPropertyValue(key: String, value: JsonElement?, locale: Locale = Locale.getDefault(), yes: String = "Yes", no: String = "No"): InspectedValue? {
    when (value) {
        null, JsonNull -> return null
        is JsonArray -> {
            val parts = value.mapNotNull { formatPropertyValue(key, it, locale, yes, no)?.text }
            return if (parts.isEmpty()) null else InspectedValue.Text(parts.joinToString(", "))
        }
        is JsonObject -> return null
        is JsonPrimitive -> {
            if (!value.isString) {
                value.booleanOrNull?.let { return InspectedValue.Text(if (it) yes else no) }
                val number = value.doubleOrNull ?: return null
                if (!number.isFinite()) return null
                val year = number % 1.0 == 0.0 && number in 1000.0..2100.0
                val format = NumberFormat.getNumberInstance(locale).apply {
                    maximumFractionDigits = if (kotlin.math.abs(number) < 1) 4 else 2
                    isGroupingUsed = !UNGROUPED_KEY.containsMatchIn(key) && !year
                }
                return InspectedValue.Number(format.format(number))
            }
            val text = value.content.trim()
            if (text.isEmpty()) return null
            if (text.startsWith("[") || text.startsWith("{")) {
                val parsed = runCatching { Json.parseToJsonElement(text) }.getOrNull()
                if (parsed != null) return if (parsed is JsonArray) formatPropertyValue(key, parsed, locale, yes, no) else null
            }
            return linkValue(text) ?: InspectedValue.Text(text)
        }
    }
}

fun inspectFeature(properties: JsonObject?, locale: Locale = Locale.getDefault(), yes: String = "Yes", no: String = "No"): InspectedFeature {
    val entries = properties?.entries?.toList().orEmpty()
    val titleEntry = TITLE_KEYS.firstNotNullOfOrNull { wanted ->
        entries.firstOrNull { (key, value) -> key.lowercase() == wanted && value !is JsonNull && !(value is JsonPrimitive && value.isString && value.content.isEmpty()) }
    }
    val title = titleEntry?.value?.let { (it as? JsonPrimitive)?.content ?: it.toString() }
    val rows = mutableListOf<InspectedRow>()
    for ((key, raw) in entries) {
        if (titleEntry != null && key == titleEntry.key) continue
        if (isHiddenProperty(key)) continue
        val value = formatPropertyValue(key, raw, locale, yes, no) ?: continue
        rows += InspectedRow(key, propertyLabel(key), value)
        if (rows.size >= MAX_ROWS) break
    }
    return InspectedFeature(title, rows)
}

/** The canvas layer that drew [mapLayerId]: the longest layer id the rest starts with. */
fun canvasLayerForMapLayer(mapLayerId: String, prefix: String, layers: List<CanvasLayer>): CanvasLayer? {
    if (!mapLayerId.startsWith(prefix)) return null
    val rest = mapLayerId.removePrefix(prefix)
    return layers.filter { rest == it.id || rest.startsWith("${it.id}-") }.maxByOrNull { it.id.length }
}
