package app.parchment.services.realtime

import app.parchment.services.connectivity.ConnectivityService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RealtimeServiceTest {
    private class FakeSocket(val url: String, val listener: RealtimeListener) : RealtimeSocket {
        val closes = mutableListOf<Pair<Int, String>>()
        val sent = mutableListOf<String>()
        override fun send(text: String) = sent.add(text)
        override fun close(code: Int, reason: String) {
            closes += code to reason
        }
    }

    private class Harness(scope: TestScope) {
        val sockets = mutableListOf<FakeSocket>()
        val tickets = mutableListOf<CompletableDeferred<String>?>()
        var mintCount = 0
        var autoMint = true
        val reconnects = mutableListOf<Unit>()
        val logs = mutableListOf<String>()
        val connectivity = ConnectivityService(scope.backgroundScope, probe = { false })
        val events = RealtimeEvents().apply { register("test", mapOf(RealtimeEvents.RECONNECTED to { _ -> reconnects += Unit })) }
        val service = RealtimeService(
            transport = { url, listener -> FakeSocket(url, listener).also { sockets += it } },
            mintTicket = {
                mintCount += 1
                if (autoMint) "ticket-$mintCount" else CompletableDeferred<String>().also { tickets += it }.await()
            },
            server = { "https://api.parchment.app" },
            events = events,
            connectivity = connectivity,
            scope = scope.backgroundScope,
            random = { 0.5 },
            log = { logs += it },
        )

        val last get() = sockets.last()
    }

    @Test
    fun `mints a ticket and opens the socket with it`() = runTest {
        val h = Harness(this)
        h.service.connect()
        runCurrent()
        assertEquals("wss://api.parchment.app/realtime?ticket=ticket-1", h.last.url)
        h.last.listener.onOpen()
        runCurrent()
        assertEquals(ConnectionState.Open, h.service.connectionState.value)
        h.service.connect()
        runCurrent()
        assertEquals(1, h.sockets.size)
    }

    @Test
    fun `a ticket that arrives after disconnect is dropped`() = runTest {
        val h = Harness(this)
        h.autoMint = false
        h.service.connect()
        runCurrent()
        h.service.disconnect()
        h.tickets.single()!!.complete("late")
        runCurrent()
        assertTrue(h.sockets.isEmpty())
        assertEquals(ConnectionState.Idle, h.service.connectionState.value)
    }

    @Test
    fun `only reopens dispatch realtime reconnected, once each`() = runTest {
        val h = Harness(this)
        h.service.connect()
        runCurrent()
        h.last.listener.onOpen()
        runCurrent()
        assertEquals(0, h.reconnects.size)
        h.last.listener.onClosed()
        runCurrent()
        assertEquals(ConnectionState.Closed, h.service.connectionState.value)
        advanceTimeBy(501)
        h.last.listener.onOpen()
        runCurrent()
        assertEquals(2, h.sockets.size)
        assertEquals(1, h.reconnects.size)
    }

    @Test
    fun `reconnects back off and reset on open`() = runTest {
        val h = Harness(this)
        h.service.connect()
        runCurrent()
        repeat(4) {
            h.last.listener.onClosed()
            runCurrent()
        }
        assertEquals(listOf("reconnect attempt 0 in 500ms"), h.logs.filter { it.startsWith("reconnect") })
        advanceTimeBy(501)
        h.last.listener.onClosed()
        runCurrent()
        advanceTimeBy(1_001)
        h.last.listener.onOpen()
        runCurrent()
        h.last.listener.onClosed()
        runCurrent()
        assertEquals(
            listOf("reconnect attempt 0 in 500ms", "reconnect attempt 1 in 1000ms", "reconnect attempt 0 in 500ms"),
            h.logs.filter { it.startsWith("reconnect") },
        )
    }

    @Test
    fun `no reconnects while offline, and the network coming back opens at once`() = runTest {
        val h = Harness(this)
        h.service.connect()
        runCurrent()
        h.last.listener.onOpen()
        runCurrent()
        h.connectivity.setPathAvailable(false)
        h.last.listener.onClosed()
        runCurrent()
        advanceTimeBy(60_000)
        assertEquals(1, h.sockets.size)
        assertTrue(h.logs.none { it.startsWith("reconnect") })

        h.connectivity.setPathAvailable(true)
        runCurrent()
        assertEquals(2, h.sockets.size)
        h.last.listener.onOpen()
        runCurrent()
        assertEquals(1, h.reconnects.size)
    }

    @Test
    fun `a failed mint closes and backs off`() = runTest {
        val h = Harness(this)
        var fail = true
        val service = RealtimeService(
            transport = { url, listener -> FakeSocket(url, listener).also { h.sockets += it } },
            mintTicket = { if (fail) throw IllegalStateException("401") else "t" },
            server = { "http://localhost:5000" },
            events = h.events,
            connectivity = h.connectivity,
            scope = backgroundScope,
            random = { 0.0 },
        )
        service.connect()
        runCurrent()
        assertEquals(ConnectionState.Closed, service.connectionState.value)
        fail = false
        advanceTimeBy(451)
        assertEquals("ws://localhost:5000/realtime?ticket=t", h.last.url)
    }

    @Test
    fun `suspending keeps the catch-up and disconnect resets it`() = runTest {
        val h = Harness(this)
        h.service.connect()
        runCurrent()
        h.last.listener.onOpen()
        runCurrent()

        h.service.enterBackground()
        advanceTimeBy(5_000)
        h.service.enterForeground()
        runCurrent()
        assertTrue(h.last.closes.isEmpty())

        h.service.enterBackground()
        advanceTimeBy(20_001)
        assertEquals(listOf(1000 to "background"), h.last.closes)
        assertEquals(ConnectionState.Closed, h.service.connectionState.value)
        h.service.enterForeground()
        runCurrent()
        h.last.listener.onOpen()
        runCurrent()
        assertEquals(2, h.sockets.size)
        assertEquals(1, h.reconnects.size)

        h.service.disconnect()
        assertEquals(listOf(1000 to "client disconnect"), h.last.closes)
        h.service.connect()
        runCurrent()
        h.last.listener.onOpen()
        runCurrent()
        assertEquals(1, h.reconnects.size)
    }

    @Test
    fun `a socket lost in the background waits for the foreground`() = runTest {
        val h = Harness(this)
        h.service.connect()
        runCurrent()
        h.last.listener.onOpen()
        runCurrent()
        h.service.enterBackground()
        h.last.listener.onClosed()
        advanceTimeBy(60_000)
        assertEquals(1, h.sockets.size)
        h.service.enterForeground()
        runCurrent()
        h.last.listener.onOpen()
        runCurrent()
        assertEquals(2, h.sockets.size)
        assertEquals(1, h.reconnects.size)
    }

    @Test
    fun `frames dispatch in order and send needs an open socket`() = runTest {
        val h = Harness(this)
        val seen = mutableListOf<String>()
        h.events.register("seen", mapOf("a" to { _ -> seen += "a" }, "b" to { _ -> seen += "b" }))
        h.service.connect()
        runCurrent()
        h.service.send(kotlinx.serialization.json.buildJsonObject {})
        h.last.listener.onOpen()
        h.last.listener.onText("""{"event":"a","payload":{}}""")
        h.last.listener.onText("garbage")
        h.last.listener.onText("""{"event":"b","payload":{}}""")
        runCurrent()
        h.service.send(kotlinx.serialization.json.buildJsonObject {})
        assertEquals(listOf("a", "b"), seen)
        assertEquals(listOf("{}"), h.last.sent)
    }
}
