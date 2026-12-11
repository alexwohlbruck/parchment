package app.parchment.lib.library

import app.parchment.lib.place.savedPlaceId
import app.parchment.types.Bookmark
import app.parchment.types.Collection

// The web's lib/library/collection-display.ts.

/** `ItemIcon` props: [color] is a theme colour id or a CSS colour. */
data class CollectionIcon(val icon: String?, val iconPack: String, val color: String)

/** A locked collection shows a lock, not its own icon. */
fun collectionIcon(collection: Collection): CollectionIcon {
    if (collection.locked) return CollectionIcon("Lock", "lucide", "parchment")
    return CollectionIcon(collection.icon, collection.iconPack ?: "lucide", collection.iconColor ?: "cobalt")
}

/**
 * Badges for a saved place: its collections newest first, else a plain bookmark.
 * [except] leaves out the collection being viewed, which every row would share.
 */
fun savedPlaceBadges(
    collectionIds: List<String>?,
    frequentType: String?,
    collectionsById: Map<String, Collection>,
    except: String? = null,
): List<CollectionIcon> {
    val collections = collectionIds.orEmpty().mapNotNull { collectionsById[it] }
    if (collections.isEmpty() && frequentType.isNullOrEmpty() && except.isNullOrEmpty()) {
        return listOf(CollectionIcon("Bookmark", "lucide", "cobalt"))
    }
    return collections.filter { it.id != except }.map(::collectionIcon)
}

/** `usePlaceBadges().forPlace`: the badges of the bookmark saving each place id, keyed by `savedPlaceId`. */
fun placeBadgesById(bookmarks: List<Bookmark>, collections: List<Collection>): Map<String, List<CollectionIcon>> {
    val byId = collections.associateBy { it.id }
    return bookmarks.mapNotNull { bookmark ->
        savedPlaceId(bookmark.externalIds)?.let { it to savedPlaceBadges(bookmark.collectionIds, bookmark.frequentType, byId) }
    }.toMap()
}
