package app.parchment.stores.library

import android.util.Log
import app.parchment.lib.api.ApiException
import app.parchment.lib.library.CreateBookmarkParams
import app.parchment.lib.library.SavedState
import app.parchment.lib.library.describeSavedChange
import app.parchment.lib.library.isKept
import app.parchment.lib.library.isSamePlace
import app.parchment.services.library.BookmarkRepository
import app.parchment.services.library.BookmarksService
import app.parchment.services.storage.AccountScoped
import app.parchment.services.storage.AccountSession
import app.parchment.services.system.AppStrings
import app.parchment.stores.HistoryStore
import app.parchment.stores.NoticeAction
import app.parchment.types.Bookmark
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import app.parchment.lib.sync.newOfflineId
import app.parchment.lib.sync.replaceOfflineRow
import app.parchment.services.sync.MutationContext
import app.parchment.stores.SyncStore
import java.time.Instant

/**
 * The web's bookmarks.store.ts with bookmarks.service.ts's orchestration: every shareable saved place with its
 * `collectionIds` (most recently added first), which is also where a collection's membership is read from.
 */
class BookmarksStore(
    private val service: BookmarksService,
    private val history: HistoryStore,
    private val strings: AppStrings,
    private val collectionName: (String) -> String,
    private val sync: SyncStore? = null,
) : AccountScoped {
    private var session: AccountSession? = null
    private var repository: BookmarkRepository? = null
    private var inFlight: CompletableDeferred<Unit>? = null

    private val _bookmarks = MutableStateFlow<List<Bookmark>>(emptyList())
    val bookmarks: StateFlow<List<Bookmark>> = _bookmarks.asStateFlow()

    /** The first fetch this session has landed, or the cache had rows (the frequents row waits for it). */
    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    /** A debug fixture shown in place of the account's bookmarks; sessions and fetches leave it alone. */
    var fixture: List<Bookmark>? = null
        set(value) {
            field = value
            value?.let {
                _bookmarks.value = it
                _loaded.value = true
            }
        }

    override suspend fun open(account: AccountSession) {
        if (fixture != null) return
        session = account
        val repository = BookmarkRepository(account).also { this.repository = it }
        val cached = repository.load()
        _bookmarks.value = cached
        _loaded.value = cached.isNotEmpty()
    }

    override fun close() {
        if (fixture != null) return
        session = null
        repository = null
        inFlight = null
        _bookmarks.value = emptyList()
        _loaded.value = false
    }

    fun get(id: String): Bookmark? = _bookmarks.value.firstOrNull { it.id == id }

    fun forPlace(externalIds: Map<String, String>): Bookmark? = _bookmarks.value.firstOrNull { isSamePlace(externalIds, it.externalIds) }

    suspend fun refresh() {
        if (fixture != null) return
        inFlight?.let { return it.await() }
        val session = session ?: return
        val done = CompletableDeferred<Unit>().also { inFlight = it }
        try {
            val fetched = service.list(session.server)
            if (session !== this.session) return
            _bookmarks.value = fetched
            _loaded.value = true
            session.persist("bookmarks") { repository?.replaceAll(fetched) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't fetch bookmarks", e)
        } finally {
            inFlight = null
            done.complete(Unit)
        }
    }

    /** Remove from collection, then the undo that files it back (`removeBookmark`). */
    suspend fun removeFromCollections(bookmark: Bookmark, collectionIds: List<String>): Boolean {
        val session = session ?: return false
        val before = stateOf(bookmark.id)
        val after = before?.let { it.copy(collectionIds = it.collectionIds - collectionIds.toSet()) }
        return try {
            queueing(
                online = { service.removeFromCollections(session.server, bookmark.id, collectionIds) },
                offline = { sync ->
                    val payload = buildJsonObject {
                        put("bookmarkId", bookmark.id)
                        put("collectionIds", JsonArray(collectionIds.map(::JsonPrimitive)))
                        put("bookmark", json.encodeToJsonElement(Bookmark.serializer(), bookmark))
                    }
                    sync.enqueue(REMOVE, payload, label("remove", bookmark))
                },
            )
            if (isKept(after)) upsert(after!!.bookmark.copy(collectionIds = after.collectionIds)) else remove(bookmark.id)
            recordChange(bookmark.id, before, after)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't remove ${bookmark.id} from $collectionIds", e)
            history.error(strings.t("services.bookmarks.removeFromCollectionError"))
            false
        }
    }

    /** Files a new bookmark (`POST`), without recording it. */
    suspend fun create(params: CreateBookmarkParams, collectionIds: List<String>): Bookmark {
        val session = session ?: error("No account open")
        return queueing(
            online = {
                val created = service.create(session.server, params, collectionIds)
                if (session === this.session) upsert(created)
                created
            },
            offline = { sync -> createOffline(sync, params, collectionIds) },
        )
    }

    /** `PUT`: null when the server deleted it (204), which removes it here too. */
    suspend fun update(id: String, changes: Map<String, JsonElement>): Bookmark? {
        val session = session ?: error("No account open")
        return queueing(
            online = {
                val updated = try {
                    service.update(session.server, id, changes)
                } catch (e: ApiException) {
                    if (e.status == 404) remove(id)
                    throw e
                }
                if (session === this.session) {
                    if (updated == null) remove(id) else upsert(updated)
                }
                updated
            },
            offline = { sync -> updateOffline(sync, id, changes) },
        )
    }

    private suspend fun <T> queueing(online: suspend () -> T, offline: suspend (SyncStore) -> T): T {
        val sync = sync ?: return online()
        return sync.queueing(online) { offline(sync) }
    }

    // Queued writes (21e)

    private fun label(action: String, bookmark: Bookmark?): String {
        val name = bookmark?.name?.takeIf { it.isNotEmpty() } ?: return strings.t("library.entities.bookmarks.title.singular")
        return strings.t("offline.sync.labels.$action", mapOf("name" to name))
    }

    /** Saved at once under an offline id; the create replays on reconnect. */
    private suspend fun createOffline(sync: SyncStore, params: CreateBookmarkParams, collectionIds: List<String>): Bookmark {
        val tempId = newOfflineId()
        val now = Instant.now().toString()
        val local = Bookmark(
            id = tempId, externalIds = params.externalIds, name = params.name, address = params.address, lat = params.lat, lng = params.lng,
            icon = params.icon ?: "map-pin", iconPack = params.iconPack ?: "lucide", iconColor = params.iconColor ?: "#F43F5E",
            frequentType = params.frequentType, createdAt = now, updatedAt = now, collectionIds = collectionIds,
        )
        val payload = buildJsonObject {
            put("tempId", tempId)
            put("params", JsonObject(json.encodeToJsonElement(CreateBookmarkParams.serializer(), params).jsonObject + ("collectionIds" to JsonArray(collectionIds.map(::JsonPrimitive)))))
        }
        sync.enqueue(CREATE, payload, label("save", local))
        upsert(local)
        return local
    }

    /** The merged bookmark at once, gone when it leaves its last collection and isn't a frequent. */
    private suspend fun updateOffline(sync: SyncStore, id: String, changes: Map<String, JsonElement>): Bookmark? {
        val previous = get(id)
        val merged = previous?.let {
            val row = JsonObject(json.encodeToJsonElement(Bookmark.serializer(), it).jsonObject + changes)
            json.decodeFromJsonElement(Bookmark.serializer(), row)
        }
        val payload = buildJsonObject {
            put("id", id)
            put("updates", JsonObject(changes))
            put("previous", previous?.let { json.encodeToJsonElement(Bookmark.serializer(), it) } ?: JsonNull)
        }
        sync.enqueue(UPDATE, payload, label("update", merged ?: previous))
        merged ?: return null
        if (merged.collectionIds.isNullOrEmpty() && merged.frequentType == null) {
            remove(id)
            return null
        }
        upsert(merged)
        return merged
    }

    private fun resolved(fields: Map<String, JsonElement>, ctx: MutationContext): Map<String, JsonElement> {
        val ids = (fields["collectionIds"] as? JsonArray) ?: return fields
        return fields + ("collectionIds" to JsonArray(ids.map { JsonPrimitive(ctx.resolveId(it.jsonPrimitive.content)) }))
    }

    suspend fun replayCreate(payload: JsonElement, ctx: MutationContext) {
        val session = session ?: return
        val tempId = payload.jsonObject["tempId"]?.jsonPrimitive?.content ?: return
        val raw = resolved(payload.jsonObject["params"]?.jsonObject ?: return, ctx)
        val params = json.decodeFromJsonElement(CreateBookmarkParams.serializer(), JsonObject(raw - "collectionIds"))
        val collectionIds = (raw["collectionIds"] as? JsonArray).orEmpty().map { it.jsonPrimitive.content }
        val created = service.create(session.server, params, collectionIds).let { it.copy(collectionIds = it.collectionIds ?: collectionIds) }
        ctx.mapId(tempId, created.id)
        if (session !== this.session) return
        _bookmarks.value = replaceOfflineRow(_bookmarks.value, tempId, created) { it.id }
        session.persist("bookmark") {
            repository?.remove(tempId)
            repository?.upsert(created)
        }
    }

    suspend fun replayUpdate(payload: JsonElement, ctx: MutationContext) {
        val session = session ?: return
        val id = ctx.resolveId(payload.jsonObject["id"]?.jsonPrimitive?.content ?: return)
        val updates = resolved(payload.jsonObject["updates"]?.jsonObject ?: return, ctx)
        val updated = service.update(session.server, id, updates)
        if (session !== this.session) return
        if (updated == null) remove(id) else upsert(updated)
    }

    suspend fun replayRemove(payload: JsonElement, ctx: MutationContext) {
        val session = session ?: return
        val id = payload.jsonObject["bookmarkId"]?.jsonPrimitive?.content ?: return
        val collectionIds = (payload.jsonObject["collectionIds"] as? JsonArray).orEmpty().map { ctx.resolveId(it.jsonPrimitive.content) }
        service.removeFromCollections(session.server, ctx.resolveId(id), collectionIds)
    }

    fun rollbackCreate(payload: JsonElement) {
        payload.jsonObject["tempId"]?.jsonPrimitive?.content?.let(::remove)
    }

    /** Puts back the bookmark as it was before an update or a removal. */
    fun rollbackRestore(snapshot: JsonElement?) {
        val previous = (snapshot as? JsonObject)?.let { runCatching { json.decodeFromJsonElement(Bookmark.serializer(), it) }.getOrNull() } ?: return
        upsert(previous)
    }

    fun stateOf(id: String): SavedState? = get(id)?.let { SavedState(it, it.collectionIds.orEmpty()) }

    /** Puts the change on the undo notice, worded as the web words it. */
    fun recordChange(id: String, before: SavedState?, after: SavedState?, label: String? = null, action: NoticeAction? = null) {
        var current = id
        history.record(
            label ?: describe(before, after, undoing = false),
            describe(after, before, undoing = true),
            undo = { current = putBack(current, before) },
            redo = { current = putBack(current, after) },
            action = action,
        )
    }

    /** Makes bookmark [id] match [state], creating or deleting it; its id changes when it's created again. */
    suspend fun putBack(id: String, state: SavedState?): String {
        val exists = get(id) != null
        if (!isKept(state)) {
            if (exists) update(id, mapOf("collectionIds" to JsonArray(emptyList()), "frequentType" to JsonNull))
            remove(id)
            return id
        }
        val (bookmark, collectionIds) = state!!
        if (exists) {
            update(
                id,
                mapOf(
                    "name" to JsonPrimitive(bookmark.name),
                    "frequentType" to (bookmark.frequentType?.let(::JsonPrimitive) ?: JsonNull),
                    "collectionIds" to JsonArray(collectionIds.map(::JsonPrimitive)),
                ),
            )
            return id
        }
        val params = CreateBookmarkParams(
            bookmark.externalIds, bookmark.name, bookmark.address, bookmark.lat, bookmark.lng,
            bookmark.icon, bookmark.iconPack, bookmark.iconColor, bookmark.frequentType,
        )
        return create(params, collectionIds).id
    }

    /** Realtime and replies: by id. */
    fun upsert(bookmark: Bookmark) {
        _bookmarks.update { list ->
            val index = list.indexOfFirst { it.id == bookmark.id }
            val merged = bookmark.copy(collectionIds = bookmark.collectionIds ?: list.getOrNull(index)?.collectionIds)
            if (index < 0) listOf(merged) + list else list.toMutableList().also { it[index] = merged }
        }
        val session = session ?: return
        session.persist("bookmark") { repository?.upsert(get(bookmark.id) ?: bookmark) }
    }

    fun remove(id: String) {
        _bookmarks.update { list -> list.filterNot { it.id == id } }
        val session = session ?: return
        session.persist("bookmark") { repository?.remove(id) }
    }

    /** `bookmark:unlinked`: drop these collections from its membership. */
    fun unlink(id: String, collectionIds: List<String>) {
        val bookmark = get(id) ?: return
        upsert(bookmark.copy(collectionIds = bookmark.collectionIds.orEmpty() - collectionIds.toSet()))
    }

    /** A deleted collection leaves every bookmark's membership. */
    fun unlinkCollection(collectionId: String) {
        _bookmarks.value.filter { collectionId in it.collectionIds.orEmpty() }.forEach { unlink(it.id, listOf(collectionId)) }
    }

    private fun describe(from: SavedState?, to: SavedState?, undoing: Boolean) =
        describeSavedChange(from, to, undoing, strings) { ids -> ids.joinToString(", ") { collectionName(it) } }

    companion object {
        private const val TAG = "BookmarksStore"
        const val CREATE = "bookmark:create"
        const val UPDATE = "bookmark:update"
        const val REMOVE = "bookmark:remove"
        private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    }
}
