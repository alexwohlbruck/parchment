package app.parchment.lib.transit.portolan

import app.parchment.lib.transit.PortolanIndexEntry
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PortolanMountsTest {
    private val midtown = Viewport(-74.0, 40.74, -73.97, 40.76)
    private fun feedAt(feed: String, lng: Double, lat: Double) = PortolanIndexEntry(feed, bounds = listOf(lng - 0.01, lat - 0.01, lng + 0.01, lat + 0.01), maxzoom = 15)
    private val nyc = feedAt("nyc", -73.985, 40.75)
    private val boston = feedAt("boston", -71.06, 42.36)

    @Test
    fun `wants the feeds the viewport touches and keeps the ones it left`() {
        assertEquals(MountPlan(listOf(nyc), emptyList()), planMounts(listOf(nyc, boston), midtown, emptySet()))
        assertEquals(MountPlan(listOf(nyc), emptyList()), planMounts(listOf(nyc, boston), midtown, setOf("nyc", "boston")))
    }

    @Test
    fun `drops the farthest spare past the cap, and any the index no longer lists`() {
        val far = (0 until MAX_KEPT).map { feedAt("far$it", -73.985 + it + 1, 40.75) }
        assertEquals(listOf("far${MAX_KEPT - 1}"), planMounts(listOf(nyc) + far, midtown, far.map { it.feed }.toSet()).drop)
        assertEquals(listOf("gone"), planMounts(listOf(nyc), midtown, setOf("nyc", "gone")).drop)
    }

    @Test
    fun `caps the wanted set, nearest the middle first`() {
        val many = (0 until MAX_MOUNTED + 5).map { i -> PortolanIndexEntry("f$i", bounds = List(2) { listOf(-73.985 + i * 0.0005, 40.75) }.flatten(), maxzoom = 15) }
        assertEquals(many.take(MAX_MOUNTED).map { it.feed }, planMounts(many.reversed(), midtown, emptySet()).want.map { it.feed })
    }

    @Test
    fun `leaves a merged tier's feeds out of the per-feed pyramids`() {
        val tier = MergedTier("_local", listOf("nyc"), 15, null, null)
        assertEquals(listOf(boston), perFeedRegions(listOf(nyc, boston), listOf(tier)))
    }

    @Test
    fun `reads a merged manifest, and nothing from one without feeds`() {
        val json = Json.parseToJsonElement("""{"feeds":["a",""],"maxzoom":18,"bounds":[1,2,3,4],"version":"v9"}""").jsonObject
        assertEquals(MergedTier("_local", listOf("a"), 18, listOf(1.0, 2.0, 3.0, 4.0), "v9"), parseMergedTier("_local", json))
        assertNull(parseMergedTier("_local", Json.parseToJsonElement("""{"feeds":[]}""").jsonObject))
    }

    @Test
    fun `asks for Barrelman's elevation format, after a tier's version`() {
        assertEquals("https://s/proxy/portolan/_local/{z}/{x}/{y}.mvt?v=v9&elevation=7", pyramidTiles("https://s/proxy/portolan", "_local", "v9"))
        assertEquals("https://s/proxy/portolan/f-dr5r%20x/{z}/{x}/{y}.mvt?elevation=7", pyramidTiles("https://s/proxy/portolan", "f-dr5r x"))
    }
}
