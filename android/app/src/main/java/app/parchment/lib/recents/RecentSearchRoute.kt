package app.parchment.lib.recents

import app.parchment.lib.search.categoryIdTitle
import app.parchment.lib.search.createBrandResultsRoute
import app.parchment.lib.search.createSearchResultsRoute
import app.parchment.router.Route
import app.parchment.types.CategoryResult

// `recentSearchRoute` from the web's services/place/place-display.ts.

/** A category re-runs that category, a brand that brand, an Ask question reopens its conversation, anything else the query. */
fun recentSearchRoute(entry: RecentSearchEntry): Route {
    val categoryId = entry.categoryId
    val brandKey = entry.brandKey
    return when {
        entry.kind == RecentSearchKind.CATEGORY && categoryId != null ->
            createSearchResultsRoute(categoryId = categoryId, categoryName = entry.query, categoryIconCategory = entry.iconCategory)
        entry.kind == RecentSearchKind.BRAND && brandKey != null -> createBrandResultsRoute(brandKey, entry.brandName)
        entry.kind == RecentSearchKind.ASK -> Route.Ask(question = entry.query, thread = entry.threadId)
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

/**
 * What a committed search records (`performSearch`): a category with its icon from the route or [category], a brand with
 * [brandLogoUrl] once its header has it, else the trimmed text. Null for an empty query.
 */
fun committedSearchEntry(
    route: Route.SearchResults,
    category: CategoryResult? = null,
    brandLogoUrl: String? = null,
    now: Long = System.currentTimeMillis(),
): RecentSearchEntry? {
    val categoryId = route.categoryId?.trim()?.takeIf { it.isNotEmpty() }
    val brandKey = route.brandKey?.trim()?.takeIf { it.isNotEmpty() }
    return when {
        categoryId != null -> RecentSearchEntry(
            query = route.categoryName ?: category?.name ?: categoryIdTitle(categoryId),
            at = now,
            kind = RecentSearchKind.CATEGORY,
            categoryId = categoryId,
            iconName = category?.iconName,
            iconPack = category?.iconPack,
            iconCategory = route.categoryIconCategory ?: category?.iconCategory,
        )
        brandKey != null -> {
            val name = route.brandName?.trim()?.takeIf { it.isNotEmpty() } ?: brandKey
            RecentSearchEntry(query = name, at = now, kind = RecentSearchKind.BRAND, brandKey = brandKey, brandName = name, brandLogoUrl = brandLogoUrl, iconName = "Store")
        }
        else -> route.query?.trim()?.takeIf { it.isNotEmpty() }?.let { RecentSearchEntry(query = it, at = now, kind = RecentSearchKind.TEXT) }
    }
}

/** Keeps the icon and logo [previous] recorded for the same search when this run doesn't know them yet. */
fun RecentSearchEntry.keepingLook(previous: RecentSearchEntry?): RecentSearchEntry {
    if (previous == null || recentSearchIdentity(previous) != recentSearchIdentity(this)) return this
    return copy(
        iconName = iconName ?: previous.iconName,
        iconPack = iconPack ?: previous.iconPack,
        iconCategory = iconCategory ?: previous.iconCategory,
        brandLogoUrl = brandLogoUrl ?: previous.brandLogoUrl,
    )
}
