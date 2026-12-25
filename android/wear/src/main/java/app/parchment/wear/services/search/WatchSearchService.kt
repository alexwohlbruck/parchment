package app.parchment.wear.services.search

import app.parchment.lib.api.ApiClient
import app.parchment.types.AutocompleteResponse
import app.parchment.types.CategorySearchResponse
import app.parchment.types.Coordinates
import app.parchment.types.MapBounds
import java.net.URLEncoder
import java.util.Locale
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** The watch's own search calls (31e), biased to its fix. */
class WatchSearchService(private val api: ApiClient) {
    /** `GET /search?autocomplete=true`. */
    suspend fun autocomplete(query: String, at: Coordinates): AutocompleteResponse {
        val q = URLEncoder.encode(query, Charsets.UTF_8.name()).replace("+", "%20")
        return api.get("/search?q=$q&lat=${at.lat.plain()}&lng=${at.lng.plain()}&radius=$RADIUS_M&autocomplete=true", timeoutMs = TIMEOUT_MS)
    }

    /** `POST /search/category` within [bounds]. */
    suspend fun category(presetId: String, bounds: MapBounds, max: Int): CategorySearchResponse {
        val body = buildJsonObject {
            put("presetId", presetId)
            putJsonObject("bounds") { put("north", bounds.north); put("south", bounds.south); put("east", bounds.east); put("west", bounds.west) }
            put("maxResults", max)
        }
        return api.decode(api.send("POST", "/search/category", body.toString(), timeoutMs = TIMEOUT_MS))
    }

    private fun Double.plain() = String.format(Locale.ROOT, "%.6f", this)

    private companion object {
        const val RADIUS_M = 10_000
        const val TIMEOUT_MS = 10_000L
    }
}
