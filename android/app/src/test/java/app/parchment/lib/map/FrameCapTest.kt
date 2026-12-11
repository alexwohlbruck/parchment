package app.parchment.lib.map

import org.junit.Assert.assertEquals
import org.junit.Test

class FrameCapTest {
    @Test fun capableCoolDevicesUnlockDisplayRateWithoutHeavy3dTerrain() {
        assertEquals(DISPLAY_RATE, mapFrameCap(moving = true, gesture = true, guiding = false, powerSave = false, heavy3d = false))
        assertEquals(DISPLAY_RATE, mapFrameCap(moving = true, gesture = false, guiding = false, powerSave = false, heavy3d = false))
        assertEquals(DISPLAY_RATE, mapFrameCap(moving = true, gesture = true, guiding = true, powerSave = false, heavy3d = false))
    }

    @Test fun heavy3dWarmThermalsLowEndAndGuidanceCapAt60() {
        assertEquals(60, mapFrameCap(moving = true, gesture = true, guiding = false, powerSave = false, heavy3d = true))
        assertEquals(60, mapFrameCap(moving = true, gesture = true, guiding = false, powerSave = false, thermal = ThermalTier.Warm, heavy3d = false))
        assertEquals(60, mapFrameCap(moving = true, gesture = true, guiding = false, powerSave = false, lowEnd = true, heavy3d = false))
        assertEquals(60, mapFrameCap(moving = true, gesture = false, guiding = true, powerSave = false, heavy3d = false))
        assertEquals(60, mapFrameCap(moving = false, gesture = false, guiding = false, powerSave = false, heavy3d = false))
    }

    @Test fun batterySaverAndHotThermalsCapAt30AndGesturesAt60() {
        assertEquals(30, mapFrameCap(moving = true, gesture = false, guiding = true, powerSave = true))
        assertEquals(60, mapFrameCap(moving = true, gesture = true, guiding = false, powerSave = true))
        assertEquals(30, mapFrameCap(moving = true, gesture = false, guiding = false, powerSave = false, thermal = ThermalTier.Hot))
        assertEquals(60, mapFrameCap(moving = true, gesture = true, guiding = false, powerSave = false, thermal = ThermalTier.Hot))
    }

    @Test fun phoneMapHolds30WithCarConnectedUnlessTouched() {
        assertEquals(30, mapFrameCap(moving = true, gesture = false, guiding = true, powerSave = false, carConnected = true))
        assertEquals(30, mapFrameCap(moving = false, gesture = false, guiding = false, powerSave = false, carConnected = true))
        assertEquals(DISPLAY_RATE, mapFrameCap(moving = true, gesture = true, guiding = false, powerSave = false, carConnected = true))
    }

    @Test fun carMapNeverTakesTheDisplayRate() {
        assertEquals(60, carFrameCap(gesture = true, guiding = false, powerSave = false))
        assertEquals(60, carFrameCap(gesture = false, guiding = true, powerSave = false))
        assertEquals(60, carFrameCap(gesture = false, guiding = false, powerSave = false))
    }

    @Test fun carMapFollowingDropsTo30WhenWarmButPanningKeeps60() {
        assertEquals(30, carFrameCap(gesture = false, guiding = true, powerSave = false, thermal = ThermalTier.Warm))
        assertEquals(60, carFrameCap(gesture = true, guiding = true, powerSave = false, thermal = ThermalTier.Warm))
        assertEquals(60, carFrameCap(gesture = true, guiding = false, powerSave = false, thermal = ThermalTier.Warm))
        assertEquals(30, carFrameCap(gesture = true, guiding = false, powerSave = false, thermal = ThermalTier.Warm, heavy3d = true))
    }

    @Test fun carMapHolds30WhenHotOrUnderBatterySaver() {
        assertEquals(30, carFrameCap(gesture = true, guiding = false, powerSave = false, thermal = ThermalTier.Hot))
        assertEquals(30, carFrameCap(gesture = false, guiding = true, powerSave = true))
    }

    @Test fun carMapIsBalancedAtMostAndThePhoneDropsOneTier() {
        assertEquals(RenderQuality.Balanced, carRenderQuality(powerSave = false))
        assertEquals(RenderQuality.Balanced, carRenderQuality(powerSave = false, thermal = ThermalTier.Warm))
        assertEquals(RenderQuality.Battery, carRenderQuality(powerSave = false, thermal = ThermalTier.Hot))
        assertEquals(RenderQuality.Battery, carRenderQuality(powerSave = true))
        assertEquals(RenderQuality.Balanced, RenderQuality.High.lowered())
        assertEquals(RenderQuality.Battery, RenderQuality.Balanced.lowered())
        assertEquals(RenderQuality.Battery, RenderQuality.Battery.lowered())
    }

    @Test fun qualityAndPlacementStepDownWithPowerSaveLowEndAndThermals() {
        assertEquals(RenderQuality.Battery, mapRenderQuality(powerSave = true, lowEnd = true))
        assertEquals(RenderQuality.Balanced, mapRenderQuality(powerSave = false, lowEnd = true))
        assertEquals(RenderQuality.High, mapRenderQuality(powerSave = false, lowEnd = false))
        assertEquals(RenderQuality.Balanced, mapRenderQuality(powerSave = false, lowEnd = false, thermal = ThermalTier.Warm))
        assertEquals(RenderQuality.Battery, mapRenderQuality(powerSave = false, lowEnd = false, thermal = ThermalTier.Hot))

        assertEquals(150L, mapPlacementIntervalMs(RenderQuality.High, ThermalTier.Nominal))
        assertEquals(200L, mapPlacementIntervalMs(RenderQuality.Balanced, ThermalTier.Warm))
        assertEquals(250L, mapPlacementIntervalMs(RenderQuality.Battery, ThermalTier.Hot))
        assertEquals(250L, mapPlacementIntervalMs(RenderQuality.Battery, ThermalTier.Nominal))
    }

    @Test fun thermalHeadroomStepsWithHysteresis() {
        assertEquals(ThermalTier.Nominal, thermalTierOf(status = 0, headroom = 0.55f))
        assertEquals(ThermalTier.Warm, thermalTierOf(status = 0, headroom = 0.72f))
        assertEquals(ThermalTier.Warm, thermalTierOf(status = 0, headroom = 0.65f, current = ThermalTier.Warm))
        assertEquals(ThermalTier.Nominal, thermalTierOf(status = 0, headroom = 0.55f, current = ThermalTier.Warm))
        assertEquals(ThermalTier.Warm, thermalTierOf(status = 1, headroom = 0.95f, current = ThermalTier.Warm))
        assertEquals(ThermalTier.Hot, thermalTierOf(status = 1, headroom = 1.02f, current = ThermalTier.Warm))
        assertEquals(ThermalTier.Hot, thermalTierOf(status = 1, headroom = 0.92f, current = ThermalTier.Hot))
        assertEquals(ThermalTier.Warm, thermalTierOf(status = 1, headroom = 0.85f, current = ThermalTier.Hot))
    }

    @Test fun onlySevereThermalStatusIsHot() {
        assertEquals(ThermalTier.Warm, thermalTierOf(status = 1))
        assertEquals(ThermalTier.Warm, thermalTierOf(status = 2))
        assertEquals(ThermalTier.Hot, thermalTierOf(status = 3))
        assertEquals(ThermalTier.Hot, thermalTierOf(status = 4))
        assertEquals(RenderQuality.Balanced, mapRenderQuality(powerSave = false, lowEnd = false, thermal = thermalTierOf(status = 2)))
    }

    @Test fun lowEndIsLowRamUnderAbout6GbOrAnOldPerformanceClass() {
        val sixGb = 6_012_000_000L
        assertEquals(false, isLowEndDevice(lowRam = false, totalMemoryBytes = sixGb, performanceClass = 0))
        assertEquals(true, isLowEndDevice(lowRam = false, totalMemoryBytes = 3_900_000_000L, performanceClass = 0))
        assertEquals(true, isLowEndDevice(lowRam = true, totalMemoryBytes = sixGb, performanceClass = 0))
        assertEquals(true, isLowEndDevice(lowRam = false, totalMemoryBytes = sixGb, performanceClass = 30))
        assertEquals(false, isLowEndDevice(lowRam = false, totalMemoryBytes = sixGb, performanceClass = 33))
    }
}
