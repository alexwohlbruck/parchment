package app.parchment.lib.geofile

import app.parchment.lib.directions.jsNumber
import java.text.Normalizer

// The GPX half of the web's lib/geo-file/geo-write.ts, and `geoFilename` from geo-format.ts.

/** `[lng, lat]` or `[lng, lat, elevation]`, as GeoJSON orders them. */
typealias Position = List<Double>

/** The GeoJSON geometries GPX can write. */
sealed interface GeoGeometry {
    data class Point(val coordinates: Position) : GeoGeometry
    data class MultiPoint(val coordinates: List<Position>) : GeoGeometry
    data class LineString(val coordinates: List<Position>) : GeoGeometry
    data class MultiLineString(val coordinates: List<List<Position>>) : GeoGeometry
    data class Polygon(val coordinates: List<List<Position>>) : GeoGeometry
    data class MultiPolygon(val coordinates: List<List<List<Position>>>) : GeoGeometry
    data class GeometryCollection(val geometries: List<GeoGeometry>) : GeoGeometry
}

/** A GeoJSON feature; [properties] keep JavaScript's `null` as Kotlin's. */
data class GeoFeature(val geometry: GeoGeometry?, val properties: Map<String, Any?> = emptyMap())

/** An ordered list of named points, which GPX keeps apart from tracks as a `<rte>`. */
data class GpxRoute(val name: String? = null, val points: List<GpxRoutePoint>)

data class GpxRoutePoint(val position: Position, val name: String? = null)

private fun escapeXml(value: String) = value
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")

private fun text(value: Any?): String = when (value) {
    null -> ""
    is Double -> jsNumber(value)
    else -> value.toString()
}

private fun featureName(feature: GeoFeature): String = with(feature.properties) { text(get("name") ?: get("title") ?: get("label")) }

private fun gpxPoint(tag: String, position: Position, inner: String = ""): String {
    val ele = position.getOrNull(2)?.let { "<ele>${jsNumber(it)}</ele>" }.orEmpty()
    return "<$tag lat=\"${jsNumber(position[1])}\" lon=\"${jsNumber(position[0])}\">$ele$inner</$tag>"
}

private fun gpxSegment(positions: List<Position>) = "<trkseg>${positions.joinToString("") { gpxPoint("trkpt", it) }}</trkseg>"

private data class GpxParts(val points: List<Position>, val segments: List<List<Position>>)

/** Points as waypoints, everything else as a track of one or more segments. */
private fun gpxParts(geometry: GeoGeometry): GpxParts = when (geometry) {
    is GeoGeometry.Point -> GpxParts(listOf(geometry.coordinates), emptyList())
    is GeoGeometry.MultiPoint -> GpxParts(geometry.coordinates, emptyList())
    is GeoGeometry.LineString -> GpxParts(emptyList(), listOf(geometry.coordinates))
    is GeoGeometry.MultiLineString -> GpxParts(emptyList(), geometry.coordinates)
    is GeoGeometry.Polygon -> GpxParts(emptyList(), geometry.coordinates)
    is GeoGeometry.MultiPolygon -> GpxParts(emptyList(), geometry.coordinates.flatten())
    is GeoGeometry.GeometryCollection -> geometry.geometries.map(::gpxParts).let { parts ->
        GpxParts(parts.flatMap { it.points }, parts.flatMap { it.segments })
    }
}

private fun gpxName(name: String?) = if (name.isNullOrEmpty()) "" else "<name>${escapeXml(name)}</name>"

private fun gpxRoute(route: GpxRoute): String =
    "<rte>${gpxName(route.name)}${route.points.joinToString("") { gpxPoint("rtept", it.position, gpxName(it.name)) }}</rte>"

fun toGpx(features: List<GeoFeature>, name: String = "", routes: List<GpxRoute> = emptyList()): String {
    val waypoints = mutableListOf<String>()
    val tracks = mutableListOf<String>()
    for (feature in features) {
        val geometry = feature.geometry ?: continue
        val title = featureName(feature)
        val label = if (title.isNotEmpty()) "<name>${escapeXml(title)}</name>" else ""
        val (points, segments) = gpxParts(geometry)
        points.forEach { waypoints += gpxPoint("wpt", it, label) }
        if (segments.isNotEmpty()) tracks += "<trk>$label${segments.joinToString("") { gpxSegment(it) }}</trk>"
    }
    // The schema orders waypoints, then routes, then tracks.
    return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
        "<gpx version=\"1.1\" creator=\"Parchment\" xmlns=\"http://www.topografix.com/GPX/1/1\">" +
        (if (name.isNotEmpty()) "<metadata><name>${escapeXml(name)}</name></metadata>" else "") +
        waypoints.joinToString("") +
        routes.joinToString("") { gpxRoute(it) } +
        tracks.joinToString("") +
        "</gpx>\n"
}

/** A file name from [name]: accents folded, lower case, runs of anything else as one hyphen. */
fun geoFilename(name: String, extension: String): String {
    val slug = Normalizer.normalize(name, Normalizer.Form.NFKD)
        .replace(Regex("[\\u0300-\\u036f]"), "")
        .lowercase()
        .replace(Regex("[^a-z0-9]+"), "-")
        .trim('-')
    return "${slug.ifEmpty { "parchment" }}.$extension"
}
