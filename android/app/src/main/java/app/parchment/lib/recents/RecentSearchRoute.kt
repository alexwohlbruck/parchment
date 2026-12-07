package app.parchment.lib.recents

import app.parchment.lib.search.createBrandResultsRoute
import app.parchment.lib.search.createSearchResultsRoute
import app.parchment.router.Route

// `recentSearchRoute` from the web's services/place/place-display.ts. Ask questions re-run as text until Ask exists.

/** A category re-runs that category, a brand that brand, anything else the query. */
fun recentSearchRoute(entry: RecentSearchEntry): Route {
    val categoryId = entry.categoryId
    val brandKey = entry.brandKey
    return when {
        entry.kind == RecentSearchKind.CATEGORY && categoryId != null ->
            createSearchResultsRoute(categoryId = categoryId, categoryName = entry.query, categoryIconCategory = entry.iconCategory)
        entry.kind == RecentSearchKind.BRAND && brandKey != null -> createBrandResultsRoute(brandKey, entry.brandName)
        else -> createSearchResultsRoute(query = entry.query)
    }
}

/** A recent search's icon (`recentSearchToDisplay`): its own, else a pin for a category, a store for a brand, history for text. */
fun recentSearchIcon(entry: RecentSearchEntry): Pair<String, String> {
    entry.iconName?.let { return it to (entry.iconPack ?: "lucide") }
    return when (entry.kind) {
        RecentSearchKind.CATEGORY -> "MapPin"
        RecentSearchKind.BRAND -> "Store"
        else -> "History"
    } to "lucide"
}
