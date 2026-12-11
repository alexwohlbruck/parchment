package app.parchment.services.sync

import android.util.Log
import app.parchment.lib.api.ApiException
import app.parchment.lib.api.networkErrorKind
import app.parchment.services.connectivity.ConnectivityService
import app.parchment.services.storage.AccountScoped
import app.parchment.services.storage.AccountSession
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The web's sync.store.ts engine: writes made offline, replayed in order once the server answers.
 * The caller has already applied the optimistic change. A retriable failure leaves the entry pending
 * for the next reconnect; any other marks it failed and rolls it back. Entries live in the account
 * database, so they survive a relaunch and vanish with the account.
 */
class MutationQueue(
    private val registry: MutationRegistry,
    private val connectivity: ConnectivityService,
    private val scope: CoroutineScope,
    private val storageFor: (AccountSession) -> QueueStorage = ::MutationRepository,
    private val clock: () -> Long = System::currentTimeMillis,
    private val log: (String) -> Unit = { Log.w(TAG, it) },
) : AccountScoped {
    private val _entries = MutableStateFlow<List<QueuedMutation>>(emptyList())
    val entries: StateFlow<List<QueuedMutation>> = _entries.asStateFlow()

    private var storage: QueueStorage? = null
    private var idMap = emptyMap<String, String>()
    private var flushing = false

    private val _isFlushing = MutableStateFlow(false)

    /** True while entries replay, for the status chip's Syncing… */
    val isFlushing: StateFlow<Boolean> = _isFlushing.asStateFlow()

    private val ctx = object : MutationContext {
        override fun resolveId(id: String) = idMap[id] ?: id

        override suspend fun mapId(tempId: String, serverId: String) {
            idMap = idMap + (tempId to serverId)
            storage?.mapId(tempId, serverId)
        }
    }

    init {
        connectivity.onReconnected { scope.launch { flush() } }
    }

    override suspend fun open(account: AccountSession) = open(storageFor(account))

    /** Loads the queue from [storage], resuming interrupted entries, and replays anything pending. */
    suspend fun open(storage: QueueStorage) {
        this.storage = storage
        _entries.value = storage.load()
        idMap = storage.offlineIds()
        if (_entries.value.any { it.status == MutationStatus.Pending }) scope.launch { flush() }
    }

    override fun close() {
        storage = null
        _entries.value = emptyList()
        idMap = emptyMap()
    }

    /** Inserts as pending and returns once the insert has committed, then flushes when online. */
    suspend fun enqueue(type: String, payload: JsonElement, label: String, key: String? = null): String {
        val storage = storage ?: error("No account is open")
        val entry = QueuedMutation(UUID.randomUUID().toString(), type, payload, label, clock(), key = key)
        storage.insert(entry)
        _entries.update { it + entry }
        flushSoon()
        return entry.id
    }

    /** A pending entry with the same [key] takes the new payload instead of adding a row. */
    suspend fun enqueueLatest(type: String, key: String, payload: JsonElement, label: String): String {
        val existing = _entries.value.firstOrNull { it.key == key && it.status == MutationStatus.Pending }
            ?: return enqueue(type, payload, label, key)
        val updated = existing.copy(payload = payload, label = label, createdAt = clock())
        storage?.replaceBody(updated)
        replace(updated)
        flushSoon()
        return existing.id
    }

    /** One entry at a time, oldest first, while online. Entries without a handler are skipped and kept. */
    suspend fun flush() {
        if (flushing) return
        val storage = storage ?: return
        flushing = true
        _isFlushing.value = true
        try {
            val skipped = mutableSetOf<String>()
            while (!connectivity.isOffline && this.storage === storage) {
                val item = _entries.value.firstOrNull { it.status == MutationStatus.Pending && it.id !in skipped } ?: break
                val handler = registry[item.type]
                if (handler == null) {
                    log("No handler for queued ${item.type}")
                    skipped += item.id
                    continue
                }
                val syncing = item.copy(status = MutationStatus.Syncing, attempts = item.attempts + 1)
                update(storage, syncing)
                try {
                    handler.execute(item.payload, ctx)
                    remove(storage, item.id)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (networkErrorKind(e, connectivity.pathAvailable).isRetriable) {
                        update(storage, syncing.copy(status = MutationStatus.Pending))
                        break
                    }
                    update(storage, syncing.copy(status = MutationStatus.Failed, error = (e as? ApiException)?.serverMessage))
                    rollback(handler, item.payload)
                }
            }
        } finally {
            flushing = false
            _isFlushing.value = false
        }
    }

    /** Rolls back and removes an entry, unless it's syncing. */
    suspend fun cancel(id: String) {
        val item = _entries.value.firstOrNull { it.id == id } ?: return
        if (item.status == MutationStatus.Syncing) return
        registry[item.type]?.let { rollback(it, item.payload) }
        storage?.let { remove(it, id) }
    }

    /** Re-queues a failed entry; its rollback already ran, so a replay re-applies the server's answer. */
    suspend fun retry(id: String) {
        val item = _entries.value.firstOrNull { it.id == id } ?: return
        storage?.let { update(it, item.copy(status = MutationStatus.Pending, error = null)) }
        flushSoon()
    }

    /** Drops a failed entry without retrying. */
    suspend fun dismiss(id: String) {
        storage?.let { remove(it, id) }
    }

    /** Whether unfailed queued work names this entity as its `id` or `tempId`. */
    fun hasPendingFor(entityId: String): Boolean = _entries.value.any {
        it.status != MutationStatus.Failed && (it.payload.field("id") == entityId || it.payload.field("tempId") == entityId)
    }

    /** Drops a queued create for an entity since deleted locally. True when there was one. */
    suspend fun cancelPendingCreate(type: String, entityId: String): Boolean {
        val item = _entries.value.firstOrNull {
            it.type == type && it.status != MutationStatus.Syncing && it.payload.field("tempId") == entityId
        } ?: return false
        storage?.let { remove(it, item.id) }
        return true
    }

    private fun flushSoon() {
        if (!connectivity.isOffline) scope.launch { flush() }
    }

    private suspend fun update(storage: QueueStorage, entry: QueuedMutation) {
        storage.setStatus(entry)
        replace(entry)
    }

    private suspend fun remove(storage: QueueStorage, id: String) {
        storage.delete(id)
        _entries.update { entries -> entries.filter { it.id != id } }
        if (_entries.value.isEmpty()) {
            idMap = emptyMap()
            storage.clearOfflineIds()
        }
    }

    private fun replace(entry: QueuedMutation) = _entries.update { entries -> entries.map { if (it.id == entry.id) entry else it } }

    private fun rollback(handler: MutationHandler, payload: JsonElement) {
        try {
            handler.rollback(payload)
        } catch (e: Exception) {
            log("Rollback failed: $e")
        }
    }

    private companion object {
        const val TAG = "MutationQueue"

        fun JsonElement.field(name: String) = ((this as? JsonObject)?.get(name) as? JsonPrimitive)?.takeIf { it.isString }?.content
    }
}
