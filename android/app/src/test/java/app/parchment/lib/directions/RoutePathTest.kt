package app.parchment.lib.directions

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Test

class RoutePathTest {
    @Test
    fun joinsLegGeometryIncludingNestedMultimodalLegs() {
        val trip = Json.parseToJsonElement(
            """{"segments":[
                {"mode":"walking","geometry":[{"lat":1,"lng":2},{"lat":3,"lng":4}]},
                {"mode":"multimodal","details":{"multimodalSegments":[{"mode":"biking","geometry":[{"lat":5,"lng":6}]}]}}
            ],"tripStats":{"totalDistance":1200,"totalDuration":600}}""",
        ).jsonObject
        assertEquals(SnappedPath(listOf(listOf(2.0, 1.0), listOf(4.0, 3.0), listOf(6.0, 5.0)), 1200.0, 600.0), snappedPath(trip))
    }

    @Test
    fun cyclingIsAskedForAsBiking() {
        assertEquals("biking", backendMode("cycling"))
        assertEquals("driving", backendMode("driving"))
    }
}
