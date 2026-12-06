package app.parchment.services.search

import app.parchment.lib.api.ApiClient
import app.parchment.types.AutocompleteResponse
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

// The web's services/search/search.service.ts and categories.service.ts, online only: offline search comes with Offline maps.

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

class SearchService(private val api: ApiClient) {
    private val json = Json { explicitNulls = false }

    suspend fun autocomplete(query: String, center: Coordinates): AutocompleteResponse =
        api.get("/search?" + searchQuery(query, center, maxResults = null, autocomplete = true))

    /** A committed text search, with the one result it clearly means, if any. */
    suspend fun fullSearch(query: String, center: Coordinates, maxResults: Int): SearchResponse =
        api.get("/search?" + searchQuery(query, center, maxResults, autocomplete = false))

    suspend fun searchByCategory(body: CategorySearchBody): CategorySearchResponse =
        api.post("/search/category", json.encodeToString(body))

    suspend fun searchByBrand(body: BrandSearchBody): BrandSearchResponse =
        api.post("/search/brand", json.encodeToString(body))

    suspend fun categories(): List<CategoryResult> = api.get<CategoriesResponse>("/search/categories?maxResults=1000").categories

    private fun searchQuery(query: String, center: Coordinates, maxResults: Int?, autocomplete: Boolean): String = listOfNotNull(
        query.takeIf { it.isNotBlank() }?.let { "q=" + URLEncoder.encode(it, Charsets.UTF_8).replace("+", "%20") },
        "lat=${center.lat.plain()}",
        "lng=${center.lng.plain()}",
        "radius=$SEARCH_RADIUS_METRES",
        maxResults?.let { "maxResults=$it" },
        "autocomplete=$autocomplete",
    ).joinToString("&")

    private fun Double.plain() = String.format(Locale.ROOT, "%.6f", this)
}
