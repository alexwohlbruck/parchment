package app.parchment.wear.views

import app.parchment.lib.api.NetworkErrorKind
import app.parchment.lib.api.NetworkException
import app.parchment.lib.i18n.webTranslate
import app.parchment.lib.watch.WatchRecent
import app.parchment.lib.widgets.NearbyBoard
import app.parchment.lib.widgets.NearbyCache
import app.parchment.types.Coordinates
import app.parchment.types.InformedEntity
import app.parchment.types.ServiceAlert
import app.parchment.types.TransitDeparture
import app.parchment.types.TransitRoute
import app.parchment.types.TransitTrip
import app.parchment.wear.lib.search.SearchRow
import app.parchment.wear.views.search.SearchUi
import app.parchment.wear.views.search.SearchViewModel
import app.parchment.wear.views.transit.NearbyViewModel
import java.time.Instant
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NearbyViewModelTest {
    private val now = 1_000_000_000L
    private val here = Coordinates(40.7527, -73.9772)
    private val six = TransitRoute("MTA:6", "6", color = "00933C", type = 1)
    private val four = TransitRoute("MTA:4", "4", color = "00933C", type = 1)
    private fun run(route: TransitRoute, minutes: Int) = TransitDeparture(
        departureAt = Instant.ofEpochMilli(now + minutes * 60_000L).toString(), realTime = true, headsign = "Downtown",
        trip = TransitTrip(headsign = "Downtown", routeId = route.id), route = route,
    )
    private val board = NearbyBoard("Grand Central", here.lat, here.lng, "MTA", 40.0, listOf(run(six, 3), run(six, 9), run(four, 5)))
    private val alert = ServiceAlert("a", "MTA", header = "4 trains are delayed", informedEntities = listOf(InformedEntity(routeId = "MTA:4")))

    @Test
    fun linesAreSortedByTheNextRunWithAlertsMarkedAndTheListKept() = runTest {
        var kept: NearbyCache? = null
        val model = NearbyViewModel(this, { here }, { _, _, _ -> listOf(board) }, { listOf(alert) }, webTranslate(), 400, saved = { kept = it }, now = { now })
        model.refresh()
        advanceUntilIdle()
        val station = model.ui.value.stations.single()
        assertEquals(listOf("6", "4"), station.lines.map { it.bullet.label })
        assertEquals(listOf(false, true), station.lines.map { it.alert })
        assertEquals("4 trains are delayed", model.ui.value.alerts["MTA:4"])
        assertEquals(station, kept?.stations?.single())
    }

    @Test
    fun withoutAFixItSaysSoAndOfflineItKeepsTheLastList() = runTest {
        val unlocated = NearbyViewModel(this, { null }, { _, _, _ -> error("not asked") }, { emptyList() }, webTranslate(), 400, now = { now })
        unlocated.refresh()
        advanceUntilIdle()
        assertFalse(unlocated.ui.value.located)

        val cached = NearbyCache(now - 60_000, emptyList())
        val offline = NearbyViewModel(this, { here }, { _, _, _ -> throw NetworkException(NetworkErrorKind.Offline) }, { emptyList() }, webTranslate(), 400, cached = cached, now = { now })
        offline.refresh()
        advanceUntilIdle()
        assertTrue(offline.ui.value.offline)
        assertEquals(now - 60_000, offline.ui.value.fetchedAtMs)
    }
}

class SearchViewModelTest {
    private val row = SearchRow("bb", "Blue Bottle", "Coffee shop", 40.75, -73.98)

    @Test
    fun aSearchListsResultsAndGoesToThePhonesRecents() = runTest {
        val sent = mutableListOf<WatchRecent>()
        val model = SearchViewModel(this, { Coordinates(40.75, -73.98) }, { _, _ -> listOf(row) }, { _, _ -> emptyList() }) { sent += it }
        model.search("  coffee ")
        advanceUntilIdle()
        assertEquals(listOf(row), (model.ui.value as SearchUi.Results).rows)
        model.opened(row)
        advanceUntilIdle()
        assertEquals(listOf("search" to "coffee", "place" to "Blue Bottle"), sent.map { it.kind to it.title })
    }

    @Test
    fun withNoConnectionOnlyRecentsAreLeft() = runTest {
        val model = SearchViewModel(this, { null }, { _, _ -> throw NetworkException(NetworkErrorKind.Offline) }, { _, _ -> emptyList() }) {}
        model.search("coffee")
        advanceUntilIdle()
        assertEquals(SearchUi.Offline, model.ui.value)
    }
}
