package app.parchment.lib.imagery

import app.parchment.lib.layers.Layer
import app.parchment.lib.layers.LayerType
import app.parchment.lib.mapstyle.Basemap
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private fun imagery(id: String, sourceType: String = "raster", type: String = LayerType.IMAGERY) = Layer(
    id, id, type, null, 0.0, "default:group:imagery", false, true, true, null, null,
    configuration = Json.parseToJsonElement(
        """{"id":"$id","type":"raster","source":{"id":"$id","type":"$sourceType","tiles":["https://t/$id/{z}"]},"paint":{"raster-opacity":1}}""",
    ).jsonObject,
)

class ImageryStackTest {
    private val layers = listOf(imagery("naip"), imagery("esri"), imagery("google", sourceType = "3d-tiles"), imagery("cycling", type = LayerType.CUSTOM))

    @Test
    fun `offers only imagery, and Photorealistic 3D only to those who may have it`() {
        assertEquals(listOf("naip", "esri"), availableImagery(layers, photorealistic = false).map { it.id })
        assertEquals(listOf("naip", "esri", "google"), availableImagery(layers, photorealistic = true).map { it.id })
    }

    @Test
    fun `keeps the chosen order, without sources that left the library`() {
        val stack = resolveImageryStack(listOf("esri", "gone", "naip"), availableImagery(layers, false))
        assertEquals(listOf("esri", "naip"), stack.map { it.id })
        assertFalse("id" in stack[0].source)
    }

    @Test
    fun `draws the bottom source first, each a raster over its own source`() {
        val stack = resolveImageryStack(listOf("naip", "esri"), layers)
        val drawn = imageryLayers(stack)
        assertEquals(listOf("imagery:esri", "imagery:naip"), drawn.map { it.id })
        assertEquals(listOf("imagery:esri", "imagery:naip"), drawn.map { it.sourceId })
        assertEquals("raster", drawn[0].layer["type"]!!.jsonPrimitive.content)
        assertEquals("imagery:esri", drawn[0].layer["source"]!!.jsonPrimitive.content)
        assertEquals(stack[1].source, drawn[0].source)
    }

    @Test
    fun `draws Standard while no imagery resolves, keeping the stored choice`() {
        val signedOut = resolveImageryStack(DEFAULT_IMAGERY_STACK, emptyList())
        assertEquals(emptyList<ImagerySource>(), signedOut)
        assertEquals(Basemap.Standard, drawnBasemap(Basemap.Hybrid, signedOut))
        assertEquals(Basemap.Satellite, drawnBasemap(Basemap.Satellite, resolveImageryStack(listOf("naip"), layers)))
    }

    @Test
    fun `offers Photorealistic 3D only with the permission and once the engine draws it`() {
        val premium = setOf("premium:photorealistic_3d")
        assertTrue(canPickPhotorealistic(premium))
        assertFalse(canPickPhotorealistic(premium, engineDrawsMesh = false))
        assertFalse(canPickPhotorealistic(emptySet()))
    }

    @Test
    fun `keeps 3D tiles as their own kind, the topmost drawn`() {
        val stack = resolveImageryStack(listOf("google", "naip"), availableImagery(layers, photorealistic = true))
        assertEquals(listOf(ImagerySource.Kind.Tiles3D, ImagerySource.Kind.Raster), stack.map { it.kind })
        assertEquals("google", photorealisticSource(stack)?.id)
        assertEquals(null, photorealisticSource(stack.drop(1)))
    }

    @Test
    fun `stops the rasters where the 3D tiles start and draws the mesh over them`() {
        val flat = imageryLayers(resolveImageryStack(listOf("naip"), layers))
        assertFalse("maxzoom" in flat[0].layer)
        val drawn = imageryLayers(resolveImageryStack(listOf("google", "naip", "esri"), availableImagery(layers, photorealistic = true)))
        assertEquals(listOf("imagery:esri", "imagery:naip", "imagery:google"), drawn.map { it.id })
        assertTrue(drawn.take(2).all { it.layer["maxzoom"]!!.jsonPrimitive.content.toDouble() == PHOTOREALISTIC_MIN_ZOOM })
        val mesh = drawn.last()
        assertEquals("mesh-3d", mesh.layer["type"]!!.jsonPrimitive.content)
        assertEquals("imagery:google", mesh.layer["source"]!!.jsonPrimitive.content)
        assertEquals(12.0, mesh.layer["minzoom"]!!.jsonPrimitive.content.toDouble(), 0.0)
        assertEquals("3d-tiles", mesh.source!!["type"]!!.jsonPrimitive.content)
    }

    @Test
    fun `reorders the shown sources, keeping hidden ones in their slots`() {
        assertEquals(listOf("esri", "google", "naip"), reorderStack(listOf("naip", "google", "esri"), listOf("esri", "naip")))
    }
}
