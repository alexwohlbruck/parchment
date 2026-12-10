package app.parchment.lib.map.accessibility

import kotlin.math.hypot

/** The kinds of map feature a screen reader reaches, in reading order. */
enum class MapFeatureKind { Selected, Stop, Result, Saved, Recent, Vehicle }

/** A feature at [x], [y] on the map view, in pixels, carrying its [item]. */
data class MapFeatureSpot<T>(val kind: MapFeatureKind, val x: Float, val y: Float, val item: T)

const val MAX_MAP_FEATURES = 30

/**
 * The features to expose over a [width] × [height] map: the visible ones only, at most [max]. The selected place and
 * the trip's stops are always kept; the rest are the ones nearest the centre. They read by kind, in list order within
 * a kind, except vehicles, which read nearest the centre first.
 */
fun <T> orderMapFeatures(spots: List<MapFeatureSpot<T>>, width: Float, height: Float, max: Int = MAX_MAP_FEATURES): List<MapFeatureSpot<T>> {
    val cx = width / 2
    val cy = height / 2
    fun distance(spot: MapFeatureSpot<T>) = hypot(spot.x - cx, spot.y - cy)
    val visible = spots.withIndex().filter { (_, s) -> s.x in 0f..width && s.y in 0f..height }
    val (pinned, rest) = visible.partition { (_, s) -> s.kind == MapFeatureKind.Selected || s.kind == MapFeatureKind.Stop }
    val kept = pinned.take(max) + rest.sortedBy { distance(it.value) }.take((max - pinned.size).coerceAtLeast(0))
    return kept
        .sortedWith(compareBy({ it.value.kind.ordinal }, { if (it.value.kind == MapFeatureKind.Vehicle) distance(it.value) else it.index.toFloat() }))
        .map { it.value }
}

/** A feature's spoken label: its non-empty parts, comma separated, name first. */
fun featureLabel(vararg parts: String?): String = parts.mapNotNull { it?.trim()?.ifEmpty { null } }.joinToString(", ")
