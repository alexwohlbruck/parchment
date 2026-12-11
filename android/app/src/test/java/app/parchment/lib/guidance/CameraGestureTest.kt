package app.parchment.lib.guidance

import org.junit.Assert.assertEquals
import org.junit.Test

class CameraGestureTest {
    @Test
    fun `a gesture while following drops into free browsing`() {
        assertEquals(CameraState.Free, stateAfterGesture(CameraState.Following))
        assertEquals(CameraState.Free, stateAfterGesture(CameraState.Free))
        assertEquals(CameraState.Overview, stateAfterGesture(CameraState.Overview))
    }
}
