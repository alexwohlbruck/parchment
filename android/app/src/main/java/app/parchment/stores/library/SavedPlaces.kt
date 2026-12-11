package app.parchment.stores.library

import android.util.Log
import app.parchment.lib.api.ApiException
import app.parchment.lib.color.closestThemeColor
import app.parchment.lib.identity.CollectionPoint
import app.parchment.lib.library.CreateBookmarkParams
import app.parchment.lib.library.SavedState
import app.parchment.lib.library.bookmarkFields
import app.parchment.lib.library.isSamePlace
import app.parchment.services.library.CollectionsService
import app.parchment.services.storage.AccountScope
import app.parchment.services.system.AppStrings
import app.parchment.stores.HistoryStore
import app.parchment.stores.NoticeAction
import app.parchment.stores.place.colorFor
import app.parchment.types.Bookmark
import app.parchment.types.CategoryColors
import app.parchment.types.Collection
import app.parchment.types.DecryptedPoint
import app.parchment.types.Place
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/**
 * Filing places in and out of collections across both kinds, as the web's bookmarks.service.ts does: bookmarks
 * for shareable collections and frequents, sealed points for private collections. Every change confirms with Undo.
 */
class SavedPlaces(
    private val accounts: AccountScope,
    private val collectionsService: CollectionsService,
    private val collections: CollectionsStore,
    private val bookmarks: BookmarksStore,
    private val points: PrivatePointsStore,
    private val history: HistoryStore,
    private val strings: AppStrings,
    private val palette: () -> Map<String, CategoryColors>,
) {
    /** Opens a collection from a notice's View. */
    var onViewCollection: (String) -> Unit = {}

    /**
     * What a saved copy of [place] records (`placeFields`); null after an error notice when it can't be saved.
     * The colour is the category's light flavour snapped to a theme colour.
     */
    fun placeFields(place: Place, name: String? = null): CreateBookmarkParams? {
        if (place.externalIds.isEmpty()) return null.also { history.error(strings.t("services.bookmarks.saveErrorNoOsmId")) }
        val center = place.geometry?.value?.center ?: return null.also { history.error(strings.t("services.bookmarks.saveErrorNoCoordinates")) }
        val category = place.icon?.category
        val color = category?.let { palette().colorFor(it, dark = false) }
        return bookmarkFields(place, center, name, closestThemeColor(color).id)
    }

    /** The stored bookmark for a place: one with any matching provider id. */
    fun bookmarkFor(externalIds: Map<String, String>): Bookmark? = bookmarks.forPlace(externalIds)

    /** Collection id → the place's point there, among private collections decrypted this session. */
    fun privatePointsFor(externalIds: Map<String, String>): Map<String, DecryptedPoint> =
        points.points.value.mapNotNull { (id, list) -> list.firstOrNull { isSamePlace(externalIds, it.externalIds) }?.let { id to it } }.toMap()

    /** Decrypts every private collection this device can open (`loadPrivatePoints`). */
    suspend fun loadPrivatePoints() {
        collections.collections.value.filter { it.isPrivate && !it.locked }.forEach { points.load(it) }
    }

    /** `createBookmark`: files a new bookmark, recording it unless [silent]. */
    suspend fun createBookmark(fields: CreateBookmarkParams, collectionIds: List<String>, silent: Boolean = false): Bookmark? = try {
        val created = bookmarks.create(fields, collectionIds)
        rememberLastSaved(collectionIds)
        if (!silent) {
            bookmarks.recordChange(created.id, null, SavedState(created, collectionIds), action = viewAction(collectionIds.lastOrNull()))
        }
        created
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Couldn't save bookmark", e)
        history.error(strings.t("services.bookmarks.saveError"))
        null
    }

    /**
     * `updateBookmark`: null when the server deleted it (204) or on failure, which shows the error. [added] puts
     * View on the notice for the collection a place was just added to.
     */
    suspend fun updateBookmark(id: String, changes: Map<String, JsonElement>, collectionIds: List<String>? = null, added: String? = null, silent: Boolean = false): UpdateResult {
        val before = bookmarks.stateOf(id)
        return try {
            val updated = bookmarks.update(id, changes)
            rememberLastSaved(collectionIds)
            if (!silent) {
                val after = updated?.let { SavedState(it, collectionIds ?: before?.collectionIds.orEmpty()) }
                bookmarks.recordChange(id, before, after, action = if (updated != null) viewAction(added) else null)
            }
            UpdateResult.Done(updated)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't update bookmark $id", e)
            history.error(strings.t(if ((e as? ApiException)?.status == 404) "services.bookmarks.updateErrorNotFound" else "services.bookmarks.updateError"))
            UpdateResult.Failed
        }
    }

    /** A collection picker tap on a shareable collection, for a place that has a bookmark. */
    suspend fun toggleMembership(bookmark: Bookmark, collectionId: String): UpdateResult {
        val current = bookmarks.get(bookmark.id)?.collectionIds.orEmpty()
        val adding = collectionId !in current
        val next = if (adding) current + collectionId else current - collectionId
        return updateBookmark(bookmark.id, mapOf("collectionIds" to strings(next)), next, added = collectionId.takeIf { adding })
    }

    /** Saves into a private collection as a sealed point; a place already in it is left alone. */
    suspend fun saveToPrivateCollection(collection: Collection, fields: CreateBookmarkParams): DecryptedPoint? {
        points.load(collection).firstOrNull { isSamePlace(fields.externalIds, it.externalIds) }?.let { return it }
        return try {
            val point = writePoint(
                collection,
                CollectionPoint(fields.externalIds, fields.name, fields.address, fields.lat, fields.lng, fields.icon ?: "map-pin", fields.iconPack ?: "lucide", fields.iconColor ?: "cobalt"),
            )
            rememberLastSaved(listOf(collection.id))
            val args = mapOf("name" to point.name, "collection" to collections.displayName(collection))
            var current = point
            history.record(
                strings.t("history.savedTo", args),
                strings.t("history.removedFrom", args),
                undo = { deletePoint(collection, current) },
                redo = { current = writePoint(collection, current.asPoint()) },
                action = viewAction(collection.id),
            )
            point
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't save to private collection ${collection.id}", e)
            history.error(strings.t("services.bookmarks.saveError"))
            null
        }
    }

    /** Remove from collection: a bookmark leaves it, a private point is deleted. Both undo. */
    suspend fun removeFromCollection(collection: Collection, place: Bookmark) {
        if (!collection.isPrivate) {
            bookmarks.get(place.id)?.let { bookmarks.removeFromCollections(it, listOf(collection.id)) }
            return
        }
        points.points.value[collection.id]?.firstOrNull { it.id == place.id }?.let { removeFromPrivateCollection(collection, it) }
    }

    suspend fun removeFromPrivateCollection(collection: Collection, point: DecryptedPoint) {
        try {
            deletePoint(collection, point)
            val args = mapOf("name" to point.name, "collection" to collections.displayName(collection))
            var current = point
            history.record(
                strings.t("history.removedFrom", args),
                strings.t("history.putBackIn", args),
                undo = { current = writePoint(collection, current.asPoint()) },
                redo = { deletePoint(collection, current) },
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't remove point ${point.id}", e)
            history.error(strings.t("services.bookmarks.removeFromCollectionError"))
        }
    }

    /**
     * Marks a place as Home, Work, School or a custom frequent (`setFrequent`): tags its bookmark, or files a
     * standalone one in no collection. A custom frequent takes [name] as its label.
     */
    suspend fun setFrequent(fields: CreateBookmarkParams, type: String, name: String? = null): Bookmark? {
        val label = name?.trim()?.takeIf { it.isNotEmpty() }
        val existing = bookmarkFor(fields.externalIds)
        val before = existing?.let { bookmarks.stateOf(it.id) }
        val result = if (existing != null) {
            val changes = buildMap {
                put("frequentType", JsonPrimitive(type))
                label?.let { put("name", JsonPrimitive(it)) }
            }
            (updateBookmark(existing.id, changes, silent = true) as? UpdateResult.Done)?.bookmark
        } else {
            createBookmark(fields.copy(frequentType = type, name = label ?: fields.name), emptyList(), silent = true)
        } ?: return null
        bookmarks.recordChange(
            result.id,
            before,
            SavedState(result, before?.collectionIds.orEmpty()),
            label = strings.t("services.bookmarks.frequentSet", mapOf("label" to (label ?: strings.t("library.types.$type")))),
        )
        return result
    }

    /** Takes the frequent tag off one bookmark; the server deletes it when it's then in no collection. */
    suspend fun clearFrequent(bookmarkId: String) {
        val current = bookmarks.get(bookmarkId) ?: return
        val type = current.frequentType ?: return
        val before = bookmarks.stateOf(bookmarkId)
        val result = updateBookmark(bookmarkId, mapOf("frequentType" to JsonNull), silent = true) as? UpdateResult.Done ?: return
        bookmarks.recordChange(
            bookmarkId,
            before,
            result.bookmark?.let { SavedState(it, before?.collectionIds.orEmpty()) },
            label = strings.t("services.bookmarks.frequentRemoved", mapOf("label" to strings.t("library.types.$type"))),
        )
    }

    /** Seals [point] under a fresh id and saves it into [collection]. */
    suspend fun writePoint(collection: Collection, point: CollectionPoint): DecryptedPoint {
        val account = accounts.current.value ?: error("No account open")
        val saved = collectionsService.createPoint(account.server, account.account.userId, collection, UUID.randomUUID().toString(), point)
        points.add(saved)
        return saved
    }

    suspend fun deletePoint(collection: Collection, point: DecryptedPoint) {
        val server = accounts.current.value?.server ?: error("No account open")
        collectionsService.deletePoint(server, collection.id, point.id)
        points.remove(collection.id, point.id)
    }

    /** The web keeps the last collection of the new set (`rememberLastSaved`). */
    private fun rememberLastSaved(collectionIds: List<String>?) {
        collectionIds?.lastOrNull()?.let(collections::setLastSaved)
    }

    private fun viewAction(collectionId: String?) = collectionId?.let { id -> NoticeAction(strings.t("general.view")) { onViewCollection(id) } }

    private fun strings(values: List<String>) = JsonArray(values.map(::JsonPrimitive))

    private companion object {
        const val TAG = "SavedPlaces"
    }
}

sealed interface UpdateResult {
    /** [bookmark] is null when the server deleted it. */
    data class Done(val bookmark: Bookmark?) : UpdateResult
    data object Failed : UpdateResult
}

fun DecryptedPoint.asPoint() = CollectionPoint(externalIds, name, address, lat, lng, icon, iconPack, iconColor, frequentType)
