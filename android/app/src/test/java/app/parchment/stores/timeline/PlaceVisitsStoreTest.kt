package app.parchment.stores.timeline

import app.parchment.lib.api.ApiException
import app.parchment.lib.integrations.DawarichCredentials
import app.parchment.lib.timeline.TimelineRange
import app.parchment.services.timeline.LocationHistoryFetching
import app.parchment.services.timeline.PlaceVisitRequest
import app.parchment.types.Coordinates
import app.parchment.types.LocationHistory
import app.parchment.types.PlaceVisitHistory
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeVisits : LocationHistoryFetching {
    val calls = mutableListOf<PlaceVisitRequest>()
    var answer = PlaceVisitHistory(totalVisits = 0)
    var fails = false

    override suspend fun history(range: TimelineRange, stats: TimelineRange, timezone: String, credentials: DawarichCredentials): LocationHistory = error("unused")

    override suspend fun placeVisits(request: PlaceVisitRequest, credentials: DawarichCredentials): PlaceVisitHistory {
        calls += request
        if (fails) throw ApiException(502)
        return answer
    }
}

class PlaceVisitsStoreTest {
    private val request = PlaceVisitRequest(Coordinates(35.2, -80.8))
    private val credentials = DawarichCredentials("https://d", "t")

    @Test
    fun `asks once with up to 100 and hides when never visited or failing`() = runTest {
        val fake = FakeVisits().apply { answer = PlaceVisitHistory(totalVisits = 3, totalDuration = 60.0) }
        val store = PlaceVisitsStore(fake) { credentials }
        store.load(request)
        assertEquals(listOf("100"), fake.calls.map { it.query["recentLimit"] })
        assertEquals(3, store.state.value.visits(request)?.totalVisits)

        fake.answer = fake.answer.copy(totalVisits = 0)
        store.load(request)
        assertNull(store.state.value.visits(request))

        fake.fails = true
        store.load(request)
        assertNull(store.state.value.visits(request))
        assertFalse(store.state.value.isLoading(request))
    }

    @Test
    fun `sends nothing without a request or credentials`() = runTest {
        val fake = FakeVisits()
        PlaceVisitsStore(fake) { credentials }.load(null)
        PlaceVisitsStore(fake) { null }.load(request)
        assertTrue(fake.calls.isEmpty())
    }

    @Test
    fun `sends the bounds when the place has them`() {
        val query = PlaceVisitRequest(Coordinates(1.0, 2.0), app.parchment.types.GeometryBounds(0.5, 1.5, 1.5, 2.5)).query
        assertEquals(setOf("lat", "lng", "minLat", "minLng", "maxLat", "maxLng", "recentLimit"), query.keys)
    }
}
