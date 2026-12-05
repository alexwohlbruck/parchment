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
