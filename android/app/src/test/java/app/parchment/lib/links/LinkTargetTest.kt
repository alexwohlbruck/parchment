package app.parchment.lib.links

import app.parchment.router.DirectionsQuery
import app.parchment.router.PlaceQuery
import app.parchment.router.Route
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkTargetTest {
    private val production = "https://api.parchment.app"

    @Test
    fun `geo points open their place, with the label when there is one`() {
        assertEquals(LinkTarget.Open(Route.PlaceCoords(35.22, -80.84)), geoTarget("geo:35.22,-80.84"))
        assertEquals(LinkTarget.Open(Route.PlaceCoords(35.22, -80.84)), geoTarget("geo:35.22,-80.84?z=17"))
        assertEquals(LinkTarget.Open(Route.PlaceLocation("Test", 35.22, -80.84)), geoTarget("geo:0,0?q=35.22,-80.84(Test)"))
        assertEquals(LinkTarget.Open(Route.PlaceLocation("Test", 35.22, -80.84)), geoTarget("geo:35.22,-80.84?q=35.22,-80.84(Test)"))
        assertEquals(LinkTarget.Open(Route.PlaceLocation("Café Bleu", 1.5, 2.5)), geoTarget("geo:0,0?q=1.5,2.5(Caf%C3%A9%20Bleu)"))
    }

    @Test
    fun `geo text opens search`() {
        assertEquals(LinkTarget.Open(Route.SearchResults(query = "1600 Amphitheatre")), geoTarget("geo:0,0?q=1600 Amphitheatre"))
        assertEquals(LinkTarget.Open(Route.SearchResults(query = "1600 Amphitheatre Pkwy")), geoTarget("geo:0,0?q=1600+Amphitheatre+Pkwy"))
    }

    @Test
    fun `geo with nothing to show is refused`() {
        assertNull(geoTarget("geo:0,0"))
        assertNull(geoTarget("geo:95,10"))
        assertNull(geoTarget("geo:0,0?q="))
        assertNull(geoTarget("https://example.com"))
    }

    @Test
    fun `resolved map links open their place, search their text, or give directions`() {
        assertEquals(LinkTarget.Open(Route.PlaceLocation("Park", 35.1, -80.1)), mapLinkTarget(MapLink("place", 35.1, -80.1, "Park")))
        assertEquals(LinkTarget.Open(Route.PlaceCoords(35.1, -80.1)), mapLinkTarget(MapLink("place", 35.1, -80.1)))
        assertEquals(LinkTarget.DirectionsTo(35.1, -80.1, null), mapLinkTarget(MapLink("directions", 35.1, -80.1)))
        assertEquals(LinkTarget.Open(Route.SearchResults(query = "Airport")), mapLinkTarget(MapLink("directions", query = "Airport")))
        assertNull(mapLinkTarget(MapLink("place")))
    }

    @Test
    fun `map links are recognised by host and path`() {
        assertTrue(isMapLink("https://maps.app.goo.gl/abc"))
        assertTrue(isMapLink("https://www.google.com/maps/place/X"))
        assertTrue(isMapLink("https://maps.apple.com/?ll=1,2"))
        assertTrue(isMapLink("https://goo.gl/maps/abc"))
        assertFalse(isMapLink("https://www.google.com/search?q=x"))
        assertFalse(isMapLink("https://goo.gl/abc"))
        assertFalse(isMapLink("https://map.parchment.app/place/node/1"))
    }

    @Test
    fun `parchment links route every web path with its query and section`() {
        assertEquals(Route.Place("node", "123"), appLinkRoute("https://map.parchment.app/place/node/123", production))
        assertEquals(Route.Place("way", "9", PlaceQuery(tab = "reviews")), appLinkRoute("https://map.parchment.app/place/way/9?tab=reviews", production))
        assertEquals(
            Route.Directions(DirectionsQuery(wp = listOf("35.1,-80.1", "35.2,-80.2"), mode = "transit")),
            appLinkRoute("https://map.parchment.app/directions?wp=35.1,-80.1&wp=35.2,-80.2&mode=transit", production),
        )
        assertEquals(Route.Account("identity"), appLinkRoute("https://map.parchment.app/settings/account#identity", production))
        assertEquals(Route.Map, appLinkRoute("https://map.parchment.app/", production))
        assertEquals(Route.CollectionPublic("tok"), appLinkRoute("https://map.parchment.app/shared/tok", production))
    }

    @Test
    fun `other sites, unknown paths and the developer page stay in the browser`() {
        assertNull(appLinkRoute("https://example.com/place/node/1", production))
        assertNull(appLinkRoute("https://map.parchment.app/not-a-page", production))
        assertNull(appLinkRoute("https://map.parchment.app/settings/developer", production))
        assertNull(appLinkRoute("http://10.0.2.2:5173/place/node/1", production))
        assertEquals(Route.Place("node", "1"), appLinkRoute("http://10.0.2.2:5173/place/node/1", "http://10.0.2.2:5000"))
    }

    @Test
    fun `the first link in shared text`() {
        assertEquals("https://maps.app.goo.gl/Xyz", firstLink("Romare Bearden Park\nhttps://maps.app.goo.gl/Xyz"))
        assertEquals("geo:1,2", firstLink("geo:1,2"))
        assertNull(firstLink("no link here"))
    }
}
