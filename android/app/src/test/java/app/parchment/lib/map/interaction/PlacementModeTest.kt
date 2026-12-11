package app.parchment.lib.map.interaction

import org.junit.Assert.assertEquals
import org.junit.Test

class PlacementModeTest {
    @Test fun `the crosshair sits in the middle of the map left visible`() {
        assertEquals(200f to 230f, crosshairPoint(400f, 60f, 400f))
        assertEquals(540f to 1200f, crosshairPoint(1080f, 150f, 2250f))
    }
}
