package app.parchment.services.library

import app.parchment.lib.geofile.GeoImportError
import app.parchment.lib.geofile.GeoImportResult
import app.parchment.lib.geofile.MAX_IMPORT_BYTES
import app.parchment.lib.geofile.importGeoText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import okhttp3.OkHttpClient
import okhttp3.Request

// The web's services/library/geo-url-import.service.ts, and the fetch behind a remote data layer's settings.

/** Reads geodata straight from a URL the user gave or a curated source points at; nothing goes through Parchment's server. */
class GeoUrlImportService(private val http: OkHttpClient) {
    private suspend fun fetch(url: String, limit: Long): String = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw GeoImportError("fetchFailed")
            val body = response.body ?: throw GeoImportError("fetchFailed")
            if (body.contentLength() > limit) throw GeoImportError("tooLarge")
            body.string()
        }
    }

    /** A link import: the format comes from the URL's extension, and the size ceiling applies. */
    suspend fun import(url: String): GeoImportResult {
        val filename = url.substringBefore('?').substringBefore('#').substringAfterLast('/').ifEmpty { url }
        val text = runCatching { fetch(url, MAX_IMPORT_BYTES.toLong()) }.getOrElse { throw it as? GeoImportError ?: GeoImportError("fetchFailed") }
        return withContext(Dispatchers.Default) { importGeoText(text, text.length.toLong(), filename) }
    }

    /** A remote layer's features, for reading its properties; none when it can't be read. */
    suspend fun features(url: String): List<JsonObject> = runCatching {
        val text = fetch(url, Long.MAX_VALUE)
        withContext(Dispatchers.Default) {
            (kotlinx.serialization.json.Json.parseToJsonElement(text) as? JsonObject)?.get("features")
                .let { it as? kotlinx.serialization.json.JsonArray }.orEmpty().filterIsInstance<JsonObject>()
        }
    }.getOrDefault(emptyList())
}
