package app.parchment.lib.dataexport

import app.parchment.lib.directions.jsNumber
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

// The web's lib/data-export/export-format.ts: one self-describing JSON document per module, versioned so an importer
// can tell exactly what it is reading.

const val EXPORT_FORMAT = "parchment-export"
const val EXPORT_VERSION = 1

/** In the order the settings list shows them. */
enum class ExportModule(val id: String) {
    Library("library"),
    Routes("routes"),
    Vehicles("vehicles"),
    Preferences("preferences"),
    History("history"),
    Friends("friends"),
    Integrations("integrations"),
    OsmEdits("osmEdits"),
    Account("account");

    /** `osmEdits` → `osm-edits`, for file names. */
    val slug: String get() = id.replace(Regex("[A-Z]")) { "-" + it.value.lowercase() }

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id }
    }
}

data class ExportMeta(val exportedAt: String, val appVersion: String)

fun exportDocument(module: ExportModule, data: JsonElement, meta: ExportMeta) = JsonObject(
    linkedMapOf(
        "format" to JsonPrimitive(EXPORT_FORMAT),
        "version" to JsonPrimitive(EXPORT_VERSION),
        "module" to JsonPrimitive(module.id),
        "exportedAt" to JsonPrimitive(meta.exportedAt),
        "appVersion" to JsonPrimitive(meta.appVersion),
        "data" to data,
    ),
)

fun serializeDocument(document: JsonElement): String = prettyJson(document) + "\n"

class ExportFormatException(message: String) : Exception(message)

private val reader = Json { ignoreUnknownKeys = true }

/** A module document, refusing anything this version can't read. */
fun readExportDocument(text: String): Pair<ExportModule, JsonObject> {
    val document = runCatching { reader.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: throw ExportFormatException("Not JSON")
    fun field(key: String) = document[key] as? JsonPrimitive
    if (field("format")?.takeIf { it.isString }?.content != EXPORT_FORMAT) throw ExportFormatException("Not a Parchment export")
    val version = field("version")?.takeIf { !it.isString }?.doubleOrNull
    if (version == null || version > EXPORT_VERSION) throw ExportFormatException("Unsupported export version $version")
    val module = ExportModule.of(field("module")?.content) ?: throw ExportFormatException("Unknown module ${field("module")?.content}")
    if (document["data"] == null || document["data"] is JsonNull) throw ExportFormatException("Missing data")
    return module to document
}

/** `JSON.stringify(value, null, 2)`: two-space indent, empty containers inline, numbers as JavaScript writes them. */
fun prettyJson(value: JsonElement): String = StringBuilder().also { write(value, 0, it) }.toString()

private fun write(value: JsonElement, depth: Int, out: StringBuilder) {
    val pad = "  ".repeat(depth + 1)
    val close = "  ".repeat(depth)
    when {
        value is JsonArray && value.isNotEmpty() -> {
            out.append("[\n")
            value.forEachIndexed { i, item ->
                out.append(pad)
                write(item, depth + 1, out)
                out.append(if (i < value.size - 1) ",\n" else "\n")
            }
            out.append(close).append("]")
        }
        value is JsonObject && value.isNotEmpty() -> {
            out.append("{\n")
            value.entries.forEachIndexed { i, (key, item) ->
                out.append(pad).append(JsonPrimitive(key)).append(": ")
                write(item, depth + 1, out)
                out.append(if (i < value.size - 1) ",\n" else "\n")
            }
            out.append(close).append("}")
        }
        else -> out.append(compactJson(value))
    }
}

/** `JSON.stringify(value)`. */
fun compactJson(value: JsonElement): String = when (value) {
    is JsonNull -> "null"
    is JsonPrimitive -> when {
        value.isString -> value.toString()
        value.booleanOrNull != null -> value.content
        else -> value.doubleOrNull?.let { if (it.isFinite()) jsNumber(it) else "null" } ?: value.content
    }
    is JsonArray -> value.joinToString(",", "[", "]", transform = ::compactJson)
    is JsonObject -> value.entries.joinToString(",", "{", "}") { (key, item) -> "${JsonPrimitive(key)}:${compactJson(item)}" }
}
