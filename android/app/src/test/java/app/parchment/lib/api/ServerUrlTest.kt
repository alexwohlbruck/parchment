package app.parchment.lib.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerUrlTest {
    @Test
    fun `parses http and https addresses, dropping trailing slashes`() {
        assertEquals("https://maps.example.com", ServerUrl.parse(" https://maps.example.com/ "))
        assertEquals("http://192.168.1.4:5000", ServerUrl.parse("http://192.168.1.4:5000"))
    }

    @Test
    fun `rejects addresses without an http scheme or host`() {
        assertNull(ServerUrl.parse("maps.example.com"))
        assertNull(ServerUrl.parse("ftp://maps.example.com"))
        assertNull(ServerUrl.parse("https://"))
        assertNull(ServerUrl.parse("not a url"))
    }

    @Test
    fun `displays host, port and path without the scheme`() {
        assertEquals("10.0.2.2:5000", ServerUrl.display("http://10.0.2.2:5000"))
        assertEquals("maps.example.com/api", ServerUrl.display("https://maps.example.com/api"))
    }

    @Test
    fun `recognises presets by url`() {
        assertEquals(ServerPreset.Development, ServerPreset.from("http://10.0.2.2:5000"))
        assertNull(ServerPreset.from("https://maps.example.com"))
    }
}
