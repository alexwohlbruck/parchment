package app.parchment.lib.geofile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeoWriteTest {
    @Test
    fun pointsAreWaypointsAndLinesAreTracks() {
        val gpx = toGpx(
            listOf(
                GeoFeature(GeoGeometry.Point(listOf(2.0, 1.0)), mapOf("name" to "Café & <Bar>")),
                GeoFeature(GeoGeometry.LineString(listOf(listOf(2.0, 1.0, 100.0), listOf(2.5, 1.5))), mapOf("title" to "Loop")),
            ),
            name = "Export",
        )
        assertTrue(gpx.startsWith("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<gpx version=\"1.1\" creator=\"Parchment\" xmlns=\"http://www.topografix.com/GPX/1/1\">"))
        assertTrue(gpx.contains("<metadata><name>Export</name></metadata>"))
        assertTrue(gpx.contains("<wpt lat=\"1\" lon=\"2\"><name>Café &amp; &lt;Bar&gt;</name></wpt>"))
        assertTrue(gpx.contains("<trk><name>Loop</name><trkseg><trkpt lat=\"1\" lon=\"2\"><ele>100</ele></trkpt><trkpt lat=\"1.5\" lon=\"2.5\"></trkpt></trkseg></trk>"))
    }

    @Test
    fun polygonsBecomeClosedTracksAndRoutesSitBetween() {
        val ring = listOf(listOf(0.0, 0.0), listOf(1.0, 0.0), listOf(0.0, 0.0))
        val gpx = toGpx(
            listOf(GeoFeature(GeoGeometry.Polygon(listOf(ring))), GeoFeature(GeoGeometry.Point(listOf(5.0, 5.0)))),
            routes = listOf(GpxRoute("R", listOf(GpxRoutePoint(listOf(3.0, 4.0), "A")))),
        )
        assertTrue(gpx.contains("<trk><trkseg><trkpt lat=\"0\" lon=\"0\"></trkpt><trkpt lat=\"0\" lon=\"1\"></trkpt><trkpt lat=\"0\" lon=\"0\"></trkpt></trkseg></trk>"))
        assertTrue(gpx.indexOf("<wpt") < gpx.indexOf("<rte>"))
        assertTrue(gpx.indexOf("<rte>") < gpx.indexOf("<trk>"))
        assertTrue(gpx.contains("<rte><name>R</name><rtept lat=\"4\" lon=\"3\"><name>A</name></rtept></rte>"))
    }

    @Test
    fun filenamesAreSlugs() {
        assertEquals("creek-ridge.gpx", geoFilename("Creek & Ridge!", "gpx"))
        assertEquals("cafe-espana.gpx", geoFilename("Café España", "gpx"))
        assertEquals("parchment.gpx", geoFilename("★", "gpx"))
    }
}
