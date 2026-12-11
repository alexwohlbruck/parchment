package app.parchment.lib.api

import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkErrorKindTest {
    @Test
    fun `maps each platform error to its kind`() {
        assertEquals(NetworkErrorKind.Offline, networkErrorKind(OfflineRequestException()))
        assertEquals(NetworkErrorKind.Offline, networkErrorKind(UnknownHostException(), pathAvailable = false))
        assertEquals(NetworkErrorKind.Unreachable, networkErrorKind(ConnectException()))
        assertEquals(NetworkErrorKind.Unreachable, networkErrorKind(UnknownHostException()))
        assertEquals(NetworkErrorKind.Unreachable, networkErrorKind(SSLHandshakeException("bad cert")))
        assertEquals(NetworkErrorKind.Timeout, networkErrorKind(SocketTimeoutException()))
        assertEquals(NetworkErrorKind.Timeout, networkErrorKind(InterruptedIOException("timeout")))
        assertEquals(NetworkErrorKind.Client, networkErrorKind(ApiException(404)))
        assertEquals(NetworkErrorKind.Server, networkErrorKind(ApiException(503)))
        assertEquals(NetworkErrorKind.Cancelled, networkErrorKind(CancellationException()))
        assertEquals(NetworkErrorKind.Unknown, networkErrorKind(IOException("odd")))
        assertEquals(NetworkErrorKind.Unknown, networkErrorKind(IllegalStateException()))
    }

    @Test
    fun `a stamped kind wins over the cause`() {
        assertEquals(NetworkErrorKind.Timeout, networkErrorKind(NetworkException(NetworkErrorKind.Timeout, ConnectException()), pathAvailable = false))
    }

    @Test
    fun `only network trouble is retriable`() {
        assertTrue(NetworkErrorKind.Offline.isRetriable)
        assertTrue(NetworkErrorKind.Unreachable.isRetriable)
        assertTrue(NetworkErrorKind.Timeout.isRetriable)
        assertFalse(NetworkErrorKind.Client.isRetriable)
        assertFalse(NetworkErrorKind.Server.isRetriable)
        assertFalse(NetworkErrorKind.Cancelled.isRetriable)
        assertFalse(NetworkErrorKind.Unknown.isRetriable)
    }
}
