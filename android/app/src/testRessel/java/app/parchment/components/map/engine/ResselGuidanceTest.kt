package app.parchment.components.map.engine

import app.parchment.components.map.GuidanceDrawing
import app.parchment.components.map.MapCanvasState
import app.parchment.lib.directions.RouteEdgeSegment
import app.parchment.lib.guidance.NavSegmentInput
import app.parchment.lib.guidance.PuckState
import app.parchment.lib.guidance.buildNavRoute
import app.parchment.lib.map.MapCamera
import app.parchment.types.Coordinates
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class ResselGuidanceTest {
    private val start = Coordinates(35.0, -80.0)
    private val route = buildNavRoute(listOf(NavSegmentInput(
        mode = "driving",
        geometry = listOf(start, Coordinates(35.001, -80.0)),
        edgeSegments = listOf(RouteEdgeSegment(10.0, 60.0, roadEnvironment = "bridge")),
    )))

    @Test
    fun `preview navigation rerouting and free roam keep the selected engine`() {
        val state = MapCanvasState { MapCamera.Default }
        state.guidance = GuidanceDrawing(route, 0.0)
        assertFalse(state.needsMapLibre)
        state.guidance = GuidanceDrawing(route, 45.0)
        assertFalse(state.needsMapLibre)
        state.guidance = GuidanceDrawing(buildNavRoute(listOf(NavSegmentInput("walking", geometry = route.points.reversed()))), 0.0)
        assertFalse(state.needsMapLibre)
        state.guidance = GuidanceDrawing(route, 0.0, lineShown = false)
        assertFalse(state.needsMapLibre)
        state.guidance = null
        assertFalse(state.needsMapLibre)
        state.mapLibreViews++
        assertTrue(state.needsMapLibre)
    }

    @Test
    fun `route uses longitude first and preserves distances lane offset and bridge level`() {
        val line = Json.parseToJsonElement(guidanceJson(route)).jsonObject
        assertEquals("[-80.0,35.0]", line.getValue("path").jsonArray.first().toString())
        assertEquals(route.length, line.getValue("along").jsonArray.last().jsonPrimitive.double, 0.001)
        assertEquals(1.8, line.getValue("beside").jsonPrimitive.double, 0.001)
        assertEquals("bridge", line.getValue("levels").jsonArray.single().jsonObject.getValue("on").jsonPrimitive.content)
        assertEquals(route.length, line.getValue("legs").jsonArray.single().jsonObject.getValue("until").jsonPrimitive.double, 0.001)
    }

    @Test
    fun `loose off route and roaming positions stay at the fix`() {
        val puck = PuckState(start, 90.0, 20.0, 4.0, true, 0, false)
        assertTrue(puck.ridesLine(true))
        assertFalse(puck.copy(loose = true).ridesLine(true))
        assertFalse(puck.copy(snapped = false).ridesLine(true))
        assertFalse(puck.ridesLine(false))
    }
}
