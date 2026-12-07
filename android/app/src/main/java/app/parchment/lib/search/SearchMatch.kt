package app.parchment.lib.search

import app.parchment.lib.place.getResultPlaceRoute
import app.parchment.router.Route
import app.parchment.types.QueryIntent
import app.parchment.types.SearchResponse
import app.parchment.types.SearchResultType

// The web's lib/search/search-match.ts. Ask isn't offered, so a question always lists its results.

/** Where a committed search opens instead of its list: a filtered browse, the category or brand it names, or the one place it means. */
fun searchMatchRoute(response: SearchResponse): Route? {
    val intent = response.intent
    val browsed = intent?.category
    if (intent?.intent == QueryIntent.BROWSE && browsed != null) {
        return createSearchResultsRoute(categoryId = browsed.id, categoryName = browsed.name)
            .copy(filters = intentFilters(intent).mapKeys { (id, _) -> "f.$id" })
    }
    val match = response.match ?: return null
    val result = response.results.firstOrNull { it.id == match } ?: return null
    return when {
        result.type == SearchResultType.CATEGORY ->
            createSearchResultsRoute(categoryId = result.id, categoryName = result.title, categoryIconCategory = result.iconCategory)
        result.type == SearchResultType.BRAND -> {
            val brand = result.metadata.brand
            createBrandResultsRoute(brand?.brandKey ?: result.id, brand?.name ?: result.title)
        }
        isPlaceSearchResult(result) -> getResultPlaceRoute(result.metadata.place!!, result.title)
        else -> null
    }
}
