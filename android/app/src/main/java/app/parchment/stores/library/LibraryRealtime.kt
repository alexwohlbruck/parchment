package app.parchment.stores.library

import app.parchment.services.realtime.RealtimeEvents
import app.parchment.services.realtime.RealtimeHandler
import app.parchment.services.realtime.RealtimeOwner
import app.parchment.types.Bookmark
import app.parchment.types.Collection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private val lenient = Json { ignoreUnknownKeys = true; coerceInputValues = true }

private fun <T> JsonElement.decodeOrNull(serializer: KSerializer<T>): T? = runCatching { lenient.decodeFromJsonElement(serializer, this) }.getOrNull()

private fun JsonElement.string(key: String): String? = ((this as? JsonObject)?.get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun JsonElement.strings(key: String): List<String>? =
    ((this as? JsonObject)?.get(key) as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }

/** The web's collections-realtime.ts, minus the share events (13g). */
class CollectionsRealtime(
    private val collections: CollectionsStore,
    private val bookmarks: BookmarksStore,
    private val scope: CoroutineScope,
) : RealtimeOwner {
    override val owner = "collections"

    override fun handlers(): Map<String, RealtimeHandler> = mapOf(
        "collection:created" to ::applyUpdated,
        "collection:updated" to ::applyUpdated,
        "collection:deleted" to { payload ->
            payload.string("id")?.let {
                collections.remove(it)
                bookmarks.unlinkCollection(it)
            }
        },
        "collection:archive-changed" to { payload ->
            payload.string("id")?.let { collections.setArchivedAt(it, payload.string("archivedAt")) }
        },
        RealtimeEvents.RECONNECTED to { _ -> scope.launch { collections.refresh() } },
    )

    private fun applyUpdated(payload: JsonElement) {
        payload.decodeOrNull(Collection.serializer())?.let(collections::applyRemote)
    }
}

/** `encrypted-points`: a collection whose points were decrypted this session decrypts them again. */
class EncryptedPointsRealtime(
    private val collections: CollectionsStore,
    private val points: PrivatePointsStore,
    private val scope: CoroutineScope,
) : RealtimeOwner {
    override val owner = "encrypted-points"

    override fun handlers(): Map<String, RealtimeHandler> =
        listOf("encrypted-point:created", "encrypted-point:updated", "encrypted-point:deleted").associateWith { { payload -> refresh(payload) } }

    private fun refresh(payload: JsonElement) {
        val id = payload.string("collectionId") ?: return
        if (!points.isLoaded(id)) return
        val collection = collections.get(id) ?: return
        points.clear(id)
        scope.launch { points.load(collection) }
    }
}

/** The web's bookmarks-realtime.ts. Membership lives on each bookmark's `collectionIds`. */
class BookmarksRealtime(private val bookmarks: BookmarksStore) : RealtimeOwner {
    override val owner = "bookmarks"

    override fun handlers(): Map<String, RealtimeHandler> = mapOf(
        "bookmark:created" to ::applyUpserted,
        "bookmark:updated" to ::applyUpserted,
        "bookmark:deleted" to { payload -> payload.string("id")?.let(bookmarks::remove) },
        "bookmark:unlinked" to { payload ->
            val id = payload.string("id")
            val ids = payload.strings("collectionIds")
            if (id != null && ids != null) bookmarks.unlink(id, ids)
        },
    )

    private fun applyUpserted(payload: JsonElement) {
        payload.decodeOrNull(Bookmark.serializer())?.let(bookmarks::upsert)
    }
}
