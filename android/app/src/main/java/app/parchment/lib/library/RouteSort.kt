package app.parchment.lib.library

import app.parchment.types.SavedRoute

/** Name, last modified, or the route's length (`useLibrarySort` with RouteList's `distance` comparator). */
fun routeComparator(field: LibrarySortField): Comparator<SavedRoute> =
    if (field == LibrarySortField.Distance) compareBy { routeDistance(it) ?: 0.0 }
    else libraryComparator(field) { LibrarySortable(it.name, it.createdAt, it.updatedAt) }
