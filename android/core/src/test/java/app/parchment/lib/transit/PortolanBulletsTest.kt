package app.parchment.lib.transit

import app.parchment.lib.i18n.Translate
import app.parchment.types.Coordinates
import app.parchment.types.TimelineSegment
import app.parchment.types.TransitRoute
import app.parchment.types.TripOption
import java.time.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

// The web's portolan-bullets.service.test.ts and portolan-stops.service.test.ts.

private val NYC = PortolanIndexEntry("northeast-corridor", bounds = listOf(-75.8, 39.3, -71.9, 42.2), maxzoom = 18)
private val SUBWAY = PortolanIndexEntry("mta-subway", bounds = listOf(-74.26, 40.49, -73.7, 40.92), maxzoom = 18)
private val MEXICO = PortolanIndexEntry("mexico", bounds = listOf(-99.4, 19.1, -98.9, 19.6), maxzoom = 18)
private val REGIONS = listOf(NYC, SUBWAY, MEXICO)
private val BROOKLYN = Coordinates(40.68, -73.98)
private val CDMX = Coordinates(19.43, -99.13)
private val GRAND_CENTRAL = Coordinates(40.7527, -73.9772)

class PortolanBulletsTest {
    private fun at(point: Coordinates) = feedsAt(REGIONS, point.lat, point.lng)

    @Test
    fun `the tightest covering feed comes first, and nowhere asks nothing`() {
        assertEquals(listOf("mta-subway", "northeast-corridor"), at(BROOKLYN))
        assertEquals(emptyList<String>(), feedsAt(REGIONS, -33.86, 151.2))
    }

    @Test
    fun `the curated bullet is the map's shape, colour and label`() {
        val indexes = mapOf("mexico" to mapOf("B_CMX0200L2" to PortolanBullet("2", "0071C1", "notch", "metro")))
        assertEquals(PortolanBullet("2", "0071C1", "notch", "metro"), bulletFor("B_CMX0200L2", at(CDMX), indexes))
        assertNull(bulletFor("B_CMX0200L2", at(BROOKLYN), indexes))
    }

    @Test
    fun `a group pyramid's prefix is matched, and the tightest pyramid wins`() {
        val corridor = mapOf("f3:2" to PortolanBullet("2", "AAAAAA"))
        assertEquals("AAAAAA", bulletFor("2", at(BROOKLYN), mapOf("northeast-corridor" to corridor))?.color)
        assertEquals("D82233", bulletFor("2", at(BROOKLYN), mapOf("northeast-corridor" to corridor, "mta-subway" to mapOf("2" to PortolanBullet("2", "D82233"))))?.color)
    }

    @Test
    fun `an exact id beats a prefixed one, and unknown ids are nothing`() {
        val subway = mapOf("f9:2" to PortolanBullet("wrong", "000000"), "2" to PortolanBullet("2", "D82233"))
        assertEquals("2", bulletFor("2", at(BROOKLYN), mapOf("mta-subway" to subway))?.label)
        assertNull(bulletFor("B62", at(BROOKLYN), mapOf("mta-subway" to subway)))
        assertNull(bulletFor("", at(BROOKLYN), mapOf("mta-subway" to subway)))
    }

    @Test
    fun `a feed with no index is skipped`() {
        val indexes = mapOf("mta-subway" to null, "northeast-corridor" to mapOf("f3:2" to PortolanBullet("2", "D82233")))
        assertEquals("D82233", bulletFor("2", at(BROOKLYN), indexes)?.color)
    }

    private val lirr = mapOf("northeast-corridor" to mapOf(
        "f1:4" to PortolanBullet("Ronkonkoma Branch", "A626AA", mode = "regional"),
        "f1:6" to PortolanBullet("Long Beach Branch", "FF6319", mode = "regional"),
    ))
    private val corridorOnly = feedsAt(listOf(NYC), BROOKLYN.lat, BROOKLYN.lng)

    @Test
    fun `mode keeps a subway route from another agency's commuter rail`() {
        assertNull(bulletFor("4", corridorOnly, lirr, RouteTypeValue.Gtfs(1)))
        assertEquals("Ronkonkoma Branch", bulletFor("4", corridorOnly, lirr, RouteTypeValue.Gtfs(2))?.label)
        assertEquals("Long Beach Branch", bulletFor("6", corridorOnly, lirr, RouteTypeValue.Gtfs(109))?.label)
        assertEquals("Ronkonkoma Branch", bulletFor("4", corridorOnly, lirr)?.label)
        assertEquals("4", bulletFor("4", corridorOnly, mapOf("northeast-corridor" to mapOf("4" to PortolanBullet("4", "00933C"))), RouteTypeValue.Gtfs(1))?.label)
    }

    @Test
    fun `several candidates need the name to agree`() {
        val railroads = mapOf("northeast-corridor" to mapOf(
            "f1:2" to PortolanBullet("Hempstead Branch", mode = "regional"),
            "f2:2" to PortolanBullet("Harlem", mode = "regional"),
        ))
        assertEquals("Harlem", bulletFor("2", corridorOnly, railroads, RouteTypeValue.Gtfs(2), listOf("harlem"))?.label)
        assertNull(bulletFor("2", corridorOnly, railroads, RouteTypeValue.Gtfs(2), listOf("Hudson")))
    }

    @Test
    fun `a numbered train wears its line's bullet, not its number`() {
        val index = BulletIndex(listOf(NYC), mapOf("northeast-corridor" to mapOf(
            "f1:3" to PortolanBullet("Oyster Bay Branch", "00AF3F", mode = "regional"),
            "f2:3" to PortolanBullet("New Haven", "EE0034", mode = "regional"),
        )))
        val t = Translate { key, _, _ -> key }
        val train = TransitRoute("3", shortName = "6502", longName = "New Haven", color = "EE0034", type = 2)
        assertEquals("New Haven", index.bullet(train, GRAND_CENTRAL, t).label)
        assertEquals("6502", BulletIndex().bullet(train, GRAND_CENTRAL, t).label)
    }

    @Test
    fun `the stop index tells two stations of one name apart`() {
        val feeds = listOf("nyc-subway")
        val index = mapOf("nyc-subway" to mapOf("f-dr5r-nyctsubway:M21" to "node/2052618392", "f-dr5r-nyctsubway:A36" to "node/7218038804"))
        assertEquals("node/2052618392", osmForStop("f-dr5r-nyctsubway", "M21", feeds, index))
        assertEquals("node/7218038804", osmForStop("f-dr5r-nyctsubway", "A36", feeds, index))
        assertNull(osmForStop("f-rioc~nyc", "2437315", feeds, index))
        assertNull(osmForStop(null, "M21", feeds, index))
        assertNull(osmForStop("f-dr5r-nyctsubway", "M21", feeds, mapOf("nyc-subway" to null)))
    }

    @Test
    fun `stop bullets take the curated glyph and sort as the header does`() {
        val indexes = mapOf("mta-subway" to mapOf("7X" to PortolanBullet("7", "B933AD", "diamond", "metro")))
        val lookup: BulletLookup = { id, point, type, names -> bulletFor(id, point?.let(::at).orEmpty(), indexes, type, names) }
        val routes = listOf(StopRouteRef("7X", "7X", "Flushing Express", 1, "B933AD"), StopRouteRef("7", "7", "Flushing Local", 1, "B933AD", "FFFFFF"))
        val bullets = stopBullets(routes, BROOKLYN, lookup)
        assertEquals(listOf("7", "7"), bullets.map { it.second.label })
        assertEquals(listOf(BulletShape.Circle, BulletShape.Diamond), bullets.map { it.second.shape })
        assertEquals(listOf("FFFFFF", null), bullets.map { it.second.textColor })
    }
}

class CuratedTripColorsTest {
    private val charlotte = listOf(PortolanIndexEntry("charlotte-region", bounds = listOf(-81.0, 35.0, -80.6, 35.4), maxzoom = 18))
    private val indexes = mapOf("charlotte-region" to mapOf(
        "501" to PortolanBullet("Blue", "0067B1", mode = "tram"),
        "510" to PortolanBullet("Gold", "CBA052", "rounded", mode = "tram"),
    ))
    private val lookup: BulletLookup = { id, point, type, names -> bulletFor(id, point?.let { feedsAt(charlotte, it.lat, it.lng) }.orEmpty(), indexes, type, names) }

    private fun ride(routeType: String = "tram", lineColor: String? = null, routeId: String = "cats_501", options: String = "") = TimelineSegment(
        id = "s", legIndex = 0, mode = "transit", vehicleType = "tram", startTime = Instant.EPOCH, endTime = Instant.EPOCH,
        duration = 0.0, distance = 0.0, lineName = "501", lineColor = lineColor, lineTextColor = "FFFFFF", routeType = routeType,
        transitDetails = Json.parseToJsonElement(
            """{"route":{"id":"$routeId"},"departureStop":{"location":{"lat":35.22,"lng":-80.84}}${if (options.isNotEmpty()) ",\"routeOptions\":$options" else ""}}""",
        ).jsonObject,
    )

    private fun trip(vararg segments: TimelineSegment) = TripOption("t", "transit", "tram", 0.0, 0.0, segments.toList(), Instant.EPOCH, Instant.EPOCH, false, 1)

    @Test
    fun `the curated colour replaces the feed's and the name stays`() {
        val seg = withCuratedLineColors(trip(ride(lineColor = "00933C")), lookup).segments.single()
        assertEquals("501", seg.lineName)
        assertEquals("0067B1", seg.lineColor)
        assertNull(seg.lineTextColor)
    }

    @Test
    fun `each interchangeable route is coloured on its own, with its shape`() {
        val options = """[{"id":"cats_501","shortName":"501"},{"id":"cats_510","shortName":"510"},{"id":"cats_7","shortName":"7","color":"123456"}]"""
        val seg = withCuratedLineColors(trip(ride(options = options)), lookup).segments.single()
        val routeOptions = seg.transitDetails!!["routeOptions"]!!.jsonArray.map { it.jsonObject }
        assertEquals(listOf("0067B1", "CBA052", "123456"), routeOptions.map { it["color"]?.jsonPrimitive?.content })
        assertEquals("rounded", routeOptions[1]["shape"]?.jsonPrimitive?.content)
    }

    @Test
    fun `only the planner's mode matches, and walks are left alone`() {
        assertNull(withCuratedLineColors(trip(ride(routeType = "bus")), lookup).segments.single().lineColor)
        val walk = ride().copy(mode = "walking")
        assertSame(walk, withCuratedLineColors(trip(walk), lookup).segments.single())
        val bus = ride(lineColor = "123456", routeId = "cats_7")
        assertEquals("123456", withCuratedLineColors(trip(bus), lookup).segments.single().lineColor)
    }

    @Test
    fun `the boarding point is the departure stop's location`() {
        assertEquals(Coordinates(35.22, -80.84), boardingPoint(ride()))
        assertNull(boardingPoint(ride().copy(transitDetails = JsonObject(emptyMap()))))
        assertEquals("501", localRouteId("cats_501"))
        assertEquals("501", localRouteId("501"))
        assertEquals(0, JsonArray(emptyList()).size)
    }
}
