package app.parchment.lib.libraryimport

import app.parchment.lib.geofile.parseDelimited
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import java.util.zip.ZipInputStream

// The web's lib/library/import/google-takeout.ts and takeout-files.ts.

/** A file pulled out of a Takeout archive, or picked on its own. */
data class TakeoutFile(val path: String, val text: String)

class UnreadableArchiveException : Exception("Not a zip archive")

private fun isReadable(path: String) = path.substringAfterLast('.', "").lowercase() in setOf("csv", "json")

/** The CSV and JSON files in what the user picked: Takeout zips are opened, loose files read as they are. */
fun readTakeoutFiles(picked: List<Pair<String, ByteArray>>): List<TakeoutFile> = picked.flatMap { (name, bytes) ->
    if (name.lowercase().endsWith(".zip")) unzipReadable(bytes)
    else if (isReadable(name)) listOf(TakeoutFile(name, bytes.decodeToString())) else emptyList()
}

private fun unzipReadable(bytes: ByteArray): List<TakeoutFile> {
    val found = mutableListOf<TakeoutFile>()
    var entries = 0
    try {
        ZipInputStream(bytes.inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.forEach { entry ->
                entries++
                if (!entry.isDirectory && !entry.name.startsWith("__MACOSX/") && isReadable(entry.name)) {
                    found += TakeoutFile(entry.name, zip.readBytes().decodeToString())
                }
            }
        }
    } catch (e: java.io.IOException) {
        throw UnreadableArchiveException()
    }
    if (entries == 0) throw UnreadableArchiveException()
    return found
}

private fun fileName(path: String) = path.substringAfterLast('/')

private fun withoutExtension(name: String) = name.substringBeforeLast('.', name).ifEmpty { name }

private fun text(value: String?) = value?.trim()?.takeIf { it.isNotEmpty() }

private fun text(value: JsonElement?) = text((value as? JsonPrimitive)?.takeIf { it.isString }?.content)

private fun ImportEntry.withLink(link: String?): ImportEntry {
    val read = link?.let(::readGoogleMapsUrl) ?: return this
    return when {
        read.cid != null -> copy(googleCid = read.cid)
        read.lat != null && read.lng != null -> copy(lat = read.lat, lng = read.lng, pin = true)
        else -> this
    }
}

/** A saved list, `Saved/<list name>.csv` with Title, Note and URL columns. */
private fun readListCsv(file: TakeoutFile): ImportList? {
    val rows = parseDelimited(file.text.removePrefix("\uFEFF"))
    val header = rows.firstOrNull()?.map { it.trim().lowercase() }.orEmpty()
    val title = header.indexOf("title").takeIf { it >= 0 } ?: return null
    val url = header.indexOf("url").takeIf { it >= 0 } ?: return null
    val note = header.indexOf("note")
    fun cell(row: List<String>, index: Int) = text(row.getOrNull(index))
    val entries = rows.drop(1).mapIndexedNotNull { index, row ->
        val name = cell(row, title)
        val link = cell(row, url)
        if (name == null && link == null) return@mapIndexedNotNull null
        ImportEntry("${file.path}#$index", name ?: "", note = if (note >= 0) cell(row, note) else null).withLink(link)
    }
    return ImportList(file.path, withoutExtension(fileName(file.path)), ImportList.Kind.List, entries)
}

private fun point(feature: JsonObject): Pair<Double, Double>? {
    val coordinates = ((feature["geometry"] as? JsonObject)?.get("coordinates") as? JsonArray).orEmpty()
    val lng = (coordinates.getOrNull(0) as? JsonPrimitive)?.doubleOrNull ?: return null
    val lat = (coordinates.getOrNull(1) as? JsonPrimitive)?.doubleOrNull ?: return null
    // Takeout writes 0,0 for a starred place it has no position for.
    return if (lat == 0.0 && lng == 0.0) null else lat to lng
}

private fun JsonObject.props(): JsonObject = this["properties"] as? JsonObject ?: JsonObject(emptyMap())

/** One starred place, in the current `location` shape or the older `Location` one. */
private fun readStarred(feature: JsonObject, key: String): ImportEntry? {
    val props = feature.props()
    val location = (props["location"] ?: props["Location"]) as? JsonObject ?: JsonObject(emptyMap())
    val link = text(props["google_maps_url"]) ?: text(props["Google Maps URL"])
    val address = text(location["address"]) ?: text(location["Address"])
    val name = text(location["name"]) ?: text(location["Business Name"]) ?: text(props["Title"]) ?: address
    if (name == null && link == null) return null
    val entry = ImportEntry(key, name ?: "", address = address, note = text(props["Comment"])).withLink(link)
    return point(feature)?.let { (lat, lng) -> entry.copy(lat = lat, lng = lng) } ?: entry
}

private fun labelOf(name: String) = when (name.lowercase()) {
    "home" -> LabeledEntry.Label.Home
    "work" -> LabeledEntry.Label.Work
    else -> LabeledEntry.Label.Custom
}

private fun isReview(props: JsonObject) = "five_star_rating_published" in props || "review_text_published" in props || "questions" in props

private fun isTruthy(value: JsonElement?): Boolean = when (value) {
    null, JsonNull -> false
    is JsonPrimitive -> if (value.isString) value.content.isNotEmpty() else value.booleanOrNull ?: (value.doubleOrNull?.let { it != 0.0 } ?: true)
    else -> true
}

private val reader = Json { ignoreUnknownKeys = true }

private fun readFeatureCollection(file: TakeoutFile, lists: MutableList<ImportList>, labeled: MutableList<LabeledEntry>) {
    val parsed = runCatching { reader.parseToJsonElement(file.text) }.getOrNull() as? JsonObject ?: return
    if ((parsed["type"] as? JsonPrimitive)?.content != "FeatureCollection") return
    val features = (parsed["features"] as? JsonArray ?: return).filterIsInstance<JsonObject>().filter { !isReview(it.props()) }
    if (features.isEmpty()) return

    val isLabeled = features.all { !isTruthy(it.props()["google_maps_url"]) && text(it.props()["name"]) != null && text(it.props()["address"]) != null }
    if (isLabeled) {
        features.forEachIndexed { index, feature ->
            val (lat, lng) = point(feature) ?: return@forEachIndexed
            val name = text(feature.props()["name"])!!
            labeled += LabeledEntry(ImportEntry("${file.path}#$index", name, lat, lng, text(feature.props()["address"])), labelOf(name))
        }
        return
    }
    val entries = features.mapIndexedNotNull { index, feature -> readStarred(feature, "${file.path}#$index") }
    if (entries.isNotEmpty()) lists += ImportList(file.path, "", ImportList.Kind.Starred, entries)
}

/** Reads saved lists, starred places and labeled places from Takeout files, ignoring anything else. */
fun readGoogleTakeout(files: List<TakeoutFile>): ImportSource {
    val lists = mutableListOf<ImportList>()
    val labeled = mutableListOf<LabeledEntry>()
    for (file in files) {
        val name = fileName(file.path).lowercase()
        when {
            name.endsWith(".csv") -> readListCsv(file)?.takeIf { it.entries.isNotEmpty() }?.let(lists::add)
            name.endsWith(".json") -> readFeatureCollection(file, lists, labeled)
        }
    }
    return ImportSource(lists, labeled)
}
