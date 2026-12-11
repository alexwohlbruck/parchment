package app.parchment.stores.transit

import app.parchment.lib.transit.AlertQuery
import app.parchment.services.storage.AccountScoped
import app.parchment.services.storage.AccountSession
import app.parchment.types.ServiceAlert
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async

/**
 * Service alerts shared by every surface asking about the same line or stop (`transit-alerts.store.ts`): each answer
 * is cached by its query for [ttlMs], requests in flight are joined, and a failure is cached as no alerts. A query
 * naming no route, stop or trip isn't sent. Memory only; runs on the main thread.
 */
class TransitAlertsStore(
    private val scope: CoroutineScope,
    private val fetch: suspend (AlertQuery) -> List<ServiceAlert>,
    private val now: () -> Long = System::currentTimeMillis,
    private val ttlMs: Long = 60_000,
) : AccountScoped {
    private class Entry(val alerts: List<ServiceAlert>, val fetchedAt: Long)

    private val cache = mutableMapOf<String, Entry>()
    private val inFlight = mutableMapOf<String, Deferred<List<ServiceAlert>>>()

    /** Alerts for [query], from the cache while fresh. Never throws. */
    suspend fun alerts(query: AlertQuery): List<ServiceAlert> {
        if (query.isEmpty) return emptyList()
        val key = query.key
        cache[key]?.takeIf { now() - it.fetchedAt < ttlMs }?.let { return it.alerts }
        inFlight[key]?.let { return it.await() }
        val request = scope.async {
            val alerts = try {
                fetch(query)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            cache[key] = Entry(alerts, now())
            inFlight.remove(key)
            alerts
        }
        inFlight[key] = request
        return request.await()
    }

    /** The cached answer without asking. */
    fun peek(query: AlertQuery): List<ServiceAlert> = cache[query.key]?.alerts.orEmpty()

    override suspend fun open(account: AccountSession) {}

    override fun close() {
        cache.clear()
        inFlight.clear()
    }
}
