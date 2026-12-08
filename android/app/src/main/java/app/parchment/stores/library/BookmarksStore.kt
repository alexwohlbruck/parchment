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

/**
 * The web's bookmarks.store.ts with bookmarks.service.ts's orchestration: every shareable saved place with its
 * `collectionIds` (most recently added first), which is also where a collection's membership is read from.
 */
class BookmarksStore(
    private val service: BookmarksService,
    private val history: HistoryStore,
    private val strings: AppStrings,
    private val collectionName: (String) -> String,
) : AccountScoped {
    private var session: AccountSession? = null
    private var repository: BookmarkRepository? = null
    private var inFlight: CompletableDeferred<Unit>? = null

    private val _bookmarks = MutableStateFlow<List<Bookmark>>(emptyList())
    val bookmarks: StateFlow<List<Bookmark>> = _bookmarks.asStateFlow()

    /** The first fetch this session has landed, or the cache had rows (the frequents row waits for it). */
    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    override suspend fun open(account: AccountSession) {
        session = account
        val repository = BookmarkRepository(account).also { this.repository = it }
        val cached = repository.load()
        _bookmarks.value = cached
        _loaded.value = cached.isNotEmpty()
    }

    override fun close() {
        session = null
        repository = null
        inFlight = null
        _bookmarks.value = emptyList()
        _loaded.value = false
    }

    fun get(id: String): Bookmark? = _bookmarks.value.firstOrNull { it.id == id }

    fun forPlace(externalIds: Map<String, String>): Bookmark? = _bookmarks.value.firstOrNull { isSamePlace(externalIds, it.externalIds) }

    suspend fun refresh() {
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
            service.removeFromCollections(session.server, bookmark.id, collectionIds)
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
        val created = service.create(session.server, params, collectionIds)
        if (session === this.session) upsert(created)
        return created
    }

    /** `PUT`: null when the server deleted it (204), which removes it here too. */
    suspend fun update(id: String, changes: Map<String, JsonElement>): Bookmark? {
        val session = session ?: error("No account open")
        val updated = try {
            service.update(session.server, id, changes)
        } catch (e: ApiException) {
            if (e.status == 404) remove(id)
            throw e
        }
        if (session !== this.session) return updated
        if (updated == null) remove(id) else upsert(updated)
        return updated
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

    private companion object {
        const val TAG = "BookmarksStore"
    }
}
