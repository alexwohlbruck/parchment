package app.parchment.lib.canvas

import app.parchment.lib.canvas.datastyle.autoDataStyle
import app.parchment.lib.canvas.datastyle.classBreaks
import app.parchment.lib.canvas.datastyle.defaultStyleFor
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CanvasImportTest {
    private fun obj(json: String) = Json.parseToJsonElement(json).jsonObject
    private fun point(properties: String, coordinates: String = "[0,0]") = obj("""{"type":"Feature","geometry":{"type":"Point","coordinates":$coordinates},"properties":$properties}""")

    @Test
    fun classBreaksMatchTheWeb() {
        assertEquals(listOf(0.0, 25.0, 50.0, 75.0, 100.0), classBreaks(listOf(0.0, 10.0, 20.0, 100.0), "equal", 4))
        assertEquals(listOf(0.0, 25.0, 50.0, 75.0, 99.0), classBreaks((0 until 100).map { it.toDouble() }, "quantile", 4))
        assertEquals(listOf(1.0, 50.0, 1000.0, 1000.0), classBreaks(listOf(1, 2, 2, 3, 3, 3, 4, 5, 50, 60, 70, 1000).map { it.toDouble() }, "jenks", 3))
        assertEquals(listOf(1.0, 2.0, 3.0), classBreaks(listOf(1, 1, 1, 1, 1, 1, 2, 3).map { it.toDouble() }, "quantile", 5))
        assertEquals(listOf(7.0, 7.0), classBreaks(listOf(7.0, 7.0, 7.0), "jenks", 5))
        assertEquals(emptyList<Double>(), classBreaks(listOf(Double.NaN, Double.POSITIVE_INFINITY), "equal", 3))
        assertEquals(listOf(0.0, 5.0, 10.0), classBreaks(listOf(0.0, Double.NaN, 10.0), "equal", 2))
    }

    @Test
    fun attributeTableUnionsColumnsAndSearchesEveryValue() {
        val features = listOf(point("""{"name":"Central Park","acres":843,"OBJECTID":1}"""), point("""{"name":"Prospect Park","borough":"Brooklyn"}"""))
        val columns = attributeColumns(features)
        assertEquals(listOf("name", "acres", "borough"), columns.map { it.key })
        assertNull(attributeRows(features, columns)[1].cells[1])
        assertEquals(listOf(1), attributeRows(features, columns, "brook").map { it.index })
        assertEquals(listOf(0), attributeRows(features, columns, "843").map { it.index })
        assertTrue(attributeRows(features, columns, "nowhere").isEmpty())
    }

    @Test
    fun featureAnchorSitsOnAPointAndInsideAShape() {
        assertEquals(listOf(3.0, 4.0), featureAnchor(point("{}", "[3,4]"))!!.center)
        val square = obj("""{"type":"Feature","properties":{},"geometry":{"type":"Polygon","coordinates":[[[0,0],[2,0],[2,2],[0,2],[0,0]]]}}""")
        val anchor = featureAnchor(square)!!
        assertEquals(CanvasBounds(0.0, 0.0, 2.0, 2.0), anchor.bounds)
        assertEquals(listOf(1.0, 1.0), anchor.center)
    }

    @Test
    fun marksExportedFromParchmentComeBackAsMarks() {
        val pin = createAnnotation("pin", listOf(listOf(1.0, 2.0)), id = "an-original")
        val body = CanvasBody(bodyWithMarks(listOf(pin)))
        val exported = canvasCollection(body) { it }
        val withData = exported.with("features", JsonArray(exported.objects("features") + point("""{"name":"Other"}""")))
        val split = splitAnnotations(withData)
        assertEquals(1, split.annotations.size)
        assertEquals("pin", split.annotations[0].tool)
        assertTrue(split.annotations[0].id != "an-original")
        assertEquals(1, split.rest.objects("features").size)
    }

    @Test
    fun aRecordAsTextReadsLikeOne() {
        val feature = point("""{"parchment":"{\"tool\":\"pin\",\"positions\":[[1,2]]}"}""")
        assertEquals("pin", annotationFromFeature(feature)?.tool)
        assertNull(annotationFromFeature(point("""{"parchment":"not json"}""")))
    }

    @Test
    fun anImportedLayerGetsItsRenderAndAnAutomaticStyle() {
        val kinds = listOf("cafe", "bar", "cafe", "bar", "park", "cafe")
        val collection = obj("""{"type":"FeatureCollection","features":[${kinds.joinToString(",") { """{"type":"Feature","geometry":{"type":"Point","coordinates":[0,0]},"properties":{"kind":"$it"}}""" }}]}""")
        val layer = importedDataLayer("Places", collection, "csv")
        assertEquals(JsonPrimitive("points"), layer["render"])
        val colorBy = (layer["style"] as JsonObject)["colorBy"] as JsonObject
        assertEquals(JsonPrimitive("category"), colorBy["kind"])
        assertEquals(3, (colorBy["categories"] as JsonArray).size)
    }

    @Test
    fun aMeasureWithSpreadIsGraduatedOnShapes() {
        val features = (1..6).map { obj("""{"type":"Feature","geometry":{"type":"Polygon","coordinates":[[[0,0],[1,0],[1,1],[0,0]]]},"properties":{"population":${it * 1000}}}""") }
        val style = autoDataStyle(features, "shapes", defaultStyleFor("shapes"))
        assertEquals(JsonPrimitive("value"), (style["colorBy"] as JsonObject)["kind"])
        assertEquals(JsonPrimitive(0.75), style["opacity"])
    }

    @Test
    fun librarySourcesBecomeStyleOrRemoteDataLayers() {
        val raster = librarySourceLayer(GLOBAL_LIBRARY.first { it.id == "opentopomap" }, "Topographic")
        assertEquals(JsonPrimitive("style"), raster["kind"])
        val zones = librarySourceLayer(GLOBAL_LIBRARY.first { it.id == "timezones" }, "Time zones")
        assertEquals(JsonPrimitive("data"), zones["kind"])
        assertEquals(JsonPrimitive("shapes"), zones["render"])
        assertEquals(listOf("osm-raster"), searchLibrary("openstreet") { "" }.map { it.id })
    }
}
