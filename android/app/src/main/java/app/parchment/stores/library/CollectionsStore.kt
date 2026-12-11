package app.parchment.stores.library

import android.util.Log
import app.parchment.lib.sync.optimisticWrite
import app.parchment.lib.time.isoString
import app.parchment.services.library.CollectionDraft
import app.parchment.services.library.CollectionRepository
import app.parchment.services.library.CollectionsService
import app.parchment.services.library.isUnnamedStarter
import app.parchment.services.storage.AccountScoped
import app.parchment.services.storage.AccountSession
import app.parchment.services.storage.SettingEntry
import app.parchment.services.system.AppStrings
import app.parchment.stores.HistoryStore
import app.parchment.stores.NoticeAction
import app.parchment.types.Bookmark
import app.parchment.types.Collection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The web's collections.store.ts with the orchestration of collections.service.ts: the list painted from the
 * account database, refetched through the service, edited with undo, and kept current by `CollectionsRealtime`.
 */
class CollectionsStore(
    private val scope: CoroutineScope,
    private val service: CollectionsService,
    private val history: HistoryStore,
    private val strings: AppStrings,
    private val points: PrivatePointsStore,
) : AccountScoped {
    private var session: AccountSession? = null
    private var repository: CollectionRepository? = null
    private var inFlight: CompletableDeferred<Unit>? = null

    private val _collections = MutableStateFlow<List<Collection>>(emptyList())
    val collections: StateFlow<List<Collection>> = _collections.asStateFlow()

    /** True while a fetch runs; the list shows a spinner only while this holds and it's empty. */
    private val _fetching = MutableStateFlow(false)
    val fetching: StateFlow<Boolean> = _fetching.asStateFlow()

    /** The last fetch failed with nothing cached: the offline empty state. */
    private val _failed = MutableStateFlow(false)
    val failed: StateFlow<Boolean> = _failed.asStateFlow()

    private val _lastSavedId = MutableStateFlow<String?>(null)
    val lastSavedId: StateFlow<String?> = _lastSavedId.asStateFlow()

    /** The collection whose page is open; the map draws its markers. */
    private val _openId = MutableStateFlow<String?>(null)
    val openId: StateFlow<String?> = _openId.asStateFlow()

    /** The open collection's places after its type filter and search, in list order, for its markers. */
    private val _openPlaces = MutableStateFlow<List<Bookmark>>(emptyList())
    val openPlaces: StateFlow<List<Bookmark>> = _openPlaces.asStateFlow()

    override suspend fun open(account: AccountSession) {
        session = account
        val repository = CollectionRepository(account).also { this.repository = it }
        _collections.value = repository.load().map { service.hydrate(account.server, account.account.userId, it) }
        _lastSavedId.value = account.settings.get(LAST_SAVED)
    }

    override fun close() {
        session = null
        repository = null
        inFlight = null
        _collections.value = emptyList()
        _lastSavedId.value = null
        _openId.value = null
        _openPlaces.value = emptyList()
        _failed.value = false
    }

    fun get(id: String): Collection? = _collections.value.firstOrNull { it.id == id }

    /** One fetch at a time; a second caller waits for the first. */
    suspend fun refresh() {
        inFlight?.let { return it.await() }
        val session = session ?: return
        val done = CompletableDeferred<Unit>().also { inFlight = it }
        _fetching.value = true
        try {
            val fetched = service.list(session.server, session.account.userId).map {
                if (isUnnamedStarter(it)) service.nameStarter(session.server, it, strings.t("library.entities.collections.starterName")) else it
            }
            if (session !== this.session) return
            _collections.value = fetched
            _failed.value = false
            session.persist("collections") { repository?.replaceAll(fetched) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't fetch collections", e)
            if (session === this.session) _failed.value = _collections.value.isEmpty()
        } finally {
            if (session === this.session) _fetching.value = false
            inFlight = null
            done.complete(Unit)
        }
    }

    /** A collection's page: the fresh row, the cached one when offline, or null when it's gone. */
    suspend fun fetch(id: String): Collection? {
        val session = session ?: return null
        val fetched = try {
            service.fetch(session.server, session.account.userId, id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't fetch collection $id", e)
            return get(id)
        }
        if (session !== this.session) return null
        if (fetched == null) {
            remove(id)
            return null
        }
        upsert(fetched.copy(bookmarks = null, archivedAt = fetched.archivedAt))
        return fetched
    }

    fun setOpen(id: String?) {
        _openId.value = id
        if (id == null) _openPlaces.value = emptyList()
    }

    fun setOpenPlaces(places: List<Bookmark>) {
        if (_openId.value != null) _openPlaces.value = places
    }

    suspend fun create(draft: CollectionDraft, onView: (String) -> Unit): Collection? {
        val session = session ?: return null
        return try {
            val created = service.create(session.server, session.account.userId, draft)
            upsert(created)
            val name = displayName(created)
            var current = created.id
            history.record(
                strings.t("history.created", mapOf("name" to name)),
                strings.t("history.deleted", mapOf("name" to name)),
                undo = { deleteQuietly(current) },
                redo = {
                    val again = service.create(session.server, session.account.userId, draft)
                    upsert(again)
                    current = again.id
                },
                action = NoticeAction(strings.t("general.view")) { onView(created.id) },
            )
            created
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't create collection", e)
            history.error(strings.t("services.collections.createError"))
            null
        }
    }

    /** Creates one without an undoable notice, for an import that makes several at once. */
    suspend fun createQuietly(draft: CollectionDraft): Collection {
        val session = session ?: error("No account open")
        return service.create(session.server, session.account.userId, draft).also(::upsert)
    }

    suspend fun update(id: String, draft: CollectionDraft): Collection? {
        val session = session ?: return null
        val current = get(id) ?: return null
        return try {
            val updated = service.update(session.server, session.account.userId, current, draft)
            upsert(updated)
            val name = displayName(updated)
            val previous = CollectionDraft(current.name.orEmpty(), current.description, current.icon ?: "Bookmark", current.iconPack ?: "lucide", current.iconColor ?: "cobalt", current.scheme)
            history.record(
                strings.t("history.updated", mapOf("name" to name)),
                strings.t("history.changedBack", mapOf("name" to name)),
                undo = { get(id)?.let { upsert(service.update(session.server, session.account.userId, it, previous)) } },
                redo = { get(id)?.let { upsert(service.update(session.server, session.account.userId, it, draft)) } },
            )
            updated
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't update collection $id", e)
            history.error(strings.t("services.collections.updateError"))
            null
        }
    }

    suspend fun delete(id: String): Boolean {
        val session = session ?: return false
        return try {
            service.delete(session.server, id)
            remove(id)
            history.show(strings.t("services.collections.deleteSuccess"))
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't delete collection $id", e)
            history.error(strings.t("services.collections.deleteError"))
            false
        }
    }

    /** Optimistic, through `/archive`, with undo (`archive.service.ts`). */
    suspend fun setArchived(id: String, archived: Boolean) {
        try {
            applyArchived(id, archived)
            history.record(
                strings.t(if (archived) "services.archive.archived" else "services.archive.unarchived"),
                strings.t(if (archived) "services.archive.unarchived" else "services.archive.archived"),
                undo = { applyArchived(id, !archived) },
                redo = { applyArchived(id, archived) },
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't archive collection $id", e)
            history.error(strings.t("services.archive.error"))
        }
    }

    private suspend fun applyArchived(id: String, archived: Boolean) {
        val session = session ?: return
        optimisticWrite(
            snapshot = get(id)?.archivedAt,
            apply = { setArchivedAt(id, if (archived) isoString(System.currentTimeMillis()) else null) },
            request = { service.setArchived(session.server, id, archived) },
            restore = { setArchivedAt(id, it) },
            applyAnswer = { setArchivedAt(id, it.archivedAt) },
        )
    }

    fun setLastSaved(id: String?) {
        _lastSavedId.value = id
        val session = session ?: return
        session.persist(LAST_SAVED) { if (id == null) session.settings.remove(LAST_SAVED) else session.settings.put(SettingEntry(LAST_SAVED, id)) }
    }

    fun displayName(collection: Collection?): String = when {
        collection == null -> ""
        collection.locked -> strings.t("library.entities.collections.locked")
        else -> collection.name?.takeIf { it.isNotEmpty() } ?: strings.t("library.entities.collections.untitled")
    }

    /** Realtime: by id, keeping the caller's `role` and archive. A row with an envelope is refetched to hydrate. */
    fun applyRemote(collection: Collection) {
        if (collection.metadataEncrypted != null) {
            scope.launch { fetch(collection.id) }
            return
        }
        val existing = get(collection.id)
        upsert(collection.copy(role = existing?.role ?: collection.role, archivedAt = existing?.archivedAt ?: collection.archivedAt, locked = false))
    }

    fun upsert(collection: Collection) {
        _collections.update { list ->
            val index = list.indexOfFirst { it.id == collection.id }
            if (index < 0) list + collection else list.toMutableList().also { it[index] = collection }
        }
        val session = session ?: return
        session.persist("collection") { repository?.upsert(collection) }
    }

    fun remove(id: String) {
        _collections.update { list -> list.filterNot { it.id == id } }
        points.clear(id)
        if (_lastSavedId.value == id) setLastSaved(null)
        val session = session ?: return
        session.persist("collection") { repository?.remove(id) }
    }

    fun setArchivedAt(id: String, archivedAt: String?) {
        val current = get(id) ?: return
        upsert(current.copy(archivedAt = archivedAt))
        if (archivedAt != null && _lastSavedId.value == id) setLastSaved(null)
    }

    private suspend fun deleteQuietly(id: String) {
        val session = session ?: return
        service.delete(session.server, id)
        remove(id)
    }

    private companion object {
        const val TAG = "CollectionsStore"
        const val LAST_SAVED = "last-saved-collection-id"
    }
}
