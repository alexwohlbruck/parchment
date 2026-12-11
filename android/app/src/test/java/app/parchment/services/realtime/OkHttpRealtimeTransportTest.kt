package app.parchment.services.realtime

import java.net.ServerSocket
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The heartbeat: a server that accepts the upgrade and then never answers a ping. */
class OkHttpRealtimeTransportTest {
    private val server = ServerSocket(0)

    @After
    fun stop() = server.close()

    @Test
    fun `a missed pong closes the socket`() {
        thread(isDaemon = true) { acceptAndStall() }
        val opened = CountDownLatch(1)
        val closed = CountDownLatch(1)
        val client = OkHttpClient.Builder().pingInterval(200, TimeUnit.MILLISECONDS).build()
        OkHttpRealtimeTransport(client).open(
            "ws://127.0.0.1:${server.localPort}/realtime?ticket=t",
            object : RealtimeListener {
                override fun onOpen() = opened.countDown()
                override fun onText(text: String) {}
                override fun onClosed() = closed.countDown()
            },
        )
        assertTrue(opened.await(5, TimeUnit.SECONDS))
        assertFalse(closed.await(100, TimeUnit.MILLISECONDS))
        assertTrue(closed.await(5, TimeUnit.SECONDS))
    }

    private fun acceptAndStall() {
        val socket = server.accept()
        val reader = socket.getInputStream().bufferedReader()
        val key = generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }
            .first { it.startsWith("Sec-WebSocket-Key:", ignoreCase = true) }.substringAfter(':').trim()
        val accept = Base64.getEncoder().encodeToString(
            MessageDigest.getInstance("SHA-1").digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray()),
        )
        socket.getOutputStream().write(
            "HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: $accept\r\n\r\n".toByteArray(),
        )
        socket.getOutputStream().flush()
        Thread.sleep(10_000)
    }
}
