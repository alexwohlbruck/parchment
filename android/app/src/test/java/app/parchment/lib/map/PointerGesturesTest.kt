package app.parchment.lib.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PointerGesturesTest {
    @Test fun wheelAlwaysZoomsAndTrackpadFollowsTheSetting() {
        assertEquals(ScrollAction.Zoom, scrollAction(ScrollInput.Wheel, PointerGestures.Natural))
        assertEquals(ScrollAction.Zoom, scrollAction(ScrollInput.Wheel, PointerGestures.Classic))
        assertEquals(ScrollAction.Pan, scrollAction(ScrollInput.Trackpad, PointerGestures.Natural))
        assertEquals(ScrollAction.Zoom, scrollAction(ScrollInput.Trackpad, PointerGestures.Classic))
    }

    @Test fun naturalDragsPanAndASecondaryClickOnlyOpensTheMenu() {
        assertEquals(DragMotion.Pan, dragMotion(PointerDrag(), PointerGestures.Natural))
        assertNull(dragMotion(PointerDrag(secondary = true), PointerGestures.Natural))
        assertNull(dragMotion(PointerDrag(secondary = true, ctrl = true), PointerGestures.Natural))
    }

    @Test fun classicSecondaryAndCtrlDragsTurnAndTiltAsTheWeb() {
        assertEquals(DragMotion.Pan, dragMotion(PointerDrag(), PointerGestures.Classic))
        assertEquals(DragMotion.RotateAndTilt, dragMotion(PointerDrag(secondary = true), PointerGestures.Classic))
        assertEquals(DragMotion.RotateAndTilt, dragMotion(PointerDrag(ctrl = true), PointerGestures.Classic))
    }

    @Test fun modifierDragsKeepWorkingInNatural() {
        assertEquals(DragMotion.Rotate, dragMotion(PointerDrag(ctrl = true), PointerGestures.Natural))
        for (scheme in PointerGestures.entries) assertEquals(DragMotion.Tilt, dragMotion(PointerDrag(shift = true), scheme))
    }

    @Test fun aSecondaryDragTurnsAcrossAndTiltsUpAtTheWebsRates() {
        val turned = dragOrientation(DragMotion.RotateAndTilt, MapOrientation(10.0, 20.0), 50f, -20f)
        assertEquals(MapOrientation(50.0, 30.0), turned)
    }

    @Test fun modifierDragsMoveOneAxis() {
        val from = MapOrientation(10.0, 20.0)
        assertEquals(MapOrientation(30.0, 20.0), dragOrientation(DragMotion.Rotate, from, 40f, 40f))
        assertEquals(MapOrientation(10.0, 40.0), dragOrientation(DragMotion.Tilt, from, 40f, -40f))
        assertEquals(from, dragOrientation(DragMotion.Pan, from, 40f, 40f))
    }

    @Test fun settingDefaultsToNatural() {
        assertEquals(PointerGestures.Natural, PointerGestures.from(null))
        assertEquals(PointerGestures.Natural, PointerGestures.from("unknown"))
        assertEquals(PointerGestures.Classic, PointerGestures.from("classic"))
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
