package app.parchment.lib.directions

import app.parchment.lib.i18n.webTranslate
import app.parchment.types.Coordinates
import java.time.Instant
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The web's trip-timeline, trip-stops, leg-heads-up, maneuver, maneuver-icon and chart-geometry tests. */
class TripPageLibTest {
    private data class Wp(override val role: WaypointRole, val id: String) : TimelineWaypoint

    private fun origin() = Wp(WaypointRole.Origin, "made-origin")
    private fun destination() = Wp(WaypointRole.Destination, "made-destination")
    private fun seg(mode: String, legIndex: Int = 0) = TimelineLeg(mode, legIndex)
    private fun entries(segs: List<TimelineLeg>, wps: List<Wp>) = tripTimelineEntries(segs, wps, ::origin, ::destination, "Stop")

    private fun describe(entry: TimelineEntry<Wp>) = when (entry) {
        is TimelineEntry.Stop -> "wp:${entry.wp.id}@${entry.after}"
        is TimelineEntry.Segment -> "segment:${entry.segmentIndex}"
        is TimelineEntry.PlaceStop -> "place-stop:${entry.stop.segmentIndex}"
        is TimelineEntry.Pickup -> "pickup:${entry.segmentIndex}"
    }

    @Test
    fun `brackets the legs with the requested ends and puts a via at the end of its leg`() {
        val wps = listOf(Wp(WaypointRole.Origin, "a"), Wp(WaypointRole.Via, "b"), Wp(WaypointRole.Destination, "c"))
        val list = entries(listOf(seg("walking", 0), seg("transit", 0), seg("walking", 1)), wps)
        assertEquals(listOf("wp:a@-1", "segment:0", "segment:1", "wp:b@1", "segment:2", "wp:c@2"), list.map(::describe))
    }

    @Test
    fun `makes up the ends a request does not name`() {
        val list = entries(listOf(seg("walking")), emptyList())
        assertEquals(TimelineEntry.Stop(origin(), 0, -1), list.first())
        assertEquals(TimelineEntry.Stop(destination(), 1, 0), list.last())
    }

    @Test
    fun `adds a pickup before a leg on the traveller's own vehicle reached on foot`() {
        val t = Instant.parse("2026-09-09T15:44:00Z")
        val bike = TimelineLeg("cycling", ownership = "personal", vehicle = "Blue bike", startLabel = "Rack", startTime = t)
        val segs = listOf(seg("walking"), bike)
        assertEquals(TimelineEntry.Pickup(1, "cycling", "Blue bike", "Rack", t), pickupBefore(segs, 1))
        assertNull(pickupBefore(segs, 0))
        assertNull(pickupBefore(listOf(seg("driving"), bike), 1))
        assertEquals(listOf("wp", "segment", "pickup", "segment", "wp"), entries(segs, emptyList()).map { describe(it).substringBefore(':') })
    }

    @Test
    fun `nothing is past without a live position, and the destination never is`() {
        val list = entries(listOf(seg("walking"), seg("transit"), seg("walking")), emptyList())
        assertFalse(list.any { isPastEntry(it, null, 3) })
        assertEquals(listOf(true, true, true, false, false), list.map { isPastEntry(it, 2, 3) })
    }

    @Test
    fun `names how a leg is travelled, telling a scooter from a bike`() {
        assertEquals("walking", verbOf("walking", null))
        assertEquals("cycling", verbOf("biking", null))
        assertEquals("scooter", verbOf("cycling", "scooter"))
        assertNull(verbOf("transit", null))
    }

    // trip-stops

    private val rack: JsonObject = buildJsonObject {
        put("id", "osm/node/1")
        put("name", buildJsonObject { put("value", "Rack") })
    }
    private val end = Instant.parse("2026-09-09T15:44:00Z")
    private fun stopSeg(location: Coordinates?, label: String? = null, place: JsonObject? = null) = StopSegment(SegmentEnd(location, label, place), end)

    @Test
    fun `returns the place-bearing boundaries between segments`() {
        val stops = tripPlaceStops(listOf(stopSeg(Coordinates(1.0, 2.0), "Bike parking", rack), stopSeg(Coordinates(3.0, 4.0))), "Stop")
        assertEquals(listOf(TripPlaceStop("0-osm/node/1", 0, rack, "Bike parking", Coordinates(1.0, 2.0), end)), stops)
    }

    @Test
    fun `ignores the last segment, whose end is the destination`() {
        assertEquals(emptyList<TripPlaceStop>(), tripPlaceStops(listOf(stopSeg(Coordinates(3.0, 4.0), place = rack)), "Stop"))
    }

    @Test
    fun `skips boundaries with no place or no location`() {
        val segs = listOf(stopSeg(Coordinates(1.0, 2.0), "Your bike"), stopSeg(null, place = rack), stopSeg(Coordinates(5.0, 6.0), place = rack))
        assertEquals(emptyList<TripPlaceStop>(), tripPlaceStops(segs, "Stop"))
    }

    @Test
    fun `falls back to the place name, then to the fallback label`() {
        assertEquals("Rack", tripPlaceStops(listOf(stopSeg(Coordinates(1.0, 2.0), place = rack), stopSeg(Coordinates(3.0, 4.0))), "Stop")[0].label)
        val unnamed = buildJsonObject { put("id", "osm/node/2") }
        assertEquals("Parada", tripPlaceStops(listOf(stopSeg(Coordinates(1.0, 2.0), place = unnamed), stopSeg(Coordinates(3.0, 4.0))), "Parada")[0].label)
        assertEquals(emptyList<TripPlaceStop>(), tripPlaceStops(null, "Stop"))
    }

    // leg-heads-up

    private fun hazard(kind: String, start: Double, severity: String = "high", endDistance: Double? = null) = RouteHazard(kind, severity, start, endDistance)

    @Test
    fun `keeps only what matters for the mode`() {
        val hazards = listOf(hazard("traffic_signals", 10.0), hazard("stop", 20.0), hazard("steps", 30.0), hazard("toll", 40.0))
        assertEquals(listOf("steps"), legHeadsUp("walking", hazards).map { it.kind })
        assertEquals(listOf("toll"), legHeadsUp("driving", hazards).map { it.kind })
    }

    @Test
    fun `a short push across a curb cut is not worth a chip`() {
        val hazards = listOf(hazard("dismount", 100.0, endDistance = 105.0), hazard("dismount", 400.0, endDistance = 450.0))
        assertEquals(listOf(HeadsUp("dismount", 400.0, 1, "high")), legHeadsUp("cycling", hazards))
    }

    @Test
    fun `one chip per kind, counted, most severe first`() {
        val hazards = listOf(hazard("rail_crossing", 50.0, "medium"), hazard("steep_grade", 80.0, "high", 200.0), hazard("rail_crossing", 300.0, "medium"))
        assertEquals(listOf(HeadsUp("steep_grade", 80.0, 1, "high"), HeadsUp("rail_crossing", 50.0, 2, "medium")), legHeadsUp("biking", hazards))
    }

    // maneuver, maneuver-icon

    @Test
    fun `reads a maneuver's kind from its type and modifier`() {
        val cases = listOf(
            Triple("turn", "left", ManeuverKind.Left),
            Triple("turn", "sharp-right", ManeuverKind.SharpRight),
            Triple("turn", "slight-left", ManeuverKind.SlightLeft),
            Triple("continue", "slight-right", ManeuverKind.KeepRight),
            Triple("continue", "straight", ManeuverKind.Straight),
            Triple("destination", null, ManeuverKind.Arrive),
            Triple("roundabout", null, ManeuverKind.Roundabout),
            Triple("turn", "u-turn", ManeuverKind.UTurn),
            Triple("continue", "slight-left", ManeuverKind.KeepLeft),
            Triple("start", "right", ManeuverKind.Right),
            Triple("board", null, ManeuverKind.Board),
        )
        cases.forEach { (type, modifier, kind) -> assertEquals("$type $modifier", kind, maneuverKind(type, modifier)) }
    }

    @Test
    fun `draws a fork with the way not taken behind it, mirrored for the left`() {
        val right = maneuverIcon(ManeuverKind.KeepRight)
        assertTrue(right.faint != null)
        assertEquals(right.copy(mirrored = true), maneuverIcon(ManeuverKind.KeepLeft))
        assertNull(maneuverIcon(ManeuverKind.SlightRight).faint)
    }

    // chart-geometry

    @Test
    fun `pairs each vertex with its elevation, leaving it null where there is none`() {
        assertEquals(listOf(ChartPoint(1.0, 2.0, 10.0), ChartPoint(3.0, 4.0, 20.0)), chartGeometry(listOf(1.0 to 2.0, 3.0 to 4.0), listOf(10.0, 20.0)))
        assertEquals(listOf(ChartPoint(1.0, 2.0, null)), chartGeometry(listOf(1.0 to 2.0)))
    }

    // saved-trip

    @Test
    fun `savedTripKey matches the same itinerary at the same time and tells others apart`() {
        val request = buildJsonObject {
            put("wp", kotlinx.serialization.json.JsonArray(listOf(JsonPrimitive("40.7,-74.0,Home"), JsonPrimitive("40.8,-73.9,Work, Floor 3"))))
            put("mode", "multi")
        }
        val segments = listOf(SignatureSegment("walking"), SignatureSegment("transit", "A"))
        val key = savedTripKey(request, segments, "2026-12-02T15:00:00Z")
        assertEquals(key, savedTripKey(request, segments.toList(), "2026-12-02T15:00:00Z"))
        assertNotEquals(key, savedTripKey(request, segments, "2026-12-02T15:10:00Z"))
        assertNotEquals(key, savedTripKey(request, listOf(SignatureSegment("transit", "C")), "2026-12-02T15:00:00Z"))
        assertEquals("Home to Work, Floor 3", tripTitle(request, webTranslate()))
    }
}
