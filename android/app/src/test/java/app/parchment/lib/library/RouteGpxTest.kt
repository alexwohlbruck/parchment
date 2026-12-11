package app.parchment.lib.library

import app.parchment.types.RouteBody
import app.parchment.types.RouteWaypoint
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteGpxTest {
    private val body = RouteBody(
        waypoints = listOf(RouteWaypoint(1.0, 2.0, "Trailhead"), RouteWaypoint(1.1, 2.1)),
        geometry = listOf(listOf(2.0, 1.0), listOf(2.05, 1.02), listOf(2.1, 1.1)),
        elevation = listOf(100.0, 120.0, 110.0),
    )

    @Test
    fun writesTheWaypointsAsARouteBeforeTheTrack() {
        val gpx = routeGpx("Creek & ridge", null, "cycling", body)
        assertTrue(gpx.contains("<rte><name>Creek &amp; ridge</name><rtept lat=\"1\" lon=\"2\"><name>Trailhead</name></rtept><rtept lat=\"1.1\" lon=\"2.1\"></rtept></rte>"))
        assertTrue(gpx.indexOf("<rte>") < gpx.indexOf("<trk>"))
        assertTrue(gpx.contains("<metadata><name>Creek &amp; ridge</name></metadata>"))
    }

    @Test
    fun theTrackKeepsItsElevation() {
        val gpx = routeGpx("R", null, "cycling", body)
        assertTrue(gpx.contains("<trkseg><trkpt lat=\"1\" lon=\"2\"><ele>100</ele></trkpt><trkpt lat=\"1.02\" lon=\"2.05\"><ele>120</ele></trkpt><trkpt lat=\"1.1\" lon=\"2.1\"><ele>110</ele></trkpt></trkseg>"))
    }

    @Test
    fun aSinglePointHasNoTrack() {
        assertFalse(routeGpx("R", null, "walking", body.copy(geometry = listOf(listOf(2.0, 1.0)))).contains("<trk>"))
    }
}
