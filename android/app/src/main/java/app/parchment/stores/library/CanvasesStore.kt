package app.parchment.stores.library

import android.util.Log
import app.parchment.lib.api.ApiException
import app.parchment.lib.library.PublicLinkKind
import app.parchment.lib.library.emptyCanvasBody
import app.parchment.lib.library.publicLinkUrl
import app.parchment.lib.sync.optimisticWrite
import app.parchment.lib.time.isoString
import app.parchment.services.library.CanvasDraft
import app.parchment.services.library.CanvasRepository
import app.parchment.services.library.CanvasesService
import app.parchment.services.storage.AccountScoped
import app.parchment.services.storage.AccountSession
import app.parchment.services.system.AppStrings
import app.parchment.stores.HistoryStore
import app.parchment.types.SavedCanvas
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The web's canvases.store.ts with the orchestration of canvases.service.ts: painted from the account database
 * (private metadata stripped), hydrated in memory, refetched on appear and on foreground.
 */
class CanvasesStore(
    private val service: CanvasesService,
    private val history: HistoryStore,
    private val strings: AppStrings,
) : AccountScoped {
    private var session: AccountSession? = null
    private var repository: CanvasRepository? = null
    private var inFlight: CompletableDeferred<Unit>? = null

    private val _canvases = MutableStateFlow<List<SavedCanvas>>(emptyList())
    val canvases: StateFlow<List<SavedCanvas>> = _canvases.asStateFlow()

    private val _fetching = MutableStateFlow(false)
    val fetching: StateFlow<Boolean> = _fetching.asStateFlow()

    /** The last fetch failed with nothing cached: the offline empty state. */
    private val _failed = MutableStateFlow(false)
    val failed: StateFlow<Boolean> = _failed.asStateFlow()

    override suspend fun open(account: AccountSession) {
        session = account
        val repository = CanvasRepository(account).also { this.repository = it }
        _canvases.value = repository.load().map { service.hydrate(it, account.account.userId) }
    }

    override fun close() {
        session = null
        repository = null
        inFlight = null
        _canvases.value = emptyList()
        _fetching.value = false
        _failed.value = false
    }

    fun get(id: String): SavedCanvas? = _canvases.value.firstOrNull { it.id == id }

    suspend fun refresh() {
        inFlight?.let { return it.await() }
        val session = session ?: return
        val done = CompletableDeferred<Unit>().also { inFlight = it }
        _fetching.value = true
        try {
            val fetched = service.list(session.server, session.account.userId)
            if (session !== this.session) return
            _canvases.value = fetched
            _failed.value = false
            session.persist("canvases") { repository?.replaceAll(fetched) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't fetch canvases", e)
            if (session === this.session) _failed.value = _canvases.value.isEmpty()
        } finally {
            if (session === this.session) _fetching.value = false
            inFlight = null
            done.complete(Unit)
        }
    }

    suspend fun create(draft: CanvasDraft): SavedCanvas? {
        val session = session ?: return null
        return try {
            service.create(session.server, session.account.userId, draft).also(::upsert)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't create canvas", e)
            history.error(strings.t(if (e is IllegalStateException) "library.privacy.needsIdentity" else "canvases.createFailed"))
            null
        }
    }

    suspend fun rename(id: String, draft: CanvasDraft): SavedCanvas? {
        val session = session ?: return null
        val current = get(id) ?: return null
        return try {
            service.rename(session.server, session.account.userId, current, draft).also(::upsert)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't rename canvas $id", e)
            history.error(strings.t("canvases.saveFailed"))
            null
        }
    }

    /** The caller confirms first. Notices progress, then the outcome. */
    suspend fun changeScheme(id: String, target: String): SavedCanvas? {
        val session = session ?: return null
        val current = get(id) ?: return null
        history.show(strings.t("library.privacy.switching"))
        return try {
            service.changeScheme(session.server, session.account.userId, current, target).also {
                upsert(it)
                history.show(strings.t("library.privacy.switched"))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't switch canvas $id's privacy", e)
            history.error(strings.t("library.privacy.switchFailed"))
            null
        }
    }

    /** Creates the link (or gets the existing one) and returns its URL; a private canvas gets 400. */
    suspend fun createLink(id: String): String? {
        val session = session ?: return null
        val current = get(id) ?: return null
        return try {
            val token = service.createLink(session.server, id).publicToken
            upsert(current.copy(publicToken = token, isPublic = true))
            publicLinkUrl(session.server, PublicLinkKind.Canvas, token)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't create canvas $id's link", e)
            history.error(strings.t(if ((e as? ApiException)?.status == 400) "canvases.share.private" else "canvases.share.createFailed"))
            null
        }
    }

    suspend fun revokeLink(id: String): Boolean {
        val session = session ?: return false
        val current = get(id) ?: return false
        return try {
            service.revokeLink(session.server, id)
            upsert(current.copy(publicToken = null, isPublic = false))
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't revoke canvas $id's link", e)
            history.error(strings.t("canvases.share.revokeFailed"))
            false
        }
    }

    fun linkUrl(canvas: SavedCanvas): String? {
        val token = canvas.publicToken ?: return null
        return publicLinkUrl(session?.server ?: return null, PublicLinkKind.Canvas, token)
    }

    /** Undo makes the canvas again, under a new id, with its stack (`recordDelete`). */
    suspend fun delete(id: String): Boolean {
        val session = session ?: return false
        val existing = get(id) ?: return false
        return try {
            service.delete(session.server, id)
            remove(id)
            val name = displayName(existing)
            val draft = CanvasDraft(existing.name.orEmpty(), existing.description, existing.icon ?: "Map", existing.iconColor ?: "iris", existing.scheme)
            history.record(
                strings.t("history.deleted", mapOf("name" to name)),
                strings.t("history.restored", mapOf("name" to name)),
                undo = { upsert(service.create(session.server, session.account.userId, draft, existing.body ?: emptyCanvasBody())) },
            )
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't delete canvas $id", e)
            history.error(strings.t("canvases.deleteFailed"))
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
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't archive canvas $id", e)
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

    fun displayName(canvas: SavedCanvas?): String = canvas?.name?.takeIf { it.isNotEmpty() } ?: strings.t("canvases.untitled")

    private fun setArchivedAt(id: String, archivedAt: String?) {
        get(id)?.let { upsert(it.copy(archivedAt = archivedAt)) }
    }

    private fun upsert(canvas: SavedCanvas) {
        _canvases.update { list ->
            val index = list.indexOfFirst { it.id == canvas.id }
            if (index < 0) listOf(canvas) + list else list.toMutableList().also { it[index] = canvas }
        }
        val session = session ?: return
        session.persist("canvas") { repository?.upsert(canvas) }
    }

    private fun remove(id: String) {
        _canvases.update { list -> list.filterNot { it.id == id } }
        val session = session ?: return
        session.persist("canvas") { repository?.remove(id) }
    }

    private companion object {
        const val TAG = "CanvasesStore"
    }
}
