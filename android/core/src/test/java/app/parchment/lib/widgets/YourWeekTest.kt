package app.parchment.lib.widgets

import app.parchment.types.Coordinates
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YourWeekTest {
    private val utc = ZoneOffset.UTC
    /** Thursday 10 December 2026, 18:00 UTC; the week starts Monday the 7th. */
    private val now = Instant.parse("2026-12-10T18:00:00Z").toEpochMilli()
    private fun day(offset: Int, hour: Int = 12) = Instant.parse("2026-12-07T00:00:00Z").toEpochMilli() + offset * 86_400_000L + hour * 3_600_000L

    @Test
    fun `this week's distance by day and mode against the same span of last week`() {
        val entries = listOf(
            WeekEntry.Segment("walking", day(0), 1_000.0), WeekEntry.Segment("driving", day(0, 18), 8_000.0), WeekEntry.Segment("transit", day(2), 5_000.0),
            WeekEntry.Segment("walking", day(-7), 4_000.0), WeekEntry.Segment("driving", day(-2), 50_000.0),
        )
        val summary = weekSummary(entries, now, utc, DayOfWeek.MONDAY)
        assertEquals(14_000.0, summary.distance, 0.0)
        assertEquals(4_000.0, summary.lastWeek!!, 0.0)
        assertEquals(mapOf(WeekMode.Walking to 1_000.0, WeekMode.Driving to 8_000.0), summary.days[0].distances)
        assertEquals(5_000.0, summary.days[2].total, 0.0)
        assertEquals(1f, weekRing(summary))
    }

    @Test
    fun `places count once, and new ones weren't visited the week before`() {
        val home = Coordinates(35.21, -80.86)
        val entries = listOf(WeekEntry.Stop(home, day(0)), WeekEntry.Stop(Coordinates(35.21002, -80.86001), day(1)), WeekEntry.Stop(Coordinates(35.22, -80.84), day(2)), WeekEntry.Stop(home, day(-5)))
        val summary = weekSummary(entries, now, utc, DayOfWeek.MONDAY)
        assertEquals(2, summary.places)
        assertEquals(1, summary.newPlaces)
        assertNull(summary.lastWeek)
    }

    @Test
    fun `modes fold into four`() {
        assertEquals(WeekMode.Cycling, weekMode("biking"))
        assertEquals(WeekMode.Transit, weekMode("subway"))
        assertEquals(WeekMode.Driving, weekMode("truck"))
        assertEquals(WeekMode.Walking, weekMode("running"))
    }
}
