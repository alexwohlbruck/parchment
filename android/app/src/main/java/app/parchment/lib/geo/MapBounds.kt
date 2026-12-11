package app.parchment.lib.geo

import app.parchment.types.Coordinates
import app.parchment.types.GeometryBounds
import app.parchment.types.MapBounds
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

// The web's lib/geo/map-bounds.ts.

/** Area in square degrees, for comparing views; not a geographic area. */
private fun MapBounds.area() = abs(east - west) * abs(north - south)

private fun intersectionArea(a: MapBounds, b: MapBounds): Double {
    if (a.east < b.west || a.west > b.east || a.north < b.south || a.south > b.north) return 0.0
    return MapBounds(min(a.north, b.north), max(a.south, b.south), min(a.east, b.east), max(a.west, b.west)).area()
}

/** The share of [current] that [previous] didn't show: 1 for an entirely new view, 0 for the same one. */
fun newViewFraction(previous: MapBounds, current: MapBounds): Double {
    val area = current.area()
    if (area == 0.0) return 0.0
    return (area - intersectionArea(previous, current)) / area
}

/** The box around [points], skipping non-finite ones; null when none are left. */
fun boundsOfPoints(points: Iterable<Coordinates>): GeometryBounds? {
    val finite = points.filter { it.lat.isFinite() && it.lng.isFinite() }
    if (finite.isEmpty()) return null
    return GeometryBounds(finite.minOf { it.lat }, finite.minOf { it.lng }, finite.maxOf { it.lat }, finite.maxOf { it.lng })
}

/** A box reaching [radiusKm] each way from [center]; longitude scales by cos(lat). */
fun boundsAround(center: Coordinates, radiusKm: Double): MapBounds {
    val latDelta = radiusKm / 111
    val lngDelta = radiusKm / (111 * cos(Math.toRadians(center.lat)))
    return MapBounds(center.lat + latDelta, center.lat - latDelta, center.lng + lngDelta, center.lng - lngDelta)
}

fun boundsContain(bounds: MapBounds, point: Coordinates): Boolean =
    point.lat <= bounds.north && point.lat >= bounds.south && point.lng <= bounds.east && point.lng >= bounds.west
