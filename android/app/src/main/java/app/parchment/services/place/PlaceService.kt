package app.parchment.services.place

import app.parchment.lib.api.ApiClient
import app.parchment.services.storage.AccountScoped
import app.parchment.services.storage.AccountSession
import app.parchment.types.CategoryPaletteEntry
import app.parchment.types.Coordinates
import app.parchment.types.Place
import app.parchment.types.WidgetResponse
import java.net.URLEncoder
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.serialization.Serializable

@Serializable
private data class ReverseGeocodeResponse(val results: List<Place> = emptyList())

/** Place details through [cache], like the web's `place.service`: a request already in flight is joined, not repeated. */
class PlaceService(private val api: ApiClient, private val scope: CoroutineScope, val cache: PlaceCache = PlaceCache()) : AccountScoped {
    private val inFlight = mutableMapOf<String, Deferred<Place>>()

    fun cached(params: Map<String, String>): CachedPlace? = cache.get(buildPlaceCacheKey(params))

    /** Fetches and caches the place. Runs in the service's scope, so a caller that gives up doesn't cancel a joined request. */
    suspend fun fetch(params: Map<String, String>): Place {
        val key = buildPlaceCacheKey(params)
        val request = synchronized(inFlight) {
            inFlight.getOrPut(key) {
                scope.async {
                    try {
                        api.get<Place>("/places/details?" + query(params)).also { cache.set(key, it) }
                    } finally {
                        synchronized(inFlight) { inFlight.remove(key) }
                    }
                }
            }
        }
        return request.await()
    }

    /** `GET /places/widgets/<type>`: an async widget's data, or a further page of related places. */
    suspend fun widget(type: String, params: Map<String, String>): WidgetResponse =
        api.get("/places/widgets/${URLEncoder.encode(type, Charsets.UTF_8)}?" + query(params))

    /** The place at a point (`GET /geocoding/reverse`), for a dropped pin or a dragged stop. */
    suspend fun reverseGeocode(point: Coordinates): Place? =
        api.get<ReverseGeocodeResponse>("/geocoding/reverse?lat=${point.lat.plain()}&lng=${point.lng.plain()}&limit=1").results.firstOrNull()

    suspend fun categoryPalette(server: String): List<CategoryPaletteEntry> = api.get("/search/categories/palette", server)

    override suspend fun open(account: AccountSession) {}

    /** Places carry the user's bookmarks and the server's photo URLs. */
    override fun close() = cache.clear()

    private fun query(params: Map<String, String>) =
        params.entries.joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, Charsets.UTF_8).replace("+", "%20")}" }

    private fun Double.plain() = String.format(Locale.ROOT, "%.6f", this)
}
