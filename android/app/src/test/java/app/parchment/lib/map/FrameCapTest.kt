package app.parchment.lib.map

import org.junit.Assert.assertEquals
import org.junit.Test

class FrameCapTest {
    @Test fun gesturesAndFlightsDrawAtTheDisplayRate() {
        assertEquals(DISPLAY_RATE, mapFrameCap(moving = true, gesture = true, guiding = false, powerSave = false))
        assertEquals(DISPLAY_RATE, mapFrameCap(moving = true, gesture = false, guiding = false, powerSave = false))
    }

    @Test fun aGestureDuringGuidanceStillGetsTheDisplayRate() {
        assertEquals(DISPLAY_RATE, mapFrameCap(moving = true, gesture = true, guiding = true, powerSave = false))
    }

    @Test fun guidanceFollowingAndStillCameraAnimationsCapAt60() {
        assertEquals(60, mapFrameCap(moving = true, gesture = false, guiding = true, powerSave = false))
        assertEquals(60, mapFrameCap(moving = false, gesture = false, guiding = false, powerSave = false))
    }

    @Test fun batterySaverCapsAt30AndGesturesAt60() {
        assertEquals(30, mapFrameCap(moving = true, gesture = false, guiding = true, powerSave = true))
        assertEquals(60, mapFrameCap(moving = true, gesture = true, guiding = false, powerSave = true))
    }

    @Test fun batterySaverDrawsForBatteryAndLowEndDevicesBalanced() {
        assertEquals(RenderQuality.Battery, mapRenderQuality(powerSave = true, lowEnd = true))
        assertEquals(RenderQuality.Balanced, mapRenderQuality(powerSave = false, lowEnd = true))
        assertEquals(RenderQuality.High, mapRenderQuality(powerSave = false, lowEnd = false))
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
