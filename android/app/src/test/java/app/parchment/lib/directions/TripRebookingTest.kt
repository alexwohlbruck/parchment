package app.parchment.lib.directions

import app.parchment.types.TimelineSegment
import app.parchment.types.TripOption
import java.time.Instant
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// The web's trip-rebooking.test.ts.

class TripRebookingTest {
    private val base = Instant.parse("2026-11-04T08:00:00Z")
    private fun ms(minutes: Double) = base.toEpochMilli() + minutes * 60_000
    private fun seg(mode: String, start: Double, end: Double, wait: Double? = null) = TimelineSegment(
        "$mode$start", 0, mode, mode, base.plusSeconds((start * 60).toLong()), base.plusSeconds((end * 60).toLong()), (end - start) * 60, 0.0, wait,
    )
    private fun trip(vararg segments: TimelineSegment) = TripOption(
        "t", "transit", "bus", 0.0, 0.0, segments.toList(), segments.first().startTime, segments.last().endTime, true, 1,
    )
    private fun minutes(at: Instant) = (at.toEpochMilli() - base.toEpochMilli()) / 60_000.0

    @Test
    fun `a later first boarding shifts the approach and rolls later rides`() = runBlocking {
        val original = trip(seg("walking", 0.0, 5.0), seg("transit", 5.0, 15.0), seg("walking", 15.0, 18.0, 60.0), seg("transit", 18.0, 30.0))
        val moved = applyDepartureChange(original, 1, ms(15.0)) { _, min -> if (min <= ms(28.0)) ms(28.0) else null }!!
        assertEquals(listOf(10.0, 15.0, 25.0, 28.0), moved.segments.map { minutes(it.startTime) })
        assertEquals(40.0, minutes(moved.endTime), 0.0)
        assertEquals(1800.0, moved.totalDuration, 0.01)
        assertEquals(base.plusSeconds(300), original.segments[1].startTime)
    }

    @Test
    fun `mid-trip the wait absorbs the change and cannot go below zero`() = runBlocking {
        val original = trip(seg("transit", 0.0, 10.0), seg("walking", 10.0, 16.0, 120.0), seg("transit", 16.0, 30.0))
        val later = applyDepartureChange(original, 2, ms(20.0)) { _, _ -> null }!!
        assertEquals(360.0, later.segments[1].waitSeconds!!, 0.0)
        assertEquals(0.0, minutes(later.segments[0].startTime), 0.0)
        assertNull(applyDepartureChange(original, 2, ms(13.0)) { _, _ -> null })
        assertNull(applyDepartureChange(original, 2, ms(16.0) + 500) { _, _ -> null })
    }

    @Test
    fun `calls move with their ride and the stored object follows`() {
        val ride = seg("transit", 5.0, 15.0).copy(
            transitDetails = JsonObject(mapOf("departureStop" to JsonObject(mapOf("departureTime" to JsonPrimitive(base.plusSeconds(300).toString()))))),
        )
        val moved = ride.shifted(600_000.0)
        assertEquals(base.plusSeconds(900).toString(), moved.transitDetails!!["departureStop"]!!.jsonObject["departureTime"]!!.jsonPrimitive.content)
        assertEquals(base.plusSeconds(900).toString(), moved.raw["startTime"]!!.jsonPrimitive.content)
    }

    @Test
    fun `boarding earlier pulls the walk's end and the ride forward, leaving the walk itself`() {
        val moved = moveBoarding(listOf(seg("walking", 0.0, 10.0, wait = 240.0), seg("transit", 10.0, 30.0)), 1, ms(7.0))
        assertEquals(7.0, minutes(moved[0].endTime), 0.0)
        assertEquals(60.0, moved[0].waitSeconds!!, 0.0)
        assertEquals(7.0 to 27.0, minutes(moved[1].startTime) to minutes(moved[1].endTime))
    }
}

