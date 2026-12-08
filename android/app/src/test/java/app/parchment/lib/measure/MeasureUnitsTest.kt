package app.parchment.lib.measure

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

private val US = Locale.US

class MeasureUnitsTest {
    @Test
    fun `zero gives no value, so the readout shows a placeholder`() {
        val units = MeasureUnits(MeasureSystem.Metric)
        assertNull(units.formatDistance(0.0, US))
        assertNull(units.formatArea(0.0, US))
    }

    @Test
    fun `picks the unit for the size until cycled`() {
        val units = MeasureUnits(MeasureSystem.Metric)
        assertEquals("5 m", units.formatDistance(5.0, US))
        assertEquals("50 km", units.formatDistance(50_000.0, US))
    }

    @Test
    fun `cycling steps from the unit shown and sticks`() {
        val cycled = MeasureUnits(MeasureSystem.Metric).cycleDistance(50_000.0)
        assertEquals("50,000 m", cycled.formatDistance(50_000.0, US))
        assertEquals("1,000 m", cycled.formatDistance(1000.0, US))
    }

    @Test
    fun `imperial distance cycles ft, yd, mi and wraps`() {
        var units = MeasureUnits(MeasureSystem.Imperial)
        val seen = (1..4).map { units = units.cycleDistance(100.0); units.formatDistance(100.0, US)!! }
        assertEquals(listOf("109 yd", "0.06 mi", "328 ft", "109 yd"), seen)
    }

    @Test
    fun `distance and area cycle independently`() {
        val units = MeasureUnits(MeasureSystem.Metric)
        assertEquals(units.formatArea(1_000_000.0, US), units.cycleDistance(1000.0).formatArea(1_000_000.0, US))
    }

    @Test
    fun `switching the system goes back to automatic`() {
        val cycled = MeasureUnits(MeasureSystem.Metric).cycleDistance(50_000.0)
        val switched = cycled.withSystem(MeasureSystem.Imperial)
        assertNotEquals(cycled.formatDistance(50_000.0, US), switched.formatDistance(50_000.0, US))
        assertTrue(switched.formatDistance(50_000.0, US)!!.endsWith("mi"))
    }
}
