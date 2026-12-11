package app.parchment.lib.isochrone

import app.parchment.lib.measure.polygonRingsArea
import app.parchment.types.Coordinates
import app.parchment.types.IsochroneFeature
import app.parchment.types.IsochroneGeometry
import app.parchment.types.IsochroneMode
import app.parchment.types.maxDurationForMode
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.double
import org.locationtech.jts.geom.Coordinate
import org.locationtech.jts.geom.Geometry
import org.locationtech.jts.geom.GeometryFactory
import org.locationtech.jts.geom.LinearRing
import org.locationtech.jts.geom.MultiPolygon
import org.locationtech.jts.geom.Polygon
import kotlin.math.roundToLong

// The web's lib/directions/isochrone.ts, cutting nested contours into rings with JTS where the web uses turf.

const val MIN_CONTOUR_MINUTES = 5
const val MAX_CONTOUR_MINUTES = 60
const val CONTOUR_MINUTE_STEP = 5
val BAND_COUNTS = listOf(1, 3, 5)

private const val MAX_BAND_OPACITY = 0.5
private const val MIN_BAND_OPACITY = 0.16

/** Polygons, each a list of rings (outer first), each a closed list of points. */
typealias Polygons = List<List<List<Coordinates>>>

data class IsochroneBand(
    /** 0 is the innermost contour. */
    val bucket: Int,
    val durationSeconds: Double,
    val durationMinutes: Double,
    /** This contour minus everything inside it. */
    val polygons: Polygons,
    val areaSquareMeters: Double,
    /** The whole contour: this ring and every band inside it. */
    val reachableAreaSquareMeters: Double,
    val opacity: Double,
    val stops: Int? = null,
)

/** Evenly spaced contour budgets from zero to [maxMinutes], in seconds. */
fun contourDurations(maxMinutes: Int, bands: Int): List<Long> {
    if (bands < 1) return emptyList()
    val step = maxMinutes.toDouble() / bands
    return (0 until bands).map { (step * (it + 1) * 60).roundToLong() }
}

/** Fill opacity per band, innermost first: 0.5 alone, else linear from 0.5 to 0.16. */
fun bandOpacities(count: Int): List<Double> = when {
    count < 1 -> emptyList()
    count == 1 -> listOf(MAX_BAND_OPACITY)
    else -> (0 until count).map { MAX_BAND_OPACITY - it.toDouble() / (count - 1) * (MAX_BAND_OPACITY - MIN_BAND_OPACITY) }
}

/** Longest contour the tool offers in a mode, in whole minutes. */
fun maxMinutesForMode(mode: IsochroneMode) = minOf(MAX_CONTOUR_MINUTES, maxDurationForMode(mode) / 60)

private val factory = GeometryFactory()

private fun ring(points: JsonArray): List<Coordinates> = points.map { p ->
    val pair = p.jsonArray
    Coordinates(pair[1].jsonPrimitive.double, pair[0].jsonPrimitive.double)
}

/** A GeoJSON `Polygon` or `MultiPolygon` as [Polygons]; anything else is empty. */
fun polygonsOf(geometry: IsochroneGeometry): Polygons = when (geometry.type) {
    "Polygon" -> listOf(geometry.coordinates.jsonArray.map { ring(it.jsonArray) })
    "MultiPolygon" -> geometry.coordinates.jsonArray.map { polygon -> polygon.jsonArray.map { ring(it.jsonArray) } }
    else -> emptyList()
}

private fun linearRing(points: List<Coordinates>): LinearRing =
    factory.createLinearRing(points.map { Coordinate(it.lng, it.lat) }.toTypedArray())

fun Polygons.toGeometry(): Geometry = factory.createMultiPolygon(
    map { rings -> factory.createPolygon(linearRing(rings[0]), rings.drop(1).map(::linearRing).toTypedArray()) }.toTypedArray(),
)

private fun Polygon.rings(): List<List<Coordinates>> =
    (listOf(exteriorRing) + (0 until numInteriorRing).map { getInteriorRingN(it) }).map { ring -> ring.coordinates.map { Coordinates(it.y, it.x) } }

fun Geometry.toPolygons(): Polygons = when (this) {
    is Polygon -> if (isEmpty) emptyList() else listOf(rings())
    is MultiPolygon -> (0 until numGeometries).flatMap { (getGeometryN(it) as Polygon).let { p -> if (p.isEmpty) emptyList() else listOf(p.rings()) } }
    else -> (0 until numGeometries).map(::getGeometryN).filter { it is Polygon || it is MultiPolygon }.flatMap { it.toPolygons() }
}

fun polygonsArea(polygons: Polygons) = polygons.sumOf(::polygonRingsArea)

private fun subtract(outer: Polygons, inner: Polygons): Polygons = outer.toGeometry().difference(inner.toGeometry()).toPolygons()

/** Nested contours cut into disjoint bands, innermost first, skipping contours with no geometry. */
fun toIsochroneBands(features: List<IsochroneFeature>, difference: (Polygons, Polygons) -> Polygons = ::subtract): List<IsochroneBand> {
    val contours = features.filter { it.geometry != null }.sortedBy { it.properties.durationSeconds }
    val opacities = bandOpacities(contours.size)
    var inner: Polygons? = null
    return contours.mapIndexedNotNull { index, contour ->
        val whole = polygonsOf(contour.geometry!!)
        // JTS can throw on self-intersecting input; keeping the whole contour leaves a band on the map, not a hole.
        val band = inner?.let { runCatching { difference(whole, it) }.getOrDefault(whole) } ?: whole
        inner = whole
        if (band.isEmpty()) return@mapIndexedNotNull null
        IsochroneBand(
            bucket = index,
            durationSeconds = contour.properties.durationSeconds,
            durationMinutes = contour.properties.durationMinutes,
            polygons = band,
            areaSquareMeters = polygonsArea(band),
            reachableAreaSquareMeters = polygonsArea(whole),
            opacity = opacities.getOrElse(index) { MIN_BAND_OPACITY },
            stops = contour.properties.stops,
        )
    }
}

/** The bands as drawn: outermost first, so the shortest contour sits on top. */
fun bandsOutermostFirst(bands: List<IsochroneBand>) = bands.asReversed()
