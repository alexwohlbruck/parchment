package app.parchment.stores

import app.parchment.lib.api.networkErrorKind
import app.parchment.lib.sync.syncFailureToast
import app.parchment.services.sync.MutationQueue
import app.parchment.services.sync.MutationStatus
import app.parchment.services.sync.QueuedMutation
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement

/** What the Pending changes UI reads about the queue. */
data class SyncCounts(val pending: List<QueuedMutation> = emptyList(), val failed: List<QueuedMutation> = emptyList()) {
    val hasWork: Boolean get() = pending.isNotEmpty() || failed.isNotEmpty()
    val pendingCount: Int get() = pending.count { it.status == MutationStatus.Pending }
}

/**
 * The web's sync.store.ts around [MutationQueue]: the queue-or-call decision every library write makes, the Pending
 * changes sheet's state, and the failure toast with Review.
 */
class SyncStore(
    private val queue: MutationQueue,
    scope: CoroutineScope,
    private val isOffline: () -> Boolean = { false },
    private val toast: ((key: String, args: Map<String, Any?>, review: () -> Unit) -> Unit)? = null,
) {
    val counts: StateFlow<SyncCounts> = queue.entries
        .map { entries -> SyncCounts(entries.filter { it.status != MutationStatus.Failed }, entries.filter { it.status == MutationStatus.Failed }) }
        .stateIn(scope, SharingStarted.Eagerly, SyncCounts())

    val isFlushing: StateFlow<Boolean> get() = queue.isFlushing

    /** The Pending changes sheet, opened from the chip or the toast's Review. */
    val reviewOpen = MutableStateFlow(false)

    init {
        scope.launch {
            var failedBefore = emptySet<String>()
            counts.collect { counts ->
                val failedNow = counts.failed.map { it.id }.toSet()
                if (failedNow.any { it !in failedBefore }) {
                    syncFailureToast(counts.failed.map { it.label })?.let { (key, args) -> toast?.invoke(key, args) { reviewOpen.value = true } }
                }
                failedBefore = failedNow
                if (!counts.hasWork) reviewOpen.value = false
            }
        }
    }

    /** Runs [online], or [offline] (which applies locally and enqueues) with no connection or when the call dies on the network. */
    suspend fun <T> queueing(online: suspend () -> T, offline: suspend () -> T): T {
        if (isOffline()) return offline()
        return try {
            online()
        } catch (e: IOException) {
            if (networkErrorKind(e).isRetriable) offline() else throw e
        }
    }

    suspend fun enqueue(type: String, payload: JsonElement, label: String): String = queue.enqueue(type, payload, label)

    suspend fun cancel(id: String) = queue.cancel(id)

    suspend fun retry(id: String) = queue.retry(id)

    suspend fun dismiss(id: String) = queue.dismiss(id)

    suspend fun cancelPendingCreate(type: String, entityId: String) = queue.cancelPendingCreate(type, entityId)
}
