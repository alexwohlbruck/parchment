package app.parchment.wear.lib.glance

import app.parchment.lib.watch.WatchPlace
import app.parchment.lib.widgets.NearbyCache
import app.parchment.lib.widgets.NearbyLine
import app.parchment.lib.widgets.NearbyStation
import app.parchment.lib.widgets.WidgetBullet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GlanceSlotsTest {
    private fun place(id: String, kind: String? = null) = WatchPlace(id, id, 0.0, 0.0, kind)
    private fun line(label: String, vararg runs: Long) = NearbyLine(label, label, WidgetBullet(label), "To $label", runs.toList(), realtime = true)
    private fun station(name: String, distance: Double, vararg lines: NearbyLine) = NearbyStation(name, 0.0, 0.0, distance = distance, lines = lines.toList())

    @Test
    fun homeIsTheHomeFrequentWhereverItSits() {
        assertEquals("h", homeOf(listOf(place("w", "work"), place("h", "home")))?.id)
    }

    @Test
    fun withoutHomeTheFirstFrequentStandsIn() {
        assertEquals("w", homeOf(listOf(place("w", "work"), place("s", "school")))?.id)
        assertNull(homeOf(emptyList()))
    }

    @Test
    fun theNextDepartureIsTheSoonestRunStillToCome() {
        val nearby = NearbyCache(0, listOf(station("Grand Central", 120.0, line("4", 50, 700), line("6", 300))))
        val next = nextDeparture(nearby, nowMs = 100)!!
        assertEquals("6", next.line.bullet.label)
        assertEquals(300L, next.atMs)
        assertEquals("Grand Central", next.station.name)
    }

    @Test
    fun aStationWhoseRunsHaveAllLeftGivesWayToTheNextOne() {
        val nearby = NearbyCache(0, listOf(station("Near", 50.0, line("A", 10)), station("Far", 400.0, line("B", 900))))
        assertEquals("Far", nextDeparture(nearby, nowMs = 100)?.station?.name)
        assertNull(nextDeparture(nearby, nowMs = 1_000))
        assertNull(nextDeparture(null, nowMs = 0))
    }
}
