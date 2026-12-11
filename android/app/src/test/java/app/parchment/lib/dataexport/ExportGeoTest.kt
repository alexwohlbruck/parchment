package app.parchment.lib.dataexport

import app.parchment.lib.geofile.GeoGeometry
import app.parchment.types.RouteBody
import app.parchment.types.RouteStats
import org.junit.Assert.assertEquals
import org.junit.Test

class ExportGeoTest {
    private val body = RouteBody(
        geometry = listOf(listOf(-80.0, 35.0), listOf(-80.05, 35.05), listOf(-80.1, 35.1)),
        elevation = listOf(200.0, 210.0, 205.0),
        stats = RouteStats(1200.0, 300.0),
    )

    @Test
    fun carriesElevationWhenItLinesUp() {
        val track = routeTrack("Loop", null, "cycling", body)
        assertEquals(listOf(listOf(-80.0, 35.0, 200.0), listOf(-80.05, 35.05, 210.0), listOf(-80.1, 35.1, 205.0)), (track.geometry as GeoGeometry.LineString).coordinates)
        assertEquals(mapOf("name" to "Loop", "description" to null, "mode" to "cycling", "distance" to 1200.0, "duration" to 300.0), track.properties)
    }

    @Test
    fun leavesElevationOutWhenItDoesNotMatch() {
        val track = routeTrack(null, null, "walking", body.copy(elevation = listOf(1.0)))
        assertEquals(listOf(-80.0, 35.0), (track.geometry as GeoGeometry.LineString).coordinates.first())
        assertEquals("", track.properties["name"])
    }
}
