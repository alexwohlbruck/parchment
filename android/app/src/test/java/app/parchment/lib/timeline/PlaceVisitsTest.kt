package app.parchment.lib.timeline

import app.parchment.types.PlaceVisitSummary
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

/** `usePlaceVisitHistory.ts` and `PlaceVisitHistoryTab.vue`'s labels and grouping. */
class PlaceVisitsTest {
    private val zone = ZoneId.of("America/New_York")
    private val words = DurationWords(minutes = "min", hours = "h", hourMinutes = "m", hoursLong = "hr", seconds = "s")
    private fun iso(y: Int, m: Int, d: Int, h: Int, min: Int) = LocalDateTime.of(y, m, d, h, min).atZone(zone).toInstant().toString()
    private fun visit(id: String, start: String, duration: Double? = null, end: String? = null) = PlaceVisitSummary(id, start, end ?: start, duration)

    @Test
    fun `labels total time in minutes, hours, then days`() {
        val days = { n: Int -> "$n days" }
        assertEquals("30 min", PlaceVisits.totalDuration(1_790.0, words, days))
        assertEquals("1 hr", PlaceVisits.totalDuration(3_600.0, words, days))
        assertEquals("47 hr", PlaceVisits.totalDuration(47 * 3600.0, words, days))
        assertEquals("2 days", PlaceVisits.totalDuration(48 * 3600.0, words, days))
    }

    @Test
    fun `labels a visit in seconds, minutes, then hours`() {
        assertEquals("45s", PlaceVisits.visitDuration(visit("a", "t", 45.0), words))
        assertEquals("25 min", PlaceVisits.visitDuration(visit("a", "t", 1_500.0), words))
        assertEquals("1h 5m", PlaceVisits.visitDuration(visit("a", "t", 3_900.0), words))
        assertEquals("2h", PlaceVisits.visitDuration(visit("a", "t", 7_200.0), words))
        assertEquals("10 min", PlaceVisits.visitDuration(visit("a", "2026-03-10T12:00:00Z", end = "2026-03-10T12:10:00Z"), words))
    }

    @Test
    fun `groups visits by local day, newest first`() {
        val days = PlaceVisits.byDay(listOf(visit("c", iso(2026, 3, 10, 18, 0)), visit("b", iso(2026, 3, 10, 9, 0)), visit("a", iso(2026, 3, 2, 23, 30))), zone)
        assertEquals(listOf("2026-03-10", "2026-03-02"), days.map { it.key })
        assertEquals(listOf("c", "b"), days[0].visits.map { it.id })
    }
}
