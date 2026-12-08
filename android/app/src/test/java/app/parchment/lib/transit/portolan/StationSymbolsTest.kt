package app.parchment.lib.transit.portolan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StationSymbolsTest {
    private val awake = "f".repeat(42)
    private val asleep = "0".repeat(42)
    private val rows = { name: String -> name.split(' ').size }
    private val origin: LngLat = 0.0 to 0.0

    private fun station(name: String, routes: String, extra: Map<String, Any?> = emptyMap()): SymbolProps = mapOf(
        "ftype" to "station", "name" to name, "routes" to routes, "labels" to routes,
        "route_colors" to routes.split(',').joinToString(",") { "2850AD" }, "gtfs_ids" to "f-x-nyc:$name",
    ) + extra

    @Test
    fun `gives a station its bullet strip and wrap count`() {
        val p = prepareSymbol(station("Times Sq", "A,C"), null, emptySet(), rows)
        assertEquals("row-blt-2850AD--A|blt-2850AD--C", p["brow"])
        assertEquals(2, p["nrows"])
    }

    @Test
    fun `draws a marker as dots, or as a pill when its lines fill the bundle`() {
        assertEquals("dots-FCCC0A@2", prepareSymbol(mapOf("ftype" to "marker", "dots" to "FCCC0A@2"), null, emptySet(), rows)["icon"])
        assertEquals("pill-12", prepareSymbol(mapOf("ftype" to "marker", "span_px" to 12.0), null, emptySet(), rows)["icon"])
    }

    @Test
    fun `skips buses, regional rail and express variants in a strip`() {
        val p = station("Hub", "6,6X,M15,LIRR", mapOf("modes" to "metro,metro,bus,regional"))
        assertEquals(listOf("blt-2850AD--6"), bulletIdsOf(p))
    }

    @Test
    fun `fades the lines not running at the hour, and hides a station with none`() {
        val p = station("Two", "A,C", mapOf("acts" to "$awake;$asleep"))
        val at = ServiceHour(0, 3)
        assertEquals("row-blt-2850AD--A|blt-2850AD--C~", prepareSymbol(p, at, emptySet(), rows)["brow"])
        assertTrue(stationVisible(p, at, emptySet()))
        assertFalse(stationVisible(station("Night", "C", mapOf("acts" to asleep)), at, emptySet()))
    }

    @Test
    fun `keeps every station under Full service but still fades what isn't running now`() {
        val night = station("Night", "C", mapOf("acts" to asleep))
        val shown = shownSymbols(listOf(origin to night), SymbolView(fadeAt = ServiceHour(0, 3)), rows) { it }
        assertEquals("row-blt-2850AD--C~", shown.single().second["brow"])
    }

    @Test
    fun `a class switched off takes its stations and their bullets`() {
        val bus = station("Stop", "M15", mapOf("modes" to "bus"))
        assertEquals(emptyList<String>(), shownSymbols(listOf(origin to bus), SymbolView(classesOff = setOf("bus")), rows) { it }.map { it.second["name"] })
        assertEquals(listOf("Stop"), shownSymbols(listOf(origin to bus), SymbolView(), rows) { it }.map { it.second["name"] })
    }

    @Test
    fun `opens the whole complex, as its OSM station or else its first Transitland stop`() {
        assertEquals("/place/node/42?complex=1", stopTargetPath(mapOf("osm" to "node/42", "gtfs_ids" to "f-x:1")))
        assertEquals("/place/provider/transitland/f-x-nyc:A12?complex=1", stopTargetPath(mapOf("gtfs_ids" to "bad;f-x-nyc:A12;f-y:2")))
        assertNull(stopTargetPath(mapOf("name" to "Nowhere")))
    }

    @Test
    fun `wraps a name only when it clearly overruns, and never past its break points`() {
        assertEquals(1, estRows("Short") { 500.0 })
        assertEquals(1, estRows("Unbreakablename") { 3000.0 })
        assertEquals(2, estRows("Long Name Here") { 1500.0 })
        assertEquals(1, estRows("Just Over") { 1100.0 })
    }

    @Test
    fun `folds a symbol's copies from cached zoom levels, not its neighbours`() {
        val seen = SymbolDedup()
        assertNull(seen.earlier("markers|Times Sq-42 St|S", -73.98637533, 40.75634358, 0))
        assertEquals(0, seen.earlier("markers|Times Sq-42 St|S", -73.98636996, 40.75633850, 1))
        assertNull(seen.earlier("markers|Times Sq-42 St|7", -73.98636996, 40.75633850, 2))
        assertNull(seen.earlier("markers|Times Sq-42 St|S", -73.98710489, 40.75527081, 3))
    }

    @Test
    fun `keeps the copy that carries heights`() {
        val flat = mapOf("ftype" to "cat", "label" to "7")
        val raised = flat + ("elevation" to "32.2")
        assertEquals(raised, preferRaised(flat, raised))
        assertEquals(raised, preferRaised(raised, flat))
        assertEquals(flat, preferRaised(flat, flat + ("band" to 13)))
    }

    @Test
    fun `reads a bullet's anchor offsets and drops one it can't place`() {
        val cat = mapOf("ftype" to "cat", "route" to "f2:6", "mode" to "metro", "vec" to "[3.5,-2]", "veclo" to "[1,0]")
        assertEquals(listOf(3.5, -2.0), catAnchors(cat)!!["vec"])
        assertNull(catAnchors(cat + ("veclo" to "nope")))
    }

    @Test
    fun `filters a bullet by its own line's class`() {
        val cat = mapOf("ftype" to "cat", "route" to "M15", "mode" to "bus", "label" to "M15")
        assertEquals(emptyList<LngLat>(), shownSymbols(listOf(origin to cat), SymbolView(classesOff = setOf("bus")), rows) { it }.map { it.first })
        assertEquals("M15", shownSymbols(listOf(origin to cat), SymbolView(), rows) { it }.single().second["routes"])
    }

    private val stops = listOf(-73.99 to 40.75, -73.99 to 40.76, -73.98 to 40.77)

    @Test
    fun `narrows an isolated line to the stations on its running path, its markers to one centred dot`() {
        val on = stops[1] to station("On", "A,C")
        val off = (-73.90 to 40.70) to station("Off", "A")
        val other = stops[0] to station("Other", "E")
        val dot = stops[1] to mapOf("ftype" to "marker", "routes" to "C,A", "route_colors" to "2850ad,0039A6", "dots" to "2850AD@1")
        val shown = shownSymbols(listOf(on, off, other, dot), SymbolView(isolatedRoute = "A", isolatedStops = stops), rows) { it }
        assertEquals(listOf("On", null), shown.map { it.second["name"] })
        assertEquals("dots-0039A6@0", shown[1].second["icon"])
    }

    @Test
    fun `without a running path an isolated line keeps the stations its timetable has awake`() {
        val asleepHere = stops[0] to station("Night", "A", mapOf("acts" to asleep))
        val shown = shownSymbols(listOf(asleepHere, stops[1] to station("Day", "A")), SymbolView(isolatedRoute = "A", fadeAt = ServiceHour(0, 3)), rows) { it }
        assertEquals(listOf("Day"), shown.map { it.second["name"] })
    }

    @Test
    fun `narrows a trip to its legs' stations, and lets a bullet ride between two stops`() {
        val legs = listOf(TripLeg(listOf("A"), stops), TripLeg(listOf("Q"), listOf(stops[2])))
        assertEquals("A", tripLegFor(stops[1], station("S", "A"), legs))
        assertNull(tripLegFor(stops[1], station("Other", "C"), legs))
        val cat = { route: String -> mapOf("ftype" to "cat", "route" to route, "mode" to "metro") }
        assertEquals("A", tripLegFor(-73.99 to 40.755, cat("A"), legs))
        assertNull(tripLegFor(stops[2], cat("Q"), legs))
    }

    @Test
    fun `a drawn route takes the tiles' own stations off the map`() {
        assertEquals(emptyList<Any>(), shownSymbols(listOf(origin to station("S", "A")), SymbolView(drawn = true), rows) { it })
    }

    @Test
    fun `combines every board's lines, looked up by the feed's own stop id`() {
        val merged = mergeStopService(listOf(mapOf("250" to setOf("2", "3")), mapOf("250" to setOf("3"), "251" to setOf("4"))))
        assertEquals(mapOf("250" to setOf("2", "3"), "251" to setOf("4")), merged)
        assertNull(mergeStopService(emptyList()))
        val service = mapOf("250N" to setOf("3"))
        assertEquals(setOf("3"), serviceAt(service, mapOf("gtfs_ids" to "f-dr5r-nyctsubway:250;f-dr5r-nyctsubway:250N")))
        assertNull(serviceAt(service, mapOf("gtfs_ids" to "f-dr5r-nyctsubway:999")))
    }

    @Test
    fun `fades the bullets a board says aren't running, by bare route id, over the timetable`() {
        val hub = station("Hub", "A,f3:C,E", mapOf("acts" to "$asleep;$asleep;$asleep"))
        val shown = shownSymbols(listOf(origin to hub), SymbolView(fadeAt = ServiceHour(0, 3), stopService = mapOf("Hub" to setOf("A", "C"))), rows) { it }
        assertEquals("row-blt-2850AD--A|blt-2850AD--f3:C|blt-2850AD--E~", shown.single().second["brow"])
    }
}
