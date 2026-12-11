package app.parchment.lib.directions

import app.parchment.types.Coordinates
import app.parchment.types.CurrencyAmount
import app.parchment.types.PlannedWaypoint
import app.parchment.types.TimelineSegment
import app.parchment.types.TripOption
import app.parchment.types.TripsResponse
import app.parchment.types.Waypoint
import app.parchment.types.WaypointTimeConstraint
import app.parchment.types.WaypointTimeMode
import java.time.Instant
import kotlinx.serialization.json.JsonNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

internal fun at(time: String): Instant = Instant.parse("2026-01-15T$time:00Z")
internal fun iso(time: String): String = "2026-01-15T$time:00.000Z"

internal fun legSegment(legIndex: Int, start: String, end: String, id: String = "segment-0") =
    TimelineSegment(id, legIndex, "walking", "walk", at(start), at(end), 0.0, 1000.0)

internal fun tripOf(id: String, vararg segments: TimelineSegment) = TripOption(
    id = id, mode = "walking", vehicleType = "walk", totalDuration = 0.0, totalDistance = 1000.0,
    segments = segments.toList(), startTime = segments.first().startTime, endTime = segments.last().endTime,
    isRecommended = false, rank = 1,
)

/** The web's leg-plan.test.ts, and the planner passes leg-planner.ts drives. */
class LegPlanTest {
    private val idle = TimingInputs()
    private fun leaveAfter(time: String) = WaypointTimeConstraint(WaypointTimeMode.DepartAfter, iso(time))
    private fun stay(minutes: Int) = WaypointTimeConstraint(WaypointTimeMode.DepartAfter, dwellTime = minutes)
    private fun arriveBy(time: String) = WaypointTimeConstraint(WaypointTimeMode.ArriveBy, iso(time))
    private fun timed(departAt: String? = null, arriveBy: String? = null) = LegStart.Timed(LegTiming(departAt, arriveBy))

    private fun option(id: String, start: String, end: String, cost: Double? = null) =
        tripOf(id, legSegment(0, start, end)).copy(cost = cost?.let { CurrencyAmount(it, "USD") })

    private fun response(from: String, to: String, vararg trips: TripOption) = TripsResponse(
        trips = trips.toList(),
        waypoints = listOf(PlannedWaypoint("wp-0", Coordinates(0.0, 0.0), from), PlannedWaypoint("wp-1", Coordinates(0.0, 0.0), to)),
        earliestStart = trips[0].startTime,
        latestEnd = trips[0].endTime,
    )

    private fun ready(res: TripsResponse, pickId: String = res.trips[0].id) = LegPlan("k", LegStatus.Ready, res, pickId)

    @Test fun `sets off the first leg at the trip departure`() {
        assertEquals(timed(iso("08:00")), legTiming(0, listOf(null, null), idle.copy(departureTime = iso("08:00"))))
    }

    @Test fun `leaves the first leg leaving now when no departure is set`() {
        assertEquals(timed(), legTiming(0, listOf(null, null), idle))
    }

    @Test fun `waits for the rider at a stop with no time on it`() {
        assertEquals(LegStart.Waiting, legTiming(1, listOf(null, null, null), idle.copy(previousArrival = at("08:30"))))
    }

    @Test fun `plans a stay from when the leg before arrives`() {
        assertEquals(timed(iso("09:15")), legTiming(1, listOf(null, stay(45), null), idle.copy(previousArrival = at("08:30"))))
    }

    @Test fun `holds a stay until the leg before has been planned`() {
        assertEquals(LegStart.Pending, legTiming(1, listOf(null, stay(45), null), idle.copy(previousPending = true)))
    }

    @Test fun `leaves at the time set on the stop`() {
        assertEquals(timed(iso("10:00")), legTiming(1, listOf(null, leaveAfter("10:00"), null), idle.copy(previousArrival = at("08:30"))))
    }

    @Test fun `never leaves a stop before the rider can have reached it`() {
        assertEquals(timed(iso("08:30")), legTiming(1, listOf(null, leaveAfter("08:00"), null), idle.copy(previousArrival = at("08:30"))))
    }

    @Test fun `plans backwards from a deadline at the far end`() {
        assertEquals(timed(arriveBy = iso("12:00")), legTiming(1, listOf(null, null, arriveBy("12:00")), idle))
    }

    @Test fun `sets off now once the rider says they are leaving`() {
        assertEquals(timed(), legTiming(1, listOf(null, null, null), idle.copy(leavingNow = true)))
    }

    private val walk = option("a", "08:00", "08:20", cost = 2.9)
    private val ride = option("b", "09:00", "09:30", cost = 2.9)

    @Test fun `numbers each leg and keeps every segment apart`() {
        val trip = stitchLegs(listOf(walk, ride))
        assertEquals(listOf("leg-0-segment-0" to 0, "leg-1-segment-0" to 1), trip.segments.map { it.id to it.legIndex })
    }

    @Test fun `spans from the first departure to the last arrival, stay included`() {
        val trip = stitchLegs(listOf(walk, ride))
        assertEquals(90 * 60.0, trip.totalDuration, 0.0)
        assertEquals(2000.0, trip.totalDistance, 0.0)
        assertEquals(5.8, trip.cost!!.amount, 1e-9)
    }

    @Test fun `leaves a single leg as it is`() {
        assertSame(walk, stitchLegs(listOf(walk)))
    }

    private val first = response("Home", "Office", option("a1", "08:00", "08:20"), option("a2", "08:00", "08:40"))
    private val second = response("Office", "Bagels", option("b1", "09:00", "09:15"), option("b2", "09:00", "09:25"))

    @Test fun `shows the active leg carrying on from the leg chosen before it`() {
        val plans = listOf(ready(first, "a2"), ready(second))
        val stretch = stretchResponse(plans, stretchStart(plans, 1, emptyList()), 1)!!
        assertEquals(listOf("a2+b1", "a2+b2"), stretch.trips.map { it.id })
        assertEquals(listOf("Home", "Office", "Bagels"), stretch.waypoints.map { it.name })
    }

    @Test fun `starts afresh from a stop the rider set off from`() {
        val plans = listOf(ready(first), ready(second))
        assertEquals(1, stretchStart(plans, 1, listOf(1)))
        assertEquals(listOf("b1", "b2"), stretchResponse(plans, 1, 1)!!.trips.map { it.id })
    }

    @Test fun `joins the legs chosen so far, up to the first not yet chosen`() {
        assertEquals("a1", chosenJourney(listOf(ready(first), LegPlan.idle(LegStatus.Waiting)))?.id)
        assertEquals("a1+b2", chosenJourney(listOf(ready(first), ready(second, "b2")))?.id)
    }

    private fun stops(vararg constraints: WaypointTimeConstraint?) =
        constraints.mapIndexed { i, c -> Waypoint(Coordinates(i.toDouble(), 0.0), timeConstraint = c) }

    private val pairKey = { pair: List<Waypoint> -> pair.joinToString(";") { it.point!!.lat.toString() } }

    @Test fun `plans the first leg and waits at a stop with no time`() {
        val pass = planLegs(LegBoard(), stops(null, null, null), null, pairKey)
        assertEquals(listOf(LegStatus.Loading, LegStatus.Waiting), pass.board.plans.map { it.status })
        assertEquals(listOf(0), pass.fetches.map { it.index })
        assertNull(pass.fetches[0].request.heldVehicle)
    }

    @Test fun `plans a stay once the leg before is ready, holding the vehicle it ends with`() {
        val waypoints = stops(null, stay(30), null)
        val pass = planLegs(LegBoard(), waypoints, null, pairKey)
        assertEquals(LegStatus.Pending, pass.board.plans[1].status)

        val landed = legFetched(pass.board, 0, pass.fetches[0].key, first)
        val next = planLegs(landed, waypoints, null, pairKey)
        assertEquals(listOf(1), next.fetches.map { it.index })
        assertEquals(LegTiming(departAt = iso("08:50")), next.fetches[0].request.timing)
        assertEquals(JsonNull, next.fetches[0].request.heldVehicle)
    }

    @Test fun `does not plan a leg twice for the same inputs`() {
        val waypoints = stops(null, null)
        val pass = planLegs(LegBoard(), waypoints, null, pairKey)
        val board = legFetched(pass.board, 0, pass.fetches[0].key, first)
        assertTrue(planLegs(board, waypoints, null, pairKey).fetches.isEmpty())
        assertEquals(1, planLegs(board, waypoints, null, pairKey, fresh = true).fetches.size)
    }

    @Test fun `ignores an answer for inputs that have since changed`() {
        val pass = planLegs(LegBoard(), stops(null, null), null, pairKey)
        assertSame(pass.board, legFetched(pass.board, 0, "stale", first))
    }

    @Test fun `picks the recommended option, and fails a leg with none`() {
        val pass = planLegs(LegBoard(), stops(null, null), null, pairKey)
        val key = pass.fetches[0].key
        val recommended = response("A", "B", option("x", "08:00", "08:10"), option("y", "08:00", "08:20").copy(isRecommended = true))
        assertEquals("y", legFetched(pass.board, 0, key, recommended).plans[0].pickId)
        assertEquals(LegStatus.Failed, legFetched(pass.board, 0, key, null).plans[0].status)
    }

    @Test fun `forgets leg choices when stops are added or removed`() {
        val board = LegBoard(listOf(ready(first), ready(second)), activeLeg = 1, leavingNow = listOf(1))
        val pass = planLegs(board, stops(null, null, null, null), null, pairKey)
        assertEquals(0, pass.board.activeLeg)
        assertTrue(pass.board.leavingNow.isEmpty())
    }

    @Test fun `choosing moves on to a planned next leg, and opens the trip before a waiting one`() {
        val waypoints = stops(null, stay(10), null)
        val pass = planLegs(LegBoard(), waypoints, null, pairKey)
        val board = legFetched(pass.board, 0, pass.fetches[0].key, first)
        val choice = chooseLeg(board, "a2", waypoints, null, pairKey)!!
        assertTrue(choice.advanced)
        assertEquals(1, choice.pass.board.activeLeg)
        assertEquals("a2", choice.pass.board.plans[0].pickId)

        val untimed = stops(null, null, null)
        val untimedPass = planLegs(LegBoard(), untimed, null, pairKey)
        val waiting = legFetched(untimedPass.board, 0, untimedPass.fetches[0].key, first)
        assertFalse(chooseLeg(waiting, "a1", untimed, null, pairKey)!!.advanced)
    }

    @Test fun `lists the active leg stitched after the chosen one and selects its pick`() {
        val shown = shownLeg(LegBoard(listOf(ready(first, "a2"), ready(second, "b2")), activeLeg = 1))
        assertEquals(listOf("a2+b1", "a2+b2"), shown.response!!.trips.map { it.id })
        assertEquals("a2+b2", shown.selectedTripId)
        assertTrue(shownLeg(LegBoard(listOf(LegPlan.idle(LegStatus.Pending)))).loading)
    }

    @Test fun `leaving now makes the leg active once`() {
        val board = leaveNow(leaveNow(LegBoard(), 1), 1)
        assertEquals(1, board.activeLeg)
        assertEquals(listOf(1), board.leavingNow)
        assertEquals("b2", ownOptionId("a1+b2"))
    }
}
