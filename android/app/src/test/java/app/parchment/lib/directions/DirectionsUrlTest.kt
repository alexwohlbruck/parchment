package app.parchment.lib.directions

import app.parchment.router.DirectionsQuery
import app.parchment.types.Coordinates
import app.parchment.types.Waypoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The web's directions-url.test.ts, shared-link and waypoint-label cases. */
class DirectionsUrlTest {
    @Test
    fun `round-trips waypoints, mode, sort and departure`() {
        val q = serializeDirectionsQuery(
            DirectionsUrlState(
                listOf(
                    DirectionsUrlWaypoint(35.2171225582967, -80.82020567948554, "Current Location"),
                    DirectionsUrlWaypoint(35.225773265, -80.85278523, "Bank of America Stadium"),
                ),
                mode = "multi",
                sort = "cheapest",
                depart = "2026-06-12T18:00:00Z",
            ),
        )
        assertEquals(listOf("35.217123,-80.820206,Current Location", "35.225773,-80.852785,Bank of America Stadium"), q.wp)
        val parsed = parseDirectionsQuery(q)!!
        assertEquals(2, parsed.waypoints.size)
        assertEquals(35.217123, parsed.waypoints[0].lat, 1e-6)
        assertEquals("Current Location", parsed.waypoints[0].label)
        assertEquals("Bank of America Stadium", parsed.waypoints[1].label)
        assertEquals("multi", parsed.mode)
        assertEquals("cheapest", parsed.sort)
        assertEquals("2026-06-12T18:00:00Z", parsed.depart)
    }

    @Test
    fun `keeps commas inside labels`() {
        assertEquals("123 Main St, Brooklyn, NY", parseDirectionsQuery(DirectionsQuery(listOf("40.7,-73.9,123 Main St, Brooklyn, NY")))!!.waypoints[0].label)
    }

    @Test
    fun `handles a single wp and missing labels`() {
        assertEquals(listOf(DirectionsUrlWaypoint(40.7, -73.9)), parseDirectionsQuery(DirectionsQuery(listOf("40.7,-73.9")))!!.waypoints)
    }

    @Test
    fun `rejects malformed and out-of-range coordinates`() {
        assertNull(parseDirectionsQuery(DirectionsQuery(listOf("abc,def"))))
        assertNull(parseDirectionsQuery(DirectionsQuery(listOf("95,-200"))))
        assertNull(parseDirectionsQuery(DirectionsQuery()))
    }

    @Test
    fun `carries place ids alongside the waypoints they belong to`() {
        val q = serializeDirectionsQuery(
            DirectionsUrlState(
                listOf(
                    DirectionsUrlWaypoint(40.6702, -73.955, "Current Location"),
                    DirectionsUrlWaypoint(40.684397, -73.97644, "Target", "osm/node/6308438190"),
                ),
            ),
        )
        assertEquals(listOf("", "osm/node/6308438190"), q.wpid)
        val parsed = parseDirectionsQuery(q)!!
        assertNull(parsed.waypoints[0].id)
        assertEquals("osm/node/6308438190", parsed.waypoints[1].id)
    }

    @Test
    fun `omits the id list when no waypoint has one`() {
        val q = serializeDirectionsQuery(DirectionsUrlState(listOf(DirectionsUrlWaypoint(40.6702, -73.955), DirectionsUrlWaypoint(40.684397, -73.97644))))
        assertEquals(emptyList<String>(), q.wpid)
    }

    @Test
    fun `keeps ids aligned when a waypoint is unparseable`() {
        val parsed = parseDirectionsQuery(DirectionsQuery(listOf("not-a-coord", "40.684397,-73.976440,Target"), listOf("osm/node/1", "osm/node/2")))!!
        assertEquals(1, parsed.waypoints.size)
        assertEquals("osm/node/2", parsed.waypoints[0].id)
    }

    @Test
    fun `shares only ids that name a source`() {
        assertEquals("osm/node/6308438190", shareableWaypointId("osm/node/6308438190"))
        assertNull(shareableWaypointId(null))
        assertNull(shareableWaypointId("current-location"))
        assertNull(shareableWaypointId("shared-wp-0"))
        assertNull(shareableWaypointId("vAzo3WtqLXuZu7Oe4FW6ok6a"))
    }

    @Test
    fun `a link's stops are stubs named by their label, with the link's id or a local one`() {
        val stops = sharedLinkWaypoints(listOf(DirectionsUrlWaypoint(1.0, 2.0, "Cafe", "osm/node/1"), DirectionsUrlWaypoint(3.0, 4.0, "Home"), DirectionsUrlWaypoint(5.0, 6.0)))
        assertEquals(listOf("osm/node/1", "shared-wp-1", null), stops.map { it.place?.id })
        assertEquals("Cafe", stops[0].place?.name?.value)
        assertEquals("shared_location", stops[1].place?.placeType?.value)
    }

    @Test
    fun `a stop's field shows its name, else its coordinates, and nothing for the current location`() {
        val point = Coordinates(40.7, -74.123456789)
        assertEquals("Cafe", waypointLabel(sharedLinkWaypoints(listOf(DirectionsUrlWaypoint(40.7, -74.1, "Cafe"))).single()))
        assertEquals("40.70000, -74.12346", waypointLabel(Waypoint(point)))
        assertEquals("", waypointLabel(Waypoint()))
        assertEquals("", waypointLabel(currentLocationWaypoint(1.0, 2.0)))
        assertTrue(isCoordinateLabel(waypointLabel(Waypoint(Coordinates(40.7, -74.1)))))
        assertTrue(!isCoordinateLabel("12 Main St"))
    }
}
