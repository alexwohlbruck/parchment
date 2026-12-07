package app.parchment.lib.library

import app.parchment.lib.place.savedPlaceId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SavedPlaceSeedTest {
    @Test
    fun `opens by OSM first, then coordinates, then any provider`() {
        assertEquals("osm/node/1", savedPlaceId(mapOf("google" to "g", "osm" to "node/1")))
        assertEquals("coords/1/2", savedPlaceId(mapOf("google" to "g", "coords" to "1/2")))
        assertEquals("google/g", savedPlaceId(mapOf("google" to "g")))
        assertNull(savedPlaceId(emptyMap()))
    }

    @Test
    fun `seeds the name, icon and point`() {
        val seed = savedPlaceSeed(mapOf("osm" to "node/1"), "Café", "1 Main St", 35.2, -80.8, "cafe", "maki")!!
        assertEquals("osm/node/1", seed.id)
        assertEquals("Café", seed.name?.value)
        assertEquals(35.2, seed.geometry?.value?.center?.lat)
        assertEquals("cafe", seed.icon?.icon)
        assertEquals("1 Main St", seed.address?.value?.formatted)
    }
}
