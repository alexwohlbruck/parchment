package app.parchment.services.streetview

import app.parchment.lib.api.ApiClient
import app.parchment.lib.api.queryString
import app.parchment.lib.streetview.Lru
import app.parchment.lib.streetview.previewKey
import app.parchment.types.Coordinates
import app.parchment.types.StreetImageryPreview
import app.parchment.types.StreetImageryResponse

private const val PREVIEW_CACHE = 50

/**
 * `GET /places/street-imagery`: the nearest Mapillary image to a point, for the place peek and the Route preview.
 * Answers, empty ones included, are kept per server for the session, since the endpoint is rate-limited.
 */
class StreetImageryService(private val api: ApiClient) {
    private val cache = Lru<String, Pair<String, StreetImageryPreview?>>(PREVIEW_CACHE)

    /** The preview near [at], or null when there's none within 50 m. Throws on a failed request. */
    suspend fun preview(at: Coordinates): StreetImageryPreview? {
        val key = previewKey(at)
        val server = api.baseUrl
        cache[key]?.takeIf { it.first == server }?.let { return it.second }
        val preview = api.get<StreetImageryResponse>("/places/street-imagery?" + queryString("lat" to "${at.lat}", "lng" to "${at.lng}")).preview
        cache[key] = server to preview
        return preview
    }
}
