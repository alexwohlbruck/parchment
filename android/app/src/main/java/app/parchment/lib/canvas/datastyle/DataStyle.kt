package app.parchment.lib.canvas.datastyle

import app.parchment.lib.canvas.CanvasBody
import app.parchment.lib.canvas.CanvasLayer
import app.parchment.lib.canvas.bool
import app.parchment.lib.canvas.canvasStack
import app.parchment.lib.canvas.num
import app.parchment.lib.canvas.objects
import app.parchment.lib.canvas.render.json
import app.parchment.lib.canvas.stackDrawOrder
import app.parchment.lib.canvas.str
import app.parchment.lib.canvas.StackLayer
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

// The web's lib/canvas/data-presets.ts and data-style/{style-expressions,color-ramps,legend}.ts.

data class ColorRamp(val id: String, val sequential: Boolean, val stops: List<String>)

val COLOR_RAMPS = listOf(
    ColorRamp("blues", true, listOf("#f7fbff", "#deebf7", "#c6dbef", "#9ecae1", "#6baed6", "#4292c6", "#2171b5", "#08519c", "#08306b")),
    ColorRamp("orange-red", true, listOf("#fff7ec", "#fee8c8", "#fdd49e", "#fdbb84", "#fc8d59", "#ef6548", "#d7301f", "#b30000", "#7f0000")),
    ColorRamp("greens", true, listOf("#f7fcf5", "#e5f5e0", "#c7e9c0", "#a1d99b", "#74c476", "#41ab5d", "#238b45", "#006d2c", "#00441b")),
    ColorRamp("purples", true, listOf("#fcfbfd", "#efedf5", "#dadaeb", "#bcbddc", "#9e9ac8", "#807dba", "#6a51a3", "#54278f", "#3f007d")),
    ColorRamp("yellow-blue", true, listOf("#ffffd9", "#edf8b1", "#c7e9b4", "#7fcdbb", "#41b6c4", "#1d91c0", "#225ea8", "#253494", "#081d58")),
    ColorRamp("viridis", true, listOf("#fde725", "#b5de2b", "#6ece58", "#35b779", "#1f9e89", "#26828e", "#31688e", "#3e4989", "#482878", "#440154")),
    ColorRamp("blue-red", false, listOf("#2166ac", "#4393c3", "#92c5de", "#d1e5f0", "#f7f7f7", "#fddbc7", "#f4a582", "#d6604d", "#b2182b")),
    ColorRamp("purple-orange", false, listOf("#542788", "#8073ac", "#b2abd2", "#d8daeb", "#f7f7f7", "#fee0b6", "#fdb863", "#e08214", "#b35806")),
    ColorRamp("teal-brown", false, listOf("#01665e", "#35978f", "#80cdc1", "#c7eae5", "#f5f5f5", "#f6e8c3", "#dfc27d", "#bf812d", "#8c510a")),
)

val CATEGORY_PALETTE = listOf("#2a78d6", "#eb6834", "#1baf7a", "#eda100", "#e87ba4", "#008300", "#6250d6", "#e34948")
const val OTHER_COLOR = "#a1a1aa"

data class HeatmapRamp(val id: String, val stops: List<String>)

val HEATMAP_RAMPS = listOf(
    HeatmapRamp("default", listOf("#3b82f6", "#10b981", "#facc15", "#f97316", "#ef4444")),
    HeatmapRamp("viridis", listOf("#3e4989", "#26828e", "#35b779", "#b5de2b", "#fde725")),
    HeatmapRamp("magma", listOf("#3b0f70", "#8c2981", "#de4968", "#fe9f6d", "#fcfdbf")),
    HeatmapRamp("blues", listOf("#9ecae1", "#6baed6", "#3182bd", "#08519c", "#08306b")),
)

fun findRamp(id: String?) = COLOR_RAMPS.firstOrNull { it.id == id } ?: COLOR_RAMPS[0]

private fun parseHex(hex: String): IntArray {
    val value = hex.removePrefix("#").toInt(16)
    return intArrayOf((value shr 16) and 255, (value shr 8) and 255, value and 255)
}

private fun toHex(rgb: List<Double>) = "#" + rgb.joinToString("") { "%02x".format(Math.round(it).toInt()) }

fun colorAt(stops: List<String>, t: Double): String {
    val position = t.coerceIn(0.0, 1.0) * (stops.size - 1)
    val index = min(stops.size - 2, floor(position).toInt())
    val local = position - index
    val from = parseHex(stops[index])
    val to = parseHex(stops[index + 1])
    return toHex(from.indices.map { from[it] + (to[it] - from[it]) * local })
}

fun sampleRamp(ramp: ColorRamp, count: Int): List<String> {
    if (count <= 1) return listOf(colorAt(ramp.stops, 1.0))
    val start = if (ramp.sequential) 0.15 else 0.0
    return (0 until count).map { colorAt(ramp.stops, start + (1 - start) * it / (count - 1)) }
}

fun heatmapColorExpression(id: String?): List<Any> {
    val ramp = HEATMAP_RAMPS.firstOrNull { it.id == id } ?: HEATMAP_RAMPS[0]
    val expression = mutableListOf<Any>("interpolate", listOf("linear"), listOf("heatmap-density"), 0, "rgba(0,0,0,0)")
    ramp.stops.forEachIndexed { i, stop ->
        val density = (i + 1).toDouble() / ramp.stops.size
        val (r, g, b) = parseHex(stop).toList()
        val alpha = (0.4 + 0.5 * density).let { Math.round(it * 100) / 100.0 }
        expression += density
        expression += "rgba($r,$g,$b,${app.parchment.lib.directions.jsNumber(alpha)})"
    }
    return expression
}

private fun hasValue(property: String) = listOf("all", listOf("has", property), listOf("!=", listOf("to-string", listOf("get", property)), ""))
private fun asNumber(property: String) = listOf("to-number", listOf("get", property), 0)
private fun asString(property: String) = listOf("to-string", listOf("get", property))

fun colorExpression(colorBy: JsonObject, resolve: (String) -> String = { it }): Any {
    val property = colorBy.str("property").orEmpty()
    if (colorBy.str("kind") == "category") {
        val other = resolve(colorBy.str("otherColor") ?: OTHER_COLOR)
        val categories = colorBy.objects("categories")
        if (categories.isEmpty()) return other
        return listOf("match", asString(property)) + categories.flatMap { listOf(it.str("value").orEmpty(), resolve(it.str("color").orEmpty())) } + listOf(other)
    }
    val breaks = (colorBy["breaks"] as? JsonArray)?.mapNotNull { it.num() }.orEmpty()
    val colors = (colorBy["colors"] as? JsonArray)?.mapNotNull { it.str() }.orEmpty()
    if (colors.isEmpty()) return OTHER_COLOR
    if (colors.size == 1) return resolve(colors[0])
    val step = mutableListOf<Any>("step", asNumber(property), resolve(colors[0]))
    for (i in 1 until colors.size) {
        step += breaks.getOrElse(i) { 0.0 }
        step += resolve(colors[i])
    }
    return listOf("case", hasValue(property), step, OTHER_COLOR)
}

fun radiusExpression(sizeBy: JsonObject): Any {
    val domain = (sizeBy["domain"] as? JsonArray)?.mapNotNull { it.num() }.orEmpty()
    val range = (sizeBy["range"] as? JsonArray)?.mapNotNull { it.num() }.orEmpty()
    val minRadius = range.getOrElse(0) { 4.0 }
    val maxRadius = range.getOrElse(1) { minRadius }
    val low = sqrt(max(0.0, domain.getOrElse(0) { 0.0 }))
    val high = sqrt(max(0.0, domain.getOrElse(1) { 0.0 }))
    val property = sizeBy.str("property").orEmpty()
    if (!(high > low)) return minRadius
    return listOf(
        "case", hasValue(property),
        listOf("interpolate", listOf("linear"), listOf("sqrt", listOf("max", 0, asNumber(property))), low, minRadius, high, maxRadius),
        minRadius,
    )
}

fun filterExpression(filter: JsonObject?): List<Any>? {
    val property = filter?.str("property")?.takeIf { it.isNotEmpty() } ?: return null
    if (filter.str("kind") == "range") {
        val bounds = listOfNotNull(
            filter.num("min")?.let { listOf(">=", asNumber(property), it) },
            filter.num("max")?.let { listOf("<=", asNumber(property), it) },
        )
        if (bounds.isEmpty()) return null
        return listOf("all", hasValue(property)) + bounds
    }
    val values = (filter["values"] as? JsonArray)?.mapNotNull { it.str() }.orEmpty()
    if (values.isEmpty()) return null
    val member = listOf("in", asString(property), listOf("literal", values))
    return if (filter.str("mode") == "include") member else listOf("!", member)
}

fun combineFilters(geometry: List<Any>, filter: List<Any>?): List<Any> = if (filter != null) listOf("all", geometry, filter) else geometry

data class PresetLayer(val suffix: String, val configuration: JsonObject)

internal data class RenderDefaults(val color: String, val size: Double, val opacity: Double)

private val DEFAULTS = mapOf(
    "points" to RenderDefaults("#2563eb", 6.0, 0.9),
    "lines" to RenderDefaults("#2563eb", 3.0, 0.9),
    "shapes" to RenderDefaults("#2563eb", 2.0, 0.35),
    "heatmap" to RenderDefaults("#2563eb", 30.0, 0.8),
)

internal fun renderDefaults(render: String) = DEFAULTS[render] ?: DEFAULTS.getValue("points")

private val POINTS_ONLY = listOf("match", listOf("geometry-type"), listOf("Point", "MultiPoint"), true, false)
private val LINES_ONLY = listOf("match", listOf("geometry-type"), listOf("LineString", "MultiLineString"), true, false)
private val POLYGONS_ONLY = listOf("match", listOf("geometry-type"), listOf("Polygon", "MultiPolygon"), true, false)
private val UNCLUSTERED = listOf("!", listOf("has", "point_count"))
private val CLUSTERS = listOf("has", "point_count")
private val LABEL_PAINT = mapOf("text-color" to "#111827", "text-halo-color" to "#ffffff", "text-halo-width" to 1.2)

private fun clusters(render: String, style: JsonObject?) = render == "points" && style?.bool("cluster") == true

fun presetSource(render: String, style: JsonObject?): Map<String, JsonElement> {
    if (!clusters(render, style)) return emptyMap()
    val filter = filterExpression(style?.get("filter") as? JsonObject)
    return buildMap {
        put("cluster", json(true))
        put("clusterRadius", json(50))
        put("clusterMaxZoom", json(14))
        filter?.let { put("filter", json(it)) }
    }
}

fun presetLayers(render: String, sourceId: String, style: JsonObject?, resolveColor: (String) -> String = { it }): List<PresetLayer> {
    val defaults = DEFAULTS[render] ?: DEFAULTS.getValue("points")
    val color = resolveColor(style?.str("color") ?: defaults.color)
    val size = style?.num("size") ?: defaults.size
    val opacity = style?.num("opacity") ?: defaults.opacity
    val colorBy = style?.get("colorBy") as? JsonObject
    val sizeBy = style?.get("sizeBy") as? JsonObject
    val labelProperty = style?.str("labelProperty")?.takeIf { it.isNotEmpty() }
    val fill: Any = colorBy?.let { colorExpression(it, resolveColor) } ?: color
    val clustered = clusters(render, style)
    val userFilter = if (clustered) null else filterExpression(style?.get("filter") as? JsonObject)
    val zoomRange = buildMap {
        style?.num("minZoom")?.let { put("minzoom", it) }
        style?.num("maxZoom")?.let { put("maxzoom", it) }
    }
    fun layer(suffix: String, geometry: List<Any>, configuration: Map<String, Any?>) =
        PresetLayer(suffix, json(configuration + mapOf("source" to sourceId, "filter" to combineFilters(geometry, userFilter)) + zoomRange) as JsonObject)

    when (render) {
        "points" -> {
            val radius: Any = sizeBy?.let(::radiusExpression) ?: size
            val dots = if (clustered) listOf("all", POINTS_ONLY, UNCLUSTERED) else POINTS_ONLY
            val layers = mutableListOf<PresetLayer>()
            if (clustered) {
                layers += layer("-clusters", CLUSTERS, mapOf("type" to "circle", "paint" to mapOf(
                    "circle-color" to color, "circle-radius" to listOf("step", listOf("get", "point_count"), 14, 10, 18, 50, 24),
                    "circle-opacity" to opacity, "circle-stroke-width" to 2, "circle-stroke-color" to "#ffffff",
                )))
                layers += layer("-cluster-count", CLUSTERS, mapOf(
                    "type" to "symbol",
                    "layout" to mapOf("text-field" to listOf("get", "point_count_abbreviated"), "text-size" to 11, "text-allow-overlap" to true),
                    "paint" to mapOf("text-color" to "#ffffff"),
                ))
            }
            layers += layer("-points", dots, mapOf("type" to "circle", "paint" to mapOf(
                "circle-color" to fill, "circle-radius" to radius, "circle-opacity" to opacity,
                "circle-stroke-width" to 1.5, "circle-stroke-color" to "#ffffff", "circle-stroke-opacity" to min(1.0, opacity + 0.1),
            )))
            if (labelProperty != null) {
                val offset = if (sizeBy != null) mapOf("text-variable-anchor" to listOf("top"), "text-radial-offset" to listOf("+", listOf("/", radius, 12), 0.6))
                else mapOf("text-anchor" to "top", "text-offset" to listOf(0, size / 12 + 0.6))
                layers += layer("-labels", dots, mapOf(
                    "type" to "symbol",
                    "layout" to mapOf("text-field" to listOf("coalesce", listOf("get", labelProperty), ""), "text-size" to 12, "text-allow-overlap" to false, "text-optional" to true) + offset,
                    "paint" to LABEL_PAINT,
                ))
            }
            return layers
        }
        "lines" -> {
            val layers = mutableListOf(layer("-lines", LINES_ONLY, mapOf(
                "type" to "line", "layout" to mapOf("line-cap" to "round", "line-join" to "round"),
                "paint" to mapOf("line-color" to fill, "line-width" to size, "line-opacity" to opacity),
            )))
            if (labelProperty != null) layers += layer("-labels", LINES_ONLY, mapOf(
                "type" to "symbol",
                "layout" to mapOf("symbol-placement" to "line", "text-field" to listOf("coalesce", listOf("get", labelProperty), ""), "text-size" to 12, "text-offset" to listOf(0, -(size / 24 + 0.6)), "symbol-spacing" to 300),
                "paint" to LABEL_PAINT,
            ))
            return layers
        }
        "shapes" -> {
            val layers = mutableListOf(
                layer("-fill", POLYGONS_ONLY, mapOf("type" to "fill", "paint" to mapOf("fill-color" to fill, "fill-opacity" to opacity))),
                layer("-outline", POLYGONS_ONLY, mapOf(
                    "type" to "line", "layout" to mapOf("line-join" to "round"),
                    "paint" to if (colorBy != null) mapOf("line-color" to "#ffffff", "line-width" to size, "line-opacity" to 0.8) else mapOf("line-color" to color, "line-width" to size, "line-opacity" to 1),
                )),
            )
            if (labelProperty != null) layers += layer("-labels", POLYGONS_ONLY, mapOf(
                "type" to "symbol",
                "layout" to mapOf("text-field" to listOf("coalesce", listOf("get", labelProperty), ""), "text-size" to 12, "text-max-width" to 8, "text-allow-overlap" to false),
                "paint" to LABEL_PAINT,
            ))
            return layers
        }
        else -> return listOf(layer("-heatmap", POINTS_ONLY, mapOf(
            "type" to "heatmap",
            "paint" to mapOf("heatmap-radius" to size, "heatmap-opacity" to opacity, "heatmap-color" to heatmapColorExpression(style?.str("heatmapRamp"))),
        )))
    }
}

fun countGeometries(features: List<JsonObject>): Map<String, Int> =
    features.mapNotNull { (it["geometry"] as? JsonObject)?.str("type") }.groupingBy { it }.eachCount()

fun inferRender(counts: Map<String, Int>): String {
    val points = (counts["Point"] ?: 0) + (counts["MultiPoint"] ?: 0)
    val lines = (counts["LineString"] ?: 0) + (counts["MultiLineString"] ?: 0)
    val polygons = (counts["Polygon"] ?: 0) + (counts["MultiPolygon"] ?: 0)
    if (polygons >= points && polygons >= lines && polygons > 0) return "shapes"
    if (lines >= points && lines > 0) return "lines"
    return "points"
}

data class LegendItem(val color: String, val label: String)

sealed interface DataLegend {
    data class Simple(val color: String) : DataLegend
    data class Category(val property: String, val items: List<LegendItem>, val other: String?) : DataLegend
    data class Value(val property: String, val items: List<LegendItem>) : DataLegend
    data class Heatmap(val stops: List<String>) : DataLegend
}

/** Three significant figures, compacted past ten thousand. */
fun formatClassValue(value: Double, locale: Locale = Locale.getDefault()): String {
    val magnitude = abs(value)
    if (magnitude >= 10_000) {
        val (scaled, suffix) = when {
            magnitude >= 1e12 -> value / 1e12 to "T"
            magnitude >= 1e9 -> value / 1e9 to "B"
            magnitude >= 1e6 -> value / 1e6 to "M"
            else -> value / 1e3 to "K"
        }
        val digits = 3 - (floor(kotlin.math.log10(abs(scaled))).toInt() + 1)
        return NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = max(0, digits) }.format(scaled) + suffix
    }
    val format = NumberFormat.getNumberInstance(locale)
    if (magnitude < 1 && magnitude > 0) {
        val digits = 3 - (floor(kotlin.math.log10(magnitude)).toInt() + 1)
        format.maximumFractionDigits = max(0, digits)
    } else {
        format.maximumFractionDigits = 1
    }
    return format.format(value)
}

fun classLabels(breaks: List<Double>, locale: Locale = Locale.getDefault()): List<String> = breaks.dropLast(1).mapIndexed { i, low ->
    val high = breaks[i + 1]
    val from = formatClassValue(low, locale)
    if (low == high) from else "$from – ${formatClassValue(high, locale)}"
}

fun dataLegend(layer: CanvasLayer, defaultColor: String, resolve: (String) -> String = { it }, locale: Locale = Locale.getDefault()): DataLegend {
    val style = layer.style
    if (layer.render == "heatmap") return DataLegend.Heatmap((HEATMAP_RAMPS.firstOrNull { it.id == style?.str("heatmapRamp") } ?: HEATMAP_RAMPS[0]).stops)
    val colorBy = style?.get("colorBy") as? JsonObject
    when (colorBy?.str("kind")) {
        "category" -> return DataLegend.Category(
            colorBy.str("property").orEmpty(),
            colorBy.objects("categories").map { LegendItem(resolve(it.str("color").orEmpty()), it.str("value").orEmpty()) },
            if (colorBy.bool("hasOther") == true) resolve(colorBy.str("otherColor") ?: OTHER_COLOR) else null,
        )
        "value" -> {
            val breaks = (colorBy["breaks"] as? JsonArray)?.mapNotNull { it.num() }.orEmpty()
            val labels = classLabels(breaks, locale)
            val colors = (colorBy["colors"] as? JsonArray)?.mapNotNull { it.str() }.orEmpty()
            return DataLegend.Value(colorBy.str("property").orEmpty(), colors.mapIndexed { i, c -> LegendItem(resolve(c), labels.getOrElse(i) { "" }) })
        }
    }
    return DataLegend.Simple(resolve(style?.str("color") ?: defaultColor))
}

/** Data layers on the map, topmost first. */
fun visibleDataLayers(body: CanvasBody): List<CanvasLayer> = stackDrawOrder(canvasStack(body))
    .mapNotNull { (item, visible) -> (item as? StackLayer)?.layer?.takeIf { visible && it.kind == "data" } }
    .reversed()

/** Whether a layer needs the legend: coloured or sized by a property, or a heatmap. */
fun needsLegend(layer: CanvasLayer): Boolean {
    val style = layer.style
    return layer.render == "heatmap" || style?.get("colorBy") is JsonObject || style?.get("sizeBy") is JsonObject
}

