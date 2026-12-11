package app.parchment.lib.platform

import app.parchment.lib.recents.RecentSearchKind
import app.parchment.lib.recents.recentSearchIdentity
import app.parchment.lib.router.RoutePath
import app.parchment.router.Route
import app.parchment.types.Collection
import app.parchment.types.SavedCanvas
import app.parchment.types.SavedRoute
import app.parchment.lib.recents.RecentSearchEntry

/** One item the system's search shows: a name, what kind of thing it is, the page a tap opens. Names only, no notes. */
data class SystemSearchEntry(val id: String, val kind: Kind, val name: String, val path: String) {
    enum class Kind(val id: String) {
        Place("place"), Collection("collection"), Route("route"), Canvas("canvas"), Recent("recent");

        val labelKey get() = "platform.search.$id"
    }
}

const val SYSTEM_SEARCH_RECENT_LIMIT = 20

/** Saved places, unlocked collections, named routes and canvases, and the newest searches; archived items stay out. */
fun systemSearchEntries(
    snapshot: PlatformSnapshot,
    collections: List<Collection>,
    routes: List<SavedRoute>,
    canvases: List<SavedCanvas>,
    searches: List<RecentSearchEntry>,
): List<SystemSearchEntry> {
    if (!snapshot.signedIn) return emptyList()
    val places = snapshot.places.mapNotNull { place ->
        place.path?.let { SystemSearchEntry("place:${place.id}", SystemSearchEntry.Kind.Place, place.label, it) }
    }
    val lists = collections.filter { it.archivedAt == null && !it.locked }.mapNotNull { c ->
        c.name?.trim()?.ifEmpty { null }?.let { SystemSearchEntry("collection:${c.id}", SystemSearchEntry.Kind.Collection, it, RoutePath.format(Route.Collection(c.id))) }
    }
    val saved = routes.filter { it.archivedAt == null }.mapNotNull { r ->
        r.name?.trim()?.ifEmpty { null }?.let { SystemSearchEntry("route:${r.id}", SystemSearchEntry.Kind.Route, it, RoutePath.format(Route.RouteDetail(r.id))) }
    }
    val drawn = canvases.filter { it.archivedAt == null && !it.undecryptable }.mapNotNull { c ->
        c.name?.trim()?.ifEmpty { null }?.let { SystemSearchEntry("canvas:${c.id}", SystemSearchEntry.Kind.Canvas, it, RoutePath.format(Route.CanvasEditor(c.id))) }
    }
    return places + lists + saved + drawn + recentEntries(searches)
}

private fun recentEntries(searches: List<RecentSearchEntry>): List<SystemSearchEntry> =
    searches.sortedByDescending { it.at }.distinctBy(::recentSearchIdentity).mapNotNull { entry ->
        val query = entry.query.trim().ifEmpty { null } ?: return@mapNotNull null
        recentSearchRoute(entry, query)?.let { SystemSearchEntry("recent:${recentSearchIdentity(entry)}", SystemSearchEntry.Kind.Recent, query, RoutePath.format(it)) }
    }.take(SYSTEM_SEARCH_RECENT_LIMIT)

/** The results page a recent search opens again; Ask questions aren't searches. */
fun recentSearchRoute(entry: RecentSearchEntry, query: String = entry.query.trim()): Route? = when (entry.kind) {
    RecentSearchKind.ASK -> null
    RecentSearchKind.CATEGORY -> entry.categoryId?.let { Route.SearchResults(categoryId = it, categoryName = query, categoryIconCategory = entry.iconCategory) }
    RecentSearchKind.BRAND -> entry.brandKey?.let { Route.SearchResults(brandKey = it, brandName = entry.brandName ?: query) }
    else -> Route.SearchResults(query = query)
}
