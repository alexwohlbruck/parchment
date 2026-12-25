package app.parchment.lib.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PowerSaverTest {
    private val auto = PowerSaverAuto(enabled = true)

    @Test
    fun `auto stays off while disabled`() {
        assertEquals(PowerSaver.Off, autoPowerSaver(PowerSaverAuto(), BatteryState(0.05, charging = false)))
    }

    @Test
    fun `auto stays off without a battery reading`() {
        assertEquals(PowerSaver.Off, autoPowerSaver(auto, null))
    }

    @Test
    fun `auto stays off while charging`() {
        assertEquals(PowerSaver.Off, autoPowerSaver(auto, BatteryState(0.05, charging = true)))
    }

    @Test
    fun `auto steps up as the battery runs down`() {
        assertEquals(PowerSaver.Off, autoPowerSaver(auto, BatteryState(0.5, charging = false)))
        assertEquals(PowerSaver.Normal, autoPowerSaver(auto, BatteryState(0.2, charging = false)))
        assertEquals(PowerSaver.Extreme, autoPowerSaver(auto, BatteryState(0.1, charging = false)))
    }

    @Test
    fun `keeps the stronger of a choice and the battery`() {
        assertEquals(PowerSaver.Normal, strongerSaver(PowerSaver.Normal, PowerSaver.Off))
        assertEquals(PowerSaver.Extreme, strongerSaver(PowerSaver.Off, PowerSaver.Extreme))
        assertEquals(PowerSaver.Extreme, strongerSaver(PowerSaver.Extreme, PowerSaver.Normal))
    }

    @Test
    fun `system saver lifts off to normal but never lowers a choice`() {
        assertEquals(PowerSaver.Normal, effectiveSaver(PowerSaver.Off, PowerSaver.Off, systemSaving = true))
        assertEquals(PowerSaver.Extreme, effectiveSaver(PowerSaver.Extreme, PowerSaver.Off, systemSaving = true))
        assertEquals(PowerSaver.Off, effectiveSaver(PowerSaver.Off, PowerSaver.Off, systemSaving = false))
    }

    @Test
    fun `only counts a step up`() {
        assertTrue(isStronger(PowerSaver.Normal, PowerSaver.Off))
        assertFalse(isStronger(PowerSaver.Normal, PowerSaver.Normal))
        assertFalse(isStronger(PowerSaver.Normal, PowerSaver.Extreme))
    }

    @Test
    fun `keeps the base poll rate when off and slows it while saving`() {
        assertEquals(5000L, pollInterval(5000, PowerSaver.Off))
        assertTrue(pollInterval(5000, PowerSaver.Normal) > 5000)
        assertTrue(pollInterval(5000, PowerSaver.Extreme) > pollInterval(5000, PowerSaver.Normal))
    }

    @Test
    fun `extreme draws at 30 fps, one pixel per point and no anti-aliasing`() {
        val budget = mapRenderBudget(PowerSaver.Extreme)
        assertEquals(30, budget.maxFps)
        assertEquals(1f, budget.maxPixelRatio)
        assertFalse(budget.antialias)
        assertEquals(0, mapRenderBudget(PowerSaver.Off).maxFps)
    }
}
