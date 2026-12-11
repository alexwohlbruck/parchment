package app.parchment.lib.canvas

import app.parchment.lib.canvas.render.CanvasSources
import app.parchment.lib.canvas.render.RenderableCanvas
import app.parchment.lib.canvas.render.planCanvases
import app.parchment.lib.canvas.render.runLayers
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CanvasRenderTest {
    private fun body(json: String) = CanvasBody(Json.parseToJsonElement(json).jsonObject)
    private fun mark(json: String) = CanvasAnnotation(Json.parseToJsonElement(json).jsonObject)

    private val sources = object : CanvasSources {
        override fun libraryConfiguration(layerId: String): JsonObject? = null
        override fun collectionFeatures(layer: CanvasLayer) = featureCollection(emptyList())
        override fun routeGeometry(routeId: String): List<Position>? = listOf(listOf(0.0, 0.0), listOf(1.0, 1.0))
    }

    private val canvas = body(
        """{"layers":[{"id":"l1","kind":"route","routeId":"r","visible":true}],
           "annotations":[{"id":"a1","tool":"pin","positions":[[0,0]]},{"id":"a2","tool":"line","positions":[[0,0],[1,1]],"strokeStyle":"dashed"},{"id":"a3","tool":"pin","positions":[[2,2]]}],
           "order":["a1","a2","l1","a3"]}""",
    )

    private fun plan(c: RenderableCanvas) = planCanvases("map", listOf(c), sources, false) { it }

    @Test
    fun marksGatherIntoRunsAroundLayers() {
        val ids = plan(RenderableCanvas("c", canvas)).layers.map { it.id }
        assertEquals(
            listOf(
                "canvas-map-c-annotations:a1-stroke-dashed-round", "canvas-map-c-annotations:a1-pins-disc", "canvas-map-c-annotations:a1-pins-disc-glyph",
                "canvas-map-c-l1-case", "canvas-map-c-l1-line",
                "canvas-map-c-annotations:a3-pins-disc", "canvas-map-c-annotations:a3-pins-disc-glyph",
            ),
            ids,
        )
    }

    @Test
    fun hidingTheBottomMarkKeepsTheRunName() {
        val hidden = patchAnnotation(canvas, "a1", mapOf("visible" to JsonPrimitive(false)))
        val render = plan(RenderableCanvas("c", hidden))
        assertTrue(render.sources.containsKey("canvas-map-c-annotations:a1-source"))
        val features = (render.sources.getValue("canvas-map-c-annotations:a1-source")["data"] as JsonObject)["features"] as JsonArray
        assertEquals(1, features.size)
    }

    @Test
    fun reshapedMarkIsHeldOut() {
        val render = plan(RenderableCanvas("c", canvas, suppressedAnnotationId = "a3"))
        assertTrue(render.layers.none { it.id.contains("annotations:a3") })
    }

    @Test
    fun selectedPointGetsAHalo() {
        assertTrue(plan(RenderableCanvas("c", canvas, selectedAnnotationId = "a1")).layers.any { it.id.endsWith("annotations:a1-selected") })
    }

    @Test
    fun runAsksOnlyForWhatItUses() {
        val needed = runLayers(listOf(mark("""{"id":"x","tool":"polygon","positions":[[0,0],[1,0],[1,1]],"label":"P"}""")))
        assertEquals(listOf("solid" to "round"), needed.strokes)
        assertTrue(needed.fill && needed.labels && needed.shapes.isEmpty())
    }

    @Test
    fun rectangleFromThreeTapsIsSquareToItsBaseline() {
        val ring = rectangleRing(listOf(listOf(0.0, 0.0), listOf(0.001, 0.0), listOf(0.001, 0.002)))
        assertEquals(5, ring.size)
        assertEquals(0.002, ring[2][1], 1e-6)
        assertEquals(0.0, ring[3][0], 1e-6)
    }

    @Test
    fun circleNeedsItsRadius() {
        val feature = annotationFeature(mark("""{"id":"c","tool":"circle","positions":[[0,0]],"radiusMeters":100}"""))!!
        val ring = ((feature["geometry"] as JsonObject)["coordinates"] as JsonArray)[0] as JsonArray
        assertEquals(CIRCLE_STEPS + 1, ring.size)
        assertNull(annotationFeature(mark("""{"id":"c","tool":"circle","positions":[[0,0]]}""")))
    }

    @Test
    fun contentBoundsSkipHiddenMarksAndRemoteData() {
        val b = body(
            """{"layers":[{"id":"d","kind":"data","visible":true,"url":"https://x","data":{"type":"FeatureCollection","features":[{"type":"Feature","geometry":{"type":"Point","coordinates":[50,50]}}]}}],
               "annotations":[{"id":"a","tool":"pin","positions":[[1,2]]},{"id":"b","tool":"pin","positions":[[9,9]],"visible":false}]}""",
        )
        val bounds = canvasContentBounds(b)!!
        assertTrue(bounds.isPoint)
        assertEquals(1.0, bounds.minLng, 0.0)
    }

    @Test
    fun exportedMarksComeBackAsMarks() {
        val iso = mark("""{"id":"i","tool":"isochrone","positions":[[0,0]],"isochrone":{"geometry":[[[0,0],[1,0],[1,1],[0,0]]],"mode":"walk","minutes":15}}""")
        val exported = annotationExportFeature(iso)!!
        val record = (exported["properties"] as JsonObject)["parchment"] as JsonObject
        assertEquals(JsonArray(emptyList()), (record["isochrone"] as JsonObject)["geometry"])
        val back = annotationFromFeature(exported) { "an-back0001" }!!
        assertEquals("an-back0001", back.id)
        assertEquals(1, back.isochroneRings!!.size)
        assertEquals(15, ((back.isochrone!!["minutes"]) as JsonPrimitive).content.toInt())
    }

    @Test
    fun dataLayerFeaturesFollowMarksInExport() {
        val b = body("""{"layers":[{"id":"d","kind":"data","visible":true,"data":{"type":"FeatureCollection","features":[{"type":"Feature","geometry":{"type":"Point","coordinates":[5,5]},"properties":{"n":1}}]}}],"annotations":[{"id":"a","tool":"pin","positions":[[1,2]]}]}""")
        val features = canvasCollection(b)["features"] as JsonArray
        assertEquals(2, features.size)
    }

    @Test
    fun inspectionHidesBookkeepingAndTitles() {
        val props = Json.parseToJsonElement("""{"name":"Spot","objectid":3,"populationDensity":1234.5,"open":true,"url":"https://www.example.org/"}""").jsonObject
        val inspected = inspectFeature(props, java.util.Locale.US)
        assertEquals("Spot", inspected.title)
        assertEquals(listOf("Population density", "Open", "Url"), inspected.rows.map { it.label })
        assertEquals("example.org", inspected.rows[2].value.text)
    }

    @Test
    fun mapLayerResolvesToTheLongestOwner() {
        val layers = listOf(CanvasLayer(Json.parseToJsonElement("""{"id":"cl-ab"}""").jsonObject), CanvasLayer(Json.parseToJsonElement("""{"id":"cl-abc"}""").jsonObject))
        assertEquals("cl-abc", canvasLayerForMapLayer("canvas-x-c-cl-abc-points", "canvas-x-c-", layers)?.id)
    }

    @Test
    fun peopleLayerDrawsHaloDotAndLabelForEachFriend() {
        val people = object : CanvasSources by sources {
            override fun people(layer: CanvasLayer) = listOf(app.parchment.lib.canvas.render.CanvasPerson("maya@p.example", "Maya", listOf(2.0, 1.0)))
        }
        val layer = CanvasLayer(Json.parseToJsonElement("""{"id":"cl1","kind":"people","visible":true}""").jsonObject)
        val plan = app.parchment.lib.canvas.render.planLayer("map", "c1", layer, people, false) { "#$it" }
        assertEquals(listOf("canvas-map-c1-cl1-halo", "canvas-map-c1-cl1-dot", "canvas-map-c1-cl1-label"), plan.layers.map { it.id })
        val feature = (plan.sources.values.single()["data"]!!.jsonObject["features"] as JsonArray).single().jsonObject
        assertEquals("#${app.parchment.lib.friends.peopleColorName("maya@p.example")}", feature["properties"]!!.jsonObject["color"]!!.toString().trim('"'))
        assertEquals("\"Maya\"", feature["properties"]!!.jsonObject["name"]!!.toString())
        val hidden = CanvasLayer(Json.parseToJsonElement("""{"id":"cl1","kind":"people","visible":false}""").jsonObject)
        assertTrue(app.parchment.lib.canvas.render.planLayer("map", "c1", hidden, people, false) { it }.layers.none { it.visible })
        assertTrue(app.parchment.lib.canvas.render.planLayer("map", "c1", layer, sources, false) { it }.layers.isEmpty())
        val picky = CanvasLayer(Json.parseToJsonElement("""{"id":"cl1","kind":"people","friendHandles":["priya@p.example"]}""").jsonObject)
        assertTrue(app.parchment.lib.canvas.render.planLayer("map", "c1", picky, people, false) { it }.layers.isEmpty())
    }
}
