package app.parchment.lib.platform

import app.parchment.types.Bookmark
import app.parchment.types.Collection

/** Direct Share's collections (23f): the [count] holding the most saved places, ties in the Library's order; locked ones never. */
fun shareCollections(collections: List<Collection>, bookmarks: List<Bookmark>, count: Int = 3): List<Collection> {
    val sizes = bookmarks.flatMap { it.collectionIds.orEmpty() }.groupingBy { it }.eachCount()
    return collections.filter { !it.locked }.withIndex()
        .sortedWith(compareByDescending<IndexedValue<Collection>> { sizes[it.value.id] ?: 0 }.thenBy { it.index })
        .take(count)
        .map { it.value }
}
