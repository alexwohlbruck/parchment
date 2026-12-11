package app.parchment.lib.realtime

import org.junit.Assert.assertEquals
import org.junit.Test

class RealtimeUrlTest {
    @Test
    fun `builds the socket URL from the server`() {
        assertEquals("wss://api.parchment.app/realtime?ticket=abc", buildWsUrl("https://api.parchment.app", "abc"))
        assertEquals("ws://localhost:5000/realtime?ticket=abc", buildWsUrl("http://localhost:5000/", "abc"))
        assertEquals("wss://example.com/api/realtime?ticket=a%2Bb%2Fc%3D", buildWsUrl("https://example.com/api", "a+b/c="))
    }
}
