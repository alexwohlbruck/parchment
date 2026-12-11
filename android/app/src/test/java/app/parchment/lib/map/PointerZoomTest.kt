package app.parchment.lib.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PointerZoomTest {
    @Test fun wheelAlwaysZoomsAndTrackpadFollowsTheSetting() {
        assertEquals(ScrollAction.Zoom, scrollAction(ScrollInput.Wheel, TrackpadScroll.Pan))
        assertEquals(ScrollAction.Zoom, scrollAction(ScrollInput.Wheel, TrackpadScroll.Zoom))
        assertEquals(ScrollAction.Pan, scrollAction(ScrollInput.Trackpad, TrackpadScroll.Pan))
        assertEquals(ScrollAction.Zoom, scrollAction(ScrollInput.Trackpad, TrackpadScroll.Zoom))
    }

    @Test fun settingDefaultsToPan() {
        assertEquals(TrackpadScroll.Pan, TrackpadScroll.from(null))
        assertEquals(TrackpadScroll.Pan, TrackpadScroll.from("unknown"))
        assertEquals(TrackpadScroll.Zoom, TrackpadScroll.from("zoom"))
    }

    @Test fun oneWheelNotchZoomsAboutAnEighthOfALevel() {
        val notch = wheelZoomLevels(1f)
        assertTrue("$notch", notch in 0.1..0.16)
        assertEquals(-notch, wheelZoomLevels(-1f), 1e-9)
        assertEquals(0.0, wheelZoomLevels(0f), 0.0)
    }

    @Test fun highResolutionWheelStepsAddUpToANotch() {
        val steps = (1..8).sumOf { wheelZoomLevels(0.125f) }
        assertEquals(wheelZoomLevels(1f), steps, 0.02)
    }

    @Test fun aFastSpinNeverZoomsAFullLevelPerEvent() {
        assertTrue(wheelZoomLevels(5f) < 1.0)
        assertTrue(wheelZoomLevels(1000f) <= 1.0)
        assertTrue(wheelZoomLevels(3f) > wheelZoomLevels(1f))
        assertEquals(0.0, wheelZoomLevels(Float.NaN), 0.0)
    }

    @Test fun trackpadZoomFollowsTheFingers() {
        assertTrue(trackpadZoomLevels(10f) > 0)
        assertTrue(trackpadZoomLevels(-10f) < 0)
        val swipe = (1..10).sumOf { trackpadZoomLevels(10f) }
        assertTrue("$swipe", swipe in 0.5..1.0)
    }
}
