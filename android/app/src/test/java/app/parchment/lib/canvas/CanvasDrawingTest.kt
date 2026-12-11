package app.parchment.lib.canvas

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CanvasDrawingTest {
    private fun mark(json: String) = CanvasAnnotation(Json.parseToJsonElement(json).jsonObject)
    private val p = listOf(0.0, 0.0)

    @Test
    fun autocompletingToolsCommitWhenTheyHaveEnough() {
        assertTrue(drawStep("pin", emptyList(), p, false) is DrawStep.Commit)
        assertTrue(drawStep("circle", listOf(p), listOf(1.0, 0.0), false) is DrawStep.Commit)
        assertTrue(drawStep("rectangle", listOf(p, p), p, false) is DrawStep.Commit)
        assertTrue(drawStep("line", listOf(p, p, p), p, false) is DrawStep.Continue)
    }

    @Test
    fun theCrosshairButtonNamesWhatThePlacementDoes() {
        assertEquals(CrosshairAction.AddPoint, crosshairAction("line", 2, false))
        assertEquals(CrosshairAction.Close, crosshairAction("polygon", 3, true))
        assertEquals(CrosshairAction.AddPoint, crosshairAction("line", 3, true))
        assertEquals(CrosshairAction.SetCenter, crosshairAction("circle", 0, false))
        assertEquals(CrosshairAction.SetRadius, crosshairAction("circle", 1, false))
        assertEquals(CrosshairAction.StartHere, crosshairAction("isochrone", 0, false))
    }

    @Test
    fun polygonClosesOnlyWithThreeCorners() {
        assertTrue(drawStep("polygon", listOf(p, p), p, true) is DrawStep.Continue)
        assertEquals(DrawStep.Commit(listOf(p, p, p)), drawStep("polygon", listOf(p, p, p), p, true))
    }

    @Test
    fun aShapeCantLoseItsMinimum() {
        val triangle = mark("""{"id":"a","tool":"polygon","positions":[[0,0],[1,0],[1,1]]}""")
        assertNull(removeNode(triangle, 0))
        val square = mark("""{"id":"a","tool":"polygon","positions":[[0,0],[1,0],[1,1],[0,1]]}""")
        assertEquals(3, positionsOf(removeNode(square, 0)!!["positions"]).size)
    }

    @Test
    fun polygonMidpointsIncludeTheClosingEdge() {
        val triangle = mark("""{"id":"a","tool":"polygon","positions":[[0,0],[2,0],[2,2]]}""")
        assertEquals(listOf(1 to listOf(1.0, 0.0), 2 to listOf(2.0, 1.0), 3 to listOf(1.0, 1.0)), annotationMidpoints(triangle))
        assertEquals(4, positionsOf(insertNode(triangle, 1, listOf(1.0, 0.0))["positions"]).size)
    }

    @Test
    fun circleHasARadiusHandle() {
        val circle = mark("""{"id":"c","tool":"circle","positions":[[0,0]],"radiusMeters":100}""")
        val nodes = annotationNodes(circle)
        assertTrue(nodes[1].radius)
        assertEquals(100.0, (moveNode(circle, nodes[1], nodes[1].position)["radiusMeters"] as JsonPrimitive).content.toDouble(), 0.5)
    }

    @Test
    fun createdMarksTakeOnlyTheirToolsStyle() {
        val pin = createAnnotation("pin", listOf(p), mapOf("strokeWidth" to JsonPrimitive(9), "icon" to JsonPrimitive("Star")))
        assertEquals("Star", pin.icon)
        assertNull(pin.json["strokeWidth"])
        assertEquals(DEFAULT_NOTE_COLOR, createAnnotation("note", listOf(p)).color)
    }

    @Test
    fun historyCoalescesQuickChangesAndUndoesPoints() {
        var now = 0L
        val history = CanvasHistory { now }
        val body = CanvasBody(Json.parseToJsonElement("""{"layers":[]}""").jsonObject)
        history.reset(body, DrawingState("line"))
        history.record(body, DrawingState("line", listOf(p)))
        now = 1000
        history.record(body, DrawingState("line", listOf(p, p)))
        now = 1100
        history.record(body, DrawingState("line", listOf(p, p, p)))
        assertEquals(1, history.undo()!!.drawing.positions.size)
        assertEquals(0, history.undo()!!.drawing.positions.size)
        assertEquals(1, history.redo()!!.drawing.positions.size)
    }

    @Test
    fun smoothStrokeKeepsEnds() {
        val stroke = (0..20).map { listOf(it * 0.0001, if (it % 2 == 0) 0.0 else 0.00001) }
        val smooth = smoothStroke(stroke)
        assertEquals(stroke.first(), smooth.first())
        assertEquals(stroke.last(), smooth.last())
        assertTrue(smooth.size < stroke.size)
    }
}

class CanvasEngineMarksTest {
    private fun ring(vararg points: Pair<Double, Double>) = points.map { (lng, lat) -> app.parchment.types.Coordinates(lat, lng) }

    @Test
    fun aTravelTimeMarkKeepsEveryPartOfTheOutermostContourAsRings() {
        val inner = app.parchment.lib.isochrone.IsochroneBand(0, 300.0, 5.0, listOf(listOf(ring(0.0 to 0.0, 1.0 to 0.0, 0.0 to 1.0, 0.0 to 0.0))), 1.0, 1.0, 0.5)
        val outer = inner.copy(bucket = 1, polygons = listOf(listOf(ring(0.0 to 0.0, 2.0 to 0.0, 0.0 to 2.0, 0.0 to 0.0)), listOf(ring(5.0 to 5.0, 6.0 to 5.0, 5.0 to 6.0, 5.0 to 5.0))))
        val isochrone = canvasIsochrone(listOf(inner, outer), "walk", 15)!!
        val rings = (isochrone["geometry"] as kotlinx.serialization.json.JsonArray).map(::positionsOf)
        assertEquals(2, rings.size)
        assertEquals(listOf(2.0, 0.0), rings[0][1])
        assertEquals(JsonPrimitive(15), isochrone["minutes"])
    }

    @Test
    fun nothingReachableIsNoMark() {
        assertNull(canvasIsochrone(emptyList(), "walk", 15))
    }
}
