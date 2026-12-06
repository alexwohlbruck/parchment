package app.parchment.lib.map.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.ln

class LocateMoveTest {
    private val lat = 40.75
    private val lng = -73.99

    @Test
    fun `jumps when set to instant`() {
        assertEquals(LocateMove.Jump(lat, lng, 16.0), locateMove(LocateFlySpeed.Instant, lat, lng))
    }

    @Test
    fun `flies for a fixed time when fast or normal`() {
        assertEquals(LocateMove.Fly(lat, lng, 16.0, 500), locateMove(LocateFlySpeed.Fast, lat, lng))
        assertEquals(LocateMove.Fly(lat, lng, 16.0, 1500), locateMove(LocateFlySpeed.Normal, lat, lng))
    }

    @Test
    fun `leaves the pace to the engine when slow`() {
        assertEquals(LocateMove.Fly(lat, lng, 16.0, null), locateMove(LocateFlySpeed.Slow, lat, lng))
    }

    @Test
    fun `reads speeds by id, flying at normal speed for an unknown one`() {
        assertEquals(LocateFlySpeed.Instant, LocateFlySpeed.from("instant"))
        assertEquals(LocateFlySpeed.Slow, LocateFlySpeed.from("slow"))
        assertEquals(LocateFlySpeed.Normal, LocateFlySpeed.from("warp"))
        assertEquals(LocateFlySpeed.Normal, LocateFlySpeed.from(null))
    }

    @Test
    fun `a flight that goes nowhere takes no time`() {
        assertEquals(0.0, flyToDurationMs(lat, lng, 16.0, lat, lng, 16.0, 400.0, 800.0), 1e-6)
    }

    @Test
    fun `zooming in place takes the zoom's share of the curve`() {
        val expected = 1000 * ln(64.0) / 1.42 / 1.2
        assertEquals(expected, flyToDurationMs(lat, lng, 10.0, lat, lng, 16.0, 400.0, 800.0), 1e-6)
    }

    @Test
    fun `a long flight at the engine's pace outlasts normal`() {
        val slow = flyToDurationMs(35.2271, -80.8431, 12.0, lat, lng, 16.0, 400.0, 800.0)
        assertTrue("took $slow ms", slow > 3000)
    }

    @Test
    fun `crosses the antimeridian the short way`() {
        val across = flyToDurationMs(0.0, 179.0, 10.0, 0.0, -179.0, 10.0, 400.0, 800.0)
        val around = flyToDurationMs(0.0, 89.0, 10.0, 0.0, 91.0, 10.0, 400.0, 800.0)
        assertEquals(around, across, 1e-6)
    }
}
