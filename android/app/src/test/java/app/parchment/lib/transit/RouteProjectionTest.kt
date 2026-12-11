package app.parchment.lib.transit

import app.parchment.types.Coordinates
import app.parchment.types.RouteDetailStop
import app.parchment.types.TransitVehiclePosition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// The web's route-projection.test.ts, and transit-route.store.ts's direction filter.

class RouteProjectionTest {
    /** Four stops on a due-north line, 1000 m apart in the route's own metric. */
    private val stops = listOf(
        RouteDetailStop("a", "A", null, 0.0, 0.0, 0.0),
        RouteDetailStop("b", "B", null, 0.01, 0.0, 1000.0),
        RouteDetailStop("c", "C", null, 0.02, 0.0, 2000.0),
        RouteDetailStop("d", "D", null, 0.03, 0.0, 3000.0),
    )
    private val shape = listOf(listOf(0.0, 0.0), listOf(0.0, 0.03))

    private fun vehicleAt(lat: Double, lng: Double, bearing: Double? = null, id: String = "v1") =
        TransitVehiclePosition(vehicleId = id, feedId = "f1", position = Coordinates(lat, lng), bearing = bearing, timestamp = "2026-09-09T16:00:00Z")

    @Test
    fun `assumes forward when the feed omits bearing`() {
        assertTrue(computeIsForward(null, stops[0], stops[1]))
    }

    @Test
    fun `bearing along stop order is forward`() {
        assertTrue(computeIsForward(0.0, stops[0], stops[1]))
    }

    @Test
    fun `bearing against stop order is not forward`() {
        assertFalse(computeIsForward(180.0, stops[0], stops[1]))
    }

    @Test
    fun `treats the 90 degree boundary as not forward`() {
        assertFalse(computeIsForward(90.0, stops[0], stops[1]))
    }

    @Test
    fun `wraps around 360 rather than reading it as a large difference`() {
        assertTrue(computeIsForward(359.0, stops[0], stops[1]))
    }

    @Test
    fun `falls back to the nearest stop when there is no shape`() {
        assertEquals(2000.0, projectOntoShape(0.0201, 0.0, null, stops), 0.0)
    }

    @Test
    fun `rescales shape distance onto the stop distance metric`() {
        assertEquals(1500.0, projectOntoShape(0.015, 0.0, shape, stops), 0.5)
    }

    @Test
    fun `clamps a point beyond the shape to its end`() {
        assertEquals(3000.0, projectOntoShape(0.05, 0.0, shape, stops), 0.5)
    }

    @Test
    fun `returns null for a route too short to have a segment`() {
        assertNull(projectVehicleOnRoute(vehicleAt(0.0, 0.0), stops.take(1)))
    }

    @Test
    fun `snaps to the nearest stop when the route has no shape`() {
        val result = projectVehicleOnRoute(vehicleAt(0.015, 0.0, 0.0), stops)
        assertNotNull(result)
        assertEquals(1000.0, result!!.distanceAlongRoute, 0.0)
        assertEquals(0.0, result.fractionBetweenStops, 0.0)
    }

    @Test
    fun `places a vehicle between the stops that bracket it`() {
        val result = projectVehicleOnRoute(vehicleAt(0.015, 0.0, 0.0), stops, shape)
        assertNotNull(result)
        assertEquals(2, result!!.nearestStopIndex)
        assertEquals(0.5, result.fractionBetweenStops, 0.005)
        assertTrue(result.isForwardDirection)
    }

    @Test
    fun `reports a route fraction spanning the whole stop list`() {
        assertEquals(0.0, projectVehicleOnRoute(vehicleAt(0.0, 0.0, 0.0), stops, shape)!!.routeFraction, 5e-6)
        assertEquals(1.0, projectVehicleOnRoute(vehicleAt(0.03, 0.0, 0.0), stops, shape)!!.routeFraction, 5e-6)
    }

    @Test
    fun `keeps the route fraction within 0-1 for a vehicle past the last stop`() {
        val result = projectVehicleOnRoute(vehicleAt(0.09, 0.0, 0.0), stops, shape)!!
        assertTrue(result.routeFraction <= 1.0)
        assertTrue(result.routeFraction >= 0.0)
    }

    @Test
    fun `detects a vehicle running the route backwards`() {
        assertFalse(projectVehicleOnRoute(vehicleAt(0.015, 0.0, 180.0), stops, shape)!!.isForwardDirection)
    }

    private val traffic = listOf(
        vehicleAt(0.025, 0.0, 0.0, "late"),
        vehicleAt(0.005, 0.0, 0.0, "early"),
        vehicleAt(0.015, 0.0, 180.0, "back"),
    )

    @Test
    fun `shows the vehicles running the shown direction, in timeline order`() {
        assertEquals(listOf("early", "late"), vehiclesOnRoute(traffic, stops, shape, reversed = false).map { it.vehicleId })
        val reversed = vehiclesOnRoute(traffic, stops, shape, reversed = true)
        assertEquals(listOf("back"), reversed.map { it.vehicleId })
        assertEquals(0.5, reversed.single().routeFraction, 0.005)
    }
}
