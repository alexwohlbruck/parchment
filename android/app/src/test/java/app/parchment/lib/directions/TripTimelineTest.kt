package app.parchment.lib.directions

import app.parchment.lib.time.DurationPart
import app.parchment.lib.time.DurationUnit
import app.parchment.lib.time.formatDurationLong
import app.parchment.lib.time.formatDurationParts
import app.parchment.types.Coordinates
import app.parchment.types.GeometryBounds
import app.parchment.lib.map.camera.Rect
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The web's trip-bar-scale, trip-time-axis, trip-bounds and timezone-warning tests, and the timeline's scale. */
class TripTimelineTest {
    private val t0 = Instant.parse("2026-11-12T02:00:00Z")

    private fun leg(mode: String, from: Int, minutes: Int, lineName: String? = null) =
        BarScaleSegment(mode, t0.plusSeconds(from * 60L), minutes * 60.0, lineName)

    private fun ms(minutes: Int) = t0.toEpochMilli() + minutes * 60_000L

    @Test
    fun `the bar stays time-proportional when every ride has room for its badge`() {
        val x = tripBarScale(listOf(leg("walking", 0, 10), leg("transit", 10, 50, "A")), ms(0), ms(60), 600.0)
        assertEquals(100.0, x(ms(10)), 0.01)
        assertEquals(600.0, x(ms(60)), 0.01)
    }

    @Test
    fun `widens a short ride to its badge and shrinks the rest to keep the total`() {
        val segments = listOf(leg("transit", 0, 58, "Q"), leg("walking", 58, 1), leg("transit", 59, 1, "M101"))
        val x = tripBarScale(segments, ms(0), ms(60), 300.0)
        assertEquals(badgeWidth(segments[2]) + 6, x(ms(60)) - x(ms(59)), 0.01)
        assertEquals(300.0, x(ms(60)), 0.01)
        assertTrue(x(ms(58)) < 290)
    }

    @Test
    fun `a word bullet needs more room than a letter`() {
        assertTrue(badgeWidth(leg("transit", 0, 1, "M101")) > badgeWidth(leg("transit", 0, 1, "Q")))
        assertEquals(22.0, badgeWidth(leg("cycling", 0, 1)), 0.0)
    }

    @Test
    fun `ticks in seconds for short views and minutes for long ones`() {
        assertEquals(TickIntervals.Seconds(10, 30), tickIntervalsFor(2.0))
        assertEquals(TickIntervals.Seconds(30, 60), tickIntervalsFor(8.0))
        assertEquals(TickIntervals.Minutes(1, 2), tickIntervalsFor(15.0))
        assertEquals(TickIntervals.Minutes(5, 10), tickIntervalsFor(60.0))
        assertEquals(TickIntervals.Minutes(15, 60), tickIntervalsFor(181.0))
    }

    private val zone = ZoneId.of("America/New_York")
    private val start = LocalDateTime.parse("2026-06-12T10:03:20").atZone(zone)

    @Test
    fun `minute ticks land on round times at their offset`() {
        val ticks = timeAxisTicks(start, 20.0, 6.0, TickIntervals.Minutes(5, 10), locale = Locale.US)
        assertEquals(listOf(10, 40, 70, 100), ticks.map { it.position.roundToInt() })
        assertEquals(listOf(false, true, false, true), ticks.map { it.isLabel })
        assertEquals("10:10 AM", ticks[1].time)
    }

    @Test
    fun `second ticks start at the first round second after the start`() {
        val ticks = timeAxisTicks(start, 1.0, 60.0, TickIntervals.Seconds(15, 60), locale = Locale.US)
        assertEquals(listOf(10, 25, 40, 55), ticks.map { it.position.roundToInt() })
        assertEquals(listOf(false, false, true, false), ticks.map { it.isLabel })
    }

    @Test
    fun `a tick exactly at the end of the view is included`() {
        val ticks = timeAxisTicks(LocalDateTime.parse("2026-06-12T10:00:00").atZone(zone), 10.0, 1.0, TickIntervals.Minutes(5, 10))
        assertEquals(listOf(0.0, 5.0, 10.0), ticks.map { it.position })
    }

    @Test
    fun `an outlier doesn't squash the other trips`() {
        val wide = timelineScale(listOf(ms(0), ms(100)), listOf(100.0, 20.0, 18.0), ms(0), ms(100), 300.0)
        assertEquals(26.0, wide.fitMinutes, 1e-9)
        assertEquals(300.0 / (26 + 2.6), wide.pxPerMinute, 1e-9)
        assertTrue(wide.contentWidth > 300)
        val even = timelineScale(listOf(ms(0), ms(30)), listOf(30.0, 20.0), ms(0), ms(30), 300.0)
        assertEquals(30.0, even.fitMinutes, 1e-9)
        assertEquals(300.0 / 33, even.pxPerMinute, 1e-9)
    }

    @Test
    fun `the timeline keeps its scale between 1_5 and 50 points a minute`() {
        assertEquals(50.0, timelineScale(listOf(ms(0), ms(1)), listOf(1.0), ms(0), ms(1), 1000.0).pxPerMinute, 0.0)
        assertEquals(1.5, timelineScale(listOf(ms(0), ms(1000)), listOf(1000.0), ms(0), ms(1000), 300.0).pxPerMinute, 0.0)
    }

    private val lines = listOf(listOf(Coordinates(35.2, -80.8), Coordinates(35.3, -80.7)))

    @Test
    fun `bounds cover the drawn trip and the stops`() {
        assertEquals(GeometryBounds(35.19, -80.85, 35.3, -80.7), tripsBounds(lines, listOf(Coordinates(35.19, -80.85))))
        assertNull(tripsBounds(emptyList(), listOf(Coordinates(35.19, -80.85))))
    }

    @Test
    fun `a trip that already fills the view stays put`() {
        val view = Rect(0.0, 0.0, 1000.0, 800.0)
        assertTrue(boxFillsView(Rect(100.0, 100.0, 600.0, 300.0), view))
        assertFalse(boxFillsView(Rect(100.0, -50.0, 600.0, 300.0), view))
        assertFalse(boxFillsView(Rect(100.0, 100.0, 200.0, 100.0), view))
    }

    @Test
    fun `a trip under the side panel is not framed`() {
        assertFalse(boxFillsView(Rect(100.0, 100.0, 600.0, 300.0), Rect(400.0, 0.0, 1200.0, 800.0)))
    }

    @Test
    fun `warns when the destination keeps another clock`() {
        val now = Instant.parse("2026-01-15T12:00:00Z")
        assertNull(getTimezoneWarning("America/New_York", "America/New_York", now))
        assertNull(getTimezoneWarning("America/New_York", "America/Toronto", now))
        assertEquals(TimezoneWarning(-180, "-3 hours"), getTimezoneWarning("America/New_York", "America/Los_Angeles", now))
        assertEquals(TimezoneWarning(60, "+1 hour"), getTimezoneWarning("America/New_York", "America/Halifax", now))
        assertEquals("+10:30 hours", getTimezoneWarning("America/New_York", "Asia/Kolkata", now)!!.offsetDifferenceText)
    }

    @Test
    fun `durations read as minutes, then hours and minutes`() {
        assertEquals(listOf(DurationPart(25, DurationUnit.Minutes)), formatDurationParts(1500.0))
        assertEquals(listOf(DurationPart(1, DurationUnit.Hours), DurationPart(5, DurationUnit.HourMinutes)), formatDurationParts(3900.0))
        assertEquals(listOf(DurationPart(2, DurationUnit.Hours)), formatDurationParts(7200.0))
        assertEquals("45 min", formatDurationLong(2700.0))
        assertEquals("1 hr 5 min", formatDurationLong(3900.0))
        assertEquals("2 hr", formatDurationLong(7200.0))
    }

    @Test
    fun `a time range drops the first marker only when both ends share it`() {
        val utc = ZoneId.of("UTC")
        val a = Instant.parse("2026-06-12T15:30:00Z")
        assertEquals("3:30 – 3:48 PM", formatTimeRange(a, Instant.parse("2026-06-12T15:48:00Z"), false, utc, Locale.US))
        assertEquals("11:50 AM – 12:10 PM", formatTimeRange(Instant.parse("2026-06-12T11:50:00Z"), Instant.parse("2026-06-12T12:10:00Z"), false, utc, Locale.US))
        assertEquals("15:30 – 15:48", formatTimeRange(a, Instant.parse("2026-06-12T15:48:00Z"), true, utc, Locale.US))
    }
}
