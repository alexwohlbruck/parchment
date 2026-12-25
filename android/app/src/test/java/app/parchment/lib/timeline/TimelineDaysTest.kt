package app.parchment.lib.timeline

import app.parchment.lib.time.formatDurationCompact
import app.parchment.types.Coordinates
import app.parchment.types.LocationHistoryEntry
import app.parchment.types.LocationHistorySegment
import app.parchment.types.LocationHistoryStop
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** `timeline-days.test.ts`, with the platform's date formatters. */
@RunWith(RobolectricTestRunner::class)
class TimelineDaysTest {
    private val zone = ZoneId.of("America/New_York")
    private fun at(y: Int, m: Int, d: Int, h: Int = 0, min: Int = 0) = LocalDateTime.of(y, m, d, h, min).atZone(zone).toInstant()
    private fun stop(id: String, start: String) = LocationHistoryEntry.Stop(LocationHistoryStop(id, null, Coordinates(0.0, 0.0), start, start, 600.0))
    private fun drive(id: String, start: String, distance: Double = 1000.0) =
        LocationHistoryEntry.Segment(LocationHistorySegment(id, "driving", start, start, 3600.0, distance))

    @Test
    fun `folds an entry that began before the range into the first day`() {
        val days = TimelineDays.group(listOf(drive("a", at(2026, 6, 7, 23, 39).toString()), stop("b", at(2026, 6, 8, 0, 40).toString())), at(2026, 6, 8), zone)
        assertEquals(1, days.size)
        assertEquals("2026-06-08", days[0].key)
        assertEquals(1, days[0].summary.places)
        assertEquals(listOf("segment:a", "stop:b"), days[0].entries.map { it.key })
    }

    @Test
    fun `splits a multi-day range and totals each day`() {
        val days = TimelineDays.group(
            listOf(stop("a", at(2026, 6, 8, 9).toString()), drive("b", at(2026, 6, 8, 10).toString(), 1200.0), drive("c", at(2026, 6, 9, 10).toString(), 500.0)),
            at(2026, 6, 8),
            zone,
        )
        assertEquals(listOf(Triple("2026-06-08", 1, 1200.0), Triple("2026-06-09", 0, 500.0)), days.map { Triple(it.key, it.summary.places, it.summary.distance) })
    }

    @Test
    fun `labels ranges with the year only outside this one`() {
        val now = at(2026, 11, 24, 12)
        fun label(a: java.time.Instant, b: java.time.Instant) =
            TimelineDays.rangeLabel(TimelineRange(a, b), now, zone, Locale.US).replace(' ', ' ').replace(' ', ' ')
        assertEquals("Mon, Jun 8", label(at(2026, 6, 8), at(2026, 6, 8, 23)))
        assertEquals("Jun 1 – 7", label(at(2026, 6, 1), at(2026, 6, 7, 23)))
        assertEquals("May 28 – Jun 3", label(at(2026, 5, 28), at(2026, 6, 3, 23)))
        assertEquals("Sun, Jun 8, 2025", label(at(2025, 6, 8), at(2025, 6, 8, 23)))
    }

    @Test
    fun `maps every mode to its sentence`() {
        assertEquals(
            listOf("driving", "driving", "driving", "cycling", "transit", "flight", "walking", "unknown", "unknown"),
            listOf("driving", "motorcycle", "truck", "cycling", "transit", "flight", "walking", "unknown", "ferry").map { TimelineSegmentMode.of(it).key },
        )
    }

    @Test
    fun `rounds distances to whole units from ten`() {
        assertEquals(1, TimelineDays.distancePrecision(9_999.0))
        assertEquals(0, TimelineDays.distancePrecision(10_000.0))
        assertEquals("1.2 km", TimelineDays.formatDistance(1_234.0, metric = true, locale = Locale.US))
        assertEquals("12 km", TimelineDays.formatDistance(12_345.0, metric = true, locale = Locale.US))
        assertEquals("8 mi", TimelineDays.formatDistance(12_345.0, metric = false, locale = Locale.US))
    }

    @Test
    fun `scales bars by square root with floors`() {
        assertEquals(0.04, TimelineDays.barHeight(0.0, 100.0), 0.0)
        assertEquals(0.08, TimelineDays.barHeight(1.0, 10_000.0), 0.0)
        assertEquals(0.5, TimelineDays.barHeight(2_500.0, 10_000.0), 0.0)
    }

    @Test
    fun `compact durations use the given units`() {
        assertEquals(listOf("<1min", "4min", "1h 5min"), listOf(30.0, 240.0, 3900.0).map { formatDurationCompact(it, "h", "min", "<1min") })
    }

    @Test
    fun `a drawing keeps paths with two points and every stop`() {
        val drawing = TimelineDrawing.of(
            listOf(
                stop("a", "t"),
                LocationHistoryEntry.Segment(LocationHistorySegment("b", "cycling", "t", "t", 1.0, 1.0, listOf(Coordinates(1.0, 2.0)))),
                LocationHistoryEntry.Segment(LocationHistorySegment("c", "cycling", "t", "t", 1.0, 1.0, listOf(Coordinates(1.0, 2.0), Coordinates(3.0, 4.0)))),
            ),
        )
        assertEquals(1, drawing.paths.size)
        assertEquals(3, drawing.points.size)
    }
}
