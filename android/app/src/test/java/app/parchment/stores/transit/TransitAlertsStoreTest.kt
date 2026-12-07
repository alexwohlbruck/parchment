package app.parchment.stores.transit

import app.parchment.lib.transit.AlertQuery
import app.parchment.types.ServiceAlert
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

// The web's stores/transit/transit-alerts.store.test.ts.

class TransitAlertsStoreTest {
    private val query = AlertQuery("f", routeIds = listOf("4"))

    @Test
    fun `an answer is cached for its query until the ttl passes`() = runTest {
        var clock = 0L
        var calls = 0
        val store = TransitAlertsStore(backgroundScope, { calls++; listOf(ServiceAlert("a$calls")) }, now = { clock })
        assertEquals("a1", store.alerts(query).single().id)
        assertEquals("a1", store.alerts(query.copy(routeIds = listOf("4"))).single().id)
        clock = 61_000
        assertEquals("a2", store.alerts(query).single().id)
        assertEquals(2, calls)
    }

    @Test
    fun `callers in flight share one request`() = runTest {
        var calls = 0
        val gate = CompletableDeferred<Unit>()
        val store = TransitAlertsStore(backgroundScope, { calls++; gate.await(); listOf(ServiceAlert("a")) })
        val first = async { store.alerts(query) }
        val second = async { store.alerts(query) }
        runCurrent()
        gate.complete(Unit)
        assertEquals(first.await(), second.await())
        assertEquals(1, calls)
    }

    @Test
    fun `a failure is cached as no alerts, and an empty query isn't sent`() = runTest {
        var calls = 0
        val store = TransitAlertsStore(backgroundScope, { calls++; error("down") })
        assertEquals(emptyList<ServiceAlert>(), store.alerts(query))
        assertEquals(emptyList<ServiceAlert>(), store.alerts(query))
        assertEquals(emptyList<ServiceAlert>(), store.alerts(AlertQuery("f")))
        assertEquals(1, calls)
    }

    @Test
    fun `closing forgets everything`() = runTest {
        var calls = 0
        val store = TransitAlertsStore(backgroundScope, { calls++; listOf(ServiceAlert("a")) })
        store.alerts(query)
        store.close()
        assertEquals(emptyList<ServiceAlert>(), store.peek(query))
        store.alerts(query)
        assertEquals(2, calls)
    }
}
