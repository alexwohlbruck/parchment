package app.parchment.lib.transit.portolan

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

// The time, class and width expressions of the web's lib/transit/portolan/expressions.ts.

internal fun arr(vararg items: Any): JsonArray = JsonArray(items.map(::json))

private fun json(value: Any): JsonElement = when (value) {
    is JsonElement -> value
    is String -> JsonPrimitive(value)
    is Number -> JsonPrimitive(value)
    is Boolean -> JsonPrimitive(value)
    is List<*> -> JsonArray(value.map { json(it!!) })
    else -> error("Not JSON: $value")
}

/** Hex digits with bit `b` set: an hour's bit test as a match label set. */
private val HEX_BIT = listOf(
    listOf("1", "3", "5", "7", "9", "b", "d", "f"),
    listOf("2", "3", "6", "7", "a", "b", "e", "f"),
    listOf("4", "5", "6", "7", "c", "d", "e", "f"),
    listOf("8", "9", "a", "b", "c", "d", "e", "f"),
)

private const val ACTS_MAX_ROUTES = 16
private const val ACTS_STRIDE = 43

/** Where an hour sits in a 42-char weekly mask: Monday-first [day], big-endian per day, hour 0 the low bit. */
fun actsDigit(day: Int, hour: Int) = day * 6 + (5 - hour / 4)

/** `actsFilterExpr`: any of a ribbon's routes awake at [day] (0 Monday) and [hour]; empty `acts` is always on. */
fun actsFilter(day: Int, hour: Int): JsonArray {
    val digit = actsDigit(day, hour)
    val acts = arr("coalesce", arr("get", "acts"), "")
    val tests = (0 until ACTS_MAX_ROUTES).map { j ->
        val at = j * ACTS_STRIDE + digit
        arr("match", arr("slice", acts, at, at + 1), HEX_BIT[hour % 4], true, false)
    }
    return arr("case", arr("==", acts, ""), true, JsonArray(listOf(JsonPrimitive("any")) + tests))
}

/**
 * `routeFilterExpr`: the ribbon carries [token] (an exact `,token,` match) and, with an hour, that route's own slot is
 * awake, found through `ridx`. Tiles without `ridx` fall back to any route awake; empty `acts` is always on.
 */
fun routeFilter(token: String, at: ServiceHour?): JsonArray {
    val carries = arr("in", ",$token,", arr("concat", ",", arr("coalesce", arr("get", "routes"), ""), ","))
    if (at == null) return carries
    val digit = actsDigit(at.day, at.hour)
    val acts = arr("coalesce", arr("get", "acts"), "")
    val ridx = arr("concat", ";", arr("coalesce", arr("get", "ridx"), ""))
    val needle = ";$token="
    val index = arr("index-of", needle, ridx)
    val slot = arr("to-number", arr("slice", ridx, arr("+", index, needle.length), arr("+", index, needle.length + 2)))
    val digitAt = arr("+", arr("*", slot, ACTS_STRIDE), digit)
    val awake = arr("match", arr("slice", acts, digitAt, arr("+", digitAt, 1)), HEX_BIT[at.hour % 4], true, false)
    return arr("all", carries, arr("case", arr("==", acts, ""), true, arr("<", index, 0), actsFilter(at.day, at.hour), awake))
}

/** `classFilterExpr`: the classes switched off, or null when all show. */
fun classFilter(off: Set<String>): JsonArray? =
    if (off.isEmpty()) null else arr("!", arr("in", arr("get", "mode"), arr("literal", off.sorted())))

/** `composeFilter`: a layer's own filter with the live clauses, or exactly its own with none. */
fun composeFilter(structural: JsonElement?, clauses: List<JsonElement>): JsonElement? =
    if (clauses.isEmpty()) structural else JsonArray(listOf(JsonPrimitive("all")) + listOfNotNull(structural) + clauses)

/** The ghost's opacity: what survives where a building stands in front of the ribbon. */
fun occludedOpacity(base: JsonElement, occluded: Double): JsonElement = arr("*", base, occluded)

private val MODE_CEILING = mapOf("ferry" to (0.45 to 0.4))

/** `modeExprs`: per-class width and opacity matches from a feed's `style.json`, under the ferry ceiling. */
fun modeStyle(style: JsonObject?): ModeStyle {
    val modes = (style?.get("modes") as? JsonObject).orEmpty()
    val names = (modes.keys + MODE_CEILING.keys).filter { it != "unknown" }.distinct()
    if (names.isEmpty()) return ModeStyle(JsonPrimitive(1), JsonPrimitive(1))
    val mode = arr("coalesce", arr("get", "mode"), "")
    val w = mutableListOf<JsonElement>(JsonPrimitive("match"), mode)
    val o = mutableListOf<JsonElement>(JsonPrimitive("match"), mode)
    for (name in names) {
        val m = modes[name] as? JsonObject
        val cap = MODE_CEILING[name]
        w += JsonPrimitive(minOf(m.number("width") ?: 1.0, cap?.first ?: Double.MAX_VALUE))
        w.add(w.size - 1, JsonPrimitive(name))
        o += JsonPrimitive(minOf(m.number("opacity") ?: 1.0, cap?.second ?: Double.MAX_VALUE))
        o.add(o.size - 1, JsonPrimitive(name))
    }
    w += JsonPrimitive(1)
    o += JsonPrimitive(1)
    return ModeStyle(JsonArray(w), JsonArray(o))
}

private fun JsonObject?.number(key: String) = (this?.get(key) as? JsonPrimitive)?.doubleOrNull

/** `maskActive`: whether a 42-char weekly mask has [day] (0 Monday) at [hour]. */
fun maskActive(mask: String, day: Int, hour: Int): Boolean {
    val bits = mask.substring(day * 6, day * 6 + 6).toIntOrNull(16) ?: return false
    return (bits ushr hour) and 1 == 1
}
