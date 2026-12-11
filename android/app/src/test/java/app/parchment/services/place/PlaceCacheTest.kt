package app.parchment.services.place

import app.parchment.types.Place
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The web's place-cache.test.ts. */
class PlaceCacheTest {
    private var now = 0L
    private val cache = PlaceCache { now }

    @Test fun `serves a place by request key or id`() {
        cache.set("id=1", Place("osm/node/1"))
        assertEquals("osm/node/1", cache.get("id=1")?.data?.id)
        assertEquals("osm/node/1", cache.get("lat=1&lng=2", "osm/node/1")?.data?.id)
        assertNull(cache.get("lat=1&lng=2"))
    }

    @Test fun `goes stale after 10 minutes`() {
        cache.set("id=1", Place("a"))
        val entry = cache.get("id=1")!!
        assertFalse(cache.isStale(entry))
        now += 10 * 60 * 1000 + 1
        assertTrue(cache.isStale(entry))
    }

    @Test fun `drops the least recently set entry past 50, with its id index`() {
        for (i in 0 until 50) cache.set("k$i", Place("p$i"))
        cache.set("k0", Place("p0"))
        cache.set("k50", Place("p50"))
        assertNull(cache.get("k1"))
        assertNull(cache.get("other", "p1"))
        assertEquals("p0", cache.get("k0")?.data?.id)
        assertEquals("p50", cache.get("k50")?.data?.id)
    }

    @Test fun `key ignores parameter order`() {
        assertEquals("a=1&b=2", buildPlaceCacheKey(mapOf("b" to "2", "a" to "1")))
        assertEquals("id=node/123&source=osm", buildPlaceCacheKey(mapOf("source" to "osm", "id" to "node/123")))
    }
}
