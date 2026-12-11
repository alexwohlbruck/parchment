package app.parchment.stores.library

import app.parchment.services.sync.MutationContext
import app.parchment.stores.SyncStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

import android.util.Log
import app.parchment.lib.api.ApiException
import app.parchment.lib.library.PublicLinkKind
import app.parchment.lib.library.publicLinkUrl
import app.parchment.lib.library.RouteParams
import app.parchment.lib.sync.keepOfflineRows
import app.parchment.lib.sync.newOfflineId
import app.parchment.lib.sync.optimisticWrite
import app.parchment.lib.sync.replaceOfflineRow
import app.parchment.lib.time.isoString
import app.parchment.services.library.RouteRepository
import app.parchment.services.library.RoutesService
import app.parchment.services.storage.AccountScoped
import app.parchment.services.storage.AccountSession
import app.parchment.services.system.AppStrings
import app.parchment.stores.HistoryStore
import app.parchment.types.SavedRoute
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The web's routes.store.ts with the read paths of routes.service.ts: painted from the account database (envelopes
 * only), hydrated in memory, and refetched on appear and on foreground, since routes have no realtime events.
 */
class RoutesStore(
    private val service: RoutesService,
    private val history: HistoryStore,
    private val strings: AppStrings,
    private val sync: SyncStore? = null,
    private val seedForWriting: () -> ByteArray = { error("No identity seed") },
) : AccountScoped {
    private var session: AccountSession? = null
    private var repository: RouteRepository? = null
    private var inFlight: CompletableDeferred<Unit>? = null

    private val _routes = MutableStateFlow<List<SavedRoute>>(emptyList())
    val routes: StateFlow<List<SavedRoute>> = _routes.asStateFlow()

    private val _fetching = MutableStateFlow(false)
    val fetching: StateFlow<Boolean> = _fetching.asStateFlow()

    override suspend fun open(account: AccountSession) {
        session = account
        val repository = RouteRepository(account).also { this.repository = it }
        _routes.value = repository.load().map { service.hydrate(it, account.account.userId) }
    }

    override fun close() {
        session = null
        repository = null
        inFlight = null
        _routes.value = emptyList()
        _fetching.value = false
    }

    fun get(id: String): SavedRoute? = _routes.value.firstOrNull { it.id == id }

    /** One fetch at a time; a failure keeps what's painted. */
    suspend fun refresh() {
        inFlight?.let { return it.await() }
        val session = session ?: return
        val done = CompletableDeferred<Unit>().also { inFlight = it }
        _fetching.value = true
        try {
            val fetched = service.list(session.server, session.account.userId)
            if (session !== this.session) return
            _routes.value = keepOfflineRows(_routes.value, fetched) { it.id }
            session.persist("routes") { repository?.replaceAll(fetched) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't fetch routes", e)
        } finally {
            if (session === this.session) _fetching.value = false
            inFlight = null
            done.complete(Unit)
        }
    }

    /** A route's page: the fresh row, the cached one when offline, or null when it's gone. */
    suspend fun fetch(id: String): SavedRoute? {
        val session = session ?: return null
        val fetched = try {
            service.fetch(session.server, session.account.userId, id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't fetch route $id", e)
            return get(id)
        }
        if (session !== this.session) return null
        if (fetched == null) remove(id) else upsert(fetched)
        return fetched
    }

    suspend fun delete(id: String): Boolean {
        val session = session ?: return false
        return try {
            val online: suspend () -> Unit = { service.delete(session.server, id) }
            val existing = get(id)
            sync?.queueing(online) {
                // A route that only ever existed on this device just goes.
                if (sync.cancelPendingCreate(CREATE, id)) return@queueing
                val payload = buildJsonObject {
                    put("id", id)
                    put("previous", existing?.let { routeJson.encodeToJsonElement(SavedRoute.serializer(), it) } ?: JsonNull)
                }
                sync.enqueue(DELETE, payload, strings.t("offline.sync.labels.delete", mapOf("name" to displayName(existing))))
            } ?: online()
            remove(id)
            history.show(strings.t("library.routeDetail.deleted"))
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't delete route $id", e)
            history.error(strings.t("library.routeDetail.deleteFailed"))
            false
        }
    }

    /**
     * Saves a drawn route (`createRoute`); throws when it can't, so the builder can say so. Offline it's kept under an
     * offline id and the create replays on reconnect.
     */
    suspend fun create(mode: String, scheme: String, metadata: JsonObject, body: JsonObject): SavedRoute {
        val session = session ?: error("Signed out")
        val seed = seedForWriting()
        val params = RouteParams(mode, scheme, metadata, body)
        val online: suspend () -> SavedRoute = {
            service.create(session.server, session.account.userId, seed, mode, scheme, metadata, body).also { if (session === this.session) upsert(it) }
        }
        return sync?.queueing(online) {
            val local = params.local(newOfflineId(), isoString(System.currentTimeMillis()))
            sync.enqueue(CREATE, buildJsonObject { put("tempId", local.id); put("params", params.json()) }, label("create", local.name))
            upsert(local)
            local
        } ?: online()
    }

    /** Saves an edited route in place (`updateRoute`), with Undo and Redo back to what it was. Offline the edit shows at once and replays. */
    suspend fun update(route: SavedRoute, mode: String, metadata: JsonObject, body: JsonObject): SavedRoute {
        val online: suspend () -> SavedRoute = { updateOnline(route, mode, metadata, body) }
        return sync?.queueing(online) {
            val params = RouteParams(mode, route.scheme, metadata, body)
            val local = params.local(route.id, isoString(System.currentTimeMillis()))
                .copy(createdAt = route.createdAt, archivedAt = route.archivedAt, publicToken = route.publicToken, isPublic = route.isPublic,
                    metadataEncrypted = route.metadataEncrypted, bodyEncrypted = route.bodyEncrypted)
            val payload = buildJsonObject {
                put("id", route.id)
                put("updates", params.json())
                put("previous", routeJson.encodeToJsonElement(SavedRoute.serializer(), route))
            }
            sync.enqueue(UPDATE, payload, label("update", local.name))
            upsert(local)
            local
        } ?: online()
    }

    private fun label(action: String, name: String?) =
        strings.t("offline.sync.labels.$action", mapOf("name" to (name ?: strings.t("library.entities.routes.untitled"))))

    private suspend fun updateOnline(route: SavedRoute, mode: String, metadata: JsonObject, body: JsonObject): SavedRoute {
        val previousMetadata = buildJsonObject {
            route.name?.let { put("name", it) }
            route.description?.let { put("description", it) }
            route.icon?.let { put("icon", it) }
            route.iconColor?.let { put("iconColor", it) }
        }
        val previous = Triple(route.mode, previousMetadata, route.body ?: JsonObject(emptyMap()))
        val saved = write(route, mode, metadata, body)
        val name = displayName(saved)
        history.record(
            strings.t("history.updated", mapOf("name" to name)),
            strings.t("history.changedBack", mapOf("name" to name)),
            undo = { write(route, previous.first, previous.second, previous.third) },
            redo = { write(route, mode, metadata, body) },
        )
        return saved
    }

    private suspend fun write(route: SavedRoute, mode: String, metadata: JsonObject, body: JsonObject): SavedRoute {
        val session = session ?: error("Signed out")
        val saved = service.update(session.server, session.account.userId, seedForWriting(), route.id, mode, route.scheme, metadata, body)
            .copy(archivedAt = get(route.id)?.archivedAt ?: route.archivedAt)
        if (session === this.session) upsert(saved)
        return saved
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
            Log.w(TAG, "Couldn't archive route $id", e)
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

    /** The route's link, created when it has none (the same token comes back when it has). Null after a failure notice. */
    suspend fun shareLink(id: String): String? {
        val session = session ?: return null
        val current = get(id) ?: return null
        current.publicToken?.let { return publicLinkUrl(session.server, PublicLinkKind.Route, it) }
        return try {
            val token = service.createLink(session.server, id).publicToken
            upsert(current.copy(publicToken = token, isPublic = true))
            publicLinkUrl(session.server, PublicLinkKind.Route, token)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't create route $id's link", e)
            history.error(strings.t(if ((e as? ApiException)?.status == 400) "library.routeDetail.linkPrivate" else "library.routeDetail.linkCreateFailed"))
            null
        }
    }

    suspend fun turnOffLink(id: String) {
        val session = session ?: return
        val current = get(id) ?: return
        try {
            service.revokeLink(session.server, id)
            upsert(current.copy(publicToken = null, isPublic = false))
            history.show(strings.t("library.routeDetail.linkOff"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't turn off route $id's link", e)
            history.error(strings.t("library.routeDetail.linkRevokeFailed"))
        }
    }

    fun displayName(route: SavedRoute?): String = when {
        route == null -> ""
        else -> route.name?.takeIf { it.isNotEmpty() } ?: strings.t("library.entities.routes.untitled")
    }

    /** An archive Ask made on the server (`archived` event), shown at once rather than waiting for realtime. */
    fun followArchived(id: String, archived: Boolean) = setArchivedAt(id, if (archived) java.time.Instant.now().toString() else null)

    private fun setArchivedAt(id: String, archivedAt: String?) {
        get(id)?.let { upsert(it.copy(archivedAt = archivedAt)) }
    }

    private fun upsert(route: SavedRoute) {
        _routes.update { list ->
            val index = list.indexOfFirst { it.id == route.id }
            if (index < 0) listOf(route) + list else list.toMutableList().also { it[index] = route }
        }
        val session = session ?: return
        session.persist("route") { repository?.upsert(route) }
    }

    private fun remove(id: String) {
        _routes.update { list -> list.filterNot { it.id == id } }
        val session = session ?: return
        session.persist("route") { repository?.remove(id) }
    }

    /** `route:create`: the real create, then the offline row swapped for the server's. */
    suspend fun replayCreate(payload: JsonElement, ctx: MutationContext) {
        val session = session ?: return
        val tempId = payload.jsonObject["tempId"]?.jsonPrimitive?.content ?: return
        val params = RouteParams.from(payload.jsonObject["params"] as? JsonObject) ?: return
        val created = service.create(session.server, session.account.userId, seedForWriting(), params.mode, params.scheme, params.metadata, params.body)
        ctx.mapId(tempId, created.id)
        if (session !== this.session) return
        _routes.value = replaceOfflineRow(_routes.value, tempId, created) { it.id }
        session.persist("route") {
            repository?.remove(tempId)
            repository?.upsert(created)
        }
    }

    fun rollbackCreate(payload: JsonElement) {
        payload.jsonObject["tempId"]?.jsonPrimitive?.content?.let(::remove)
    }

    /** `route:update`: every field again, in the route's own scheme. */
    suspend fun replayUpdate(payload: JsonElement, ctx: MutationContext) {
        val id = ctx.resolveId(payload.jsonObject["id"]?.jsonPrimitive?.content ?: return)
        val params = RouteParams.from(payload.jsonObject["updates"] as? JsonObject) ?: return
        val current = get(id) ?: SavedRoute(id = id, scheme = params.scheme)
        write(current.copy(scheme = params.scheme), params.mode, params.metadata, params.body)
    }

    suspend fun replayDelete(payload: JsonElement, ctx: MutationContext) {
        val session = session ?: return
        service.delete(session.server, ctx.resolveId(payload.jsonObject["id"]?.jsonPrimitive?.content ?: return))
    }

    /** Puts back the route as it was before a queued delete the server refused. */
    fun rollbackRestore(snapshot: JsonElement?) {
        val previous = (snapshot as? JsonObject)?.let { runCatching { routeJson.decodeFromJsonElement(SavedRoute.serializer(), it) }.getOrNull() } ?: return
        upsert(previous)
    }

    companion object {
        const val CREATE = "route:create"
        const val UPDATE = "route:update"
        const val DELETE = "route:delete"
        private val routeJson = Json { ignoreUnknownKeys = true }

        const val TAG = "RoutesStore"
    }
}
