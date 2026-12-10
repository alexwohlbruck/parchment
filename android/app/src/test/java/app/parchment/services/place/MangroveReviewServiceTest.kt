package app.parchment.services.place

import app.parchment.lib.place.reviews.MangroveSubject
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** The server's `mangrove` tests and `mangrove-review.service.test.ts`'s request shapes, against the ports. */
class MangroveReviewServiceTest {
    private val server = MockWebServer()
    private lateinit var service: MangroveReviewService
    private val sub = "geo:1,2?q=Cafe&u=50"
    private val session = MangroveSession("tok", "r1", publicKey = "PEM", expiresAt = Long.MAX_VALUE)
    private val input = ReviewInput(80, " Lovely ", " ana ", "node/1")

    @Before
    fun start() {
        server.start()
        val base = server.url("/").toString().trimEnd('/')
        service = MangroveReviewService(OkHttpClient(), signer = "$base/signer", api = "$base/api")
    }

    @After
    fun stop() = server.close()

    private fun reply(body: String = """{"jwt":"j.w.t"}""", code: Int = 200) = server.enqueue(MockResponse(code = code, body = body))

    private fun review(body: String) = Json.parseToJsonElement(body).jsonObject["review"]!!.jsonObject

    @Test
    fun `names a place by its centre and name`() {
        assertEquals("geo:35.2271,-80.8431?q=Caf%C3%A9%20%26%20Bar&u=50", MangroveSubject.subject("Café & Bar", 35.2271, -80.8431))
        assertEquals("geo:1,2?q=Caf%C3%A9%20%26%20Bar&u=50", MangroveSubject.escapeGeo("geo:1,2?q=Caf%C3%A9%20%26%20Bar&u=50"))
        assertEquals("https://example.com", MangroveSubject.escapeGeo("https://example.com"))
        assertEquals("orig-sig", MangroveSubject.originalSignature("edit-sig", "urn:maresi:orig-sig", "edit"))
        assertEquals("sig", MangroveSubject.originalSignature("sig", sub, null))
    }

    @Test
    fun `builds the login and reads the callback`() {
        assertEquals(
            "https://signer.mangrove.reviews/auth/login?client_id=client&redirect_uri=https%3A%2F%2Fmap.parchment.app%2Foauth%2Fmangrove.html&provider=osm&state=s1",
            MangroveReviewService.loginUrl("client", MangroveProvider.Osm, "s1"),
        )
        assertEquals(
            MangroveCallback("tok", "r1", "did:plc:abc", "s1"),
            MangroveReviewService.parseCallback("https://map.parchment.app/oauth/mangrove.html#session_token=tok&reviewer_id=r1&did=did%3Aplc%3Aabc&state=s1"),
        )
        assertNull(MangroveReviewService.parseCallback("https://map.parchment.app/oauth/mangrove.html#error=denied"))
    }

    @Test
    fun `signs a new review with Parchment as the client`() = runTest {
        reply()
        reply("")
        service.save(session, sub, input, existing = null)
        val sign = server.takeRequest()
        val submit = server.takeRequest()
        assertEquals("/signer/reviews/sign", sign.url.encodedPath)
        assertEquals(listOf("PUT", "/api/submit/j.w.t"), listOf(submit.method, submit.url.encodedPath))
        val body = Json.parseToJsonElement(sign.body!!.utf8()).jsonObject
        assertEquals("tok", body["session_token"]!!.jsonPrimitive.content)
        val review = body["review"]!!.jsonObject
        assertEquals(listOf(sub, "80", "Lovely"), listOf("sub", "rating", "opinion").map { review[it]!!.jsonPrimitive.content })
        assertNull(review["action"])
        assertEquals(
            JsonObject(mapOf("client_id" to JsonPrimitive("https://parchment.app"), "nickname" to JsonPrimitive("ana"), "osm_id" to JsonPrimitive("node/1"))),
            review["metadata"],
        )
    }

    @Test
    fun `edits and deletes the original`() = runTest {
        repeat(2) { reply(); reply("") }
        service.save(session, sub, input, OwnReview("orig", 40, ""))
        val edit = review(server.takeRequest().body!!.utf8())
        server.takeRequest()
        assertEquals(listOf("urn:maresi:orig", "edit", "80"), listOf("sub", "action", "rating").map { edit[it]!!.jsonPrimitive.content })
        service.delete(session, "orig")
        val delete = review(server.takeRequest().body!!.utf8())
        assertEquals(listOf("urn:maresi:orig", "delete"), listOf("sub", "action").map { delete[it]!!.jsonPrimitive.content })
        assertNull(delete["rating"])
    }

    @Test
    fun `own review is the latest edit, keyed by the original`() = runTest {
        val reviews = """{"reviews":[{"signature":"edit-sig","payload":{"sub":"urn:maresi:orig-sig","action":"edit","rating":60,"opinion":"Better now","metadata":{"nickname":"ana"}}}]}"""
        reply(reviews)
        reply("""{"reviews":[]}""")
        assertEquals(OwnReview("orig-sig", 60, "Better now", "ana"), service.ownReview("PEM", "did:plc:abc", sub))
        assertEquals(listOf("sub", "did"), server.takeRequest().url.queryParameterNames.toList())
        assertNull(service.ownReview("PEM", null, sub))
        assertEquals("kid", server.takeRequest().url.queryParameterNames.last())
    }

    @Test
    fun `refused requests carry their status`() = runTest {
        reply(code = 401)
        val error = runCatching { service.delete(session, "orig") }.exceptionOrNull()
        assertEquals(401, (error as MangroveRefusedException).status)
    }
}
