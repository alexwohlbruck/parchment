package app.parchment.lib.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MapCameraTest {
    @Test
    fun `reads a camera with or without bearing and pitch`() {
        assertEquals(MapCamera(35.2271, -80.8431, 15.0), MapCamera.parse("35.2271,-80.8431,15"))
        assertEquals(MapCamera(40.758, -73.9855, 12.0, 30.0, 45.0), MapCamera.parse("40.758, -73.9855, 12, 30, 45"))
    }

    @Test
    fun `rejects a malformed camera`() {
        assertNull(MapCamera.parse("35.2,-80.8"))
        assertNull(MapCamera.parse("35.2,-80.8,15,0,0,0"))
        assertNull(MapCamera.parse("north,-80.8,15"))
        assertNull(MapCamera.parse("135,-80.8,15"))
    }
}
