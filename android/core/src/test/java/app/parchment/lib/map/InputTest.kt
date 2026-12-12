package app.parchment.lib.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RotaryZoomTest {
    @Test fun `a crown zooms in proportion to its pixels`() {
        assertEquals(0.25, RotaryZoom.delta(100f, 400f, lowRes = false), 1e-9)
        assertEquals(-1.5, RotaryZoom.delta(-600f, 400f, lowRes = false), 1e-9)
    }

    @Test fun `a bezel detent is half a level either way`() {
        assertEquals(0.5, RotaryZoom.delta(37f, 400f, lowRes = true), 0.0)
        assertEquals(-0.5, RotaryZoom.delta(-240f, 400f, lowRes = true), 0.0)
        assertEquals(0.0, RotaryZoom.delta(0f, 400f, lowRes = true), 0.0)
    }

    @Test fun `whole levels crossed and range ends`() {
        assertEquals(0, RotaryZoom.levelsCrossed(12.2, 12.9))
        assertEquals(1, RotaryZoom.levelsCrossed(12.9, 13.1))
        assertEquals(2, RotaryZoom.levelsCrossed(14.1, 12.9))
        assertTrue(RotaryZoom.hitEnd(17.8, 18.0))
        assertFalse(RotaryZoom.hitEnd(18.0, 18.0))
        assertTrue(RotaryZoom.hitEnd(2.3, 2.0))
    }
}

class InertiaTest {
    @Test fun `coasting slows and stops where the rest offset says`() {
        val v0 = 2_000.0
        val end = Inertia.durationMs(v0)
        assertTrue(end in 2_000.0..2_400.0)
        assertEquals(Inertia.STOP_PX_PER_S, Inertia.velocityAt(v0, end), 1e-6)
        assertEquals(Inertia.restOffset(v0), Inertia.offsetAt(v0, 1e7), 1e-6)
        assertTrue(Inertia.offsetAt(v0, end) > 0.98 * Inertia.restOffset(v0))
        assertEquals(0.0, Inertia.offsetAt(v0, 0.0), 0.0)
    }

    @Test fun `offset is monotonic and symmetric`() {
        var last = 0.0
        for (ms in 0..3000 step 100) {
            val now = Inertia.offsetAt(1_500.0, ms.toDouble())
            assertTrue(now >= last)
            assertEquals(-now, Inertia.offsetAt(-1_500.0, ms.toDouble()), 1e-9)
            last = now
        }
    }

    @Test fun `a slow release does not coast`() {
        assertEquals(0.0, Inertia.durationMs(10.0), 0.0)
    }
}

class RasterManifestTest {
    private val manifest = RasterManifest(
        version = "a1b2", variants = listOf("watch-light", "watch-dark"),
        template = "/tiles/raster/{version}/{variant}/{scale}/{z}/{x}/{y}.webp",
    )

    @Test fun `template fills every part`() {
        assertEquals("/tiles/raster/a1b2/watch-dark/2/15/9650/12318.webp", manifest.path("watch-dark", 2, TileId(15, 9650, 12318)))
    }

    @Test fun `variant and scale follow the watch`() {
        assertEquals("watch-dark", manifest.variant(dark = true))
        assertEquals("watch-light", manifest.copy(variants = listOf("watch-light")).variant(dark = true))
        assertEquals(2, manifest.scaleFor(2.0f))
        assertEquals(1, manifest.scaleFor(1.0f))
    }

    @Test fun `credits fall back to the attribution from an older server`() {
        val osm = "© OpenStreetMap contributors"
        assertEquals(listOf(osm, "© MapTiler"), manifest.copy(attribution = osm, credits = listOf(osm, "© MapTiler")).creditLines)
        assertEquals(listOf(osm), manifest.copy(attribution = osm).creditLines)
        assertEquals(emptyList<String>(), manifest.creditLines)
    }
}

class SizedLruTest {
    @Test fun `evicts the least recently used past its size`() {
        val dropped = mutableListOf<String>()
        val lru = SizedLru<String>(100) { dropped += it }
        lru.put("a", 40); lru.put("b", 40)
        lru.touch("a")
        lru.put("c", 40)
        assertEquals(listOf("b"), dropped)
        assertEquals(80, lru.size)
        lru.put("a", 10)
        assertEquals(50, lru.size)
    }
}
