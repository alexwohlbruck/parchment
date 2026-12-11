package app.parchment.lib.api

import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class ApiClientTest {
    private val signedIn = MockWebServer()
    private val other = MockWebServer()
    private val tokens = mutableMapOf<String, String>()
    private val unauthorized = mutableListOf<String>()
    private lateinit var api: ApiClient

    @Before
    fun start() {
        signedIn.start()
        other.start()
        tokens[url(signedIn)] = "session-1"
        api = ApiClient(url(signedIn)) { tokens[it] }
        api.onUnauthorized = { unauthorized += it }
    }

    @After
    fun stop() {
        signedIn.close()
        other.close()
    }

    @Test
    fun `sends a server its own session as a bearer token`() = runBlocking {
        signedIn.enqueue(MockResponse(code = 204))
        api.send("GET", "auth/sessions/current")
        assertEquals("Bearer session-1", signedIn.takeRequest().headers["Authorization"])
    }

    @Test
    fun `never sends one server's session to another`() = runBlocking {
        other.enqueue(MockResponse(code = 204))
        api.send("GET", "/", server = url(other))
        assertNull(other.takeRequest().headers["Authorization"])
    }

    @Test
    fun `a 401 on a signed-in request ends that server's session`() = runBlocking {
        signedIn.enqueue(MockResponse(code = 401, body = """{"message":"Invalid session"}"""))
        val error = failure { api.send("GET", "auth/passkeys") }
        assertEquals(401, error.status)
        assertEquals("Invalid session", error.serverMessage)
        assertEquals(listOf(url(signedIn)), unauthorized)
    }

    @Test
    fun `a public link sends no session, and its 401 ends nothing`() = runBlocking {
        signedIn.enqueue(MockResponse(code = 401))
        val error = failure { api.getPublic<String>("public/collections/abc", url(signedIn)) }
        assertEquals(401, error.status)
        assertNull(signedIn.takeRequest().headers["Authorization"])
        assertTrue(unauthorized.isEmpty())
    }

    @Test
    fun `a 401 without a session, like a wrong code, signs nobody out`() = runBlocking {
        other.enqueue(MockResponse(code = 401))
        failure { api.send("POST", "auth/sessions", "{}", server = url(other)) }
        assertTrue(unauthorized.isEmpty())
    }

    @Test
    fun `other errors leave the session alone`() = runBlocking {
        signedIn.enqueue(MockResponse(code = 500))
        failure { api.send("GET", "auth/passkeys") }
        assertTrue(unauthorized.isEmpty())
    }

    @Test
    fun `keeps the passkey challenge cookie but never a session cookie`() = runBlocking {
        signedIn.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Set-Cookie", "challenge=abc; Path=/")
                .addHeader("Set-Cookie", "auth_session=xyz; Path=/")
                .body("{}")
                .build(),
        )
        signedIn.enqueue(MockResponse(code = 201, body = "{}"))
        api.send("POST", "auth/passkeys/authenticate/options")
        api.send("POST", "auth/passkeys/authenticate/verify", "{}")
        signedIn.takeRequest()
        assertEquals("challenge=abc", signedIn.takeRequest().headers["Cookie"])
    }

    private class RecordingReachability(override var isOffline: Boolean = false) : Reachability {
        override val pathAvailable = true
        val reports = mutableListOf<String>()
        override fun reportReachable() {
            reports += "reachable"
        }
        override fun reportUnreachable() {
            reports += "unreachable"
        }
    }

    @Test
    fun `while offline a GET fails at once unless it opts in, and writes go out`() = runBlocking {
        val reachability = RecordingReachability(isOffline = true)
        api.reachability = reachability
        try {
            api.send("GET", "auth/passkeys")
            fail("Expected an offline error")
        } catch (e: OfflineRequestException) {
            assertEquals(NetworkErrorKind.Offline, networkErrorKind(e))
        }
        signedIn.enqueue(MockResponse(code = 200, body = "{}"))
        signedIn.enqueue(MockResponse(code = 204))
        api.send("GET", "/", allowOffline = true)
        assertEquals(204, api.request("PUT", "library/bookmarks/1", "{}").status)
        assertEquals(2, signedIn.requestCount)
    }

    @Test
    fun `any answer from the selected server reports it reachable, and none reports it unreachable`() = runBlocking {
        val reachability = RecordingReachability()
        api.reachability = reachability
        signedIn.enqueue(MockResponse(code = 500))
        failure { api.send("GET", "auth/passkeys") }
        other.enqueue(MockResponse(code = 200, body = "{}"))
        api.send("GET", "/", server = url(other))
        val down = url(signedIn)
        signedIn.close()
        try {
            api.send("GET", "auth/passkeys", server = down)
            fail("Expected a network error")
        } catch (e: NetworkException) {
            assertEquals(NetworkErrorKind.Unreachable, e.kind)
        }
        assertEquals(listOf("reachable", "unreachable"), reachability.reports)
    }

    @Test
    fun `DELETE carries a JSON body`() = runBlocking {
        signedIn.enqueue(MockResponse(code = 204))
        api.send("DELETE", "library/bookmarks/1", """{"collectionIds":["c"]}""")
        val request = signedIn.takeRequest()
        assertEquals("DELETE", request.method)
        assertEquals("""{"collectionIds":["c"]}""", request.body?.utf8())
    }

    private suspend fun failure(block: suspend () -> Unit): ApiException {
        try {
            block()
        } catch (e: ApiException) {
            return e
        }
        fail("Expected an ApiException")
        error("unreachable")
    }

    private fun url(server: MockWebServer) = server.url("/").toString().trimEnd('/')
}
