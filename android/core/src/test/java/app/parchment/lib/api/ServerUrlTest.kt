package app.parchment.lib.api

import org.junit.Assert.assertEquals
import org.junit.Test

class ServerUrlTest {
    @Test
    fun `accepts http and https addresses, dropping trailing slashes`() {
        assertEquals(ServerUrlCheck.Valid("https://maps.example.com"), ServerUrl.validate(" https://maps.example.com/ "))
        assertEquals(ServerUrlCheck.Valid("http://192.168.1.4:5000"), ServerUrl.validate("http://192.168.1.4:5000"))
    }

    @Test
    fun `asks for a valid URL when there is no scheme or host`() {
        assertEquals(ServerUrlCheck.InvalidUrl, ServerUrl.validate("maps.example.com"))
        assertEquals(ServerUrlCheck.InvalidUrl, ServerUrl.validate("https://"))
        assertEquals(ServerUrlCheck.InvalidUrl, ServerUrl.validate("not a url"))
        assertEquals(ServerUrlCheck.InvalidUrl, ServerUrl.validate(""))
    }

    @Test
    fun `asks for http or https when the scheme is anything else`() {
        assertEquals(ServerUrlCheck.InvalidProtocol, ServerUrl.validate("ftp://maps.example.com"))
        assertEquals(ServerUrlCheck.InvalidProtocol, ServerUrl.validate("ws://maps.example.com"))
    }

    @Test
    fun `displays host and port without the scheme or path`() {
        assertEquals("10.0.2.2:5000", ServerUrl.display("http://10.0.2.2:5000"))
        assertEquals("maps.example.com", ServerUrl.display("https://maps.example.com/api"))
    }
}
