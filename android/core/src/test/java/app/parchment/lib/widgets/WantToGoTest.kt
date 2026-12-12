package app.parchment.lib.widgets

import app.parchment.types.Coordinates
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WantToGoTest {
    /** Thursday 10 December 2026, 18:00 UTC. */
    private val now = Instant.parse("2026-12-10T18:00:00Z").toEpochMilli()
    private val here = Coordinates(40.7527, -73.9772)
    private val hour = 3_600_000L

    private fun place(id: String, metres: Double, closesInHours: Double) =
        WantToGoPlace(id, id, "/place/$id", here.lat + metres / 111_000, here.lng, open = listOf(OpenSpan(now - hour, now + (closesInHours * hour).toLong())))

    @Test
    fun `the list named for places to try, else one iconned so, else the largest`() {
        fun pick(vararg lists: Triple<String, String, Int>) = wantToGoCollection(lists.toList(), { it.first }, { it.second }, { it.third })?.first
        assertEquals("Want to go", pick(Triple("Coffee", "Coffee", 9), Triple("Want to go", "MapPin", 2)))
        assertEquals("Later", pick(Triple("Later", "Flag", 1), Triple("Coffee", "Coffee", 9)))
        assertEquals("Coffee", pick(Triple("Coffee", "Coffee", 9), Triple("Date night", "Heart", 4)))
    }

    @Test
    fun `weekly hours become spans, a late close running past midnight`() {
        val spans = openSpans(listOf(Triple(4, "09:00", "17:00"), Triple(4, "20:00", "02:00"), Triple(5, "09:00", "17:00")), ZoneOffset.UTC, now, days = 2)
        assertEquals(OpenSpan(now + 2 * hour, now + 8 * hour), spans.first())
        assertEquals(2, spans.size)
    }

    @Test
    fun `open now, close by and not closing soon, nearest first`() {
        val picks = wantToGoPicks(listOf(place("far", 900.0, 3.0), place("near", 200.0, 3.0), place("closing", 100.0, 0.25), place("away", 9_000.0, 3.0)), here, now)
        assertEquals(listOf("near", "far"), picks.map { it.place.id })
        assertEquals(now + 3 * hour, picks[0].closesMs)
        assertEquals(2, (picks[0].walkSeconds!! / 60).toInt())
    }

    @Test
    fun `places not open now are left out`() {
        assertTrue(wantToGoPicks(listOf(place("closed", 100.0, 3.0).copy(open = listOf(OpenSpan(now + hour, now + 2 * hour)))), here, now).isEmpty())
    }
}
