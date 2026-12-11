package app.parchment.lib.map.camera

import app.parchment.lib.geo.GridSnapMode
import app.parchment.lib.geo.griddedCityFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RotationSnapTest {
    private val nowhere = -60.0 to -150.0

    private fun snap(bearing: Double, at: Pair<Double, Double> = nowhere, northUp: Boolean = true, mode: GridSnapMode = GridSnapMode.NorthUp) =
        rotationSnapBearing(bearing, at.first, at.second, northUp, mode, griddedCityFixtures)

    @Test
    fun `snaps a near-north bearing to north and leaves a far one alone`() {
        assertEquals(0.0, snap(5.0, mode = GridSnapMode.Off)!!, 0.0)
        assertEquals(0.0, snap(-6.5, mode = GridSnapMode.Off)!!, 0.0)
        assertNull(snap(8.0, mode = GridSnapMode.Off))
    }

    @Test
    fun `does not ease to a bearing the map already has`() {
        assertNull(snap(0.05))
    }

    @Test
    fun `with every snap off there is nothing to snap to`() {
        assertNull(snap(1.0, northUp = false, mode = GridSnapMode.Off))
    }

    @Test
    fun `over a gridded city the nearer of grid and north wins`() {
        val city = griddedCityFixtures.first { it.bearing in 15.0..40.0 }
        val at = city.lat to city.lng
        assertEquals(city.bearing, snap(city.bearing + 2, at, mode = GridSnapMode.All)!!, 1e-6)
        assertEquals(0.0, snap(2.0, at, mode = GridSnapMode.All)!!, 0.0)
        assertNull(snap(city.bearing + 2, at, mode = GridSnapMode.Off))
    }

    @Test
    fun `without a centre only north is a target`() {
        assertNull(rotationSnapBearing(31.0, null, null, true, GridSnapMode.All, griddedCityFixtures))
    }
}
