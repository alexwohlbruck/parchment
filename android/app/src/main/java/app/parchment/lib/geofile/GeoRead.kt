package app.parchment.lib.geofile

import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.w3c.dom.Element

// The web's lib/geo-file/geo-read.ts and wkt.ts (`fromWkt`), with KML and GPX read the way @tmcw/togeojson reads them.

/** Roughly 4 MB of GeoJSON: beyond this a canvas stops being pleasant to open, and every save ships it again. */
const val MAX_IMPORT_BYTES = 4 * 1024 * 1024

/** [key] names the message under `canvases.import.errors`. */
class GeoImportError(val key: String) : Exception(key)

data class GeoImportResult(val collection: JsonObject, val format: GeoFormat, val filename: String, val properties: List<String>)

private val EXTENSION_FORMATS = mapOf("json" to GeoFormat.GeoJson, "geojson" to GeoFormat.GeoJson, "kml" to GeoFormat.Kml, "kmz" to GeoFormat.Kml, "gpx" to GeoFormat.Gpx, "csv" to GeoFormat.Csv, "tsv" to GeoFormat.Csv)

fun formatFromFilename(filename: String): GeoFormat? = EXTENSION_FORMATS[filename.substringAfterLast('.', "").lowercase()]

/** A file's name without its extension, for naming the layer it becomes. */
fun baseName(filename: String) = filename.substringAfterLast('/').let { if ('.' in it) it.substringBeforeLast('.') else it }

private fun geometry(type: String, coordinates: JsonElement) = JsonObject(mapOf("type" to JsonPrimitive(type), "coordinates" to coordinates))

private fun feature(geometry: JsonObject?, properties: Map<String, JsonElement>) = JsonObject(
    mapOf("type" to JsonPrimitive("Feature"), "geometry" to (geometry ?: kotlinx.serialization.json.JsonNull), "properties" to JsonObject(properties)),
)

private fun collection(features: List<JsonObject>) = JsonObject(mapOf("type" to JsonPrimitive("FeatureCollection"), "features" to JsonArray(features)))

private fun position(values: List<Double>) = JsonArray(values.map(::JsonPrimitive))

private fun toCollection(value: JsonElement): JsonObject {
    val node = value as? JsonObject ?: throw GeoImportError("notGeoJson")
    val type = (node["type"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: throw GeoImportError("notGeoJson")
    return when {
        type == "FeatureCollection" && node["features"] is JsonArray -> node
        type == "Feature" -> collection(listOf(node))
        else -> collection(listOf(feature(node, emptyMap())))
    }
}

private val LAT_KEYS = listOf("latitude", "lat", "y")
private val LNG_KEYS = listOf("longitude", "lng", "lon", "long", "x")
private val WKT_KEYS = listOf("wkt", "geometry", "geom", "the_geom")

/** A small RFC 4180 reader: quoted fields, doubled quotes inside them, and newlines within a quoted field. */
fun parseDelimited(text: String, delimiter: Char = ','): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    var row = mutableListOf<String>()
    val field = StringBuilder()
    var quoted = false
    var i = 0
    while (i < text.length) {
        val c = text[i]
        if (quoted) {
            if (c == '"') {
                if (text.getOrNull(i + 1) == '"') {
                    field.append('"')
                    i++
                } else quoted = false
            } else field.append(c)
        } else when (c) {
            '"' -> quoted = true
            delimiter -> { row += field.toString(); field.clear() }
            '\n', '\r' -> {
                if (c == '\r' && text.getOrNull(i + 1) == '\n') i++
                row += field.toString()
                rows += row
                row = mutableListOf()
                field.clear()
            }
            else -> field.append(c)
        }
        i++
    }
    if (field.isNotEmpty() || row.isNotEmpty()) {
        row += field.toString()
        rows += row
    }
    return rows.filter { r -> r.any { it.isNotBlank() } }
}

private fun findColumn(headers: List<String>, candidates: List<String>): Int {
    val normalised = headers.map { it.trim().lowercase() }
    return candidates.firstNotNullOfOrNull { c -> normalised.indexOf(c).takeIf { it >= 0 } } ?: -1
}

private fun pointFrom(latText: String?, lngText: String?): JsonObject? {
    if (latText.isNullOrBlank() || lngText.isNullOrBlank()) return null
    val lat = latText.trim().toDoubleOrNull()?.takeIf { it.isFinite() } ?: return null
    val lng = lngText.trim().toDoubleOrNull()?.takeIf { it.isFinite() } ?: return null
    if (kotlin.math.abs(lat) > 90 || kotlin.math.abs(lng) > 180) return null
    return geometry("Point", position(listOf(lng, lat)))
}

private val NUMBER = "[-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?"
private val COORDINATE = Regex("($NUMBER)\\s+($NUMBER)(?:\\s+($NUMBER))?(?:\\s+$NUMBER)?")
private val WKT = Regex("^\\s*([A-Za-z]+)\\s*(?:ZM|Z|M)?\\s*(\\(.*\\))\\s*$", RegexOption.DOT_MATCHES_ALL)

/** A WKT geometry as GeoJSON, or null for anything not understood. */
fun fromWkt(text: String): JsonObject? {
    val match = WKT.find(text) ?: return null
    val type = match.groupValues[1].uppercase()
    val nested = runCatching {
        Json.parseToJsonElement(
            match.groupValues[2]
                .replace(COORDINATE) { m -> "[${m.groupValues[1]},${m.groupValues[2]}${m.groupValues[3].takeIf { it.isNotEmpty() }?.let { ",$it" } ?: ""}]" }
                .replace('(', '[').replace(')', ']'),
        ) as JsonArray
    }.getOrNull() ?: return null
    return when (type) {
        "POINT" -> nested.firstOrNull()?.let { geometry("Point", it) }
        "MULTIPOINT" -> geometry("MultiPoint", JsonArray(nested.map { p -> ((p as? JsonArray)?.firstOrNull() as? JsonArray) ?: p }))
        "LINESTRING" -> geometry("LineString", nested)
        "MULTILINESTRING" -> geometry("MultiLineString", nested)
        "POLYGON" -> geometry("Polygon", nested)
        "MULTIPOLYGON" -> geometry("MultiPolygon", nested)
        else -> null
    }
}

private fun csvToCollection(text: String, delimiter: Char): JsonObject {
    val rows = parseDelimited(text, delimiter)
    if (rows.size < 2) throw GeoImportError("csvEmpty")
    val headers = rows[0]
    val latIndex = findColumn(headers, LAT_KEYS)
    val lngIndex = findColumn(headers, LNG_KEYS)
    val wktIndex = findColumn(headers, WKT_KEYS)
    val hasPoints = latIndex >= 0 && lngIndex >= 0
    if (!hasPoints && wktIndex < 0) throw GeoImportError("csvNoCoordinates")
    val geometryColumns = setOf(latIndex, lngIndex, wktIndex)
    val features = rows.drop(1).mapNotNull { cells ->
        val geometry = (if (wktIndex >= 0) cells.getOrNull(wktIndex)?.takeIf { it.isNotBlank() }?.let(::fromWkt) else null)
            ?: (if (hasPoints) pointFrom(cells.getOrNull(latIndex), cells.getOrNull(lngIndex)) else null)
            ?: return@mapNotNull null
        val properties = linkedMapOf<String, JsonElement>()
        headers.forEachIndexed { i, header ->
            val key = header.trim()
            if (i !in geometryColumns && key.isNotEmpty()) properties[key] = JsonPrimitive(cells.getOrNull(i) ?: "")
        }
        feature(geometry, properties)
    }
    if (features.isEmpty()) throw GeoImportError("csvNoRows")
    return collection(features)
}

private val DOCTYPE = Regex("<!DOCTYPE", RegexOption.IGNORE_CASE)

/** Doctypes are refused outright: Android's parser has no `disallow-doctype-decl` feature to do it for us. */
private fun parseXml(text: String, error: String): Element = runCatching {
    require(!DOCTYPE.containsMatchIn(text))
    val factory = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        isExpandEntityReferences = false
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
    }
    factory.newDocumentBuilder().parse(text.trim().byteInputStream()).documentElement
}.getOrElse { throw GeoImportError(error) }

private fun Element.children(name: String): List<Element> = (0 until childNodes.length).map { childNodes.item(it) }
    .filterIsInstance<Element>().filter { (it.localName ?: it.nodeName) == name }

private fun Element.descendants(name: String): List<Element> {
    val nodes = getElementsByTagNameNS("*", name).takeIf { it.length > 0 } ?: getElementsByTagName(name)
    return (0 until nodes.length).map { nodes.item(it) as Element }
}

private fun Element.childText(name: String): String? = children(name).firstOrNull()?.textContent?.trim()?.takeIf { it.isNotEmpty() }

private fun kmlCoordinates(element: Element?): List<JsonArray> = element?.childText("coordinates").orEmpty()
    .split(Regex("\\s+")).filter { it.isNotEmpty() }
    .mapNotNull { tuple -> tuple.split(',').mapNotNull { it.toDoubleOrNull() }.takeIf { it.size >= 2 }?.let(::position) }

private fun kmlGeometries(element: Element): List<JsonObject> = (0 until element.childNodes.length).map { element.childNodes.item(it) }
    .filterIsInstance<Element>().flatMap { child ->
        when (child.localName ?: child.nodeName) {
            "Point" -> kmlCoordinates(child).firstOrNull()?.let { listOf(geometry("Point", it)) }.orEmpty()
            "LineString" -> kmlCoordinates(child).takeIf { it.size >= 2 }?.let { listOf(geometry("LineString", JsonArray(it))) }.orEmpty()
            "Polygon" -> {
                val rings = (child.children("outerBoundaryIs") + child.children("innerBoundaryIs")).mapNotNull { boundary ->
                    kmlCoordinates(boundary.children("LinearRing").firstOrNull()).takeIf { it.size >= 4 }?.let(::JsonArray)
                }
                if (rings.isEmpty()) emptyList() else listOf(geometry("Polygon", JsonArray(rings)))
            }
            "MultiGeometry" -> kmlGeometries(child)
            else -> emptyList()
        }
    }

/** Several parts of one kind become its Multi- type; mixed kinds a GeometryCollection. */
private fun combine(parts: List<JsonObject>): JsonObject? {
    if (parts.size <= 1) return parts.firstOrNull()
    val type = (parts[0]["type"] as JsonPrimitive).content
    if (parts.all { (it["type"] as JsonPrimitive).content == type } && type in setOf("Point", "LineString", "Polygon")) {
        return geometry("Multi$type", JsonArray(parts.map { it["coordinates"]!! }))
    }
    return JsonObject(mapOf("type" to JsonPrimitive("GeometryCollection"), "geometries" to JsonArray(parts)))
}

private fun kmlToCollection(root: Element): JsonObject = collection(root.descendants("Placemark").map { placemark ->
    val properties = linkedMapOf<String, JsonElement>()
    placemark.childText("name")?.let { properties["name"] = JsonPrimitive(it) }
    placemark.childText("description")?.let { properties["description"] = JsonPrimitive(it) }
    placemark.children("ExtendedData").forEach { extended ->
        extended.descendants("Data").forEach { data -> data.getAttribute("name").takeIf { it.isNotEmpty() }?.let { properties[it] = JsonPrimitive(data.childText("value").orEmpty()) } }
        extended.descendants("SimpleData").forEach { data -> data.getAttribute("name").takeIf { it.isNotEmpty() }?.let { properties[it] = JsonPrimitive(data.textContent.trim()) } }
    }
    feature(combine(kmlGeometries(placemark)), properties)
})

private fun gpxPoint(point: Element): JsonArray? {
    val lat = point.getAttribute("lat").toDoubleOrNull() ?: return null
    val lon = point.getAttribute("lon").toDoubleOrNull() ?: return null
    val ele = point.childText("ele")?.toDoubleOrNull()
    return position(listOfNotNull(lon, lat, ele))
}

private fun gpxProperties(element: Element): Map<String, JsonElement> = listOf("name", "desc", "cmt", "type", "time").mapNotNull { key ->
    element.childText(key)?.let { key to JsonPrimitive(it) }
}.toMap()

private fun gpxToCollection(root: Element): JsonObject {
    val features = mutableListOf<JsonObject>()
    root.children("trk").forEach { track ->
        val lines = track.children("trkseg").map { seg -> seg.children("trkpt").mapNotNull(::gpxPoint) }.filter { it.size >= 2 }
        val geometry = when (lines.size) {
            0 -> null
            1 -> geometry("LineString", JsonArray(lines[0]))
            else -> geometry("MultiLineString", JsonArray(lines.map(::JsonArray)))
        }
        features += feature(geometry, gpxProperties(track))
    }
    root.children("rte").forEach { route ->
        val points = route.children("rtept").mapNotNull(::gpxPoint)
        features += feature(points.takeIf { it.size >= 2 }?.let { geometry("LineString", JsonArray(it)) }, gpxProperties(route))
    }
    root.children("wpt").forEach { point -> features += feature(gpxPoint(point)?.let { geometry("Point", it) }, gpxProperties(point)) }
    return collection(features)
}

/** Every property name on any feature, in first-seen order. */
fun collectPropertyNames(collection: JsonObject): List<String> =
    (collection["features"] as? JsonArray).orEmpty().flatMap { ((it as? JsonObject)?.get("properties") as? JsonObject)?.keys.orEmpty() }.distinct()

/** Reads [text] as the format its [filename] names; features without a geometry are dropped. */
fun parseGeoData(text: String, filename: String, format: GeoFormat? = null): GeoImportResult {
    val resolved = format ?: formatFromFilename(filename) ?: throw GeoImportError("unsupportedFormat")
    val parsed = when (resolved) {
        GeoFormat.GeoJson -> toCollection(runCatching { Json.parseToJsonElement(text) }.getOrElse { throw GeoImportError("notGeoJson") })
        GeoFormat.Kml -> kmlToCollection(parseXml(text, "badKml"))
        GeoFormat.Gpx -> gpxToCollection(parseXml(text, "badGpx"))
        GeoFormat.Csv -> csvToCollection(text, if (filename.endsWith(".tsv")) '\t' else ',')
    }
    val kept = (parsed["features"] as? JsonArray).orEmpty().filter { (it as? JsonObject)?.get("geometry") is JsonObject }
    if (kept.isEmpty()) throw GeoImportError("noFeatures")
    val result = JsonObject(parsed + ("features" to JsonArray(kept)))
    return GeoImportResult(result, resolved, filename, collectPropertyNames(result))
}

/** A picked file's text with the size ceiling applied before and after converting, since a GPX track grows as GeoJSON. */
fun importGeoText(text: String, byteSize: Long, filename: String): GeoImportResult {
    if (byteSize > MAX_IMPORT_BYTES) throw GeoImportError("tooLarge")
    val result = parseGeoData(text, filename)
    if (result.collection.toString().length > MAX_IMPORT_BYTES) throw GeoImportError("tooLarge")
    return result
}

/** A file's bytes: a KMZ is unzipped to the KML inside it, then read as [importGeoText] reads text. */
fun importGeoBytes(bytes: ByteArray, filename: String): GeoImportResult {
    if (bytes.size > MAX_IMPORT_BYTES) throw GeoImportError("tooLarge")
    if (!filename.lowercase().endsWith(".kmz")) return importGeoText(bytes.decodeToString(), bytes.size.toLong(), filename)
    val kml = firstZipEntry(bytes, "kml") ?: throw GeoImportError("badKml")
    return importGeoBytes(kml, baseName(filename) + ".kml")
}

/** The first entry of a zip archive whose name ends in [extension], outside macOS's resource fork folder. */
fun firstZipEntry(archive: ByteArray, extension: String): ByteArray? = runCatching {
    java.util.zip.ZipInputStream(archive.inputStream()).use { zip ->
        generateSequence { zip.nextEntry }
            .firstOrNull { !it.isDirectory && it.name.lowercase().endsWith(".$extension") && !it.name.startsWith("__MACOSX/") }
            ?.let { zip.readBytes() }
    }
}.getOrNull()
