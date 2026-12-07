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
}
