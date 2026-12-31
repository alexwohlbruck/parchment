package app.parchment.stores.library

import android.util.Log
import app.parchment.lib.sync.optimisticWrite
import app.parchment.lib.time.isoString
import app.parchment.services.library.SavedTripsService
import app.parchment.services.storage.AccountScoped
import app.parchment.services.storage.AccountSession
import app.parchment.services.system.AppStrings
import app.parchment.stores.HistoryStore
import app.parchment.types.SavedTrip
import app.parchment.types.SavedTripBody
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The web's saved-trips.store.ts with the orchestration of saved-trips.service.ts. Memory only: a trip is a record of
 * where someone goes and when, so it's never written to disk. Refetched on appear and on foreground.
 */
class SavedTripsStore(
    private val service: SavedTripsService,
    private val history: HistoryStore,
    private val strings: AppStrings,
) : AccountScoped {
    private var session: AccountSession? = null
    private var inFlight: CompletableDeferred<Unit>? = null

    private val _trips = MutableStateFlow<List<SavedTrip>>(emptyList())
    val trips: StateFlow<List<SavedTrip>> = _trips.asStateFlow()

    /** False until the first fetch answers, so the tab shows a spinner rather than its empty state. */
    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    /** The last fetch failed with nothing to show: the offline empty state. */
    private val _failed = MutableStateFlow(false)
    val failed: StateFlow<Boolean> = _failed.asStateFlow()

    override suspend fun open(account: AccountSession) {
        session = account
    }

    override fun close() {
        session = null
        inFlight = null
        _trips.value = emptyList()
        _loaded.value = false
        _failed.value = false
    }

    fun get(id: String): SavedTrip? = _trips.value.firstOrNull { it.id == id }

    suspend fun refresh() {
        inFlight?.let { return it.await() }
        val session = session ?: return
        val done = CompletableDeferred<Unit>().also { inFlight = it }
        try {
            val fetched = service.list(session.server, session.account.userId)
            if (session !== this.session) return
            _trips.value = fetched
            _failed.value = false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't fetch trips", e)
            if (session === this.session) _failed.value = _trips.value.isEmpty()
        } finally {
            if (session === this.session) _loaded.value = true
            inFlight = null
            done.complete(Unit)
        }
    }

    suspend fun rename(id: String, name: String): Boolean {
        val session = session ?: return false
        val trip = get(id) ?: return false
        return try {
            upsert(service.rename(session.server, session.account.userId, trip, name))
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't rename trip $id", e)
            history.error(strings.t("library.trips.saveFailed"))
            false
        }
    }

    /** Saves a trip from its page; undo deletes it again (`saveTrip`). */
    suspend fun save(name: String, body: SavedTripBody): SavedTrip? {
        val session = session ?: return null
        return try {
            val saved = service.save(session.server, session.account.userId, name, body)
            upsert(saved)
            var current = saved.id
            history.record(
                strings.t("history.saved", mapOf("name" to name)),
                strings.t("history.deleted", mapOf("name" to name)),
                undo = {
                    service.delete(session.server, current)
                    remove(current)
                },
                redo = {
                    val again = service.save(session.server, session.account.userId, name, body)
                    upsert(again)
                    current = again.id
                },
            )
            saved
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't save trip", e)
            history.error(strings.t("library.trips.saveFailed"))
            null
        }
    }

    /** Undo re-saves the trip under a new id, and redoing deletes whichever copy is current (`recordToggle`). */
    suspend fun delete(id: String): Boolean {
        val session = session ?: return false
        val existing = get(id)
        return try {
            service.delete(session.server, id)
            remove(id)
            val body = existing?.body
            if (existing != null && body != null) {
                val name = displayName(existing)
                var current = id
                history.record(
                    strings.t("history.deleted", mapOf("name" to name)),
                    strings.t("history.restored", mapOf("name" to name)),
                    undo = {
                        val again = service.save(session.server, session.account.userId, name, body)
                        upsert(again)
                        current = again.id
                    },
                    redo = {
                        service.delete(session.server, current)
                        remove(current)
                    },
                )
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't delete trip $id", e)
            history.error(strings.t("library.trips.deleteFailed"))
            false
        }
    }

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
            Log.w(TAG, "Couldn't archive trip $id", e)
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

    fun displayName(trip: SavedTrip?): String = trip?.name?.takeIf { it.isNotEmpty() } ?: strings.t("library.entities.trips.untitled")

    private fun setArchivedAt(id: String, archivedAt: String?) {
        get(id)?.let { upsert(it.copy(archivedAt = archivedAt)) }
    }

    private fun upsert(trip: SavedTrip) {
        _trips.update { list ->
            val index = list.indexOfFirst { it.id == trip.id }
            if (index < 0) listOf(trip) + list else list.toMutableList().also { it[index] = trip }
        }
    }

    private fun remove(id: String) {
        _trips.update { list -> list.filterNot { it.id == id } }
    }

    private companion object {
        const val TAG = "SavedTripsStore"
    }
}
