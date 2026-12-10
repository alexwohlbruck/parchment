package app.parchment.lib.guidance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveProgressTest {
    private fun segment(index: Int, mode: String, from: Double, to: Double, color: String? = null) =
        NavSegment(index = index, mode = mode, lineColor = color, startDistance = from, endDistance = to)

    @Test
    fun `a drive is one accent segment with no points`() {
        val bar = liveProgress(listOf(segment(0, "driving", 0.0, 5000.0)))
        assertEquals(listOf(LiveSegment(5000, LiveSegmentKind.Travel)), bar.segments)
        assertEquals(emptyList<LivePoint>(), bar.points)
    }

    @Test
    fun `a drive then a walk merges into one accent stretch with a waypoint where the mode changes`() {
        val bar = liveProgress(listOf(segment(0, "driving", 0.0, 4000.0), segment(1, "walking", 4000.0, 4300.0)))
        assertEquals(listOf(LiveSegment(4300, LiveSegmentKind.Travel)), bar.segments)
        assertEquals(listOf(LivePoint(4000, LivePointKind.Waypoint)), bar.points)
    }

    @Test
    fun `transit rides take their line colour, walks go neutral, and each ride marks its stops`() {
        val bar = liveProgress(
            listOf(
                segment(0, "walking", 0.0, 400.0),
                segment(1, "transit", 400.0, 6400.0, "ff0000"),
                segment(2, "walking", 6400.0, 6600.0),
                segment(3, "transit", 6600.0, 9600.0, "0000ff"),
                segment(4, "walking", 9600.0, 9800.0),
            ),
        )
        assertEquals(
            listOf(
                LiveSegment(400, LiveSegmentKind.Walk),
                LiveSegment(6000, LiveSegmentKind.Ride, "ff0000"),
                LiveSegment(200, LiveSegmentKind.Walk),
                LiveSegment(3000, LiveSegmentKind.Ride, "0000ff"),
                LiveSegment(200, LiveSegmentKind.Walk),
            ),
            bar.segments,
        )
        assertEquals(
            listOf(
                LivePoint(400, LivePointKind.Board),
                LivePoint(6400, LivePointKind.Alight),
                LivePoint(6600, LivePointKind.Board),
                LivePoint(9600, LivePointKind.Alight),
            ),
            bar.points,
        )
    }

    @Test
    fun `back to back rides stay apart so each keeps its colour`() {
        val bar = liveProgress(listOf(segment(0, "transit", 0.0, 100.0, "aaaaaa"), segment(1, "transit", 100.0, 300.0, "aaaaaa")))
        assertEquals(2, bar.segments.size)
        // The first boarding sits at the start and the last get-off at the end, where the bar's own ends already show them.
        assertEquals(listOf(LivePoint(100, LivePointKind.Alight), LivePoint(100, LivePointKind.Board)), bar.points)
    }

    @Test
    fun `empty segments are skipped`() {
        val bar = liveProgress(listOf(segment(0, "walking", 0.0, 0.0), segment(1, "driving", 0.0, 100.0)))
        assertEquals(listOf(LiveSegment(100, LiveSegmentKind.Travel)), bar.segments)
    }

    @Test
    fun `position moves in whole percents of the bar`() {
        val bar = liveProgress(listOf(segment(0, "driving", 0.0, 2000.0)))
        assertEquals(0, bar.position(19.0))
        assertEquals(20, bar.position(20.0))
        assertEquals(20, bar.position(39.9))
        assertEquals(2000, bar.position(5000.0))
        assertEquals(0, LiveProgress(emptyList(), emptyList()).position(10.0))
    }

    @Test
    fun `the chip counts stops while riding, says get off at the stop, and counts down to a departure`() {
        val stops = { n: Int -> "$n stops" }
        val riding = TransitStage.Riding(1, stopsLeft = 3, passed = 2, nextStop = "B", alight = "D", arrivalMs = null, remaining = 900.0, alighting = false)
        assertEquals(LiveChip.Text("3 stops"), transitChip(riding, stops, "Get off"))
        assertEquals(LiveChip.Text("Get off"), transitChip(riding.copy(alighting = true), stops, "Get off"))
        assertEquals(LiveChip.CountDown(60_000), transitChip(TransitStage.Wait(1, "A", 60_000.0), stops, "Get off"))
        assertEquals(LiveChip.CountDown(90_000), transitChip(TransitStage.ToStop(1, "A", 90_000.0), stops, "Get off"))
        assertNull(transitChip(TransitStage.MissedStop(1, "D"), stops, "Get off"))
    }
}
