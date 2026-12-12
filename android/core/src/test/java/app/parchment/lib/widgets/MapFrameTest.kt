package app.parchment.lib.widgets

import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MapFrameTest {
    private val center = Coordinates(40.7527, -73.9772)

    @Test
    fun `the centre is the middle, east is right and north is up`() {
        val frame = MapFrame(center.lat, center.lng, 14.0, 372.0, 196.0)
        assertEquals(0.5 to 0.5, frame.position(center))
        val (ex, ey) = frame.position(Coordinates(center.lat, center.lng + 0.005))
        assertTrue(ex > 0.5)
        assertEquals(0.5, ey, 1e-9)
        assertTrue(frame.position(Coordinates(center.lat + 0.005, center.lng)).second < 0.5)
    }

    @Test
    fun `a quarter turn of longitude is a quarter of the world`() {
        val frame = MapFrame(0.0, 0.0, 0.0, 512.0, 512.0)
        assertEquals(0.75, frame.position(Coordinates(0.0, 90.0)).first, 1e-9)
        assertFalse(frame.contains(Coordinates(0.0, 179.0)))
    }

    @Test
    fun `drawn again once moved or old`() {
        val now = 1_796_860_800_000L
        val snapshot = MapSnapshotInfo("m.jpg", MapFrame(center.lat, center.lng, 14.0, 180.0, 196.0), now)
        assertFalse(needsRedraw(snapshot, center, now + 60_000))
        assertTrue(needsRedraw(snapshot, Coordinates(center.lat + 0.005, center.lng), now))
        assertTrue(needsRedraw(snapshot, center, now + 7 * 3_600_000L))
        assertTrue(needsRedraw(null, center, now))
    }
}
