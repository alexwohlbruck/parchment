package app.parchment.components.map.engine

import app.parchment.lib.imagery.ImagerySource
import app.parchment.lib.map.MapCamera
import app.parchment.lib.place.TappedPoi
import app.parchment.types.Coordinates
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ResselJsonTest {
    @Test
    fun `reads the camera, and nothing before the first frame`() {
        assertEquals(MapCamera(38.9, -77.0, 15.5, 20.0, 55.0), readResselCamera("""{"lon":-77.0,"lat":38.9,"zoom":15.5,"bearing":20.0,"pitch":55.0}"""))
        assertNull(readResselCamera(""))
        assertNull(readResselCamera(null))
    }

    @Test
    fun `reads points, and an outline`() {
        assertEquals(1.5 to 2.0, readResselPair("[1.50,2.00]"))
        assertNull(readResselPair(""))
        assertEquals(listOf(Coordinates(2.0, 1.0), Coordinates(4.0, 3.0)), readResselOutline("[[1,2],[3,4]]"))
    }

    @Test
    fun `reads a tap on a place under a search result`() {
        val events = readResselEvents(
            """[{"type":"cameraend","cause":"person"},{"type":"tap","screen":{"x":1.00,"y":2.50},"at":{"lon":1,"lat":2,"height":3},"hits":[
            {"kind":"overlay","at":{"lon":1,"lat":2,"height":3},"distance":1.0,"key":"osm/node/9","source":"search"},
            {"kind":"place","at":{"lon":1.1,"lat":2.1,"height":3},"distance":1.0,"key":"node/7","source":"basemap","name":"Cafe","osm":{"type":"node","id":"7"}}]}]""",
        )
        val tap = ResselEvent.Tap(Coordinates(2.0, 1.0), 1f, 2.5f, TappedPoi("node", 7, "Cafe"), Coordinates(2.1, 1.1), overlays = listOf("search" to "osm/node/9"))
        assertEquals(listOf(ResselEvent.CameraEnd(byPerson = true), tap), events)
    }

    @Test
    fun `leaves out a tap on the sky, news it doesn't know and text that isn't JSON`() {
        assertEquals(emptyList<ResselEvent>(), readResselEvents("""[{"type":"tap","screen":{"x":1,"y":2},"hits":[]},{"type":"settled"}]"""))
        assertEquals(emptyList<ResselEvent>(), readResselEvents("no"))
    }

    @Test
    fun `finds a tap on the user's own position`() {
        val tap = readResselEvents("""[{"type":"tap","screen":{"x":1,"y":2},"at":{"lon":1,"lat":2},"hits":[{"kind":"overlay","key":"own"}]}]""").single() as ResselEvent.Tap
        assertEquals(true, tap.onOwnPlace)
        assertNull(tap.hit("search"))
    }

    @Test
    fun `gives a mark its id, its picture and its place in the row`() {
        val things = markThings(listOf(ResselMark("a", Coordinates(2.0, 1.0), "badge"), ResselMark("b", Coordinates(4.0, 3.0), "badge", "Cafe", "#112233", 0.8f)))
        assertEquals(
            Json.parseToJsonElement("""{"type":"Feature","id":"b","geometry":{"type":"Point","coordinates":[3.0,4.0]},"properties":{"id":"b","name":"Cafe","picture":"badge","ink":"#112233","opacity":0.8,"rank":1}}"""),
            things[1],
        )
    }

    @Test
    fun `turns colours round`() {
        assertEquals(0x112233FFL, 0xFF112233.toInt().rgba())
    }

    @Test
    fun `gives the satellite's rasters in the library's names, and the map's own ground without any`() {
        val raster = Json.parseToJsonElement("""{"type":"raster","tiles":["https://a.test/{z}/{y}/{x}"],"tileSize":256,"maxzoom":16,"bounds":[-10,1,10,2],"attribution":"A"}""").jsonObject
        val mesh = ImagerySource("b", raster, null, ImagerySource.Kind.Tiles3D)
        assertEquals(
            Json.parseToJsonElement("""{"imagery":[{"tiles":["https://a.test/{z}/{y}/{x}"],"tileSize":256,"maxZoom":16,"credit":"A","bounds":{"west":-10,"south":1,"east":10,"north":2}}]}"""),
            Json.parseToJsonElement(groundJson(listOf(ImagerySource("a", raster, null), mesh))),
        )
        assertEquals("map", groundJson(listOf(mesh)))
        val byBox = Json.parseToJsonElement("""{"type":"raster","tiles":["https://b.test/?bbox={bbox-epsg-3857}"]}""").jsonObject
        assertEquals("map", groundJson(listOf(ImagerySource("c", byBox, null))))
    }

    @Test
    fun `takes the open place's outline as a feature or a bare shape`() {
        val shape = """{"type":"Polygon","coordinates":[[[0,0],[1,0],[1,1],[0,0]]]}"""
        assertEquals(outlineThings(shape), outlineThings("""{"type":"Feature","properties":{"a":1},"geometry":$shape}"""))
        assertNull(outlineThings("no"))
    }
}
