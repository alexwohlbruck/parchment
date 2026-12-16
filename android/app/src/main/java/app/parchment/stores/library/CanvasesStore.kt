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
import app.parchment.types.CollectionScheme
import app.parchment.types.SavedCanvas
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import app.parchment.lib.api.Reachability
import app.parchment.lib.api.networkErrorKind
import app.parchment.services.storage.SettingEntry
import app.parchment.services.sync.MutationContext
import app.parchment.services.sync.MutationHandler
import app.parchment.services.sync.MutationQueue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import app.parchment.lib.sync.isOfflineId
import app.parchment.lib.sync.replaceOfflineRow
import app.parchment.lib.sync.newOfflineId
import app.parchment.stores.SyncStore
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * The web's canvases.store.ts with the orchestration of canvases.service.ts: painted from the account database
 * (private metadata stripped), hydrated in memory, refetched on appear and on foreground.
 */
class CanvasesStore(
    private val service: CanvasesService,
    private val history: HistoryStore,
    private val strings: AppStrings,
    private val queue: MutationQueue? = null,
    private val connectivity: Reachability? = null,
    private val sync: SyncStore? = null,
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

    private val _activeIds = MutableStateFlow<List<String>>(emptyList())

    /** Which canvases are switched on, in activation order (`canvases-active`, per account). */
    val activeIds: StateFlow<List<String>> = _activeIds.asStateFlow()

    private val _editingId = MutableStateFlow<String?>(null)

    /** The canvas open in the editor, which the main map leaves to the editor's working copy. */
    val editingId: StateFlow<String?> = _editingId.asStateFlow()

    override suspend fun open(account: AccountSession) {
        session = account
        val repository = CanvasRepository(account).also { this.repository = it }
        _canvases.value = repository.load().map { service.hydrate(it, account.account.userId) }
        _activeIds.value = account.settings.get(ACTIVE)?.let { runCatching { Json.decodeFromString<List<String>>(it) }.getOrNull() }.orEmpty()
    }

    override fun close() {
        session = null
        repository = null
        inFlight = null
        _activeIds.value = emptyList()
        _editingId.value = null
        _canvases.value = emptyList()
        _fetching.value = false
        _failed.value = false
    }

    fun get(id: String): SavedCanvas? = _canvases.value.firstOrNull { it.id == id }

    fun setActive(id: String, active: Boolean) {
        val without = _activeIds.value.filter { it != id }
        writeActive(if (active) without + id else without)
    }

    private fun writeActive(ids: List<String>) {
        _activeIds.value = ids
        val session = session ?: return
        session.persist(ACTIVE) { session.settings.put(SettingEntry(ACTIVE, Json.encodeToString(ids))) }
    }

    fun setEditing(id: String?) {
        _editingId.value = id
    }

    /** The canvas with its body, refreshed from the server; null when it failed (and the cached row stays). */
    suspend fun fetch(id: String): SavedCanvas? {
        val session = session ?: return null
        return try {
            service.fetch(session.server, session.account.userId, id).also(::upsert)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (e.status == 404) remove(id) else Log.w(TAG, "Couldn't fetch canvas $id", e)
            null
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't fetch canvas $id", e)
            null
        }
    }

    /**
     * Saves [body] (sealed off the main thread for a private canvas). Offline, or on a retriable failure, the body is
     * kept on the cached row and one queued save per canvas carries the latest to the server on reconnect.
     */
    suspend fun saveBody(id: String, body: JsonObject): BodySave {
        val session = session ?: return BodySave.Failed
        val canvas = get(id) ?: return BodySave.Failed
        val userId = session.account.userId
        val payload = try {
            withContext(Dispatchers.Default) { service.bodyPayload(userId, canvas, body) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't seal canvas $id", e)
            return BodySave.Failed
        }
        // Offline, or not on the server yet: the save waits behind its queued create.
        if (connectivity?.isOffline == true || isOfflineId(id)) return saveLocally(canvas, body, payload)
        return try {
            upsert(service.putBody(session.server, userId, canvas, payload, body))
            BodySave.Saved
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (networkErrorKind(e, connectivity?.pathAvailable ?: true).isRetriable && queue != null) return saveLocally(canvas, body, payload)
            Log.w(TAG, "Couldn't save canvas $id", e)
            BodySave.Failed
        }
    }

    /** Writes a designed layer into the canvas's stack; offline it waits in the queue like any body save. */
    suspend fun saveStyleLayer(layer: JsonObject, canvasId: String): BodySave {
        val body = get(canvasId)?.body ?: return BodySave.Failed
        return saveBody(canvasId, app.parchment.lib.canvas.CanvasStyleLayer.upsert(layer, body))
    }

    private suspend fun saveLocally(canvas: SavedCanvas, body: JsonObject, payload: JsonObject): BodySave {
        val queue = queue ?: return BodySave.Failed
        upsert(canvas.copy(body = body, bodyEncrypted = (payload["bodyEncrypted"] as? JsonPrimitive)?.content ?: canvas.bodyEncrypted, updatedAt = isoString(System.currentTimeMillis())))
        val mutation = buildJsonObject {
            put("id", canvas.id)
            put("body", body)
        }
        queue.enqueueLatest(SAVE_BODY, "$SAVE_BODY:${canvas.id}", mutation, strings.t("offline.sync.labels.update", mapOf("name" to canvas.name.orEmpty())))
        return BodySave.SavedLocally
    }

    /** The queued half of [saveBody] (`replaySaveBody`). */
    val saveBodyHandler = object : MutationHandler {
        override suspend fun execute(payload: JsonElement, ctx: MutationContext) {
            val session = session ?: error("No account is open")
            val record = payload.jsonObject
            val id = ctx.resolveId(record["id"]!!.jsonPrimitive.content)
            val body = record["body"]!!.jsonObject
            val canvas = get(id) ?: SavedCanvas(id)
            val sealed = withContext(Dispatchers.Default) { service.bodyPayload(session.account.userId, canvas, body) }
            upsert(service.putBody(session.server, session.account.userId, canvas, sealed, body))
        }
    }

    /** A new canvas holding [body] from the start: a measurement kept, say. */
    suspend fun createWith(draft: CanvasDraft, body: JsonObject): SavedCanvas? {
        val created = create(draft) ?: return null
        return if (saveBody(created.id, body) == BodySave.Failed) {
            history.error(strings.t("canvases.saveFailed"))
            null
        } else get(created.id)
    }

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
            val online: suspend () -> SavedCanvas = { service.create(session.server, session.account.userId, draft).also(::upsert) }
            sync?.queueing(online) {
                // Its envelope derives from the id the server mints, so the whole create waits for a connection.
                val local = SavedCanvas(
                    id = newOfflineId(), userId = session.account.userId, scheme = draft.scheme, name = draft.name,
                    description = draft.description, icon = draft.icon, iconColor = draft.iconColor, body = emptyCanvasBody(),
                    createdAt = isoString(System.currentTimeMillis()), updatedAt = isoString(System.currentTimeMillis()),
                )
                val payload = buildJsonObject {
                    put("tempId", local.id)
                    put("params", buildJsonObject {
                        put("metadata", draftJson(draft))
                        put("scheme", draft.scheme)
                    })
                }
                sync.enqueue(CREATE, payload, strings.t("offline.sync.labels.create", mapOf("name" to displayName(local))))
                upsert(local)
                local
            } ?: online()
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
            val online: suspend () -> SavedCanvas = {
                service.rename(session.server, session.account.userId, current, draft).also {
                    upsert(it)
                    recordRename(id, current, draft, it)
                }
            }
            sync?.queueing(online) {
                val local = current.copy(name = draft.name, description = draft.description, icon = draft.icon, iconColor = draft.iconColor)
                val payload = buildJsonObject {
                    put("id", id)
                    put("metadata", draftJson(draft))
                    put("previous", canvasJson.encodeToJsonElement(SavedCanvas.serializer(), current))
                }
                sync.enqueue(UPDATE, payload, strings.t("offline.sync.labels.update", mapOf("name" to displayName(local))))
                upsert(local)
                local
            } ?: online()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't rename canvas $id", e)
            history.error(strings.t("canvases.saveFailed"))
            null
        }
    }

    /** Undo puts the old name, description and icon back (`history.updated`). */
    private fun recordRename(id: String, before: SavedCanvas, draft: CanvasDraft, renamed: SavedCanvas) {
        val session = session ?: return
        val previous = CanvasDraft(before.name.orEmpty(), before.description, before.icon ?: "Map", before.iconColor ?: "iris", before.scheme)
        val apply: suspend (CanvasDraft) -> Unit = { target ->
            get(id)?.let { upsert(service.rename(session.server, session.account.userId, it, target)) }
        }
        val name = displayName(renamed)
        history.record(
            strings.t("history.updated", mapOf("name" to name)),
            strings.t("history.changedBack", mapOf("name" to name)),
            undo = { apply(previous) },
            redo = { apply(draft) },
        )
    }

    /** The caller confirms first and reports the outcome where the user is looking; null on failure. */
    suspend fun changeScheme(id: String, target: String): SavedCanvas? {
        val session = session ?: return null
        val current = get(id) ?: return null
        return try {
            service.changeScheme(session.server, session.account.userId, current, target).also(::upsert)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't switch canvas $id's privacy", e)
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
        if (sync != null && isOfflineId(id) && sync.cancelPendingCreate(CREATE, id)) {
            remove(id)
            return true
        }
        return try {
            var queued = false
            val online: suspend () -> Unit = { service.delete(session.server, id) }
            sync?.queueing(online) {
                val payload = buildJsonObject {
                    put("id", id)
                    put("previous", canvasJson.encodeToJsonElement(SavedCanvas.serializer(), existing))
                }
                sync.enqueue(DELETE, payload, strings.t("offline.sync.labels.delete", mapOf("name" to displayName(existing))))
                queued = true
            } ?: online()
            remove(id)
            if (queued) return true
            val name = displayName(existing)
            val draft = CanvasDraft(existing.name.orEmpty(), existing.description, existing.icon ?: "Map", existing.iconColor ?: "iris", existing.scheme)
            var current = id
            history.record(
                strings.t("history.deleted", mapOf("name" to name)),
                strings.t("history.restored", mapOf("name" to name)),
                undo = {
                    val again = service.create(session.server, session.account.userId, draft, existing.body ?: emptyCanvasBody())
                    upsert(again)
                    current = again.id
                },
                redo = {
                    service.delete(session.server, current)
                    remove(current)
                },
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
                redo = { applyArchived(id, archived) },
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

    /** An archive Ask made on the server (`archived` event), shown at once rather than waiting for realtime. */
    fun followArchived(id: String, archived: Boolean) = setArchivedAt(id, if (archived) java.time.Instant.now().toString() else null)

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
        if (id in _activeIds.value) writeActive(_activeIds.value - id)
        val session = session ?: return
        session.persist("canvas") { repository?.remove(id) }
    }

    // Queued writes (21e)

    /** `canvas:create`: the real create, then the offline id swapped for the server's everywhere it's held. */
    suspend fun replayCreate(payload: JsonElement, ctx: MutationContext) {
        val session = session ?: return
        val tempId = payload.jsonObject["tempId"]?.jsonPrimitive?.content ?: return
        val params = payload.jsonObject["params"]?.jsonObject ?: return
        val scheme = params["scheme"]?.jsonPrimitive?.content ?: CollectionScheme.SERVER_KEY
        val draft = draftFrom(params["metadata"]?.jsonObject ?: return, scheme)
        val created = service.create(session.server, session.account.userId, draft)
        ctx.mapId(tempId, created.id)
        if (session !== this.session) return
        _canvases.value = replaceOfflineRow(_canvases.value, tempId, created) { it.id }
        if (_editingId.value == tempId) _editingId.value = created.id
        if (tempId in _activeIds.value) writeActive(_activeIds.value.map { if (it == tempId) created.id else it })
        session.persist("canvas") {
            repository?.remove(tempId)
            repository?.upsert(created)
        }
    }

    fun rollbackCreate(payload: JsonElement) {
        payload.jsonObject["tempId"]?.jsonPrimitive?.content?.let(::remove)
    }

    suspend fun replayUpdate(payload: JsonElement, ctx: MutationContext) {
        val session = session ?: return
        val id = ctx.resolveId(payload.jsonObject["id"]?.jsonPrimitive?.content ?: return)
        val fields = payload.jsonObject["metadata"]?.jsonObject ?: return
        val current = get(id) ?: return
        val draft = draftFrom(fields, current.scheme)
        val renamed = service.rename(session.server, session.account.userId, current, draft)
        if (session === this.session) upsert(renamed)
    }

    suspend fun replayDelete(payload: JsonElement, ctx: MutationContext) {
        val session = session ?: return
        service.delete(session.server, ctx.resolveId(payload.jsonObject["id"]?.jsonPrimitive?.content ?: return))
    }

    /** Puts back the canvas as it was before a queued write the server refused. */
    fun rollbackRestore(snapshot: JsonElement?) {
        val previous = (snapshot as? JsonObject)?.let { runCatching { canvasJson.decodeFromJsonElement(SavedCanvas.serializer(), it) }.getOrNull() } ?: return
        upsert(previous)
    }

    private fun draftFrom(fields: JsonObject, scheme: String): CanvasDraft {
        fun text(key: String) = (fields[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
        return CanvasDraft(text("name").orEmpty(), text("description"), text("icon") ?: "Map", text("iconColor") ?: "iris", scheme)
    }

    private fun draftJson(draft: CanvasDraft) = buildJsonObject {
        put("name", draft.name)
        put("description", draft.description)
        put("icon", draft.icon)
        put("iconColor", draft.iconColor)
    }

    companion object {
        private const val TAG = "CanvasesStore"
        private const val ACTIVE = "canvases-active"
        const val SAVE_BODY = "canvas:saveBody"
        const val CREATE = "canvas:create"
        const val UPDATE = "canvas:update"
        const val DELETE = "canvas:delete"
        private val canvasJson = Json { ignoreUnknownKeys = true }
    }
}

/** How a body save landed, for the editor's status badge. */
enum class BodySave { Saved, SavedLocally, Failed }
