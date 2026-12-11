package app.parchment.lib.library

import app.parchment.types.Collection

// The web's lib/library/collection-order.ts.

/** Position of each collection in the picker: the last one saved to first, the rest most recently updated first. */
fun collectionPickerOrder(collections: List<Collection>, lastSavedId: String?): Map<String, Int> =
    collectionPickerOrder(collections, lastSavedId, { it.id }, { it.updatedAt })

fun <T> collectionPickerOrder(
    collections: List<T>,
    lastSavedId: String?,
    id: (T) -> String,
    updatedAt: (T) -> String,
): Map<String, Int> {
    val ordered = collections.sortedWith { a, b ->
        when {
            id(a) == lastSavedId -> -1
            id(b) == lastSavedId -> 1
            else -> libraryTime(updatedAt(b)).compareTo(libraryTime(updatedAt(a)))
        }
    }
    return ordered.withIndex().associate { (index, row) -> id(row) to index }
}
