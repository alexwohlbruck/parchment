package app.parchment.lib.recents

import app.parchment.lib.place.getPlaceRoute
import app.parchment.router.Route

/** A place or a search, as one interleaved row. */
sealed interface RecentItem {
    val at: Long
    val identity: String
    val route: Route

    class PlaceItem(val entry: RecentPlaceEntry) : RecentItem {
        override val at = entry.at
        override val identity = recentPlaceIdentity(entry)
        override val route get() = getPlaceRoute(entry.id)
    }

    class SearchItem(val entry: RecentSearchEntry) : RecentItem {
        override val at = entry.at
        override val identity = recentSearchIdentity(entry)
        override val route get() = recentSearchRoute(entry)
    }
}

/** The most recents search shows in one group. */
const val RECENT_SUGGESTION_LIMIT = 8

/** Places and searches merged, newest first, keeping those whose label passes [matches]: a search's query, a place's title or subtitle. */
fun mergeRecentItems(
    places: List<RecentPlaceEntry>,
    searches: List<RecentSearchEntry>,
    matches: (String) -> Boolean = { true },
): List<RecentItem> =
    (searches.filter { matches(it.query) }.map(RecentItem::SearchItem) +
        places.filter { matches(it.title) || matches(it.subtitle.orEmpty()) }.map(RecentItem::PlaceItem))
        .sortedByDescending { it.at }

/** The recents a typed [query] lists: labels containing it, ignoring case, but not exactly it. */
fun matchingRecentItems(query: String, places: List<RecentPlaceEntry>, searches: List<RecentSearchEntry>): List<RecentItem> {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return emptyList()
    return mergeRecentItems(places, searches) { label -> label.lowercase().let { it.contains(q) && it != q } }
}
