package app.parchment.services.watch

import app.parchment.lib.outdoors.MarkedLocation
import app.parchment.types.CollectionScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchMarkedLocationsTest {
    @Test fun `marked locations go only into an end-to-end encrypted collection`() {
        assertEquals(CollectionScheme.USER_E2EE, WatchMarkedLocations.draft("Marked locations").scheme)
    }

    @Test fun `the sealed point carries only where it is`() {
        val point = WatchMarkedLocations.point(MarkedLocation("m1", 35.21, -80.84, 230.0, 1), "Marked location")
        assertEquals(35.21, point.lat, 0.0)
        assertEquals(-80.84, point.lng, 0.0)
        assertNull(point.address)
        assertTrue(point.externalIds.isEmpty())
    }
}
