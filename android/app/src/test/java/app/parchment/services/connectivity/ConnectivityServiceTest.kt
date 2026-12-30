package app.parchment.services.connectivity

import app.parchment.lib.connectivity.DefaultNetwork
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectivityServiceTest {
    private class Harness(scope: TestScope) {
        val probes = mutableListOf<Long>()
        var answers = false
        var reconnected = 0
        var dropped = 0
        val service = ConnectivityService(scope.backgroundScope, probe = { probes += scope.currentTime; answers }, onFreshNetwork = { dropped += 1 })
            .also { it.onReconnected { reconnected += 1 } }
    }

    @Test
    fun `status comes from the path and the server`() {
        assertEquals(ConnectivityStatus.Online, ConnectivityService.statusOf(pathAvailable = true, serverReachable = true))
        assertEquals(ConnectivityStatus.Reconnecting, ConnectivityService.statusOf(pathAvailable = true, serverReachable = false))
        assertEquals(ConnectivityStatus.Offline, ConnectivityService.statusOf(pathAvailable = false, serverReachable = false))
    }

    @Test
    fun `probes at 5, 10, 20, 30 and 30 s until the server answers`() = runTest {
        val h = Harness(this)
        h.service.reportUnreachable()
        assertEquals(ConnectivityStatus.Reconnecting, h.service.status.value)
        assertTrue(h.service.isOffline)
        advanceTimeBy(95_001)
        assertEquals(listOf(5_000L, 15_000, 35_000, 65_000, 95_000), h.probes)
        h.answers = true
        advanceTimeBy(30_001)
        assertEquals(ConnectivityStatus.Online, h.service.status.value)
        assertEquals(1, h.reconnected)
    }

    @Test
    fun `any response marks the server reachable and fires once per recovery`() = runTest {
        val h = Harness(this)
        h.service.reportUnreachable()
        h.service.reportUnreachable()
        h.service.reportReachable()
        h.service.reportReachable()
        assertEquals(1, h.reconnected)
        advanceTimeBy(60_000)
        assertTrue(h.probes.isEmpty())
    }

    @Test
    fun `without a network it keeps checking on the backoff, and a network appearing checks at once`() = runTest {
        val h = Harness(this)
        h.service.setPathAvailable(false)
        h.service.reportUnreachable()
        assertEquals(ConnectivityStatus.Offline, h.service.status.value)
        advanceTimeBy(15_001)
        assertEquals(listOf(5_000L, 15_000), h.probes)
        h.probes.clear()

        h.answers = true
        h.service.setPathAvailable(true)
        runCurrent()
        assertEquals(1, h.probes.size)
        assertFalse(h.service.isOffline)
        assertEquals(1, h.reconnected)
    }

    @Test
    fun `losing and regaining the network fires onReconnected`() = runTest {
        val h = Harness(this)
        h.service.setPathAvailable(false)
        h.service.setPathAvailable(true)
        assertEquals(1, h.reconnected)
        assertTrue(h.probes.isEmpty())
    }

    @Test
    fun `a new network while reconnecting drops old connections and checks at once`() = runTest {
        val h = Harness(this)
        h.service.reportUnreachable()
        h.answers = true
        h.service.networkChanged(DefaultNetwork.Change(usable = true, fresh = true))
        runCurrent()
        assertEquals(1, h.dropped)
        assertEquals(listOf(0L), h.probes)
        assertEquals(ConnectivityStatus.Online, h.service.status.value)
    }

    @Test
    fun `a network reported blocked comes back online once the server answers`() = runTest {
        val h = Harness(this)
        h.service.networkChanged(DefaultNetwork.Change(usable = false, fresh = false))
        assertEquals(ConnectivityStatus.Offline, h.service.status.value)
        h.answers = true
        advanceTimeBy(5_001)
        assertEquals(ConnectivityStatus.Online, h.service.status.value)
        assertEquals(1, h.reconnected)
        assertEquals(0, h.dropped)
    }
}
