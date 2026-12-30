package app.parchment.lib.offline.streets

import app.parchment.lib.geo.haversineMeters
import kotlinx.serialization.json.*

private fun JsonElement?.metres(): Double? = (this as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() }

/** Keep just the travelled portion of a structure. At a cut, interpolate each known height independently. */
internal fun JsonObject.traversed(from: Double, until: Double, offset: Double, reverse: Boolean = false, edgeLength: Double? = null): JsonObject? {
    // The package quantizes vertex coordinates and profile measures independently.
    fun station(s: Double) = if (edgeLength != null && s > 0 && kotlin.math.abs(s - edgeLength) <= 0.2) edgeLength else s
    val lo = maxOf(from, get("startDistance").metres() ?: return null)
    val hi = minOf(until, station(get("endDistance").metres() ?: return null))
    if (hi <= lo) return null
    fun along(s: Double) = offset + if (reverse) until - s else s - from
    val result = (this - "edge" - "profile").toMutableMap()
    result["startDistance"] = JsonPrimitive(along(if (reverse) hi else lo))
    result["endDistance"] = JsonPrimitive(along(if (reverse) lo else hi))
    val samples = (get("profile") as? JsonArray).orEmpty().mapNotNull {
        val row = it as? JsonArray ?: return@mapNotNull null
        if (row.size != 3) return@mapNotNull null
        station(row[0].metres() ?: return@mapNotNull null) to row
    }
    if (samples.size >= 2) {
        val kept = mutableListOf<JsonArray>()
        for (i in 1 until samples.size) {
            val (a, x) = samples[i - 1]
            val (b, y) = samples[i]
            if (a >= b || b <= lo || a >= hi) continue
            fun at(s: Double): JsonArray {
                fun height(index: Int): JsonElement {
                    if (s == a) return x[index]
                    if (s == b) return y[index]
                    val u = x[index].metres() ?: return JsonNull
                    val v = y[index].metres() ?: return JsonNull
                    return JsonPrimitive(u + (v - u) * (s - a) / (b - a))
                }
                return JsonArray(listOf(JsonPrimitive(along(s)), height(1), height(2)))
            }
            if (kept.isEmpty()) kept += at(maxOf(a, lo))
            kept += at(minOf(b, hi))
        }
        if (kept.size >= 2) result["profile"] = JsonArray(if (reverse) kept.asReversed() else kept)
    }
    return JsonObject(result)
}

/** Geometry lengths, rather than the rounded routing costs, keep bridges aligned across many edges. */
internal fun StreetGraph.pathStructures(steps: List<StreetRouter.Step>, approach: Double = 0.0, trim: Double = 0.0): List<JsonObject>? {
    val heights = structures ?: return null
    if (heights.isEmpty()) return emptyList()
    val result = mutableListOf<JsonObject>()
    var offset = approach
    for ((i, step) in steps.withIndex()) {
        val edge = edgePoints(step.edge, false)
        var length = 0.0
        for (j in 1 until edge.size) length += haversineMeters(edge[j - 1][1], edge[j - 1][0], edge[j][1], edge[j][0])
        val cut = if (i == 0) trim.coerceIn(0.0, length) else 0.0
        val lo = if (step.reverse) 0.0 else cut
        val hi = if (step.reverse) length - cut else length
        for (part in heights[step.edge].orEmpty()) part.traversed(lo, hi, offset, step.reverse, length)?.let(result::add)
        offset += length - cut
    }
    return result.sortedBy { it["startDistance"].metres() }
}
