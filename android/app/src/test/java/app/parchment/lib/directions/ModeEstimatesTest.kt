package app.parchment.lib.directions

import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The web's mode-estimates.test.ts. */
class ModeEstimatesTest {
    private val a = Coordinates(40.75361, -73.98321)
    private val b = Coordinates(40.6782, -73.9442)

    @Test
    fun `the key absorbs a few metres of location jitter`() {
        assertEquals(travelTimesKey(listOf(a, b), null, "{}"), travelTimesKey(listOf(Coordinates(40.75362, -73.98322), b), null, "{}"))
    }

    @Test
    fun `the key tells apart stop order, departure and preferences`() {
        val key = travelTimesKey(listOf(a, b), null, "{}")
        assertNotEquals(key, travelTimesKey(listOf(b, a), null, "{}"))
        assertNotEquals(key, travelTimesKey(listOf(a, b), "2026-11-14T09:00:00Z", "{}"))
        assertNotEquals(key, travelTimesKey(listOf(a, b), null, """{"walking":{"walkingSpeed":6}}"""))
    }

    @Test
    fun `the lead trip is the recommended one, else the first, else none`() {
        data class T(val seconds: Int, val recommended: Boolean = false)
        val first = T(900)
        val recommended = T(1200, true)
        assertEquals(recommended, leadTrip(listOf(first, recommended)) { it.recommended })
        assertEquals(first, leadTrip(listOf(first, T(600))) { it.recommended })
        assertNull(leadTrip(emptyList<T>()) { it.recommended })
    }

    @Test
    fun `prefers a planned time over an estimate`() {
        assertEquals(TravelTime.Ready(700.0), travelTimeFor("driving", mapOf("driving" to 700.0), mapOf("driving" to 600.0), false))
    }

    @Test
    fun `reports a mode with no route, even from a plan that found nothing`() {
        assertEquals(TravelTime.None, travelTimeFor("transit", mapOf("transit" to null), mapOf("transit" to 1500.0), false))
        assertEquals(TravelTime.None, travelTimeFor("walking", null, mapOf("walking" to null), false))
    }

    @Test
    fun `shows loading only while an answer is on its way`() {
        assertEquals(TravelTime.Loading, travelTimeFor("biking", null, null, true))
        assertEquals(TravelTime.Unknown, travelTimeFor("biking", null, null, false))
    }

    @Test
    fun `estimates skip the mode being planned and any mode already known`() {
        assertEquals(listOf("biking", "driving"), modesToEstimate("transit", mapOf("multi" to 800.0), mapOf("walking" to null)))
        assertEquals(listOf("walking", "biking", "driving", "transit"), modesToEstimate("multi", null, null))
    }

    @Test
    fun `merges into an entry without touching the original map`() {
        val before = mapOf("k" to mapOf("walking" to 100.0))
        val after = withTravelTimes(before, "k", mapOf("biking" to 50.0))
        assertEquals(mapOf("walking" to 100.0, "biking" to 50.0), after["k"])
        assertEquals(mapOf("walking" to 100.0), before["k"])
    }

    @Test
    fun `drops the least recently written entry past the cap`() {
        var map: Map<String, TravelTimes> = emptyMap()
        map = withTravelTimes(map, "a", mapOf("walking" to 1.0), 2)
        map = withTravelTimes(map, "b", mapOf("walking" to 2.0), 2)
        map = withTravelTimes(map, "a", mapOf("walking" to 3.0), 2)
        map = withTravelTimes(map, "c", mapOf("walking" to 4.0), 2)
        assertEquals(listOf("a", "c"), map.keys.toList())
    }

    @Test
    fun `the fastest mode waits for every mode, prefers planned times and skips modes without a route`() {
        val all = mapOf("walking" to 900.0, "biking" to 400.0, "driving" to 300.0, "transit" to 700.0)
        assertEquals(TravelTime.Loading, fastestTravelTime(null, mapOf("walking" to 900.0), true))
        assertEquals(TravelTime.Unknown, fastestTravelTime(null, mapOf("walking" to 900.0), false))
        assertEquals(TravelTime.Ready(300.0), fastestTravelTime(null, all, false))
        assertEquals(TravelTime.Ready(200.0), fastestTravelTime(mapOf("biking" to 200.0), all, false))
        assertEquals(TravelTime.Ready(400.0), fastestTravelTime(null, all + ("driving" to null), false))
        assertEquals(TravelTime.None, fastestTravelTime(null, all.mapValues { null }, false))
    }
}
