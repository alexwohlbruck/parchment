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
    fun `a drive then a walk keeps the walk neutral and needs no point`() {
        val bar = liveProgress(listOf(segment(0, "driving", 0.0, 4000.0), segment(1, "walking", 4000.0, 4300.0)))
        assertEquals(listOf(LiveSegment(4000, LiveSegmentKind.Travel), LiveSegment(300, LiveSegmentKind.Walk)), bar.segments)
        assertEquals(emptyList<LivePoint>(), bar.points)
    }

    @Test
    fun `a walk on its own is the accent`() {
        val bar = liveProgress(listOf(segment(0, "walking", 0.0, 800.0)))
        assertEquals(listOf(LiveSegment(800, LiveSegmentKind.Travel)), bar.segments)
    }

    @Test
    fun `transit rides take their line colour, walks go neutral, and only transfers and the last get-off are marked`() {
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
            listOf(LivePoint(6600, LivePointKind.Transfer, "0000ff"), LivePoint(9600, LivePointKind.GetOff, "0000ff")),
            bar.points,
        )
    }

    @Test
    fun `back to back rides stay apart so each keeps its colour, with the transfer between them`() {
        val bar = liveProgress(listOf(segment(0, "transit", 0.0, 100.0, "aaaaaa"), segment(1, "transit", 100.0, 300.0, "bbbbbb")))
        assertEquals(2, bar.segments.size)
        // The last get-off sits at the end, where the bar's own end already shows it.
        assertEquals(listOf(LivePoint(100, LivePointKind.Transfer, "bbbbbb")), bar.points)
    }

    @Test
    fun `a long trip keeps the get-off and drops the latest transfers past four points`() {
        val rides = (0 until 6).map { segment(it, "transit", it * 100.0, it * 100.0 + 100.0, "00000$it") } + segment(6, "walking", 600.0, 700.0)
        val points = liveProgress(rides).points
        assertEquals(4, points.size)
        assertEquals(LivePoint(600, LivePointKind.GetOff, "000005"), points.last())
        assertEquals(listOf(100, 200, 300), points.dropLast(1).map { it.position })
    }

    @Test
    fun `the segment under a position, with a boundary belonging to the next one`() {
        val bar = liveProgress(listOf(segment(0, "walking", 0.0, 100.0), segment(1, "transit", 100.0, 300.0, "ff0000")))
        assertEquals(LiveSegmentKind.Walk, bar.segmentAt(0)?.kind)
        assertEquals(LiveSegmentKind.Ride, bar.segmentAt(100)?.kind)
        assertEquals(LiveSegmentKind.Ride, bar.segmentAt(300)?.kind)
        assertNull(LiveProgress(emptyList(), emptyList()).segmentAt(0))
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
        val stops = { n: Int -> listOf("$n stops", "$n left") }
        val getOff = listOf("Get off", "Exit")
        val riding = TransitStage.Riding(1, stopsLeft = 3, passed = 2, nextStop = "B", alight = "D", arrivalMs = null, remaining = 900.0, alighting = false)
        assertEquals(LiveChip.Text("3 left"), transitChip(riding, stops, getOff))
        assertEquals(LiveChip.Text("Exit"), transitChip(riding.copy(alighting = true), stops, getOff))
        assertEquals(LiveChip.CountDown(60_000), transitChip(TransitStage.Wait(1, "A", 60_000.0), stops, getOff))
        assertEquals(LiveChip.CountDown(90_000), transitChip(TransitStage.ToStop(1, "A", 90_000.0), stops, getOff))
        assertNull(transitChip(TransitStage.MissedStop(1, "D"), stops, getOff))
    }

    @Test
    fun `a ride with too many stops to say in the chip leaves it as its icon`() {
        val riding = TransitStage.Riding(1, stopsLeft = 12, passed = 2, nextStop = "B", alight = "D", arrivalMs = null, remaining = 900.0, alighting = false)
        assertNull(transitChip(riding, { n -> listOf("$n stops", "$n left") }, listOf("Get off")))
    }

    @Test
    fun `chip text takes the first wording of 6 characters or fewer`() {
        assertEquals("0.3 mi", chipText(listOf("0.3 mi", "0.3mi")))
        assertEquals("1000ft", chipText(listOf("1000 ft", "1000ft")))
        assertEquals("Baja", chipText(listOf(null, "", "Baja")))
        assertNull(chipText(listOf("Rerouting…")))
        assertNull(chipText(emptyList()))
    }

    @Test
    fun `chip text counts characters, not UTF-16 units`() {
        assertEquals("🚌 3 km", chipText(listOf("🚌 3 km")))
    }

    @Test
    fun `a distance chip drops the space only when it must`() {
        assertEquals("500 ft", distanceChip("500", "ft"))
        assertEquals("1000ft", distanceChip("1000", "ft"))
        assertNull(distanceChip("10000", "ft"))
    }

    @Test
    fun `the bar survives the trip to the watch`() {
        val bar = liveProgress(listOf(segment(0, "walking", 0.0, 300.0), segment(1, "transit", 300.0, 2300.0, "00933C"), segment(2, "walking", 2300.0, 2500.0)))
        val json = kotlinx.serialization.json.Json.encodeToString(LiveProgress.serializer(), bar)
        assertEquals(bar, kotlinx.serialization.json.Json.decodeFromString(LiveProgress.serializer(), json))
        assertEquals(1250, bar.atPercent(50))
    }
}
