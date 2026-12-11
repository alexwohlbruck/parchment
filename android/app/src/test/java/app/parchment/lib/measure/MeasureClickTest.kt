package app.parchment.lib.measure

import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private fun at(lng: Double, lat: Double) = Coordinates(lat, lng)
private val project: Project = { ScreenPoint(it.lng * 100, it.lat * 100) }
private fun click(lng: Double, lat: Double) = MeasureClick(at(lng, lat), ScreenPoint(lng * 100, lat * 100))
private val OPEN = listOf(at(0.0, 0.0), at(1.0, 0.0), at(2.0, 0.0))
private val TRIANGLE = listOf(at(0.0, 0.0), at(1.0, 0.0), at(1.0, 1.0))
private val CLOSED = TRIANGLE + at(0.0, 0.0)

class MeasureClickTest {
    @Test
    fun `appends a tap nowhere near the path`() {
        assertEquals(OPEN + at(5.0, 5.0), nextMeasurePoints(OPEN, click(5.0, 5.0), project, false))
    }

    @Test
    fun `inserts a point when the tap lands on a segment`() {
        val next = nextMeasurePoints(OPEN, click(0.5, 0.0), project, false)!!
        assertEquals(4, next.size)
        assertEquals(0.5, next[1].lng, 1e-5)
        assertEquals(OPEN[0], next[0])
        assertEquals(OPEN[2], next[3])
    }

    @Test
    fun `extends the path rather than duplicating a vertex it lands on`() {
        val next = nextMeasurePoints(OPEN, click(1.0, 0.0), project, false)!!
        assertEquals(4, next.size)
        assertEquals(at(1.0, 0.0), next[3])
    }

    @Test
    fun `closes the loop back on the first point`() {
        val next = nextMeasurePoints(TRIANGLE, click(0.0, 0.0), project, false)!!
        assertEquals(4, next.size)
        assertEquals(next[0], next[3])
    }

    @Test
    fun `a closed path with nothing to insert does nothing`() {
        assertNull(nextMeasurePoints(CLOSED, click(9.0, 9.0), project, true))
    }

    @Test
    fun `still inserts into a closed path on a segment`() {
        assertEquals(5, nextMeasurePoints(CLOSED, click(0.5, 0.0), project, true)!!.size)
    }

    @Test
    fun `appends an off-screen tap`() {
        assertEquals(OPEN + at(0.5, 0.0), nextMeasurePoints(OPEN, click(0.5, 0.0), { null }, false))
    }

    @Test
    fun `the crosshair adds away from the path`() {
        assertEquals(CrosshairAction(CrosshairActionKind.Add, OPEN + at(5.0, 5.0)), measureCrosshairAction(OPEN, click(5.0, 5.0), project))
    }

    @Test
    fun `the crosshair closes near the first point`() {
        val action = measureCrosshairAction(TRIANGLE, click(0.05, 0.05), project)
        assertEquals(CrosshairActionKind.Close, action.kind)
        assertEquals(TRIANGLE + at(0.0, 0.0), action.next)
    }

    @Test
    fun `touch reaches further for the first point`() {
        assertEquals(CrosshairActionKind.Add, measureCrosshairAction(TRIANGLE, click(0.0, 0.18), project).kind)
        assertEquals(CrosshairActionKind.Close, measureCrosshairAction(TRIANGLE, click(0.0, 0.18), project, TOUCH_THRESHOLDS).kind)
    }

    @Test
    fun `the crosshair reopens a closed loop at the first point`() {
        assertEquals(CrosshairAction(CrosshairActionKind.Open, TRIANGLE), measureCrosshairAction(CLOSED, click(0.0, 0.0), project))
    }

    @Test
    fun `the crosshair inserts on an edge of a closed loop`() {
        val action = measureCrosshairAction(CLOSED, click(0.5, 0.0), project)
        assertEquals(CrosshairActionKind.Add, action.kind)
        assertEquals(5, action.next!!.size)
    }

    @Test
    fun `the crosshair does nothing inside a closed loop off its edges`() {
        assertEquals(CrosshairAction(CrosshairActionKind.None, null), measureCrosshairAction(CLOSED, click(0.8, 0.3), project))
    }

    @Test
    fun `the first dot closes and reopens, any other removes its point`() {
        assertEquals(CLOSED, removeMeasurePoint(TRIANGLE, 0))
        assertEquals(TRIANGLE, removeMeasurePoint(CLOSED, 0))
        assertEquals(listOf(at(0.0, 0.0), at(1.0, 1.0)), removeMeasurePoint(TRIANGLE, 1))
        assertEquals(listOf(at(1.0, 0.0)), removeMeasurePoint(listOf(at(0.0, 0.0), at(1.0, 0.0)), 0))
    }

    @Test
    fun `moving the first point of a closed path moves its repeat`() {
        val moved = moveMeasurePoint(CLOSED, 0, at(-1.0, -1.0))
        assertEquals(at(-1.0, -1.0), moved.first())
        assertEquals(at(-1.0, -1.0), moved.last())
        assertEquals(at(5.0, 5.0), moveMeasurePoint(OPEN, 2, at(5.0, 5.0))[2])
    }

    @Test
    fun `a closed path doesn't draw its repeated point`() {
        assertEquals(TRIANGLE, measureDots(CLOSED))
        assertEquals(OPEN, measureDots(OPEN))
    }
}
