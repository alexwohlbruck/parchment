package app.parchment.components.map.engine

import app.parchment.components.map.TransitLineDrawing
import app.parchment.components.map.portolan.NetworkFilters
import app.parchment.components.map.portolan.NetworkFocus
import app.parchment.components.map.portolan.TransitNetworkWishes
import app.parchment.lib.imagery.ImagerySource
import app.parchment.lib.indoor.IndoorFocus
import app.parchment.lib.indoor.IndoorLevel
import app.parchment.lib.map.MapCamera
import app.parchment.lib.mapstyle.LabelSettings
import app.parchment.lib.place.TappedPoi
import app.parchment.lib.transit.PORTOLAN_CLASSES
import app.parchment.lib.transit.portolan.DrawnBullet
import app.parchment.lib.transit.portolan.DrawnRoute
import app.parchment.lib.transit.portolan.DrawnStop
import app.parchment.lib.transit.portolan.NetworkMode
import app.parchment.lib.transit.portolan.NetworkPlan
import app.parchment.lib.transit.portolan.PortolanRouteRef
import app.parchment.lib.transit.portolan.ServiceHour
import app.parchment.lib.transit.portolan.TripLeg
import app.parchment.types.Coordinates
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ResselJsonTest {
    @Test
    fun `reads the camera, and nothing before the first frame`() {
        assertEquals(MapCamera(38.9, -77.0, 15.5, 20.0, 55.0), readResselCamera("""{"lon":-77.0,"lat":38.9,"zoom":15.5,"bearing":20.0,"pitch":55.0}"""))
        assertNull(readResselCamera(""))
        assertNull(readResselCamera(null))
    }

    @Test
    fun `reads the venue in view and its floors, top first`() {
        val venue = """{"id":28147146,"name":"Union Station","floors":[{"floor":1,"name":"1"},{"floor":-0.5,"name":"Mezzanine"}],"opensOn":0,"buildings":[]}"""
        assertEquals(IndoorFocus(28147146, "Union Station", listOf(IndoorLevel(1.0, "1"), IndoorLevel(-0.5, "Mezzanine")), -0.5), readResselFloors("""{"venue":$venue,"floor":-0.5}"""))
        assertNull("its outside", readResselFloors("""{"venue":$venue,"floor":null}""")!!.level)
        assertNull(readResselFloors("""{"venue":null,"floor":null}"""))
        assertNull(readResselFloors(""))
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
        assertEquals("""{"imagery":[{"tiles":["https://b.test/?bbox={bbox-epsg-3857}"]}]}""", groundJson(listOf(ImagerySource("c", byBox, null))))
    }

    @Test
    fun `takes the open place's outline as a feature or a bare shape`() {
        val shape = """{"type":"Polygon","coordinates":[[[0,0],[1,0],[1,1],[0,0]]]}"""
        assertEquals(outlineThings(shape), outlineThings("""{"type":"Feature","properties":{"a":1},"geometry":$shape}"""))
        assertNull(outlineThings("no"))
    }

    private fun tapOn(hits: String) = readResselEvents("""[{"type":"tap","screen":{"x":1,"y":2},"at":{"lon":1,"lat":2},"hits":[$hits]}]""").single() as ResselEvent.Tap

    @Test
    fun `opens the station or bullet on top, but no line and nothing under a place`() {
        val opened = mutableListOf<Any>()
        val wishes = TransitNetworkWishes(NetworkFilters(emptySet(), null), NetworkFocus(), { opened += it }, { opened += it })
        val at = """"at":{"lon":3,"lat":4}"""
        val station = """{"kind":"station",$at,"key":"node/5","osm":{"type":"node","id":"5"}}"""
        val bullet = """{"kind":"line",$at,"key":"f3:7","properties":{"route":"7","token":"f3:7","mode":"metro","feed":"_local"}}"""
        val line = """{"kind":"line",$at,"key":"f3:7","along":12.5,"properties":{"token":"f3:7"}}"""
        assertTrue(wishes.tapped(tapOn("$station,$bullet")))
        assertTrue(wishes.tapped(tapOn(bullet)))
        assertFalse(wishes.tapped(tapOn(line)))
        assertFalse(wishes.tapped(tapOn("""{"kind":"place",$at,"key":"node/7"},$station""")))
        assertEquals(listOf<Any>("/place/node/5?complex=1", PortolanRouteRef("7", "metro", 4.0, 3.0, "_local|f3:7")), opened)
    }

    @Test
    fun `tells the network what shows`() {
        val filters = NetworkFilters((PORTOLAN_CLASSES - "metro").toSet(), null, ServiceHour(2, 9))
        val plan = NetworkPlan(legs = listOf(TripLeg(listOf("f3:7"), listOf(1.0 to 2.0))))
        assertEquals(
            Json.parseToJsonElement(
                """{"visible":true,"modes":["metro"],"at":null,"now":{"day":2,"hour":9},"network":"faint","legs":[{"routes":["f3:7"],"stops":[[1.0,2.0]]}],"boards":{"s1":["7"]}}""",
            ),
            Json.parseToJsonElement(networkJson(filters, NetworkMode.Dimmed, plan, mapOf("s1" to setOf("7")))),
        )
    }

    @Test
    fun `brings a line forward, or draws the one no tile has`() {
        val line = TransitLineDrawing("k", "7", "B933AD", listOf(listOf(1.0, 2.0), listOf(3.0, 4.0)), emptyList(), override = listOf(listOf(1.0, 2.0), listOf(2.0, 3.0)))
        assertEquals("", focusJson(NetworkPlan(), line))
        assertEquals("""{"route":"f3:7","stops":[[1.0,2.0]],"path":[[1.0,2.0],[2.0,3.0]],"color":"#B933AD"}""", focusJson(NetworkPlan("f3:7", listOf(1.0 to 2.0)), line))
        assertEquals("[]", drawnJson(null))
        val drawn = DrawnRoute("b933ad", null, listOf(DrawnStop("A", 1.0, 2.0, listOf(DrawnBullet("7", "#112233")))))
        assertEquals("""[{"color":"#B933AD","stops":[{"name":"A","at":[1.0,2.0],"lines":[{"label":"7","color":"#112233"}]}]}]""", drawnJson(listOf(drawn)))
    }

    @Test
    fun `turns a heading against the map, in steps`() {
        assertEquals(90, headingStep(92.0, 0))
        assertEquals(350, headingStep(20.0, 30))
        assertEquals(0, headingStep(358.0, 0))
    }

    @Test
    fun `switches names in their groups, and the map's stops off under the network`() {
        val parts = Json.parseToJsonElement(partsJson(LabelSettings(roadLabels = false), buildings = false, objects = true, network = true)).jsonObject
        val names = parts.getValue("names").jsonObject
        assertEquals("false" to "true", parts["landmarks"].toString() to parts["trees"].toString())
        assertEquals(listOf("roads", "routes", "transport"), names.filterValues { it.toString() == "false" }.keys.toList())
        assertEquals(15, names.size)
    }

    @Test
    fun `demo scenery stays visible and road detail remains automatic`() {
        val parts = Json.parseToJsonElement(partsJson(LabelSettings(), true, true, false)).jsonObject
        for (key in listOf("sky", "stars", "landCover", "borders", "shading", "buildings", "facades", "landmarks", "trees")) {
            assertEquals(key, "true", parts[key].toString())
        }
        assertEquals(null, parts["roads"])
        assertEquals("false", parts.getValue("navigationRoads").toString())
    }

    @Test
    fun `guidance keeps the web road labels and suppresses place clutter`() {
        val parts = Json.parseToJsonElement(partsJson(LabelSettings(), true, true, false, guiding = true)).jsonObject
        assertEquals("true", parts.getValue("navigationRoads").toString())
        assertNull(parts["roads"])
        val names = parts.getValue("names").jsonObject
        assertEquals("true", names["roads"].toString())
        for (key in listOf("shops", "transport", "airports")) assertEquals("false", names[key].toString())
        for (key in listOf("trees", "landmarks", "facades")) assertEquals("true", parts[key].toString())
    }

    @Test
    fun `fades the night as the map comes near`() {
        assertEquals(listOf(10, 9, 8, 7, 4, 0, 0), listOf(-1.0, 2.0, 4.0, 6.0, 7.2, 9.0, 15.0).map(::nightStep))
    }
}
