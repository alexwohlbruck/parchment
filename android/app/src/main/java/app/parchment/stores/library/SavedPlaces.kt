package app.parchment.stores.library

import android.util.Log
import app.parchment.lib.identity.CollectionPoint
import app.parchment.services.library.CollectionsService
import app.parchment.services.storage.AccountScope
import app.parchment.services.system.AppStrings
import app.parchment.stores.HistoryStore
import app.parchment.types.Bookmark
import app.parchment.types.Collection
import app.parchment.types.DecryptedPoint
import java.util.UUID
import kotlinx.coroutines.CancellationException

/**
 * Filing places in and out of collections across both kinds: bookmarks for shareable collections, sealed
 * points for private ones (the web's bookmarks.service.ts private-point paths).
 */
class SavedPlaces(
    private val accounts: AccountScope,
    private val collectionsService: CollectionsService,
    private val collections: CollectionsStore,
    private val bookmarks: BookmarksStore,
    private val points: PrivatePointsStore,
    private val history: HistoryStore,
    private val strings: AppStrings,
) {
    /** Remove from collection: a bookmark leaves it, a private point is deleted. Both undo. */
    suspend fun removeFromCollection(collection: Collection, place: Bookmark) {
        if (!collection.isPrivate) {
            bookmarks.get(place.id)?.let { bookmarks.removeFromCollections(it, listOf(collection.id)) }
            return
        }
        val point = points.points.value[collection.id]?.firstOrNull { it.id == place.id } ?: return
        try {
            deletePoint(collection, point)
            val args = mapOf("name" to point.name, "collection" to collections.displayName(collection))
            var current = point
            history.record(
                strings.t("history.removedFrom", args),
                strings.t("history.putBackIn", args),
                undo = { current = writePoint(collection, current.asPoint()) },
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't remove point ${point.id}", e)
            history.error(strings.t("services.bookmarks.removeFromCollectionError"))
        }
    }

    /** Seals [point] under a fresh id and saves it into [collection]. */
    suspend fun writePoint(collection: Collection, point: CollectionPoint): DecryptedPoint {
        val server = accounts.current.value?.server ?: error("No account open")
        val saved = collectionsService.createPoint(server, collection, UUID.randomUUID().toString(), point)
        points.add(saved)
        return saved
    }

    suspend fun deletePoint(collection: Collection, point: DecryptedPoint) {
        val server = accounts.current.value?.server ?: error("No account open")
        collectionsService.deletePoint(server, collection.id, point.id)
        points.remove(collection.id, point.id)
    }

    private companion object {
        const val TAG = "SavedPlaces"
    }
}

fun DecryptedPoint.asPoint() = CollectionPoint(externalIds, name, address, lat, lng, icon, iconPack, iconColor, frequentType)
