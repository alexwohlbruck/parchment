package app.parchment.wear.stores.guidance

import app.parchment.lib.geo.bearingDeg
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.guidance.Fix
import app.parchment.lib.guidance.NavRouteFixtures.instruction
import app.parchment.lib.guidance.NavRouteFixtures.polyline
import app.parchment.lib.guidance.NavSegmentInput
import app.parchment.lib.i18n.webTranslate
import app.parchment.lib.watch.CueKind
import app.parchment.lib.watch.VoiceMode
import app.parchment.types.Coordinates
import app.parchment.types.NearbyDeparture
import app.parchment.types.TimelineSegment
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WatchTransitStagesTest {
    private val toStop = polyline(0.0 to 300.0)
    private val ride = polyline(listOf(0.0 to 1_500.0), origin = toStop.last())
    private val onFoot = polyline(listOf(90.0 to 200.0), origin = ride.last())
    private val departs = 400_000L
    private val arrives = 600_000L
    private val stops = listOf(0, 50, 100, 150).map { ride[it] }

    private val inputs = listOf(
        NavSegmentInput("walking", geometry = toStop, instructions = listOf(instruction("depart", toStop[0], 300.0, 214.0), instruction("arrive", toStop.last()))),
        NavSegmentInput("transit", geometry = ride, duration = 200.0),
        NavSegmentInput("walking", geometry = onFoot, duration = 140.0, instructions = listOf(instruction("depart", onFoot[0], 200.0, 140.0), instruction("arrive", onFoot.last()))),
    )

    private fun at(ms: Long) = Instant.ofEpochMilli(ms)

    private fun stop(name: String, point: Coordinates, time: Long, key: String) =
        """{"id":"$name","name":"$name","location":{"lat":${point.lat},"lng":${point.lng}},"$key":"${at(time)}"}"""

    private val segments = listOf(
        TimelineSegment("walk", 0, "walking", "foot", at(0), at(departs), 214.0, 300.0, geometry = toStop),
        TimelineSegment(
            "bus", 0, "transit", "bus", at(departs), at(arrives), 200.0, 1_500.0, geometry = ride, lineName = "7", lineColor = "2255aa", headsign = "Uptown",
            transitDetails = Json.parseToJsonElement(
                """{"trip":{"id":"t1"},"directionId":"0",
                   "departureStop":${stop("Trade", stops[0], departs, "departureTime")},
                   "arrivalStop":${stop("Uptown", stops[3], arrives, "arrivalTime")},
                   "stops":[${stop("Trade", stops[0], departs, "departureTime")},${stop("Fifth", stops[1], 470_000, "arrivalTime")},
                            ${stop("Ninth", stops[2], 530_000, "arrivalTime")},${stop("Uptown", stops[3], arrives, "arrivalTime")}]}""",
            ) as JsonObject,
        ),
        TimelineSegment("walk2", 0, "walking", "foot", at(arrives), at(740_000), 140.0, 200.0, geometry = onFoot),
    )

    private fun TestScope.session(device: FakeGuideDevice) =
        WatchGuidanceSession(backgroundScope, device, webTranslate(), metric = { true }, clock = { "9:14" }, now = { testScheduler.currentTime })

    /** Moves along [line] from [from] to [to] metres at [speed], a fix a second. */
    private fun TestScope.move(device: FakeGuideDevice, line: List<Coordinates>, from: Double, to: Double, speed: Double) {
        var s = from
        while (s <= to) {
            val i = (s / 10).toInt().coerceAtMost(line.lastIndex - 1)
            val a = line[i]
            val b = line[i + 1]
            val t = ((s - i * 10) / distanceMeters(a, b)).coerceIn(0.0, 1.0)
            val point = Coordinates(a.lat + (b.lat - a.lat) * t, a.lng + (b.lng - a.lng) * t)
            device.onFix?.invoke(Fix(testScheduler.currentTime / 1000.0, point, 5.0, speed, bearingDeg(a, b)))
            advanceTimeBy(1_000)
            runCurrent()
            s += speed
        }
    }

    private fun TestScope.waitFor(device: FakeGuideDevice, ms: Long) {
        val end = testScheduler.currentTime + ms
        while (testScheduler.currentTime < end) {
            device.onFix?.invoke(Fix(testScheduler.currentTime / 1000.0, toStop.last(), 5.0, 0.0, 0.0))
            advanceTimeBy(2_000)
            runCurrent()
        }
    }

    private fun live(minutesLate: Int) = NearbyDeparture(
        tripId = "t1", shortName = "7", directionId = "0", realTime = true,
        departureTime = at(departs + minutesLate * 60_000L).toString(), scheduledDepartureTime = at(departs).toString(),
    )

    @Test
    fun waitsWithLiveDeparturesThenRidesAndTapsToGetOff() = runTest {
        val device = FakeGuideDevice().apply { departures = listOf(live(minutesLate = 2)) }
        val session = session(device)
        session.start(GuideTrip(inputs, "Uptown", "plan", 0, segments), VoiceMode.all)
        runCurrent()
        move(device, toStop, 0.0, 300.0, 1.4)
        waitFor(device, 4_000)
        val waiting = session.state.value!!
        assertEquals("wait", waiting.state.transit?.stage)
        assertEquals("7", waiting.state.transit?.line?.name)
        assertEquals(departs + 120_000, waiting.state.transit?.departureAt)
        assertFalse(waiting.scheduled)
        assertEquals(stops[0].lat, device.departureAsks.last().lat, 1e-6)

        val asked = device.departureAsks.size
        waitFor(device, 60_000)
        assertTrue(device.departureAsks.size >= asked + 2)

        waitFor(device, departs + 120_000 - testScheduler.currentTime)
        move(device, ride, 0.0, 700.0, 10.0)
        val riding = session.state.value!!.state.transit
        assertEquals("riding", riding?.stage)
        assertEquals(2, riding?.stopsLeft)
        assertEquals("Uptown", riding?.alightStop)

        move(device, ride, 700.0, 1_440.0, 6.0)
        assertTrue(device.taps.any { it.kind == CueKind.GetOff })
        assertTrue(device.spoken.isNotEmpty())
    }

    @Test
    fun withNoConnectionTheTimetableShowsAndIsMarked() = runTest {
        val device = FakeGuideDevice().apply { offline = true }
        val session = session(device)
        session.start(GuideTrip(inputs, "Uptown", "plan", 0, segments), VoiceMode.taps)
        runCurrent()
        move(device, toStop, 0.0, 300.0, 1.4)
        waitFor(device, 4_000)
        val waiting = session.state.value!!
        assertEquals("wait", waiting.state.transit?.stage)
        assertEquals(departs, waiting.state.transit?.departureAt)
        assertTrue(waiting.scheduled)
        assertEquals(0, device.reroutes)
    }

    @Test
    fun aRouteHandedOverWithoutSegmentsGuidesWithoutStages() = runTest {
        val device = FakeGuideDevice()
        val session = session(device)
        session.start(GuideTrip(inputs, "Uptown", null, 0), VoiceMode.taps)
        runCurrent()
        move(device, toStop, 0.0, 300.0, 1.4)
        assertEquals(null, session.state.value!!.state.transit)
        assertTrue(device.departureAsks.isEmpty())
    }

    @Test
    fun whileWaitingTheArrivalFollowsTheLateRun() = runTest {
        val device = FakeGuideDevice().apply { departures = listOf(live(minutesLate = 2)) }
        val session = session(device)
        session.start(GuideTrip(inputs, "Uptown", "plan", 0, segments), VoiceMode.taps)
        runCurrent()
        move(device, toStop, 0.0, 300.0, 1.4)
        waitFor(device, 4_000)
        assertEquals(arrives + 120_000 + 140_000, session.state.value!!.state.arrivesAt)
    }

    @Test
    fun offTheLineOnARideWithoutStagesNothingIsRerouted() = runTest {
        val device = FakeGuideDevice()
        val session = session(device)
        session.start(GuideTrip(inputs, "Uptown", null, 0, startAlong = 500.0), VoiceMode.taps)
        runCurrent()
        for (i in 30..60 step 3) {
            device.onFix?.invoke(Fix(testScheduler.currentTime / 1000.0, app.parchment.lib.geo.projectLatLng(ride[i], 150.0, 90.0, 1.0), 5.0, 10.0, 0.0))
            advanceTimeBy(3_000)
            runCurrent()
        }
        assertEquals(0, device.reroutes)
    }

    @Test
    fun aTripPickedUpAfterAKillWaitsForItsRideAgain() = runTest {
        val device = FakeGuideDevice().apply { departures = listOf(live(minutesLate = 2)) }
        val first = session(device)
        first.start(GuideTrip(inputs, "Uptown", "plan", 0, segments), VoiceMode.taps)
        runCurrent()
        move(device, toStop, 0.0, 300.0, 1.4)
        val kept = Json.decodeFromString(SavedTrip.serializer(), Json.encodeToString(SavedTrip.serializer(), first.saved()!!))
        first.stop()

        val again = session(device)
        again.start(kept.trip(), kept.voice)
        runCurrent()
        assertEquals(3, kept.trip().planned.size)
        waitFor(device, 4_000)
        val waiting = again.state.value!!.state.transit
        assertEquals("wait", waiting?.stage)
        assertEquals("7", waiting?.line?.name)
        assertEquals(departs + 120_000, waiting?.departureAt)
    }
}
