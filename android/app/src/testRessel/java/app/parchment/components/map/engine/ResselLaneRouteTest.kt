package app.parchment.components.map.engine

import app.parchment.lib.guidance.NavSegmentInput
import app.parchment.lib.guidance.PuckState
import app.parchment.lib.guidance.buildNavRoute
import app.parchment.lib.guidance.navSegmentInput
import app.parchment.lib.guidance.shownAt
import app.parchment.lib.guidance.onDivider
import app.parchment.lib.guidance.spliceReroute
import app.parchment.types.Coordinates
import app.parchment.types.TimelineSegment
import java.time.Instant
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class ResselLaneRouteTest {
    private val start = Coordinates(35.0, -80.0)
    private val end = Coordinates(35.001, -80.0)
    private fun segment(divider: String) = TimelineSegment(
        id = "a", legIndex = 0, mode = "driving", vehicleType = "car",
        startTime = Instant.EPOCH, endTime = Instant.EPOCH, duration = 10.0, distance = 111.0,
        geometry = listOf(start, end),
        raw = Json.parseToJsonElement("""
            {"laneGeometry":{"coordinates":[[-80,35],[-80,35.001]],"measures":[0,111],"dividerCoordinates":$divider},
             "edgeSegments":[{"startDistance":30,"endDistance":50,"roadEnvironment":"tunnel"}],
             "structures":[{"kind":"bridge","startDistance":5,"endDistance":15,"profile":[[5,null,2],[15,130,4]]}]}
        """).jsonObject,
    )

    @Test fun dividerMovesThePuckAndLineTogetherWithoutMovingTheMatchedRoute() {
        val segment = segment("[[-79.99997,35],[-79.99997,35.001]]")
        val route = buildNavRoute(listOf(navSegmentInput(segment)))
        val json = Json.parseToJsonElement(guidanceJson(route)).jsonObject
        val puck = PuckState(start, 0.0, 20.0, 5.0, true, 0, false)
        assertEquals(-79.99997, json.getValue("path").jsonArray.first().jsonArray.first().jsonPrimitive.double, 1e-8)
        assertEquals(-79.99997, puck.shownAt(route.dividerRoute).lng, 1e-8)
        assertEquals(-79.99997, puck.onDivider(route).position.lng, 1e-8)
        assertEquals(0.0, puck.onDivider(route).bearing, 1e-6)
        assertEquals(puck.position, puck.copy(loose = true).onDivider(route).position)
        assertEquals(-80.0, puck.shownAt(route).lng, 1e-8)
        assertEquals(start, puck.copy(loose = true).shownAt(route.dividerRoute))
        assertSame(route.points, route.dividerRoute.points)
        assertSame(route.laneLine!!.cumulative, route.dividerRoute.laneLine!!.cumulative)
        assertEquals(0.0, json.getValue("beside").jsonPrimitive.double, 0.0)
        assertEquals(1.0, json.getValue("corner").jsonPrimitive.double, 0.0)
        val bare = buildNavRoute(listOf(NavSegmentInput("driving", geometry = listOf(start, end))))
        assertFalse("corner" in Json.parseToJsonElement(guidanceJson(bare)).jsonObject)
    }

    @Test fun partialOrInvalidDividerFallsBackToTheOrdinaryLane() {
        for (invalid in listOf("null", "[[-80,35]]", "[[-80,35],[0,100]]", "[null,[-80,35]]")) {
            val route = buildNavRoute(listOf(navSegmentInput(segment(invalid))))
            assertSame(route, route.dividerRoute)
        }
    }

    @Test fun structuresFollowTheLegAndOldProfilesDoNotSurviveRerouting() {
        val segment = segment("null")
        val route = buildNavRoute(listOf(NavSegmentInput("walking", geometry = listOf(end, start)), navSegmentInput(segment)))
        val base = route.segments.last().startDistance
        val json = Json.parseToJsonElement(guidanceJson(route)).jsonObject
        val bridge = json.getValue("structures").jsonArray.single().jsonObject
        assertEquals(base + 5, bridge.getValue("startDistance").jsonPrimitive.double, 0.001)
        val samples = bridge.getValue("profile").jsonArray
        assertEquals(JsonNull, samples.first().jsonArray[1])
        assertEquals(base + 15, samples.last().jsonArray[0].jsonPrimitive.double, 0.001)
        assertEquals(4, samples.last().jsonArray[2].jsonPrimitive.int)
        assertEquals("ground", json.getValue("levels").jsonArray.single().jsonObject.getValue("on").jsonPrimitive.content)
        val fresh = spliceReroute(listOf(segment), 0, buildJsonObject {})
        assertTrue(navSegmentInput(fresh.single()).structures.isEmpty())
    }
}
