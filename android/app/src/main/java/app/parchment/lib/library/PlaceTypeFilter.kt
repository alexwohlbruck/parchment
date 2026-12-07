package app.parchment.lib.library

import app.parchment.types.Bookmark

// The web's lib/library/place-type-filter.ts.

/** Place type names keyed by icon name, as `/search/categories/place-types` serves them. */
typealias PlaceTypeLabels = Map<String, String>

data class PlaceTypeFacet(
    val key: String,
    val label: String,
    val icon: String,
    val iconPack: String,
    val color: String,
    val count: Int,
)

/** A place's type is the icon its row is drawn with. */
fun placeTypeKey(bookmark: Bookmark): String = frequentChipMeta(bookmark).icon

/** The types a list can be narrowed to; empty unless at least two would split it. */
fun placeTypeFacets(bookmarks: List<Bookmark>, labels: PlaceTypeLabels): List<PlaceTypeFacet> {
    val facets = LinkedHashMap<String, PlaceTypeFacet>()
    for (bookmark in bookmarks) {
        val key = placeTypeKey(bookmark)
        val label = labels[key]?.takeIf { it.isNotEmpty() } ?: continue
        val facet = facets[key]
        if (facet != null) {
            facets[key] = facet.copy(count = facet.count + 1)
            continue
        }
        val look = frequentChipMeta(bookmark)
        facets[key] = PlaceTypeFacet(key, label, look.icon, look.iconPack, look.color, 1)
    }
    if (facets.size < 2) return emptyList()
    return facets.values.sortedWith { a, b ->
        (b.count - a.count).takeIf { it != 0 } ?: localeCompare(a.label, b.label)
    }
}

/** Places of any selected type; every place when none is selected. */
fun filterByPlaceTypes(bookmarks: List<Bookmark>, selected: Collection<String>): List<Bookmark> {
    if (selected.isEmpty()) return bookmarks
    return bookmarks.filter { placeTypeKey(it) in selected }
}
