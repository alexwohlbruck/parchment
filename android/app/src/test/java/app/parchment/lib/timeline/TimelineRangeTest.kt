package app.parchment.lib.timeline

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** `timeline-range.test.ts`, plus the range moves of `Timeline.vue`. */
class TimelineRangeTest {
    private val zone = ZoneId.of("America/New_York")
    private fun at(y: Int, m: Int, d: Int, h: Int = 0, min: Int = 0) = LocalDateTime.of(y, m, d, h, min).atZone(zone).toInstant()

    @Test
    fun `spans the local day that holds the date`() {
        val range = TimelineRanges.day(at(2026, 3, 10, 15, 30), zone)
        assertEquals(at(2026, 3, 10), range.start)
        assertEquals(at(2026, 3, 11).minusMillis(1), range.end)
    }

    @Test
    fun `widens a single day to 14 days either side`() {
        val stats = TimelineRanges.stats(TimelineRanges.day(at(2026, 3, 15), zone), zone)
        assertEquals(at(2026, 3, 1), stats.start)
        assertEquals(at(2026, 3, 30).minusMillis(1), stats.end)
    }

    @Test
    fun `keeps a range already wider than the chart window`() {
        val range = TimelineRange(at(2026, 1, 1), at(2026, 3, 1))
        assertEquals(range, TimelineRanges.stats(range, zone))
    }

    @Test
    fun `cache key differs when either bound differs`() {
        val a = TimelineRanges.cacheKey(TimelineRanges.day(at(2026, 3, 10), zone))
        assertEquals(a, TimelineRanges.cacheKey(TimelineRanges.day(at(2026, 3, 10, 9), zone)))
        assertNotEquals(a, TimelineRanges.cacheKey(TimelineRanges.day(at(2026, 3, 11), zone)))
    }

    @Test
    fun `shifts by the range's length in whole days`() {
        val day = TimelineRanges.day(at(2026, 3, 10), zone)
        assertEquals(TimelineRanges.day(at(2026, 3, 9), zone), TimelineRanges.shift(day, -1, zone))
        val week = TimelineRanges.preset(TimelinePreset.Week, at(2026, 3, 11), zone, Locale.US)
        val next = TimelineRanges.shift(week, 1, zone)
        assertEquals(at(2026, 3, 15), next.start)
        assertNull(TimelineRanges.matchingPreset(next, at(2026, 3, 11), zone, Locale.US))
    }

    @Test
    fun `presets follow the locale's week and match only their own days`() {
        val now = at(2026, 3, 11, 12)
        assertEquals(at(2026, 3, 8), TimelineRanges.preset(TimelinePreset.Week, now, zone, Locale.US).start)
        assertEquals(at(2026, 3, 9), TimelineRanges.preset(TimelinePreset.Week, now, zone, Locale.forLanguageTag("es-ES")).start)
        assertEquals(at(2026, 3, 1), TimelineRanges.preset(TimelinePreset.Month, now, zone, Locale.US).start)
        TimelinePreset.entries.forEach { preset ->
            assertEquals(preset, TimelineRanges.matchingPreset(TimelineRanges.preset(preset, now, zone, Locale.US), now, zone, Locale.US))
        }
    }

    @Test
    fun `reads a day query and ignores anything else`() {
        assertEquals(at(2026, 11, 2), TimelineRanges.day("2026-11-02", zone)?.start)
        assertNull(TimelineRanges.day("2026-02-30", zone))
        assertNull(TimelineRanges.day("yesterday", zone))
        assertNull(TimelineRanges.day(null as String?, zone))
        assertEquals("2026-01-05", TimelineRanges.dayKey(at(2026, 1, 5, 23, 59), zone))
        assertEquals(LocalDate.of(2026, 1, 5), TimelineRanges.date("2026-01-05"))
    }
}
