package app.parchment.lib.canvas.datastyle

import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

// The web's lib/canvas/data-style/property-profile.ts, classify.ts and data-style-builders.ts, over features as JSON.

const val DEFAULT_CLASSES = 5
const val MIN_CLASSES = 3
const val MAX_CLASSES = 7
private val DEFAULT_SIZE_RANGE = listOf(4.0, 24.0)
private const val PROFILE_SAMPLE = 5000
private const val JENKS_SAMPLE = 1000
const val DEFAULT_PALETTE = "default"

data class ValueCount(val value: String, val count: Int)

data class PropertyProfile(val name: String, val numeric: Boolean, val filled: Int, val distinct: Int, val values: List<ValueCount>, val min: Double, val max: Double)

private fun JsonObject.props(): JsonObject? = this["properties"] as? JsonObject

/** A number, or a string that reads as one; CSV columns arrive as strings. */
fun toNumber(value: JsonElement?): Double? {
    val p = value as? JsonPrimitive ?: return null
    if (!p.isString) return p.doubleOrNull?.takeIf { it.isFinite() }
    return p.content.trim().takeIf { it.isNotEmpty() }?.toDoubleOrNull()?.takeIf { it.isFinite() }
}

/** How a value reads as text, as `String(value)` would. */
private fun JsonPrimitive.text(): String = if (isString) content else doubleOrNull?.let { d -> if (d % 1.0 == 0.0 && kotlin.math.abs(d) < 1e15) d.toLong().toString() else d.toString() } ?: content

fun profileProperties(features: List<JsonObject>): List<PropertyProfile> {
    val step = maxOf(1, features.size / PROFILE_SAMPLE)
    val columns = linkedMapOf<String, MutableList<JsonPrimitive>>()
    for (i in features.indices step step) {
        for ((key, value) in features[i].props().orEmpty()) {
            if (value !is JsonPrimitive || value is kotlinx.serialization.json.JsonNull) continue
            val column = columns.getOrPut(key) { mutableListOf() }
            if (!(value.isString && value.content.isEmpty())) column += value
        }
    }
    return columns.map { (name, column) ->
        val counts = linkedMapOf<String, Int>()
        var numbers = 0
        var min = Double.POSITIVE_INFINITY
        var max = Double.NEGATIVE_INFINITY
        for (value in column) {
            val key = value.text()
            counts[key] = (counts[key] ?: 0) + 1
            val number = toNumber(value) ?: continue
            numbers++
            if (number < min) min = number
            if (number > max) max = number
        }
        PropertyProfile(
            name = name,
            numeric = column.isNotEmpty() && numbers.toDouble() / column.size >= 0.9,
            filled = column.size,
            distinct = counts.size,
            values = counts.map { (v, c) -> ValueCount(v, c) }.sortedByDescending { it.count },
            min = min,
            max = max,
        )
    }
}

fun numericValues(features: List<JsonObject>, property: String): List<Double> = features.mapNotNull { toNumber(it.props()?.get(property)) }

private val IDENTIFIER = Regex("(^|_|\\b)(id|fid|gid|objectid|uuid|code|fips|iso|geoid|zip)$|^(id|fid)_", RegexOption.IGNORE_CASE)
private val COORDINATE = Regex("^(lat|lon|lng|latitude|longitude|x|y|easting|northing)$", RegexOption.IGNORE_CASE)
private val MEASURE = Regex("pop|density|rate|percent|pct|share|income|gdp|value|count|total|amount|price|score|area|age|median|mean|sum", RegexOption.IGNORE_CASE)

private fun isKeyOrPosition(name: String) = IDENTIFIER.containsMatchIn(name) || COORDINATE.containsMatchIn(name)

/** A property worth colouring by value: a measure, not a key or a position. */
fun isGraduatable(profile: PropertyProfile, featureCount: Int): Boolean {
    if (!profile.numeric || profile.max <= profile.min) return false
    if (isKeyOrPosition(profile.name)) return false
    if (profile.filled < featureCount * 0.5) return false
    return profile.distinct >= minOf(5, featureCount)
}

/** A property worth colouring by category: few values, each shared. */
fun isCategorical(profile: PropertyProfile, featureCount: Int): Boolean {
    if (profile.numeric && profile.distinct > 12) return false
    if (isKeyOrPosition(profile.name)) return false
    if (profile.filled < featureCount * 0.5) return false
    return profile.distinct in 2..12 && profile.distinct < profile.filled
}

fun rankMeasures(profiles: List<PropertyProfile>): List<PropertyProfile> = profiles.sortedByDescending { if (MEASURE.containsMatchIn(it.name)) 1 else 0 }

/** Inner edges climb strictly; the last edge is the maximum and may equal the one below it. */
private fun tidyEdges(edges: List<Double>): List<Double> {
    val inner = edges.dropLast(1)
    val thresholds = inner.filterIndexed { i, edge -> i == 0 || edge > inner[i - 1] }
    return thresholds + edges.last()
}

private fun equalInterval(sorted: List<Double>, classes: Int): List<Double> {
    val min = sorted.first()
    val max = sorted.last()
    val step = (max - min) / classes
    return listOf(min) + (1 until classes).map { min + step * it } + max
}

private fun quantile(sorted: List<Double>, classes: Int): List<Double> =
    listOf(sorted.first()) + (1 until classes).map { sorted[floor(it.toDouble() * sorted.size / classes).toInt()] } + sorted.last()

private fun sample(sorted: List<Double>, size: Int): List<Double> =
    if (sorted.size <= size) sorted else List(size) { sorted[(it.toDouble() * (sorted.size - 1) / (size - 1)).roundToInt()] }

/** Fisher–Jenks natural breaks: the least variance within each class. */
private fun jenks(sorted: List<Double>, classes: Int): List<Double> {
    val data = sample(sorted, JENKS_SAMPLE)
    val n = data.size
    val lower = Array(n + 1) { IntArray(classes + 1) }
    val variance = Array(n + 1) { DoubleArray(classes + 1) { Double.POSITIVE_INFINITY } }
    for (j in 1..classes) {
        lower[1][j] = 1
        variance[1][j] = 0.0
    }
    for (l in 2..n) {
        var sum = 0.0
        var squares = 0.0
        var weight = 0
        var v = 0.0
        for (m in 1..l) {
            val lowerIndex = l - m + 1
            val value = data[lowerIndex - 1]
            weight++
            sum += value
            squares += value * value
            v = squares - sum * sum / weight
            val previous = lowerIndex - 1
            if (previous != 0) for (j in 2..classes) {
                if (variance[l][j] >= v + variance[previous][j - 1]) {
                    lower[l][j] = lowerIndex
                    variance[l][j] = v + variance[previous][j - 1]
                }
            }
        }
        lower[l][1] = 1
        variance[l][1] = v
    }
    val edges = DoubleArray(classes + 1)
    edges[classes] = data[n - 1]
    edges[0] = data[0]
    var k = n
    for (j in classes downTo 2) {
        val index = lower[k][j] - 1
        edges[j - 1] = data[index]
        k = index
    }
    return edges.toList()
}

/** Class edges from the minimum to the maximum; heavy ties can give fewer classes than asked, which is the honest answer. */
fun classBreaks(values: List<Double>, method: String, classes: Int): List<Double> {
    val sorted = values.filter { it.isFinite() }.sorted()
    if (sorted.isEmpty()) return emptyList()
    if (sorted.first() == sorted.last()) return listOf(sorted.first(), sorted.first())
    val count = classes.coerceIn(1, sorted.size)
    val edges = when (method) {
        "equal" -> equalInterval(sorted, count)
        "jenks" -> jenks(sorted, count)
        else -> quantile(sorted, count)
    }
    return tidyEdges(edges)
}

private fun json(value: Any?): JsonElement = when (value) {
    null -> kotlinx.serialization.json.JsonNull
    is JsonElement -> value
    is String -> JsonPrimitive(value)
    is Number -> JsonPrimitive(value)
    is Boolean -> JsonPrimitive(value)
    is List<*> -> JsonArray(value.map(::json))
    is Map<*, *> -> JsonObject(value.entries.associate { (k, v) -> k.toString() to json(v) })
    else -> JsonPrimitive(value.toString())
}

/** The commonest values each get a palette colour and the rest share Other; a colour already chosen for a value is kept. */
fun categoryColorBy(features: List<JsonObject>, property: String, previous: JsonObject? = null): JsonObject {
    val profile = profileProperties(features).firstOrNull { it.name == property }
    val samePrevious = previous?.get("kind").let { (it as? JsonPrimitive)?.content } == "category"
    val kept = if (samePrevious && (previous!!["property"] as? JsonPrimitive)?.content == property) {
        (previous["categories"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().associate { (it["value"] as JsonPrimitive).content to (it["color"] as JsonPrimitive).content }
    } else emptyMap()
    val top = profile?.values.orEmpty().take(CATEGORY_PALETTE.size)
    return json(
        mapOf(
            "kind" to "category",
            "property" to property,
            "palette" to DEFAULT_PALETTE,
            "categories" to top.mapIndexed { i, v -> mapOf("value" to v.value, "color" to (kept[v.value] ?: CATEGORY_PALETTE[i])) },
            "otherColor" to ((if (samePrevious) (previous!!["otherColor"] as? JsonPrimitive)?.content else null) ?: OTHER_COLOR),
            "hasOther" to ((profile?.distinct ?: 0) > top.size),
        ),
    ) as JsonObject
}

fun valueColorBy(features: List<JsonObject>, property: String, ramp: String = COLOR_RAMPS[0].id, method: String = "quantile", classes: Int = DEFAULT_CLASSES): JsonObject {
    val breaks = classBreaks(numericValues(features, property), method, classes)
    return json(
        mapOf(
            "kind" to "value", "property" to property, "ramp" to ramp, "method" to method,
            "breaks" to breaks, "colors" to sampleRamp(findRamp(ramp), maxOf(1, breaks.size - 1)),
        ),
    ) as JsonObject
}

fun sizeBy(features: List<JsonObject>, property: String): JsonObject {
    val values = numericValues(features, property)
    return json(mapOf("property" to property, "domain" to listOf(values.minOrNull() ?: 0.0, values.maxOrNull() ?: 0.0), "range" to DEFAULT_SIZE_RANGE)) as JsonObject
}

fun pickMeasure(profiles: List<PropertyProfile>, featureCount: Int) = rankMeasures(profiles).firstOrNull { isGraduatable(it, featureCount) }

fun pickCategory(profiles: List<PropertyProfile>, featureCount: Int) = profiles.firstOrNull { isCategorical(it, featureCount) }

/** As Felt picks one: a measure with a real spread is graduated, a short list of repeated values categorical, else one colour. */
fun autoColorBy(features: List<JsonObject>, render: String, profiles: List<PropertyProfile> = profileProperties(features)): JsonObject? {
    if (render == "heatmap" || features.size < 2) return null
    pickMeasure(profiles, features.size)?.let { return valueColorBy(features, it.name) }
    pickCategory(profiles, features.size)?.let { return categoryColorBy(features, it.name) }
    return null
}

/** Points with a measure are sized by it and keep colour for a category; lines and shapes give the measure to colour. */
fun autoDataStyle(features: List<JsonObject>, render: String, base: JsonObject): JsonObject {
    if (render == "heatmap" || features.size < 2) return base
    val profiles = profileProperties(features)
    if (render == "points") {
        val measure = pickMeasure(profiles, features.size)
        val category = pickCategory(profiles, features.size)
        if (measure == null && category == null) return base
        return JsonObject(base + listOfNotNull(measure?.let { "sizeBy" to sizeBy(features, it.name) }, category?.let { "colorBy" to categoryColorBy(features, it.name) }))
    }
    val colorBy = autoColorBy(features, render, profiles) ?: return base
    if (render == "shapes") return JsonObject(base + mapOf("opacity" to JsonPrimitive(0.75), "size" to JsonPrimitive(1), "colorBy" to colorBy))
    return JsonObject(base + ("colorBy" to colorBy))
}

/** The style a new data layer of [render] starts from. */
fun defaultStyleFor(render: String): JsonObject {
    val d = renderDefaults(render)
    return JsonObject(mapOf("color" to JsonPrimitive(d.color), "size" to JsonPrimitive(d.size), "opacity" to JsonPrimitive(d.opacity)))
}
