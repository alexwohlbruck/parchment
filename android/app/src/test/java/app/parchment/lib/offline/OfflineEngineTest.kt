package app.parchment.lib.offline

import app.parchment.lib.offline.search.PackagePlaces
import app.parchment.lib.offline.search.PlaceIndex
import app.parchment.lib.offline.streets.StreetGraph
import app.parchment.lib.offline.streets.StreetGraph.Profile
import app.parchment.lib.offline.streets.StreetRouter
import app.parchment.lib.offline.transit.OfflineStopBoard
import app.parchment.lib.offline.transit.Raptor
import app.parchment.lib.offline.transit.Timetable
import app.parchment.lib.search.tokenize
import app.parchment.types.Coordinates
import app.parchment.types.PackagePlace
import app.parchment.types.StreetFlags
import app.parchment.types.StreetsPackage
import app.parchment.types.TimetablePackage
import java.time.Instant
import kotlin.math.hypot
import kotlin.math.roundToLong
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Ports of the web's place-index, street-router, raptor and offline-trips tests, on its offline fixtures.

internal object OfflineFixture {
    const val BOTH = StreetFlags.FOOT or StreetFlags.BIKE
    const val D = 0.001
    const val ZONE = "America/New_York"

    fun streets(nodes: List<Pair<Double, Double>>, edges: List<Triple<Pair<Int, Int>, Int, String?>>): StreetsPackage {
        val names = mutableListOf<String>()
        val encoded = mutableListOf<Long>()
        var px = 0L
        var py = 0L
        for ((lng, lat) in nodes) {
            val x = (lng * 1e6).roundToLong()
            val y = (lat * 1e6).roundToLong()
            encoded += listOf(x - px, y - py)
            px = x
            py = y
        }
        val flat = edges.flatMap { (ends, flags, name) ->
            val (from, to) = ends
            val a = nodes[from]
            val b = nodes[to]
            val metres = hypot((b.first - a.first) * 84_000, (b.second - a.second) * 111_000)
            val index = name?.let { n -> names.indexOf(n).takeIf { it >= 0 } ?: names.size.also { names += n } } ?: -1
            listOf(from.toLong(), to.toLong(), (metres * 10).roundToLong(), flags.toLong(), index.toLong(), 0L)
        }
        return StreetsPackage(1, listOf(-1.0, -1.0, 1.0, 1.0), encoded, flat, emptyList(), names)
    }

    val plus = streets(
        listOf(0.0 to 0.0, D to 0.0, 2 * D to 0.0, D to D),
        listOf(
            Triple(0 to 1, BOTH, "Main St"), Triple(1 to 2, BOTH, "Main St"),
            Triple(1 to 3, StreetFlags.FOOT or StreetFlags.BIKE or StreetFlags.BIKE_BACKWARD_ONLY, "Oak Ave"),
        ),
    )

    fun t(h: Int, m: Int = 0) = h * 3600 + m * 60
    private fun delta(times: List<Int>) = times.mapIndexed { i, v -> if (i > 0) v - times[i - 1] else v }

    fun timetable(stopLng: (Int) -> Double = { it * D }) = TimetablePackage(
        version = 1, bounds = listOf(-1.0, -1.0, 1.0, 1.0), startDate = "20261123", days = 2, feeds = listOf(TimetablePackage.Feed("f", ZONE)),
        stops = listOf("West", "Middle", "East").mapIndexed { i, name -> TimetablePackage.Stop(0, "s$i", name, stopLng(i), 0.0) },
        routes = listOf(
            TimetablePackage.Route(0, "A", "A", "", 1, "0039A6"), TimetablePackage.Route(0, "B", "B", "", 3), TimetablePackage.Route(0, "C", "C", "", 3),
        ),
        patterns = listOf(
            TimetablePackage.Pattern(0, "Middle", stops = listOf(0, 1)), TimetablePackage.Pattern(1, "East", stops = listOf(1, 2)),
            TimetablePackage.Pattern(2, "East", stops = listOf(0, 2)),
        ),
        trips = listOf(
            TimetablePackage.Trip(0, "a1", 0b11, delta(listOf(t(9), t(9), t(9, 10), t(9, 10)))),
            TimetablePackage.Trip(1, "b1", 0b11, delta(listOf(t(9, 5), t(9, 5), t(9, 20), t(9, 20)))),
            TimetablePackage.Trip(1, "b2", 0b11, delta(listOf(t(9, 15), t(9, 15), t(9, 30), t(9, 30)))),
            TimetablePackage.Trip(2, "c1", 0b10, delta(listOf(t(9), t(9), t(9, 12), t(9, 12)))),
        ),
    )

    fun place(id: String, name: String, lng: Double = 0.0, category: String = "amenity/cafe") = PackagePlace(id, name, category, lng, 0.0)
}

class PlaceIndexTest {
    private val index = PlaceIndex(
        listOf(
            OfflineFixture.place("node/1", "Joe Coffee", lng = 0.05), OfflineFixture.place("node/2", "Joe Coffee"), OfflineFixture.place("node/3", "Coffee Joe"),
            OfflineFixture.place("way/4", "Broadway", category = "highway/primary"), OfflineFixture.place("way/5", "Broadway", lng = 0.001, category = "highway/primary"),
        ),
    )

    @Test fun `ranks the exact name first and the nearer of two`() {
        assertEquals(listOf("node/2", "node/1", "node/3"), index.search("joe coff", Coordinates(0.0, 0.0)).map { it.id })
    }

    @Test fun `keeps one stretch of a street per neighbourhood`() {
        assertEquals(listOf("way/4"), index.search("broadway").map { it.id })
    }

    @Test fun `tokenizes without case or accents`() {
        assertEquals(listOf("cafe", "de", "flore"), tokenize("Café de Flore!"))
    }
}

class PackagePlacesTest {
    private val stop = PackagePlace(
        "stop/f/s1", "7th St", "public_transport/station", -80.84, 35.22,
        address = PackagePlace.Address("1", "Main St", city = "Charlotte", state = "NC", postcode = "28202"),
        transit = PackagePlace.Transit("f", "s1", listOf(PackagePlace.TransitRoute("Blue", type = 0), PackagePlace.TransitRoute("Gold", type = 0))),
    )

    @Test fun `maps ids both ways`() {
        assertEquals("osm/way/9", PackagePlaces.placeId(OfflineFixture.place("way/9", "Park")))
        assertEquals("stop/f/s1", PackagePlaces.placeId(stop))
        assertEquals("node/1", PackagePlaces.rowId("osm/node/1"))
        assertEquals("stop/f/s1", PackagePlaces.rowId("stop/f/s1"))
        assertNull(PackagePlaces.rowId("pelias/abc"))
    }

    @Test fun `describes stops by their lines and others by address`() {
        assertEquals("Blue · Gold", PackagePlaces.result(stop).description)
        assertEquals("1 Main St, Charlotte, NC 28202", PackagePlaces.result(OfflineFixture.place("way/9", "Park").copy(address = stop.address)).description)
    }

    @Test fun `gives stops a departures widget`() {
        val widget = PackagePlaces.place(stop).widgets?.single()
        assertEquals("transit", widget?.type)
        assertEquals(JsonPrimitive("s1"), widget?.params?.get("stopId"))
        assertNull(PackagePlaces.place(OfflineFixture.place("node/1", "Cafe")).widgets)
    }
}

class StreetRouterTest {
    private val graph = StreetGraph(OfflineFixture.plus)

    @Test fun `snaps and walks the streets between`() {
        val from = graph.nearestNode(-0.0001, 0.0, Profile.Walking)!!
        val to = graph.nearestNode(OfflineFixture.D, OfflineFixture.D + 0.0001, Profile.Walking)!!
        val path = StreetRouter.shortestPath(graph, from, to, Profile.Walking)!!
        assertEquals(listOf(0, 2), path.steps.map { it.edge })
        assertTrue(path.distance > 150)
    }

    @Test fun `takes a one-way the wrong way only when nothing else connects`() {
        assertNull(StreetRouter.travelTimes(graph, 0, Profile.Cycling, 3600.0)[3])
        assertNotNull(StreetRouter.travelTimes(graph, 3, Profile.Cycling, 3600.0)[0])
        assertEquals(listOf(0, 2), StreetRouter.shortestPath(graph, 0, 3, Profile.Cycling)?.steps?.map { it.edge })
    }

    @Test fun `names a turn where the street changes`() {
        val steps = StreetRouter.maneuvers(graph, StreetRouter.shortestPath(graph, 0, 3, Profile.Walking)!!, Profile.Walking)
        assertEquals(listOf("start", "turn", "destination"), steps.map { it.type })
        assertEquals(listOf(null, "left", null), steps.map { it.modifier })
        assertEquals(listOf("Main St", "Oak Ave", null), steps.map { it.streetName })
    }
}

class OfflineTransitTest {
    private val tt = Timetable(OfflineFixture.timetable())
    private val day0 = Timetable.localMidnight("20261123", OfflineFixture.ZONE).toDouble()

    @Test fun `reads local midnight in the feed zone`() {
        assertEquals("2026-11-23T05:00:00Z", Instant.ofEpochSecond(day0.toLong()).toString())
    }

    @Test fun `changes lines catching the first onward run`() {
        val journey = Raptor.plan(tt, Raptor.Query(listOf(0 to 0.0), listOf(2 to 0.0), day0 + OfflineFixture.t(8, 50))).last()
        assertEquals(listOf("a1", "b2"), journey.legs.filterIsInstance<Raptor.Leg.Ride>().map { tt.pkg.trips[it.run.trip].tripId })
        assertEquals(day0 + OfflineFixture.t(9, 30), journey.arrive, 0.0)
    }

    @Test fun `runs trips only on their service days`() {
        val monday = Raptor.plan(tt, Raptor.Query(listOf(0 to 0.0), listOf(2 to 0.0), day0 + OfflineFixture.t(8, 50)))
        val tuesday = Raptor.plan(tt, Raptor.Query(listOf(0 to 0.0), listOf(2 to 0.0), day0 + 86_400 + OfflineFixture.t(8, 50)))
        assertEquals(2, monday.last().rides)
        assertEquals(1, tuesday.first().rides)
        assertEquals(day0 + 86_400 + OfflineFixture.t(9, 12), tuesday.first().arrive, 0.0)
    }

    @Test fun `lists departures soonest first, skipping lines that end here`() {
        val board = tt.departures(1, day0.toLong() + OfflineFixture.t(9), 2)
        assertEquals(listOf("b1", "b2"), board.map { tt.pkg.trips[it.run.trip].tripId })
    }

    @Test fun `builds a board in the online shape`() {
        val info = OfflineStopBoard.board(tt, 1, day0.toLong() + OfflineFixture.t(9))!!
        assertEquals(listOf("East", "East"), info.departures.map { it.headsign })
        assertEquals(false, info.departures.first().realTime)
        assertEquals(2, OfflineStopBoard.findStop(tt, OfflineStopBoard.Query("f", "s2")))
        assertNull(OfflineStopBoard.findStop(tt, OfflineStopBoard.Query("f", "nope")))
    }
}

class OfflineTripsTest {
    private val region = run {
        val graph = StreetGraph(OfflineFixture.plus)
        val timetable = Timetable(OfflineFixture.timetable { it * 0.05 })
        OfflineTrips.Region("r", graph, timetable, OfflineTrips.stopNodes(graph, timetable))
    }
    private val departAfter = (Timetable.localMidnight("20261123", OfflineFixture.ZONE) + OfflineFixture.t(8, 55)) * 1000

    @Test fun `plans a transit trip shaped like the online planner`() {
        val response = OfflineTrips.plan(listOf(region), OfflineTrips.Request(Coordinates(0.0, -0.0002), Coordinates(0.0, 0.1002), "transit", departAfter))!!
        val segments = response["trips"]!!.jsonArray.map { it.jsonObject["trip"]!!.jsonObject["segments"]!!.jsonArray }
            .first { list -> list.any { it.jsonObject["mode"]?.jsonPrimitive?.content == "transit" } }
        val ride = segments.first { it.jsonObject["mode"]?.jsonPrimitive?.content == "transit" }.jsonObject
        val route = ride["details"]!!.jsonObject["transitDetails"]!!.jsonObject["route"]!!.jsonObject
        assertEquals("A", route["shortName"]?.jsonPrimitive?.content)
        assertEquals("subway", route["type"]?.jsonPrimitive?.content)
        assertEquals("0039A6", route["color"]?.jsonPrimitive?.content)
        assertEquals(JsonObject(mapOf("lat" to JsonPrimitive(0.0), "lng" to JsonPrimitive(0.0))), ride["geometry"]!!.jsonArray.first())
        assertEquals("origin", segments.first().jsonObject["start"]!!.jsonObject["type"]?.jsonPrimitive?.content)
        assertEquals("destination", segments.last().jsonObject["end"]!!.jsonObject["type"]?.jsonPrimitive?.content)
        assertEquals(JsonArray(listOf(JsonPrimitive("offline"))), response["metadata"]!!.jsonObject["providers"])
    }

    @Test fun `maps into directions trips with worded steps`() {
        val response = OfflineTrips.plan(listOf(region), OfflineTrips.Request(Coordinates(0.0, -0.0002), Coordinates(0.0, 0.1002), "transit", departAfter))!!
        val trips = app.parchment.lib.directions.tripsResponse(response, emptyList()).trips
        assertTrue(trips.any { trip -> trip.segments.any { it.mode == "transit" } })
        val walk = OfflineTrips.plan(
            listOf(region), OfflineTrips.Request(Coordinates(0.0, -0.0001), Coordinates(OfflineFixture.D + 0.0001, OfflineFixture.D), "walking", departAfter),
        )!!
        val worded = app.parchment.services.directions.worded(walk) { key, _, _ -> key }
        val text = worded["trips"]!!.jsonArray.first().jsonObject["trip"]!!.jsonObject["segments"]!!.jsonArray.first().jsonObject["instructions"]!!
            .jsonArray.first().jsonObject["text"]!!.jsonPrimitive.content
        assertTrue(text.isNotEmpty())
    }

    @Test fun `finds nothing outside every saved area`() {
        val far = Coordinates(5.0, 5.0)
        assertNull(OfflineTrips.plan(listOf(region), OfflineTrips.Request(far, far, "walking", System.currentTimeMillis())))
    }

    @Test fun `walks and rides`() {
        val response = OfflineTrips.plan(
            listOf(region), OfflineTrips.Request(Coordinates(0.0, -0.0001), Coordinates(OfflineFixture.D + 0.0001, OfflineFixture.D), "multi", System.currentTimeMillis()),
        )!!
        val modes = response["trips"]!!.jsonArray.map { it.jsonObject["trip"]!!.jsonObject["segments"]!!.jsonArray.first().jsonObject["mode"]!!.jsonPrimitive.content }
        assertTrue(modes.containsAll(listOf("walking", "biking")))
    }
}
