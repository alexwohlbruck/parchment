package app.parchment.lib.guidance

import app.parchment.lib.geo.distanceMeters
import app.parchment.types.Coordinates
import app.parchment.types.TimelineSegment
import java.time.Instant
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class RerouteTest {
    private val at = Coordinates(40.7, -73.99)

    private fun seg(mode: String, legIndex: Int = 0, end: JsonObject? = null, extra: Map<String, JsonPrimitive> = emptyMap()) = TimelineSegment(
        id = "s-$mode",
        legIndex = legIndex,
        mode = mode,
        vehicleType = mode,
        startTime = Instant.EPOCH,
        endTime = Instant.EPOCH,
        duration = 0.0,
        distance = 0.0,
        end = end,
        raw = JsonObject(buildMap { put("mode", JsonPrimitive(mode)); end?.let { put("end", it) }; putAll(extra) }),
    )

    private fun place(label: String, lat: Double, lng: Double) = buildJsonObject {
        put("label", label)
        put("location", buildJsonObject { put("lat", lat); put("lng", lng) })
    }

    private fun geometry(vararg points: Coordinates) = buildJsonObject {
        put("geometry", buildJsonArray { points.forEach { p -> add(buildJsonObject { put("lat", p.lat); put("lng", p.lng) }) } })
    }

    @Test
    fun `leads the traveller by a few seconds of travel`() {
        assertEquals(80.0, distanceMeters(at, rerouteOrigin(at, 90.0, 10.0)), 0.5)
    }

    @Test
    fun `stays put when stopped or heading is unknown`() {
        assertEquals(at, rerouteOrigin(at, null, 10.0))
        assertEquals(at, rerouteOrigin(at, 90.0, 0.2))
    }

    @Test
    fun `plans from ahead of the puck, carrying its heading and speed`() {
        val origin = puckOrigin(PuckState(at, 90.0, 0.0, 10.0, true, 0, false))
        assertEquals(RerouteOrigin(rerouteOrigin(at, 90.0, 10.0), 90.0, 10.0), origin)
    }

    @Test
    fun `replaces the current segment and keeps those after it`() {
        val leg = listOf(seg("walking"), seg("driving"), seg("walking"))
        val result = spliceReroute(leg, 1, geometry(Coordinates(1.0, 1.0)))
        assertEquals(listOf("driving", "walking"), result.map { it.mode })
        assertEquals(listOf(Coordinates(1.0, 1.0)), result[0].geometry)
    }

    @Test
    fun `drops the lanes drawn from the replaced geometry`() {
        val laned = seg("driving").let { it.copy(raw = JsonObject(it.raw + ("laneGeometry" to JsonObject(emptyMap())) + ("lanePlan" to JsonArray(emptyList())))) }
        val result = spliceReroute(listOf(laned), 0, geometry(Coordinates(1.0, 1.0)))
        assertFalse("laneGeometry" in result[0].raw)
        assertFalse("lanePlan" in result[0].raw)
    }

    @Test
    fun `ends this leg at the stop and carries the rest on`() {
        val segments = listOf(seg("driving", end = place("Home", 0.0, 0.0)), seg("walking", end = place("Door", 0.0, 0.0)))
        val stop = AddedStop("Cafe", Coordinates(1.0, 2.0))
        val split = splitAtStop(segments, 0, geometry(), geometry(stop.location), stop)!!
        assertEquals(1, split.leg.size)
        assertEquals(place("Cafe", 1.0, 2.0), split.leg[0].end)
        assertEquals(listOf("Home", "Door"), split.continuation.map { (it.end?.get("label") as JsonPrimitive).content })
        assertEquals(listOf(stop.location), split.continuation[0].geometry)
    }

    @Test
    fun `takes the leg index of the segment replaced and ends where the leg did`() {
        val home = place("Home", 0.0, 0.0)
        val old = listOf(seg("walking", legIndex = 2), seg("transit", legIndex = 2, end = home))
        val leg = adoptItinerary(old, 0, listOf(seg("walking"), seg("transit")))
        assertEquals(listOf(2, 2), leg.map { it.legIndex })
        assertEquals(home, leg[1].end)
        assertNull(leg[0].end)
    }

    private val door = place("Bakery", 2.0, 2.0)
    private val lot = AddedStop("Deck", Coordinates(1.0, 1.0))
    private val toLot = geometry(Coordinates(0.0, 0.0), lot.location)
    private val walk = geometry(lot.location, Coordinates(2.0, 2.0))

    @Test
    fun `ends a drive to the door at the lot and walks on to the door`() {
        val result = parkAndWalk(listOf(seg("driving", legIndex = 1, end = door)), 0, toLot, walk, lot)
        assertEquals(listOf("driving", "walking"), result.map { it.mode })
        assertEquals(place("Deck", 1.0, 1.0), result[0].end)
        assertEquals(1, result[1].legIndex)
        assertEquals(door, result[1].end)
        assertEquals(listOf(lot.location, Coordinates(2.0, 2.0)), result[1].geometry)
    }

    @Test
    fun `replaces the walk from a lot the leg already parks at`() {
        val leg = listOf(seg("driving", end = place("Far lot", 0.0, 0.0)), seg("walking", end = door), seg("transit"))
        val result = parkAndWalk(leg, 0, toLot, walk, lot)
        assertEquals(listOf("driving", "walking", "transit"), result.map { it.mode })
        assertEquals(door, result[1].end)
    }

    @Test
    fun `does not carry the drive onto the walk`() {
        val leg = listOf(seg("driving", end = door, extra = mapOf("drivingSide" to JsonPrimitive("left"))))
        assertFalse("drivingSide" in parkAndWalk(leg, 0, toLot, walk, lot)[1].raw)
    }

    @Test
    fun `swaps in the shorter ride and the walk from its stop, timed from when it gets in`() {
        val home = place("Home", 2.0, 2.0)
        val leg = listOf(seg("walking"), seg("transit").copy(lineName = "4"), seg("walking", end = home).copy(duration = 120.0))
        val ride = seg("transit").copy(lineName = "2", endTime = Instant.ofEpochMilli(60_000))
        val patch = JsonObject(geometry(Coordinates(1.0, 1.0), Coordinates(2.0, 2.0)) + ("duration" to JsonPrimitive(420)))
        val result = alightEarly(leg, 1, ride, patch)!!
        assertEquals(listOf("walking", "2", "walking"), result.map { it.lineName ?: it.mode })
        assertEquals(420.0, result[2].duration, 0.0)
        assertEquals(home, result[2].end)
        assertEquals(Instant.ofEpochMilli(480_000), result[2].endTime)
    }

    @Test
    fun `only when a walk to the end follows the ride`() {
        val leg = listOf(seg("walking"), seg("transit"), seg("walking"))
        assertNull(alightEarly(leg.take(2), 1, leg[1], JsonObject(emptyMap())))
        assertNull(alightEarly(leg + leg[1], 1, leg[1], JsonObject(emptyMap())))
    }
}
