package app.parchment.lib.guidance

import org.junit.Assert.assertEquals
import org.junit.Test

class SpeedDisplayTest {
    @Test
    fun `is under without a limit or at it`() {
        assertEquals(Speeding.Under, speeding(80.0, null))
        assertEquals(Speeding.Under, speeding(50.0, 50.0))
    }

    @Test
    fun `separates a little over from well over`() {
        assertEquals(Speeding.Over, speeding(54.0, 50.0))
        assertEquals(Speeding.Over, speeding(55.0, 50.0))
        assertEquals(Speeding.FarOver, speeding(56.0, 50.0))
    }

    @Test
    fun `shows each part only when chosen`() {
        assertEquals(
            listOf(true to true, true to false, false to true, false to false),
            listOf(SpeedDisplay.Both, SpeedDisplay.Limit, SpeedDisplay.Speedometer, SpeedDisplay.None).map { it.showsLimit to it.showsSpeedometer },
        )
    }

    @Test
    fun `converts to the traveller units`() {
        assertEquals(36, displaySpeed(10.0, metric = true))
        assertEquals(22, displaySpeed(10.0, metric = false))
    }
}
