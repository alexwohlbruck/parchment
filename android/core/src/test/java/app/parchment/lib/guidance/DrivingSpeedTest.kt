package app.parchment.lib.guidance

import app.parchment.lib.geo.projectLatLng
import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DrivingSpeedTest {
    private val meter = DrivingSpeed()
    private val highway = 65 * 0.44704
    private val spike = 95 * 0.44704

    private fun fix(at: Double, speed: Double?, distance: Double = at * highway) =
        Fix(at, projectLatLng(Coordinates(35.2, -80.8), distance, 0.0, 1.0), 5.0, speed, 0.0)

    @Test fun highwaySpikeAndZeroNeverReachTheDash() {
        assertTrue(meter.gps(fix(0.0, highway), 0.0))
        assertFalse(meter.gps(fix(1.0, spike), 1.0))
        assertFalse(meter.gps(fix(2.0, 0.0), 2.0))
        assertEquals(highway, requireNotNull(meter.value(2.0)), 0.0)
        assertTrue(meter.gps(fix(3.0, highway), 3.0))
        assertFalse(meter.gps(fix(6.0, spike), 6.0))
        assertEquals(highway, requireNotNull(meter.value(6.0)), 0.0)
        assertFalse(meter.gps(fix(9.0, 0.0), 9.0))
        assertNull(meter.value(9.0))
    }

    @Test fun repeatedZerosCannotConfirmAStopWhilePositionsKeepMoving() {
        assertTrue(meter.gps(fix(0.0, highway), 0.0))
        for (second in 1..6) {
            val t = second.toDouble()
            assertFalse(meter.gps(fix(t, 0.0), t))
        }
        assertNull(meter.value(6.0))
        assertTrue(meter.gps(fix(7.0, highway), 7.0))
    }

    @Test fun lateMissingAndBatchedReadingsNeverReviveAnOldSpeed() {
        assertFalse(meter.gps(fix(0.0, spike), 8.0))
        assertTrue(meter.gps(fix(7.0, highway), 8.0))
        assertFalse(meter.gps(fix(6.0, 0.0), 8.0))
        assertFalse(meter.gps(fix(8.0, null), 8.0))
        assertFalse(meter.gps(fix(9.0, Double.NaN), 9.0))
        assertFalse(meter.gps(fix(10.0, 0.0).copy(accuracy = 100.0), 10.0))
        assertEquals(highway, requireNotNull(meter.value(10.0)), 0.0)
        assertNull(meter.value(11.1))
        assertTrue(meter.gps(fix(12.0, highway), 12.0))
    }

    @Test fun realAccelerationAndBrakingDisplayMeasuredValuesIncludingZero() {
        var distance = 0.0
        var previous = 0.0
        listOf(0.0, 5.0, 10.0, 16.0, 21.0, 27.0, 20.0, 12.0, 4.0, 0.0).forEachIndexed { i, speed ->
            distance += (previous + speed) / 2
            val t = i.toDouble()
            assertTrue(meter.gps(fix(t, speed, distance), t))
            assertEquals(speed, requireNotNull(meter.value(t)), 0.0)
            previous = speed
        }
    }

    @Test fun aStopAfterSignalLossNeedsConfirmation() {
        meter.gps(fix(0.0, highway), 0.0)
        assertFalse(meter.gps(fix(10.0, 0.0, 100.0), 10.0))
        assertNull(meter.value(10.0))
        assertTrue(meter.gps(fix(11.0, 0.0, 100.0), 11.0))
        assertEquals(0.0, requireNotNull(meter.value(11.0)), 0.0)
    }

    @Test fun aBurstOfIdenticalBadVehicleReadingsCannotConfirmAnImpossibleStop() {
        assertTrue(meter.vehicle(1.0, highway, 1.0))
        for (i in 1..10) {
            val t = 1.0 + i * 0.1
            assertFalse(meter.vehicle(t, 0.0, t))
        }
        assertEquals(highway, requireNotNull(meter.value(2.0)), 0.0)
    }

    @Test fun freshVehicleMeasurementsTakePriorityAndExpire() {
        assertTrue(meter.vehicle(1.0, highway, 1.1))
        assertFalse(meter.gps(fix(1.5, 0.0), 1.5))
        assertFalse(meter.vehicle(2.0, spike, 2.1))
        assertFalse(meter.vehicle(3.0, 0.0, 3.0))
        assertEquals(highway, requireNotNull(meter.value(3.0)), 0.0)
        assertFalse(meter.vehicle(4.0, highway, 6.0))
        assertNull(meter.value(6.0))
        assertTrue(meter.gps(fix(6.0, highway), 6.0))
        meter.reset()
        assertNull(meter.value(6.0))
    }
}
