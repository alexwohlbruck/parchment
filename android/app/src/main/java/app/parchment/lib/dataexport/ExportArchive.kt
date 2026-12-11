package app.parchment.lib.dataexport

import app.parchment.lib.geofile.toGpx
import app.parchment.lib.geofile.toKml
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

// The web's lib/data-export/export-archive.ts: an export laid out as files, and packed into one download.

enum class ExportFileFormat(val id: String, val mimeType: String) {
    Json("json", "application/json"),
    GeoJson("geojson", "application/geo+json"),
    Kml("kml", "application/vnd.google-earth.kml+xml"),
    Gpx("gpx", "application/gpx+xml"),
}

data class ExportFile(val path: String, val module: ExportModule, val format: ExportFileFormat, val content: String)

class ExportPackage(val bytes: ByteArray, val filename: String, val mimeType: String)

const val MANIFEST_PATH = "manifest.json"
const val ZIP_MIME_TYPE = "application/zip"

/** The exported modules, in their fixed order. */
fun exportedModules(data: Map<ExportModule, JsonElement>): List<ExportModule> = ExportModule.entries.filter { it in data }

private fun openFormatFiles(module: ExportModule, data: JsonElement): List<ExportFile> = when (module) {
    ExportModule.Library -> {
        val places = libraryPlaces(data as JsonObject)
        if ((places["features"] as JsonArray).isEmpty()) emptyList() else listOf(
            ExportFile("library-places.geojson", module, ExportFileFormat.GeoJson, compactJson(places)),
            ExportFile("library-places.kml", module, ExportFileFormat.Kml, toKml(places, "Saved places")),
        )
    }
    ExportModule.Routes -> {
        val tracks = routeTracks((data as JsonObject)["routes"] as? JsonArray ?: JsonArray(emptyList()))
        if (tracks.isEmpty()) emptyList() else listOf(ExportFile("routes.gpx", module, ExportFileFormat.Gpx, toGpx(tracks, "Saved routes")))
    }
    else -> emptyList()
}

/** One native JSON file per module, plus the open formats that fit it. */
fun exportFiles(data: Map<ExportModule, JsonElement>, meta: ExportMeta): List<ExportFile> = exportedModules(data).flatMap { module ->
    listOf(ExportFile("${module.slug}.json", module, ExportFileFormat.Json, serializeDocument(exportDocument(module, data.getValue(module), meta)))) +
        openFormatFiles(module, data.getValue(module))
}

fun exportManifest(
    data: Map<ExportModule, JsonElement>,
    files: List<ExportFile>,
    meta: ExportMeta,
    issues: List<ExportIssue> = emptyList(),
    failedModules: List<ExportModule> = emptyList(),
) = JsonObject(
    linkedMapOf(
        "format" to JsonPrimitive(EXPORT_FORMAT),
        "version" to JsonPrimitive(EXPORT_VERSION),
        "exportedAt" to JsonPrimitive(meta.exportedAt),
        "appVersion" to JsonPrimitive(meta.appVersion),
        "modules" to JsonArray(exportedModules(data).map { JsonPrimitive(it.id) }),
        "files" to JsonArray(files.map {
            JsonObject(linkedMapOf("path" to JsonPrimitive(it.path), "module" to JsonPrimitive(it.module.id), "format" to JsonPrimitive(it.format.id)))
        }),
        "issues" to JsonArray(issues.map { it.toJson() }),
        "failedModules" to JsonArray(failedModules.map { JsonPrimitive(it.id) }),
    ),
)

fun zipFiles(entries: List<Pair<String, String>>): ByteArray {
    val bytes = ByteArrayOutputStream()
    ZipOutputStream(bytes).use { zip ->
        zip.setLevel(6)
        entries.forEach { (path, content) ->
            zip.putNextEntry(ZipEntry(path))
            zip.write(content.toByteArray())
            zip.closeEntry()
        }
    }
    return bytes.toByteArray()
}

/** `YYYY-MM-DD` of an ISO timestamp in [zone], as dayjs formats it. */
fun exportDay(iso: String, zone: ZoneId = ZoneId.systemDefault()): String =
    runCatching { Instant.parse(iso).atZone(zone).toLocalDate().toString() }.getOrElse { iso.take(10) }

/**
 * A single file when that is all there is, otherwise a zip with a manifest listing every file, anything this device
 * couldn't decrypt, and any module that couldn't be fetched.
 */
fun packageExport(
    data: Map<ExportModule, JsonElement>,
    meta: ExportMeta,
    issues: List<ExportIssue> = emptyList(),
    failedModules: List<ExportModule> = emptyList(),
    zone: ZoneId = ZoneId.systemDefault(),
): ExportPackage {
    val files = exportFiles(data, meta)
    val modules = exportedModules(data)
    val date = exportDay(meta.exportedAt, zone)
    val name = if (modules.size == 1) "parchment-${modules[0].slug}-$date" else "parchment-export-$date"

    if (files.size == 1 && issues.isEmpty() && failedModules.isEmpty()) {
        val file = files[0]
        return ExportPackage(file.content.toByteArray(), "$name.${file.format.id}", file.format.mimeType)
    }
    val manifest = prettyJson(exportManifest(data, files, meta, issues, failedModules)) + "\n"
    return ExportPackage(zipFiles(listOf(MANIFEST_PATH to manifest) + files.map { it.path to it.content }), "$name.zip", ZIP_MIME_TYPE)
}
