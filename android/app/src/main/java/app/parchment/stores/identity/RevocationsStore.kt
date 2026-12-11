package app.parchment.stores.identity

import app.parchment.lib.identity.Revocations
import app.parchment.services.identity.RevocationsService
import app.parchment.services.realtime.RealtimeEvents
import app.parchment.services.realtime.RealtimeHandler
import app.parchment.services.realtime.RealtimeOwner
import app.parchment.services.storage.AccountScoped
import app.parchment.services.storage.AccountSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * `retryPendingRevocations`: delivers the revocations an identity reset left queued, whenever the identity becomes ready
 * and in sync, and on every realtime reconnect. One flush at a time; failures stay queued and nothing is shown.
 */
class RevocationsStore(
    private val scope: CoroutineScope,
    private val identity: IdentityStore,
    private val service: RevocationsService,
) : AccountScoped, RealtimeOwner {
    private var session: AccountSession? = null
    private var watching: Job? = null
    private var flushing: Deferred<Unit>? = null

    override val owner = "identity"

    override fun handlers(): Map<String, RealtimeHandler> = mapOf(RealtimeEvents.RECONNECTED to { _ -> scope.launch { retry() } })

    override suspend fun open(account: AccountSession) {
        session = account
        watching?.cancel()
        watching = scope.launch {
            identity.state.map { if (it.status == IdentityStatus.Ready) "${it.handle}|${it.localSigningKey}" else null }
                .distinctUntilChanged()
                .collect { if (it != null) retry() }
        }
    }

    override fun close() {
        session = null
        watching?.cancel()
        watching = null
        flushing?.cancel()
        flushing = null
    }

    suspend fun retry() {
        flushing?.takeIf { it.isActive }?.let { return it.await() }
        val session = session ?: return
        val state = identity.state.value
        val handle = state.handle ?: return
        if (state.status != IdentityStatus.Ready) return
        val task = scope.async {
            try {
                val peers = service.pending(session.server)
                if (peers.isEmpty()) return@async
                service.flush(session.server, Revocations.items(peers, handle, identity.keysForWriting().signing.privateKey))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
        flushing = task
        task.await()
    }
}
