package app.parchment.lib.directions

import app.parchment.types.AttributedValue
import app.parchment.types.Coordinates
import app.parchment.types.Place
import app.parchment.types.Waypoint
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The web's trip-response.test.ts, plus the lenient decode of the planner's answer. */
class TripResponseTest {
    private fun json(text: String) = Json.parseToJsonElement(text).jsonObject

    private fun segment(extra: String = "") = """
        {"mode":"driving","startTime":"2026-10-25T12:00:00Z","endTime":"2026-10-25T12:10:00Z","duration":600,"distance":5000,
         "geometry":[{"lat":0,"lng":0},{"lat":0,"lng":1,"elevation":12}],"instructions":[]$extra}
    """.trimIndent()

    private fun candidate(segments: List<String>, extraTrip: String = "") = json(
        """{"rank":1,"trip":{"requestId":"r","segments":[${segments.joinToString(",")}],"tripStats":{"totalDuration":600,"totalDistance":5000},
            "earliestStartTime":"2026-10-25T12:00:00Z","latestEndTime":"2026-10-25T12:10:00Z"$extraTrip}}""",
    )

    @Test
    fun `keeps the lanes a driven segment was planned with`() {
        val mapped = mapCandidate(candidate(listOf(segment(""","drivingSide":"left","lanePlan":[{"instruction":1,"lanes":[]}]"""))), 0).segments.single()
        assertEquals("left", mapped.raw["drivingSide"]!!.jsonPrimitive.content)
        assertTrue("lanePlan" in mapped.raw)
        assertEquals(listOf(Coordinates(0.0, 0.0), Coordinates(0.0, 1.0)), mapped.geometry)
    }

    @Test
    fun `flattens multimodal segments and reads transit details`() {
        val ride = segment(""","mode":"transit","details":{"transitDetails":{"shortName":"M22","headsign":"Lower East Side","route":{"type":"bus","color":"0039A6"},"stops":[{"name":"a"},{"name":"b"},{"name":"c"}]}}""")
            .replaceFirst("\"mode\":\"driving\",", "")
        val walk = segment().replace("\"driving\"", "\"walking\"")
        val trip = mapCandidate(candidate(listOf(segment(""","details":{"multimodalSegments":[$walk,$ride]}""").replace("\"driving\"", "\"multi\""))), 0)
        assertEquals(listOf("walking", "transit"), trip.segments.map { it.mode })
        val transit = trip.segments[1]
        assertEquals("M22", transit.lineName)
        assertEquals("Lower East Side", transit.headsign)
        assertEquals("bus", transit.routeType)
        assertEquals("0039A6", transit.lineColor)
        assertEquals("r-0", trip.id)
        assertTrue(trip.isRecommended)
    }

    @Test
    fun `ends each leg at its waypoint's place`() {
        val cafe = Place(id = "osm/node/1", name = AttributedValue<String?>("Cafe"))
        val trip = mapCandidate(
            candidate(
                listOf(
                    segment(""","segmentIndex":0,"legIndex":0,"end":{"label":"Parking"}"""),
                    segment(""","segmentIndex":1,"legIndex":0,"end":{"label":"Cafe"}"""),
                    segment(""","segmentIndex":2,"legIndex":1,"end":{"label":"Home","place":{"id":"osm/way/9"}}"""),
                ),
            ),
            0,
            listOf(null, cafe, Place(id = "osm/node/2")),
        )
        assertEquals(listOf(null, "osm/node/1", "osm/way/9"), trip.segments.map { (it.end?.get("place") as? JsonObject)?.get("id")?.jsonPrimitive?.content })
    }

    @Test
    fun `carries the departure profile through`() {
        val trip = mapCandidate(candidate(listOf(segment()), ""","departureProfile":{"runs":[],"plannedRunIndex":0}"""), 0)
        assertEquals(json("""{"runs":[],"plannedRunIndex":0}"""), trip.departureProfile)
    }

    @Test
    fun `reads cost and canonical modes, and survives fields of the wrong type`() {
        val trip = mapCandidate(
            json(
                """{"trip":{"segments":[{"mode":"biking","duration":"slow","geometry":"polyline"}],
                    "tripStats":{"totalDuration":900,"totalDistance":4000,"totalCost":{"value":2.5,"currency":"EUR"}}}}""",
            ),
            3,
        )
        assertEquals("cycling", trip.mode)
        assertEquals(4, trip.rank)
        assertEquals(0.0, trip.segments.single().duration, 0.0)
        assertEquals(emptyList<Coordinates>(), trip.segments.single().geometry)
        assertEquals(2.5, trip.cost!!.amount, 0.0)
        assertEquals("EUR", trip.cost!!.currency)
    }

    @Test
    fun `names planned stops by their place, else the server's label`() {
        val data = json(
            """{"request":{"waypoints":[{"label":"Server A"},{"label":"Server B"}]},"trips":[${candidate(listOf(segment()))}],"metadata":{"processingTime":1}}""",
        )
        val stops = listOf(Waypoint(Coordinates(1.0, 2.0)), Waypoint(Coordinates(3.0, 4.0), Place(id = "osm/node/5", name = AttributedValue<String?>("Stadium"))))
        val response = tripsResponse(data, stops)
        assertEquals(listOf("Server A", "Stadium"), response.waypoints.map { it.name })
        assertEquals("2026-10-25T12:00:00Z", response.earliestStart.toString())
        assertEquals(1, response.trips.size)
        assertNull(response.trips.single().cost)
    }

    @Test
    fun `reads back a stored trip, from this app or in the web's shape`() {
        val ride = segment(""","mode":"transit","details":{"transitDetails":{"shortName":"M22","headsign":"Lower East Side","route":{"type":"bus"},"stops":[{"name":"a"},{"name":"b"},{"name":"c"}]}}""")
            .replaceFirst("\"mode\":\"driving\",", "")
        val trip = mapCandidate(candidate(listOf(ride)), 0)
        val back = tripOptionFromJson(trip.toJson())!!
        assertEquals(trip.copy(segments = back.segments), back)
        assertEquals("M22", back.segments.single().lineName)
        assertEquals(listOf("b"), legDetail(back.segments.single()).intermediateStops.map { it.name })

        val web = json(
            """{"id":"w-0","summary":{"totalDuration":60,"totalDistance":80},"startTime":"2026-10-25T12:00:00.000Z","endTime":"2026-10-25T12:01:00.000Z",
                "rank":1,"cost":{"total":{"amount":1.5,"currency":"EUR"}},"segments":[{"id":"segment-0","mode":"transit","legIndex":0,
                "startTime":"2026-10-25T12:00:00.000Z","endTime":"2026-10-25T12:01:00.000Z","duration":60,"distance":80,"lineName":"Q",
                "transitDetails":{"shortName":"Q","departureStop":{"name":"Canal St","platformCode":"2"}}}]}""",
        )
        val read = tripOptionFromJson(web)!!
        assertEquals(60.0, read.totalDuration, 0.0)
        assertEquals("EUR", read.cost?.currency)
        assertEquals("Q", read.segments.single().lineName)
        assertEquals(TransitStop("Canal St", "2"), legDetail(read.segments.single()).departureStop)
    }
}
