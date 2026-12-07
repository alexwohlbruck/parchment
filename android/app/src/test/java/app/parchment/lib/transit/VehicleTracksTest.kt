package app.parchment.lib.transit

import app.parchment.lib.geo.buildPolylineDistances
import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// The web's vehicle-tracks.test.ts.

class VehicleTracksTest {
    // A straight line east along the equator: 0.001° of longitude is about 111 m.
    private val polyline = listOf(0.0, 0.001, 0.002, 0.003, 0.004).map { Coordinates(0.0, it) }
    private val shape = ShapeCache(polyline, buildPolylineDistances(polyline))
    private val t0 = 1_700_000_000_000L

    private fun row(lng: Double, atSec: Long, speed: Double? = null, heading: Double? = null) =
        SampleRow(lat = 0.0, lng = lng, timestamp = t0 + atSec * 1000, speed = speed, heading = heading, routeType = 3)

    @Test
    fun `the first fix sits on the shape without moving`() {
        val track = buildConstrainedTrack(null, row(0.001, 0, speed = 99.0), shape, t0, emptyList())
        assertEquals(0L, track.transitionDurationMs)
        assertEquals(0.0, track.drConfidence, 0.0)
        assertEquals(25.0, track.smoothedSpeed, 0.0)
        assertEquals(111.2, track.targetDist, 0.5)
        assertEquals(0.001, predictTransit(track, t0 + 30_000).lng, 5e-7)
    }

    @Test
    fun `a fix ahead is glided to over the gap between fixes`() {
        val first = buildConstrainedTrack(null, row(0.001, 0), shape, t0, emptyList())
        val second = buildConstrainedTrack(first, row(0.002, 10), shape, t0 + 10_000, emptyList())
        assertEquals(first.targetDist, second.blendFromDist, 5e-4)
        assertEquals(10_000L, second.transitionDurationMs)
        val mid = predictTransit(second, t0 + 15_000)
        assertTrue(mid.lng > 0.0014)
        assertTrue(mid.lng < 0.0016)
        // Drawn every frame, as the layer does, it reaches the fix as the glide ends.
        for (ms in 15_000L until 20_000L step 16) predictTransit(second, t0 + ms)
        assertEquals(0.002, predictTransit(second, t0 + 20_000).lng, 5e-6)
    }

    @Test
    fun `the rendered position never runs backwards or past the end of the shape`() {
        val first = buildConstrainedTrack(null, row(0.001, 0), shape, t0, emptyList())
        val second = buildConstrainedTrack(first, row(0.0039, 10), shape, t0 + 10_000, emptyList())
        var last = Double.NEGATIVE_INFINITY
        for (t in 10L..120L step 5) {
            val lng = predictTransit(second, t0 + t * 1000).lng
            assertTrue(lng >= last - 1e-12)
            assertTrue(lng <= 0.004 + 1e-9)
            last = lng
        }
    }

    @Test
    fun `the first free fix holds still, and the next is blended towards`() {
        val first = buildFreeTrack(null, row(0.001, 0, heading = 90.0), t0)
        assertEquals(Coordinates(0.0, 0.001), predictTransit(first, t0 + 5_000))
        val second = buildFreeTrack(first, row(0.002, 10, heading = 90.0), t0 + 10_000)
        assertTrue(second.drConfidence <= 0.5)
        assertTrue(predictTransit(second, t0 + 12_000).lng > 0.001)
    }

    private val stops = listOf(ShapeStop("101", 0.0, 0.002))
    private fun stopAt(id: String?) = stopDistOnShape(stops, id, polyline, shape.distances.cumulativeDistances, shape.distances.totalLength)

    @Test
    fun `matches a stop by id or by either side of a direction suffix`() {
        assertEquals(222.4, stopAt("101")!!, 0.5)
        assertEquals(222.4, stopAt("101N")!!, 0.5)
        assertEquals(222.4, stopAt("10")!!, 0.5)
    }

    @Test
    fun `an unknown stop has no distance`() {
        assertNull(stopAt("999"))
        assertNull(stopAt(null))
        assertNull(stopDistOnShape(emptyList(), "101", polyline, shape.distances.cumulativeDistances, shape.distances.totalLength))
    }
}
