package app.parchment.stores

import app.parchment.services.sync.MutationQueue
import app.parchment.services.sync.MutationStatus
import app.parchment.services.sync.QueuedMutation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** What the Pending changes UI (Offline maps) reads about the queue. */
data class SyncCounts(val pending: List<QueuedMutation> = emptyList(), val failed: List<QueuedMutation> = emptyList()) {
    val hasWork: Boolean get() = pending.isNotEmpty() || failed.isNotEmpty()
}

class SyncStore(queue: MutationQueue, scope: CoroutineScope) {
    val counts: StateFlow<SyncCounts> = queue.entries
        .map { entries -> SyncCounts(entries.filter { it.status != MutationStatus.Failed }, entries.filter { it.status == MutationStatus.Failed }) }
        .stateIn(scope, SharingStarted.Eagerly, SyncCounts())
}
