package app.parchment.lib.watch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class WatchSnapshotsTest {
    private fun line(n: Int) = (0 until n).map { listOf(it.toDouble(), 0.0) }

    @Test
    fun aShortRouteCrossesWhole() {
        val points = line(50)
        assertSame(points, thinLine(points))
    }

    @Test
    fun aLongRouteIsThinnedButKeepsBothEnds() {
        val points = line(1_001)
        val thinned = thinLine(points)
        assertEquals(points.first(), thinned.first())
        assertEquals(points.last(), thinned.last())
        assertEquals(true, thinned.size <= SNAPSHOT_MAX_POINTS)
        assertEquals(thinned.size, thinned.distinct().size)
    }

    @Test
    fun theRouteStepsRoundTrip() {
        val steps = WatchRouteSteps("r1", listOf(WatchStep("left", "Turn left onto Main St", 120.0), WatchStep(null, "Arrive")))
        assertEquals(steps, WatchCodec.steps(WatchCodec.steps(steps)))
    }
}
