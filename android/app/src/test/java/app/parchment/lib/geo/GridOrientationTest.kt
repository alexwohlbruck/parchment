package app.parchment.lib.geo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

val griddedCityFixtures = listOf(
    GriddedCity("New York (Manhattan), NY", 40.7831, -73.9712, 29.0, 10.0),
    GriddedCity("Boston (Back Bay), MA", 42.3503, -71.081, 340.0, 1.5),
    GriddedCity("Barcelona (Eixample), Spain", 41.3915, 2.162, 45.0, 3.0),
    GriddedCity("Buenos Aires, Argentina", -34.6037, -58.3816, 357.0, 6.0),
)

class GridOrientationTest {
    @Test
    fun `angular distance is 0 for identical bearings`() {
        assertEquals(0.0, angularDistanceDeg(29.0, 29.0), 0.0)
    }

    @Test
    fun `angular distance takes the short way around`() {
        assertEquals(20.0, angularDistanceDeg(350.0, 10.0), 1e-9)
        assertEquals(20.0, angularDistanceDeg(10.0, 350.0), 1e-9)
    }

    @Test
    fun `angular distance caps at 180`() {
        assertEquals(180.0, angularDistanceDeg(0.0, 180.0), 0.0)
    }

    @Test
    fun `angular distance normalizes out-of-range inputs`() {
        assertEquals(0.0, angularDistanceDeg(-10.0, 350.0), 0.0)
        assertEquals(0.0, angularDistanceDeg(389.0, 29.0), 0.0)
    }

    @Test
    fun `north-up yields only the upright orientation`() {
        assertEquals(listOf(29.0), gridOrientations(29.0, GridSnapMode.NorthUp))
        assertEquals(listOf(340.0), gridOrientations(70.0, GridSnapMode.NorthUp))
        assertEquals(listOf(29.0), gridOrientations(119.0, GridSnapMode.NorthUp))
    }

    @Test
    fun `all yields the four rotated orientations`() {
        assertEquals(listOf(29.0, 119.0, 209.0, 299.0), gridOrientations(29.0, GridSnapMode.All))
    }

    @Test
    fun `north-up keeps both near-north orientations at the 45 degree tie`() {
        assertEquals(listOf(45.0, 315.0), gridOrientations(315.0, GridSnapMode.NorthUp).sorted())
    }

    @Test
    fun `off yields no targets`() {
        assertEquals(emptyList<Double>(), gridOrientations(29.0, GridSnapMode.Off))
    }

    @Test
    fun `finds Manhattan from Times Square`() {
        val city = findGriddedCity(40.758, -73.985, griddedCityFixtures)!!
        assertTrue(city.name.contains("Manhattan"))
        assertEquals(29.0, city.bearing, 0.0)
    }

    @Test
    fun `finds other cities`() {
        assertTrue(findGriddedCity(41.3874, 2.1686, griddedCityFixtures)!!.name.contains("Barcelona"))
        assertTrue(findGriddedCity(-34.6037, -58.3816, griddedCityFixtures)!!.name.contains("Buenos Aires"))
    }

    @Test
    fun `finds nothing far from any gridded city`() {
        assertNull(findGriddedCity(48.8566, 2.3522, griddedCityFixtures))
        assertNull(findGriddedCity(35.6895, 139.6917, griddedCityFixtures))
    }

    @Test
    fun `measures distance as turf does`() {
        assertEquals(5563.050003334338, distanceKm(40.7831, -73.9712, 51.5074, -0.1278), 1e-6)
        assertEquals(0.0, distanceKm(10.0, 20.0, 10.0, 20.0), 0.0)
    }

    @Test
    fun `decodes the exported cities`() {
        val text = """[{"name":"New York (Manhattan), NY","center":{"lng":-73.9712,"lat":40.7831},"bearing":29,"radiusKm":10}]"""
        assertEquals(listOf(griddedCityFixtures[0]), parseGriddedCities(text))
    }

    @Test
    fun `reads snap modes by id`() {
        assertEquals(GridSnapMode.Off, GridSnapMode.from("off"))
        assertEquals(GridSnapMode.All, GridSnapMode.from("all"))
        assertEquals(GridSnapMode.NorthUp, GridSnapMode.from("north-up"))
        assertEquals(GridSnapMode.NorthUp, GridSnapMode.from(null))
    }
}
