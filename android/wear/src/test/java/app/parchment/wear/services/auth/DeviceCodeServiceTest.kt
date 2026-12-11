package app.parchment.wear.services.auth

import app.parchment.lib.api.ApiClient
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DeviceCodeServiceTest {
    private val server = MockWebServer()
    private lateinit var service: DeviceCodeService

    @Before
    fun setUp() {
        server.start()
        val url = server.url("/").toString().trimEnd('/')
        service = DeviceCodeService(ApiClient(url)) { url }
    }

    @After
    fun tearDown() = server.close()

    private fun respond(status: Int, body: String) = server.enqueue(MockResponse.Builder().code(status).body(body).build())

    @Test
    fun requestsACodeForThisWatch() = runTest {
        respond(201, """{"deviceCode":"d","userCode":"ABCDEF","verificationUri":"https://map.parchment.app/link","interval":5,"expiresIn":600}""")
        val code = service.request("6f1c1f0e-8a77-4d3a-9b0e-2f7c1c2f9a11", "Pixel Watch 3")
        assertEquals("ABCDEF", code.userCode)
        val sent = server.takeRequest()
        assertEquals("/auth/device-codes", sent.url.encodedPath)
        val body = sent.body!!.utf8()
        assertTrue(body, "\"platform\":\"wearos\"" in body && "\"model\":\"Pixel Watch 3\"" in body)
    }

    @Test
    fun eachPollErrorMapsByItsCode() = runTest {
        respond(428, """{"message":"Waiting","code":"authorization_pending"}""")
        respond(429, """{"message":"Slow down","code":"slow_down"}""")
        respond(410, """{"message":"Expired","code":"expired"}""")
        respond(403, """{"message":"Denied","code":"denied"}""")
        respond(200, """{"token":"t","expiresAt":"2027-01-10T00:00:00.000Z","sessionId":"s"}""")
        assertEquals(PollResult.Pending, service.poll("d"))
        assertEquals(PollResult.SlowDown, service.poll("d"))
        assertEquals(PollResult.Expired, service.poll("d"))
        assertEquals(PollResult.Denied, service.poll("d"))
        assertEquals(PollResult.Approved(SessionGrant("t", "2027-01-10T00:00:00.000Z", "s")), service.poll("d"))
    }

    @Test
    fun anUnreachableServerKeepsPolling() = runTest {
        server.close()
        assertEquals(PollResult.Unreachable, service.poll("d"))
    }
}

class DeviceCodePollerTest {
    private val code = DeviceCode("d", "ABCDEF", "https://map.parchment.app/link", interval = 5, expiresIn = 60)

    private fun poller(results: List<PollResult>, waits: MutableList<Long>): DeviceCodePoller {
        var clock = 0L
        val queue = ArrayDeque(results)
        return DeviceCodePoller(
            poll = { queue.removeFirstOrNull() ?: PollResult.Pending },
            now = { clock },
            wait = { waits += it; clock += it },
        )
    }

    @Test
    fun waitsTheIntervalUntilApproved() = runTest {
        val waits = mutableListOf<Long>()
        val grant = SessionGrant("t", "e", "s")
        val outcome = poller(listOf(PollResult.Pending, PollResult.Unreachable, PollResult.Approved(grant)), waits).await(code)
        assertEquals(DeviceCodeOutcome.Approved(grant), outcome)
        assertEquals(listOf(5_000L, 5_000L, 5_000L), waits)
    }

    @Test
    fun slowDownAddsFiveSecondsForTheRestOfTheCode() = runTest {
        val waits = mutableListOf<Long>()
        poller(listOf(PollResult.SlowDown, PollResult.Pending, PollResult.SlowDown, PollResult.Denied), waits).await(code)
        assertEquals(listOf(5_000L, 10_000L, 10_000L, 15_000L), waits)
    }

    @Test
    fun stopsAtTheCodesExpiryWithoutAnotherPoll() = runTest {
        val waits = mutableListOf<Long>()
        assertEquals(DeviceCodeOutcome.Expired, poller(emptyList(), waits).await(code))
        assertEquals(12, waits.size)
    }

    @Test
    fun theServerSayingExpiredEndsIt() = runTest {
        assertEquals(DeviceCodeOutcome.Expired, poller(listOf(PollResult.Expired), mutableListOf()).await(code))
    }

    @Test
    fun codesShowInTwoGroups() {
        assertEquals("ABC DEF", spacedUserCode("ABCDEF"))
        assertEquals("ABC DEF", spacedUserCode("abc-def".uppercase()))
    }
}
