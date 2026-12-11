package app.parchment.lib.transit

import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.roundToLong

// The web's vehicle-motion.test.ts.

class VehicleMotionTest {
    private fun at(vararg pairs: Pair<Double, Double>) = pairs.map { (dist, sec) -> PathFix(dist, (sec * 1000).roundToLong()) }

    private fun north(m: Double, sec: Long) = VehicleFix(Coordinates(m / 111_195, 0.0), sec * 1000)

    @Test
    fun `does not coast on a first sample`() {
        assertEquals(0.0, fixConfidence(emptyList()), 0.0)
        assertEquals(0.0, fixConfidence(at(0.0 to 0.0)), 0.0)
    }

    @Test
    fun `stays low until three fixes can be compared`() {
        assertEquals(LOW_CONFIDENCE, fixConfidence(at(0.0 to 0.0, 50.0 to 5.0)), 0.0)
    }

    @Test
    fun `trusts three fixes moving forward at a similar speed`() {
        assertEquals(HIGH_CONFIDENCE, fixConfidence(at(0.0 to 0.0, 50.0 to 5.0, 95.0 to 10.0)), 0.0)
    }

    @Test
    fun `distrusts fixes whose speed jumps`() {
        assertEquals(LOW_CONFIDENCE, fixConfidence(at(0.0 to 0.0, 10.0 to 5.0, 90.0 to 10.0)), 0.0)
    }

    @Test
    fun `distrusts fixes that step backwards`() {
        assertEquals(LOW_CONFIDENCE, fixConfidence(at(0.0 to 0.0, 50.0 to 5.0, 40.0 to 10.0)), 0.0)
    }

    @Test
    fun `judges only the latest three fixes`() {
        assertEquals(HIGH_CONFIDENCE, fixConfidence(at(500.0 to 0.0, 0.0 to 5.0, 50.0 to 10.0, 100.0 to 15.0)), 0.0)
    }

    @Test
    fun `measured speed reads the last step`() {
        assertEquals(6.0, measuredSpeed(at(0.0 to 0.0, 50.0 to 5.0, 80.0 to 10.0))!!, 0.0)
    }

    @Test
    fun `measured speed never goes negative`() {
        assertEquals(0.0, measuredSpeed(at(50.0 to 0.0, 40.0 to 5.0))!!, 0.0)
    }

    @Test
    fun `measured speed ignores fixes too close in time`() {
        assertNull(measuredSpeed(at(0.0 to 0.0, 5.0 to 0.5)))
    }

    @Test
    fun `arrival speed times the remaining distance from the fix, not from now`() {
        assertEquals(10.0, arrivalSpeed(300.0, 1_000, 31_000)!!, 0.0)
    }

    @Test
    fun `arrival speed gives up when the arrival is imminent or the stop is behind`() {
        assertNull(arrivalSpeed(300.0, 0, 1_000))
        assertNull(arrivalSpeed(0.0, 0, 30_000))
    }

    private fun next(arrival: Double?) = nextSpeed(previous = 10.0, arrival = arrival, measured = 20.0, feedReportsSpeed = true, maxSpeed = 25.0)

    @Test
    fun `prefers the arrival prediction over GPS deltas`() {
        assertEquals(7.0, next(5.0), 0.005)
    }

    @Test
    fun `smooths GPS deltas into the previous speed`() {
        assertEquals(13.0, next(null), 0.005)
    }

    @Test
    fun `caps at the mode limit`() {
        assertEquals(25.0, next(100.0), 0.0)
    }

    @Test
    fun `glides toward a fix ahead`() {
        assertEquals(FixCorrection.Glide, correctionFor(30.0))
    }

    @Test
    fun `holds rather than reversing toward a fix behind`() {
        assertEquals(FixCorrection.Hold, correctionFor(-40.0))
    }

    @Test
    fun `jumps to a fix too far behind to wait for`() {
        assertEquals(FixCorrection.Jump, correctionFor(-MAX_HOLD_M - 1))
    }

    @Test
    fun `signedProgress is negative for a point behind the heading`() {
        assertEquals(-100.0, signedProgress(north(100.0, 0).lngLat, north(0.0, 0).lngLat, 0.0), 0.5)
    }

    @Test
    fun `alongTrack reads a straight run as steady progress`() {
        val fixes = alongTrack(listOf(north(0.0, 0), north(50.0, 5), north(100.0, 10)))
        assertEquals(listOf(0L, 50L, 100L), fixes.map { it.dist.roundToLong() })
        assertEquals(HIGH_CONFIDENCE, fixConfidence(fixes), 0.0)
    }

    @Test
    fun `pushFix keeps only the history confidence needs`() {
        var history = listOf(north(0.0, 0))
        for (i in 1L until 6L) history = pushFix(history, north(i * 10.0, i))
        assertEquals(3, history.size)
        assertEquals(3000L, history[0].timestampMs)
    }
}
