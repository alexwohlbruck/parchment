package app.parchment.components.auth.linkwatch

import app.parchment.components.auth.linkwatch.LinkWatchModel.Failure
import app.parchment.components.auth.linkwatch.LinkWatchModel.Phase
import app.parchment.lib.api.ApiClient
import app.parchment.services.auth.DeviceCodeRequest
import app.parchment.services.auth.DeviceCodeService
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections

class LinkWatchModelTest {
    private val watch = """{"platform":"wearos","model":"Pixel Watch 3","createdAt":"2026-12-11T12:00:00.000Z"}"""
    private var lookUpStatus = 200
    private var decisionStatus = 204
    private val requests: MutableList<String> = Collections.synchronizedList(mutableListOf())

    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests += "${request.method} ${request.url.encodedPath}"
                return if (request.method == "GET") {
                    reply(lookUpStatus, if (lookUpStatus == 200) watch else """{"message":"No"}""")
                } else {
                    reply(decisionStatus, if (decisionStatus == 204) "" else """{"message":"No"}""")
                }
            }
        }
        start()
    }

    private fun reply(code: Int, body: String) =
        MockResponse(code = code, body = body, headers = okhttp3.Headers.headersOf("Content-Type", "application/json"))

    private fun model(code: String? = "ABCDEF") =
        LinkWatchModel(DeviceCodeService(ApiClient(server.url("/").toString()) { null }), code)

    @After
    fun stop() = server.close()

    @Test
    fun `normalizes the code as the server does`() {
        assertEquals("ABCDEF", LinkWatchModel.normalize("abc-def"))
        assertEquals("ABCDEF", LinkWatchModel.normalize(" ab c d e f g"))
        assertEquals("X1", LinkWatchModel.normalize("x1"))
        assertEquals("ABCDEF", model(" abc def").code)
    }

    @Test
    fun `shows the watch asking for the code`() = runBlocking {
        val model = model()
        model.lookUp()
        assertEquals(Phase.Confirming(DeviceCodeRequest(DeviceCodeRequest.Platform.WearOs, "Pixel Watch 3")), model.phase)
        assertEquals(listOf("GET /auth/device-codes/ABCDEF"), requests)
    }

    @Test
    fun `waits for the whole code`() = runBlocking {
        val model = model("ABC")
        model.lookUp()
        assertEquals(Phase.Entering, model.phase)
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `explains a failed look-up`() = runBlocking {
        for ((status, failure) in listOf(404 to Failure.Invalid, 429 to Failure.TooMany, 500 to Failure.Invalid)) {
            lookUpStatus = status
            val model = model()
            model.lookUp()
            assertEquals(Phase.Entering, model.phase)
            assertEquals(failure, model.failure)
            assertEquals("ABCDEF", model.code)
        }
    }

    @Test
    fun `approving signs the watch in`() = runBlocking {
        val model = model()
        model.lookUp()
        model.approve()
        assertEquals(Phase.Done, model.phase)
        assertNull(model.failure)
        assertEquals("POST /auth/device-codes/ABCDEF/approve", requests.last())
    }

    @Test
    fun `a failed approval starts over`() = runBlocking {
        for ((status, failure) in listOf(404 to Failure.Invalid, 429 to Failure.TooMany, 403 to Failure.Failed)) {
            decisionStatus = status
            val model = model()
            model.lookUp()
            model.approve()
            assertEquals(Phase.Entering, model.phase)
            assertEquals(failure, model.failure)
            assertEquals("", model.code)
        }
    }

    @Test
    fun `declining turns the watch away and clears the code`() = runBlocking {
        val model = model()
        model.lookUp()
        model.decline()
        assertEquals(Phase.Entering, model.phase)
        assertEquals("", model.code)
        assertEquals("POST /auth/device-codes/ABCDEF/deny", requests.last())
    }
}
