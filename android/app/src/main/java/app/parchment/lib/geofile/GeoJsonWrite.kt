package app.parchment.lib.geofile

import app.parchment.lib.directions.jsNumber
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

// The KML and CSV halves of the web's lib/geo-file/geo-write.ts and wkt.ts, over GeoJSON as it is held.

enum class GeoFormat(val id: String, val extension: String, val mime: String) {
    GeoJson("geojson", "geojson", "application/geo+json"),
    Kml("kml", "kml", "application/vnd.google-earth.kml+xml"),
    Gpx("gpx", "gpx", "application/gpx+xml"),
    Csv("csv", "csv", "text/csv"),
}

private val STYLE_KEYS = setOf("stroke", "stroke-width", "stroke-opacity", "fill", "fill-opacity", "marker-color")

private fun escapeXml(value: String) = value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

private fun text(value: JsonElement?): String = when (value) {
    null, JsonNull -> ""
    is JsonPrimitive -> if (value.isString) value.content else value.doubleOrNull?.let(::jsNumber) ?: value.content
    else -> value.toString()
}

private fun JsonObject.props(): JsonObject = this["properties"] as? JsonObject ?: JsonObject(emptyMap())

private fun featureName(feature: JsonObject): String = with(feature.props()) {
    text(listOf("name", "title", "label").map { get(it) }.firstOrNull { it != null && it !is JsonNull })
}

private fun position(p: JsonElement) = (p as JsonArray).joinToString(",") { text(it) }
private fun coordinates(positions: JsonElement) = "<coordinates>${(positions as JsonArray).joinToString(" ", transform = ::position)}</coordinates>"

private fun kmlPolygon(rings: JsonElement): String {
    val all = rings as JsonArray
    return "<Polygon><outerBoundaryIs><LinearRing>${coordinates(all[0])}</LinearRing></outerBoundaryIs>" +
        all.drop(1).joinToString("") { "<innerBoundaryIs><LinearRing>${coordinates(it)}</LinearRing></innerBoundaryIs>" } + "</Polygon>"
}

private fun kmlGeometry(geometry: JsonObject): String {
    val c = geometry["coordinates"]
    return when ((geometry["type"] as? JsonPrimitive)?.content) {
        "Point" -> "<Point>${coordinates(JsonArray(listOf(c!!)))}</Point>"
        "LineString" -> "<LineString>${coordinates(c!!)}</LineString>"
        "Polygon" -> kmlPolygon(c!!)
        "MultiPoint" -> "<MultiGeometry>${(c as JsonArray).joinToString("") { "<Point>${coordinates(JsonArray(listOf(it)))}</Point>" }}</MultiGeometry>"
        "MultiLineString" -> "<MultiGeometry>${(c as JsonArray).joinToString("") { "<LineString>${coordinates(it)}</LineString>" }}</MultiGeometry>"
        "MultiPolygon" -> "<MultiGeometry>${(c as JsonArray).joinToString("", transform = ::kmlPolygon)}</MultiGeometry>"
        "GeometryCollection" -> "<MultiGeometry>${(geometry["geometries"] as JsonArray).joinToString("") { kmlGeometry(it as JsonObject) }}</MultiGeometry>"
        else -> ""
    }
}

private fun kmlColor(hex: JsonElement?, opacity: JsonElement? = null): String? {
    val value = (hex as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
    val match = Regex("^#([0-9a-fA-F]{6})$").find(value) ?: return null
    val (r, g, b) = listOf(0, 2, 4).map { match.groupValues[1].substring(it, it + 2) }
    val alpha = ((opacity as? JsonPrimitive)?.doubleOrNull ?: 1.0).coerceIn(0.0, 1.0).times(255).roundToInt()
    return "%02x".format(alpha) + "$b$g$r".lowercase()
}

private fun kmlStyle(properties: JsonObject): String {
    val parts = mutableListOf<String>()
    kmlColor(properties["marker-color"])?.let { parts += "<IconStyle><color>$it</color></IconStyle>" }
    kmlColor(properties["stroke"], properties["stroke-opacity"])?.let { line ->
        val width = properties["stroke-width"]?.takeIf { it !is JsonNull }?.let { "<width>${text(it)}</width>" }.orEmpty()
        parts += "<LineStyle><color>$line</color>$width</LineStyle>"
    }
    kmlColor(properties["fill"], properties["fill-opacity"])?.let { parts += "<PolyStyle><color>$it</color></PolyStyle>" }
    return if (parts.isEmpty()) "" else "<Style>${parts.joinToString("")}</Style>"
}

private fun kmlPlacemark(feature: JsonObject): String {
    val properties = feature.props()
    val name = featureName(feature)
    val data = properties.entries.filter { (key, value) -> key !in STYLE_KEYS && key != "name" && value !is JsonNull }
        .joinToString("") { (key, value) -> "<Data name=\"${escapeXml(key)}\"><value>${escapeXml(text(value))}</value></Data>" }
    return "<Placemark>" + (if (name.isNotEmpty()) "<name>${escapeXml(name)}</name>" else "") + kmlStyle(properties) +
        (if (data.isNotEmpty()) "<ExtendedData>$data</ExtendedData>" else "") + kmlGeometry(feature["geometry"] as JsonObject) + "</Placemark>"
}

private fun JsonObject.features(): List<JsonObject> = (this["features"] as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
private fun JsonObject.hasGeometry() = this["geometry"] is JsonObject

fun toKml(collection: JsonObject, name: String = ""): String =
    "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<kml xmlns=\"http://www.opengis.net/kml/2.2\"><Document>" +
        (if (name.isNotEmpty()) "<name>${escapeXml(name)}</name>" else "") +
        collection.features().filter { it.hasGeometry() }.joinToString("", transform = ::kmlPlacemark) + "</Document></kml>\n"

private fun pair(p: JsonElement) = (p as JsonArray).joinToString(" ") { text(it) }
private fun list(p: JsonElement) = "(${(p as JsonArray).joinToString(", ", transform = ::pair)})"
private fun rings(p: JsonElement) = "(${(p as JsonArray).joinToString(", ", transform = ::list)})"

fun toWkt(geometry: JsonObject): String {
    val c = geometry["coordinates"]
    return when ((geometry["type"] as? JsonPrimitive)?.content) {
        "Point" -> "POINT (${pair(c!!)})"
        "MultiPoint" -> "MULTIPOINT (${(c as JsonArray).joinToString(", ") { "(${pair(it)})" }})"
        "LineString" -> "LINESTRING ${list(c!!)}"
        "MultiLineString" -> "MULTILINESTRING ${rings(c!!)}"
        "Polygon" -> "POLYGON ${rings(c!!)}"
        "MultiPolygon" -> "MULTIPOLYGON (${(c as JsonArray).joinToString(", ", transform = ::rings)})"
        "GeometryCollection" -> "GEOMETRYCOLLECTION (${(geometry["geometries"] as JsonArray).joinToString(", ") { toWkt(it as JsonObject) }})"
        else -> ""
    }
}

private fun csvCell(value: JsonElement?): String {
    val cell = text(value)
    return if (Regex("[\",\\n\\r]").containsMatchIn(cell)) "\"${cell.replace("\"", "\"\"")}\"" else cell
}

private fun csvColumns(collection: JsonObject): List<String> {
    val columns = linkedSetOf<String>()
    for (feature in collection.features()) for ((key, value) in feature.props()) {
        if (key in STYLE_KEYS || value is JsonObject || value is JsonArray) continue
        columns += key
    }
    return columns.toList()
}

fun toCsv(collection: JsonObject): String {
    val columns = csvColumns(collection)
    val rows = collection.features().filter { it.hasGeometry() }.map { feature ->
        val geometry = feature["geometry"] as JsonObject
        val point = (geometry["coordinates"] as? JsonArray)?.takeIf { (geometry["type"] as? JsonPrimitive)?.content == "Point" }
        (columns.map { csvCell(feature.props()[it]) } + listOf(
            point?.let { text(it[1]) }.orEmpty(),
            point?.let { text(it[0]) }.orEmpty(),
            if (point != null) "" else csvCell(JsonPrimitive(toWkt(geometry))),
        )).joinToString(",")
    }
    val header = (columns.map { csvCell(JsonPrimitive(it)) } + listOf("latitude", "longitude", "wkt")).joinToString(",")
    return (listOf(header) + rows).joinToString("\n") + "\n"
}

private fun positions(element: JsonElement?): List<Position> = (element as? JsonArray)?.map { p -> (p as JsonArray).mapNotNull { (it as? JsonPrimitive)?.doubleOrNull } }.orEmpty()

/** A GeoJSON geometry in [GeoWrite]'s typed form, for GPX. */
fun geoGeometry(geometry: JsonObject): GeoGeometry? {
    val c = geometry["coordinates"]
    return when ((geometry["type"] as? JsonPrimitive)?.content) {
        "Point" -> GeoGeometry.Point((c as JsonArray).mapNotNull { (it as? JsonPrimitive)?.doubleOrNull })
        "MultiPoint" -> GeoGeometry.MultiPoint(positions(c))
        "LineString" -> GeoGeometry.LineString(positions(c))
        "MultiLineString" -> GeoGeometry.MultiLineString((c as JsonArray).map(::positions))
        "Polygon" -> GeoGeometry.Polygon((c as JsonArray).map(::positions))
        "MultiPolygon" -> GeoGeometry.MultiPolygon((c as JsonArray).map { poly -> (poly as JsonArray).map(::positions) })
        "GeometryCollection" -> GeoGeometry.GeometryCollection((geometry["geometries"] as JsonArray).mapNotNull { geoGeometry(it as JsonObject) })
        else -> null
    }
}

/** `writeGeoFile`: the collection as text in [format]. */
fun writeGeoFile(collection: JsonObject, format: GeoFormat, name: String = ""): String = when (format) {
    GeoFormat.Kml -> toKml(collection, name)
    GeoFormat.Csv -> toCsv(collection)
    GeoFormat.GeoJson -> collection.toString()
    GeoFormat.Gpx -> toGpx(
        collection.features().map { feature ->
            GeoFeature((feature["geometry"] as? JsonObject)?.let(::geoGeometry), feature.props().mapValues { (_, v) -> (v as? JsonPrimitive)?.let { p -> if (p.isString) p.content else p.doubleOrNull } })
        },
        name,
    )
}
