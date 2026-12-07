package app.parchment.lib.directions

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedTripTest {
    private val request = Json.parseToJsonElement("""{"wp":["40.7,-74.0,Home","40.8,-73.9,Work, Floor 3"],"mode":"multi","sig":"a"}""").jsonObject
    private val start = "2026-12-02T15:00:00Z"
    private val segments = listOf(SignatureSegment("walking"), SignatureSegment("transit", lineName = "A"))

    @Test
    fun dropsTheSnapshotAndSavedTripAddresses() {
        val withCopies = JsonObject(request + Json.parseToJsonElement("""{"pt":"abc","st":"def"}""").jsonObject)
        assertEquals(request, tripRequestQuery(withCopies))
    }

    @Test
    fun keepsASingleWaypointListAList() {
        assertTrue(tripRequestQuery(Json.parseToJsonElement("""{"wp":["1,2"]}""").jsonObject)["wp"] is JsonArray)
    }

    @Test
    fun keysMatchTheSameItineraryAndTellOthersApart() {
        assertEquals(savedTripKey(request, segments, start), savedTripKey(request, segments.toList(), start))
        assertNotEquals(savedTripKey(request, segments, start), savedTripKey(request, segments, "2026-12-02T15:10:00Z"))
        assertNotEquals(savedTripKey(request, segments, start), savedTripKey(request, listOf(SignatureSegment("transit", lineName = "C")), start))
    }

    @Test
    fun endpointsReadTheFirstAndLastLabels() {
        assertEquals(TripEndpoints("Home", "Work, Floor 3"), tripEndpoints(request))
    }

    @Test
    fun aSavedTripOpensItsTripPageNamingTheStoredCopy() {
        val body = parseSavedTripBody(Json.parseToJsonElement("""{"request":$request,"trip":{"id":"t9","startTime":"$start","endTime":"2026-12-02T15:40:00Z","segments":[]}}"""))!!
        val route = savedTripRoute(body, "saved-1")
        assertEquals("t9", route.id)
        assertEquals(listOf("40.7,-74.0,Home", "40.8,-73.9,Work, Floor 3"), route.query.wp)
        assertEquals("multi", route.query.mode)
        assertEquals("a", route.sig)
        assertEquals("saved-1", route.st)
    }

    @Test
    fun aBodyWithoutTripTimesIsUnreadable() {
        assertNull(parseSavedTripBody(Json.parseToJsonElement("""{"request":{},"trip":{"id":"t"}}""")))
    }
}
