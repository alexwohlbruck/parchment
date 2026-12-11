package app.parchment.services.library

import app.parchment.lib.api.ApiClient
import app.parchment.lib.libraryimport.ImportEntry
import app.parchment.lib.libraryimport.LatLng
import app.parchment.lib.libraryimport.ResolvedCandidate
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The web's `services/library/import.service.ts`: the server's `library/import` routes. */
class LibraryImportService(private val api: ApiClient) {
    enum class NoteOutcome(val id: String) {
        Noted("noted"), Mapped("mapped"), AlreadyNoted("already-noted"), NoAccount("no-account"), Failed("failed");

        companion object {
            fun of(id: String?) = entries.firstOrNull { it.id == id } ?: Failed
        }
    }

    data class Guide(val name: String?, val places: List<ResolvedCandidate>)

    suspend fun resolve(places: List<ImportEntry>, near: LatLng?): List<ResolvedCandidate> {
        val body = buildMap<String, JsonElement> {
            put("places", JsonArray(places.map { it.candidate() }))
            near?.let { put("near", JsonObject(mapOf("lat" to JsonPrimitive(it.lat), "lng" to JsonPrimitive(it.lng)))) }
        }
        return api.post<List<JsonElement>>("library/import/resolve", JsonObject(body).toString()).mapNotNull(ResolvedCandidate::from)
    }

    suspend fun appleGuide(url: String): Guide {
        val body = JsonObject(mapOf("url" to JsonPrimitive(url))).toString()
        val guide = api.json.parseToJsonElement(api.request("POST", "library/import/apple-guide", body, timeoutMs = 180_000).body) as JsonObject
        val name = (guide["name"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        return Guide(name, (guide["places"] as? JsonArray).orEmpty().mapNotNull(ResolvedCandidate::from))
    }

    suspend fun leaveNotes(places: List<Triple<String, Double, Double>>): List<NoteOutcome> {
        val body = JsonObject(mapOf("places" to JsonArray(places.map { (name, lat, lng) ->
            JsonObject(mapOf("name" to JsonPrimitive(name), "lat" to JsonPrimitive(lat), "lng" to JsonPrimitive(lng)))
        }))).toString()
        val response = api.json.parseToJsonElement(api.request("POST", "library/import/notes", body, timeoutMs = 120_000).body) as JsonObject
        return (response["outcomes"] as? JsonArray).orEmpty().map { NoteOutcome.of((it as? JsonPrimitive)?.content) }
    }

    companion object {
        /** How many places the server resolves per request. */
        const val RESOLVE_BATCH = 25

        /** How many notes one request may leave. */
        const val NOTE_BATCH = 20
    }
}
