package app.parchment.lib.directions

import app.parchment.services.directions.PlanCache
import app.parchment.services.directions.planCacheKey
import app.parchment.types.Coordinates
import app.parchment.types.TripsResponse
import app.parchment.types.Waypoint
import app.parchment.types.WaypointTimeConstraint
import app.parchment.types.WaypointTimeMode
import java.time.Instant
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** The web's trip-request.test.ts and plan-cache rules. */
class TripRequestTest {
    private fun at(lat: Double, lng: Double) = Waypoint(Coordinates(lat, lng))

    private val inputs = TripRequestInputs(
        selectedMode = "multi",
        sort = "balanced",
        excludedModes = listOf("ferry"),
        routingPreferences = buildJsonObject { put("avoidHills", true) },
        departureTime = null,
        originMotion = StartMotion(heading = 90, speed = 3.0),
        requestId = "r1",
    )

    @Test
    fun `the key changes with any input that changes the plan and skips unplaced stops`() {
        fun key(sort: String = "balanced", departure: String? = null) =
            tripRequestKey(listOf(at(1.0, 2.0), Waypoint(), at(3.0, 4.0)), "multi", sort, listOf("ferry", "bus"), departure, buildJsonObject { put("a", 1) })
        assertEquals("1,2;3,4|multi|balanced|ferry,bus||{\"a\":1}", key())
        assertEquals("1,2;3,4|multi|balanced|ferry,bus|T|{\"a\":1}", key(departure = "T"))
        assertNotEquals(key(), key(sort = "fastest"))
    }

    @Test
    fun `labels ends and vias, and leaves the default sort and leave-now unsaid`() {
        val request = tripRequest(listOf(at(1.0, 2.0), at(3.0, 4.0), at(5.0, 6.0)), inputs)
        assertEquals(listOf("origin", "via", "destination"), request["waypoints"]!!.jsonArray.map { it.jsonObject["type"]!!.jsonPrimitive.content })
        assertFalse("sortPreference" in request)
        assertFalse("preferredDepartureTime" in request)
        assertFalse("heading" in request["waypoints"]!!.jsonArray[0].jsonObject)
    }

    @Test
    fun `sends motion only for a trip that starts at the current location`() {
        val request = tripRequest(listOf(currentLocationWaypoint(1.0, 2.0), currentLocationWaypoint(3.0, 4.0)), inputs.copy(sort = "fastest", departureTime = "T"))
        val (origin, destination) = request["waypoints"]!!.jsonArray.map { it.jsonObject }
        assertEquals(90, origin["heading"]!!.jsonPrimitive.content.toInt())
        assertEquals(3.0, origin["speed"]!!.jsonPrimitive.content.toDouble(), 0.0)
        assertEquals("Current location", origin["label"]!!.jsonPrimitive.content)
        assertFalse("heading" in destination)
        assertEquals("fastest", request["sortPreference"]!!.jsonPrimitive.content)
        assertEquals("T", request["preferredDepartureTime"]!!.jsonPrimitive.content)
    }

    @Test
    fun `arrive by goes on the destination, never as a preferred arrival time`() {
        val request = tripRequest(listOf(at(1.0, 2.0), at(3.0, 4.0)), inputs.copy(arriveBy = "2026-12-08T14:00:00Z"))
        val waypoints = request["waypoints"]!!.jsonArray.map { it.jsonObject }
        assertEquals("2026-12-08T14:00:00Z", waypoints[1]["arriveBy"]!!.jsonPrimitive.content)
        assertFalse("arriveBy" in waypoints[0])
        assertFalse("preferredArrivalTime" in request)
        assertFalse("preferredDepartureTime" in request)
    }

    @Test
    fun `the plan cache ignores the request id, vehicles and the origin's motion`() {
        val a = tripRequest(listOf(currentLocationWaypoint(1.0, 2.0), at(3.0, 4.0)), inputs)
        val b = tripRequest(listOf(currentLocationWaypoint(1.0, 2.0), at(3.0, 4.0)), inputs.copy(requestId = "r2", originMotion = StartMotion(heading = 180)))
        assertEquals(planCacheKey(a), planCacheKey(b))
        assertNotEquals(planCacheKey(a), planCacheKey(tripRequest(listOf(at(1.0, 2.0), at(3.0, 5.0)), inputs)))
    }

    @Test
    fun `the plan cache holds the latest plan until it goes stale`() {
        var now = 0L
        val cache = PlanCache { now }
        val response = TripsResponse(emptyList(), emptyList(), Instant.EPOCH, Instant.EPOCH)
        cache.write("k", response)
        now = 60_000
        assertSame(response, cache.read("k", 120_000))
        assertNull(cache.read("other", 120_000))
        now = 121_000
        assertNull(cache.read("k", 120_000))
    }

    @Test
    fun `the request carries the excluded modes and the preferences as given`() {
        val request = tripRequest(listOf(at(1.0, 2.0), at(3.0, 4.0)), inputs)
        assertEquals(JsonArray(listOf(JsonPrimitive("ferry"))), request["excludedModes"])
        assertEquals(JsonArray(emptyList()), request["availableVehicles"])
        assertEquals(buildJsonObject { put("avoidHills", true) }, request["routingPreferences"] as JsonObject)
    }

    @Test
    fun `sends each stop's time and stay, and the vehicle held between legs`() {
        val stay = WaypointTimeConstraint(WaypointTimeMode.DepartAfter, "T1", dwellTime = 30)
        val deadline = WaypointTimeConstraint(WaypointTimeMode.ArriveBy, "T2")
        val request = tripRequest(
            listOf(at(1.0, 2.0), at(3.0, 4.0).copy(timeConstraint = stay), at(5.0, 6.0).copy(timeConstraint = deadline)),
            inputs.copy(heldVehicle = JsonNull),
        )
        val (_, via, destination) = request["waypoints"]!!.jsonArray.map { it.jsonObject }
        assertEquals("T1", via["departAfter"]!!.jsonPrimitive.content)
        assertEquals(30, via["dwellTime"]!!.jsonPrimitive.content.toInt())
        assertEquals("T2", destination["arriveBy"]!!.jsonPrimitive.content)
        assertEquals(JsonNull, request["heldVehicle"])
        assertFalse("heldVehicle" in tripRequest(listOf(at(1.0, 2.0), at(3.0, 4.0)), inputs))
    }
}
