package app.parchment.stores.timeline

import app.parchment.lib.api.ApiException
import app.parchment.lib.integrations.DawarichConfig
import app.parchment.lib.integrations.DawarichCredentials
import app.parchment.lib.layers.ConfiguredIntegration
import app.parchment.lib.timeline.TimelineFlight
import app.parchment.lib.timeline.TimelineRange
import app.parchment.lib.timeline.TimelineRanges
import app.parchment.services.timeline.LocationHistoryFetching
import app.parchment.services.timeline.PlaceVisitRequest
import app.parchment.types.Coordinates
import app.parchment.types.LocationHistory
import app.parchment.types.LocationHistoryEntry
import app.parchment.types.LocationHistoryStop
import app.parchment.types.PlaceVisitHistory
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeHistory : LocationHistoryFetching {
    val calls = mutableListOf<TimelineRange>()
    val pending = mutableListOf<CompletableDeferred<LocationHistory>>()
    var failWith: Exception? = null

    override suspend fun history(range: TimelineRange, stats: TimelineRange, timezone: String, credentials: DawarichCredentials): LocationHistory {
        calls += range
        failWith?.let { throw it }
        return CompletableDeferred<LocationHistory>().also { pending += it }.await()
    }

    override suspend fun placeVisits(request: PlaceVisitRequest, credentials: DawarichCredentials): PlaceVisitHistory = error("unused")
}

private fun answer(id: String) = LocationHistory(listOf(LocationHistoryEntry.Stop(LocationHistoryStop(id, null, Coordinates(0.0, 0.0), "t", "t", 1.0))), emptyList())

/** `timeline.store.ts`: the cache, its eviction and the newest-request rule. */
@OptIn(ExperimentalCoroutinesApi::class)
class TimelineStoreTest {
    private val zone = ZoneId.of("America/New_York")
    private val credentials = DawarichCredentials("https://d.example", "t")
    private fun day(d: Int) = TimelineRanges.day(LocalDate.of(2026, 3, d), zone)
    private fun TestScope.store(fake: FakeHistory, credentials: DawarichCredentials? = this@TimelineStoreTest.credentials, onDown: () -> Unit = {}) =
        TimelineStore(backgroundScope, fake, { credentials }, onDown, zone = { zone })

    @Test
    fun `paints a cached range without a request`() = runTest {
        val fake = FakeHistory()
        val store = store(fake)
        store.setRange(day(10)); runCurrent()
        fake.pending.removeAt(0).complete(answer("a")); runCurrent()
        store.setRange(day(11)); runCurrent()
        fake.pending.removeAt(0).complete(answer("b")); runCurrent()
        store.setRange(day(10))
        assertEquals(2, fake.calls.size)
        assertEquals(listOf("stop:a"), store.state.value.data?.entries?.map { it.key })
        assertFalse(store.state.value.loading)
    }

    @Test
    fun `drops the least recently used past eight`() = runTest {
        val fake = FakeHistory()
        val store = store(fake)
        for (i in 1..9) {
            store.setRange(day(i)); runCurrent()
            fake.pending.removeAt(0).complete(answer("$i")); runCurrent()
        }
        store.setRange(day(2)); runCurrent()
        assertEquals(9, fake.calls.size)
        store.setRange(day(1)); runCurrent()
        assertEquals(10, fake.calls.size)
    }

    @Test
    fun `applies only the newest answer`() = runTest {
        val fake = FakeHistory()
        val store = store(fake)
        store.setRange(day(10)); runCurrent()
        store.setRange(day(11)); runCurrent()
        fake.pending[1].complete(answer("new")); runCurrent()
        fake.pending[0].complete(answer("old")); runCurrent()
        assertEquals(listOf("stop:new"), store.state.value.data?.entries?.map { it.key })
    }

    @Test
    fun `marks the tracker down on 502 and sends nothing without credentials`() = runTest {
        val fake = FakeHistory().apply { failWith = ApiException(502, "upstream") }
        var marked = 0
        val store = store(fake, onDown = { marked++ })
        store.load(); runCurrent()
        assertEquals(TimelineFailure.TrackerDown, store.state.value.failure)
        assertEquals(1, marked)
        assertNull(store.state.value.data)

        val locked = store(fake, credentials = null)
        locked.load()
        assertEquals(TimelineFailure.Failed, locked.state.value.failure)
        assertEquals(1, fake.calls.size)
    }
}

/** The Dawarich half of `hydrateE2eeConfigs`, against an envelope the web sealed. */
class DawarichConfigTest {
    private val seed = (1..32).map { it.toByte() }.toByteArray()
    private val envelope = "AgGHQqSUMEB2L873iVKJfoMehyGNO7u8bI7jyd19D2ov0SCryHtjLmILfQD3AjFaX0sNX/i0sLOW3qKyXO88U/t/Bnr6NJFl2eiLkXaH2LVoCzc+lyPqTCCQHP6CXd0="

    @Test
    fun `opens the web's envelope`() {
        val credentials = DawarichConfig.open(envelope, seed, "user-fixture")
        assertEquals(DawarichCredentials("https://dawarich.example.org", "fixture-token"), credentials)
        assertEquals(mapOf("X-Integration-Endpoint" to "https://dawarich.example.org", "X-Integration-Token" to "fixture-token"), credentials?.headers)
        assertFalse(credentials.toString().contains("fixture-token"))
    }

    @Test
    fun `refuses another user's or seed's envelope`() {
        assertNull(DawarichConfig.open(envelope, seed, "someone-else"))
        assertNull(DawarichConfig.open(envelope, ByteArray(32) { 9 }, "user-fixture"))
    }

    @Test
    fun `reads the capability from the record`() {
        val json = """{"integrationId":"dawarich","scheme":"user-e2ee","config":{},"capabilities":[{"id":"locationHistory","active":true,"metadata":null}],"encryptedConfig":"x"}"""
        val record = Json { ignoreUnknownKeys = true }.decodeFromString(ConfiguredIntegration.serializer(), json)
        assertTrue(record.isActive("locationHistory"))
        assertFalse(record.isActive("search"))
        assertEquals("x", record.encryptedConfig)
    }

    @Test
    fun `only https trackers record`() {
        assertTrue(DawarichConfig.isHttps("https://d.example"))
        assertFalse(DawarichConfig.isHttps("http://192.168.1.2:3000"))
    }
}

/** Lenient decoding of `LocationHistory`. */
class LocationHistoryDecodingTest {
    @Test
    fun `skips unknown entries and keeps the rest`() {
        val history = LocationHistory.decode(
            """{"range":{"start":"a","end":"b"},"source":{"integrationId":"dawarich"},
             "entries":[{"type":"stop","id":"s","name":null,"address":null,"coordinate":{"lat":1,"lng":2},"startTime":"t","endTime":"t","duration":5},
                        {"type":"flight","id":"f"},
                        {"type":"segment","id":"g","mode":"cycling","startTime":"t","endTime":"t","duration":5,"distance":9,"geometry":[{"lat":1,"lng":2}],"extra":1}],
             "dailyStats":[{"date":"2026-01-01","distance":1,"duration":2}]}""",
        )
        assertEquals(listOf("stop:s", "segment:g"), history.entries.map { it.key })
        assertEquals(1, history.dailyStats.size)
    }

    @Test
    fun `reads transit legs and drops one that doesn't read`() {
        val leg = """{"line":{"name":"R","color":"FCCC0A","textColor":"000000","routeType":"subway"},
            "from":{"name":"Atlantic Av–Barclays Ctr","coordinate":{"lat":40.684,"lng":-73.9776}},
            "to":{"name":"25 St","coordinate":{"lat":40.6604,"lng":-73.998}},
            "startTime":"a","endTime":"b","geometry":[{"lat":40.684,"lng":-73.9776},{"lat":40.6604,"lng":-73.998}]}"""
        val history = LocationHistory.decode(
            """{"entries":[{"type":"segment","id":"g","mode":"transit","startTime":"t","endTime":"t","duration":5,"distance":9,
               "geometry":[],"transitLegs":[$leg,{"line":{"name":"Q"}}]}]}""",
        )
        val legs = (history.entries.single() as LocationHistoryEntry.Segment).segment.transitLegs
        assertEquals(listOf("R"), legs.map { it.line.name })
        assertEquals("FCCC0A", legs.single().line.color)
        assertEquals(2, legs.single().geometry.size)
    }

    @Test
    fun `a segment without transit legs has none`() {
        val history = LocationHistory.decode(
            """{"entries":[{"type":"segment","id":"g","mode":"driving","startTime":"t","endTime":"t","duration":5,"distance":9}]}""",
        )
        assertEquals(emptyList<Any>(), (history.entries.single() as LocationHistoryEntry.Segment).segment.transitLegs)
    }

    @Test
    fun `reads a flight's ends and a stay's saved place`() {
        val history = LocationHistory.decode(
            """{"entries":[{"type":"stop","id":"s","name":"Home","coordinate":{"lat":1,"lng":2},"startTime":"t","endTime":"t",
               "duration":5,"bookmarkId":"bm-home"},
               {"type":"segment","id":"f","mode":"flight","startTime":"t","endTime":"t","duration":5,"distance":9,"geometry":[],
               "flight":{"from":{"name":"LaGuardia Airport","code":"LGA"},"to":{"name":"Raleigh","code":null}}}]}""",
        )
        assertEquals("bm-home", (history.entries[0] as LocationHistoryEntry.Stop).stop.bookmarkId)
        val segment = (history.entries[1] as LocationHistoryEntry.Segment).segment
        assertEquals(TimelineFlight("LGA", "Raleigh"), TimelineFlight.of(segment))
    }

    @Test
    fun `a flight that doesn't read keeps its trip`() {
        val history = LocationHistory.decode(
            """{"entries":[{"type":"segment","id":"f","mode":"flight","startTime":"t","endTime":"t","duration":5,"distance":9,
               "flight":"soon"}]}""",
        )
        val segment = (history.entries.single() as LocationHistoryEntry.Segment).segment
        assertEquals(null, segment.flight)
        assertEquals(null, TimelineFlight.of(segment))
    }
}
