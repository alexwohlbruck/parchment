package app.parchment.lib.recents

import app.parchment.lib.place.getPlaceRoute
import app.parchment.router.Route
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TransitRouteRecentTest {
    private fun route(
        routeId: String = "Q",
        routeShortName: String? = "Q",
        routeLongName: String? = "Broadway Express",
        routeTypeKey: String = "subway",
    ) = transitRouteToRecentPlace(
        feedId = "f-nyc",
        routeId = routeId,
        routeShortName = routeShortName,
        routeLongName = routeLongName,
        routeColor = "FCCC0A",
        routeTextColor = "000000",
        agencyName = "MTA New York City Transit",
        routeTypeKey = routeTypeKey,
    )

    @Test fun `shares the search hit id and routes back to the line`() {
        val entry = route(routeId = "MTA:Q")
        assertEquals("transit-route/f-nyc:MTA:Q", entry.id)
        assertEquals(Route.TransitRoute("f-nyc", "MTA:Q"), getPlaceRoute(entry.id))
    }

    @Test fun `wears the line bullet, titled by its long name`() {
        val entry = route()
        assertEquals("Broadway Express", entry.title)
        assertEquals("MTA New York City Transit", entry.subtitle)
        assertEquals(RouteBulletStyle("Q", "FCCC0A", "000000"), entry.bullet)
    }

    @Test fun `without a short name, falls back to a mode icon and no bullet`() {
        val entry = route(routeShortName = null, routeLongName = "Staten Island Ferry", routeTypeKey = "ferry")
        assertNull(entry.bullet)
        assertEquals("Ship", entry.icon)
        assertEquals("Staten Island Ferry", entry.title)
    }
}
