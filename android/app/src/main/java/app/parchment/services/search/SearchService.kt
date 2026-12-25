package app.parchment.services.search

import app.parchment.lib.api.ApiClient
import app.parchment.lib.offline.search.PackagePlaces
import app.parchment.lib.recents.RecentPlaceEntry
import app.parchment.lib.search.LocalSearch
import app.parchment.services.offline.OfflineEngine
import app.parchment.types.AutocompleteResponse
import app.parchment.types.AutocompleteResult
import app.parchment.types.BrandSearchResponse
import app.parchment.types.CategoriesResponse
import app.parchment.types.CategoryResult
import app.parchment.types.CategorySearchResponse
import app.parchment.types.Coordinates
import app.parchment.types.MapBounds
import app.parchment.types.SearchResponse
import java.net.URLEncoder
import java.util.Locale
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

// The web's services/search/search.service.ts and categories.service.ts.

const val SEARCH_RADIUS_METRES = 10_000

/** `POST /search/category`. [sort], [filter] and [tags] are 12b's server-side filters, sent only when set. */
@Serializable
data class CategorySearchBody(
    val presetId: String,
    val bounds: MapBounds?,
    val maxResults: Int,
    val offset: Int? = null,
    val sort: String? = null,
    val filter: Map<String, JsonElement>? = null,
    val tags: Map<String, String>? = null,
)

@Serializable
data class BrandSearchBody(
    val brandKey: String,
    val brandName: String? = null,
    val bounds: MapBounds? = null,
    val lat: Double? = null,
    val lng: Double? = null,
    val maxResults: Int,
)

class SearchService(
    private val api: ApiClient,
    private val engine: OfflineEngine? = null,
    private val what3words: (suspend (String) -> Coordinates?)? = null,
) {
    private val json = Json { explicitNulls = false }

    /**
     * What the device can find with no server (`searchLocally`): a typed point or three-word address, then saved and
     * recent places, then the saved areas' places, minus ids already listed.
     */
    suspend fun searchLocally(
        query: String,
        center: Coordinates,
        saved: List<LocalSearch.SavedPlace>,
        recents: List<RecentPlaceEntry>,
        limit: Int = LocalSearch.LIMIT,
    ): List<AutocompleteResult> {
        val dotted = LocalSearch.parseWhat3words(query)
        (dotted ?: LocalSearch.parseSpacedWhat3words(query))?.let { words ->
            what3words?.invoke(words)
                ?.takeIf { dotted != null || LocalSearch.isNearMap(it, center) }
                ?.let { return listOf(LocalSearch.what3wordsResult(words, it)) }
        }
        val results = LocalSearch.autocomplete(query, saved, recents, center, limit)
        if (results.firstOrNull()?.id?.startsWith("coords/") == true) return results
        if (results.size >= limit || engine?.hasRegions() != true) return results
        val listed = results.map { it.id }.toSet()
        val found = engine.search(query, center, limit).map(PackagePlaces::result).filter { it.id !in listed }
        return (results + found).take(limit)
    }

    /** [allowOffline] asks the server even while it reads as unreachable, for a search the user is waiting on. */
    suspend fun autocomplete(query: String, center: Coordinates, allowOffline: Boolean = false): AutocompleteResponse =
        api.get("/search?" + searchQuery(query, center, maxResults = null, autocomplete = true), allowOffline = allowOffline)

    /** A committed text search, with the one result it clearly means, if any. */
    suspend fun fullSearch(query: String, center: Coordinates, maxResults: Int, allowOffline: Boolean = false): SearchResponse =
        api.get("/search?" + searchQuery(query, center, maxResults, autocomplete = false), allowOffline = allowOffline)

    suspend fun searchByCategory(body: CategorySearchBody): CategorySearchResponse =
        api.post("/search/category", json.encodeToString(body))

    suspend fun searchByBrand(body: BrandSearchBody): BrandSearchResponse =
        api.post("/search/brand", json.encodeToString(body))

    suspend fun categories(): List<CategoryResult> = api.get<CategoriesResponse>("/search/categories?maxResults=1000").categories

    private fun searchQuery(query: String, center: Coordinates, maxResults: Int?, autocomplete: Boolean): String = listOfNotNull(
        query.takeIf { it.isNotBlank() }?.let { "q=" + URLEncoder.encode(it, Charsets.UTF_8.name()).replace("+", "%20") },
        "lat=${center.lat.plain()}",
        "lng=${center.lng.plain()}",
        "radius=$SEARCH_RADIUS_METRES",
        maxResults?.let { "maxResults=$it" },
        "autocomplete=$autocomplete",
    ).joinToString("&")

    private fun Double.plain() = String.format(Locale.ROOT, "%.6f", this)
}
