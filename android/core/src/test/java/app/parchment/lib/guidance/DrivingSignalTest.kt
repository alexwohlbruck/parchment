package app.parchment.lib.guidance

import app.parchment.lib.guidance.NavRouteFixtures.cityDrive
import app.parchment.lib.guidance.NavRouteFixtures.polyline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DrivingSignalTest {
    private val route = buildNavRoute(listOf(NavSegmentInput(mode = "driving", geometry = polyline(0.0 to 6000.0))))
    private val still = Vec3(0.0, 0.0, 0.0)

    private fun fix(t: Int, s: Double, speed: Double = 15.0) =
        Fix(t.toDouble(), pointAt(route, s), 4.0, speed, 0.0)

    private fun movingEngine() = GuidanceEngine(route).also { engine ->
        for (t in 0..5) engine.pushFix(fix(t, t * 15.0))
    }

    private fun vibrations(engine: GuidanceEngine, start: Int) {
        for (i in 1..25) {
            val bump = if (i % 2 == 0) 0.35 else -0.35
            engine.pushMotion(MotionSample(start + i * 0.04, Vec3(0.0, 0.0, 9.81 + bump), still))
        }
    }

    @Test fun repeatedCoordinatesWithRoadMotionCannotRefreshTheLastFix() {
        val engine = movingEngine()
        vibrations(engine, 5)
        engine.pushFix(fix(6, 75.0, 0.0))
        assertTrue(engine.sample(6.0)!!.estimated)
        assertTrue(engine.sample(9.0)!!.s > 110.0)
        assertEquals(5.0, engine.diagnostics.lastFix!!.t, 0.0)
        assertFalse(engine.isOffRoute)
    }

    @Test fun frequentRepeatsCannotResetTheClockAndSlowStopsWinOverVibration() {
        val moving = movingEngine()
        moving.pushCarSpeed(5.0, 15.0)
        for (i in 1..20) moving.pushFix(fix(5, 75.0, 0.0).copy(t = 5.0 + i * 0.1))
        assertTrue(moving.sample(7.0)!!.estimated)
        assertEquals(5.0, moving.diagnostics.lastFix!!.t, 0.0)
        val stopping = GuidanceEngine(route)
        stopping.pushFix(fix(0, 0.0, 5.0))
        vibrations(stopping, 0)
        stopping.pushFix(fix(1, 0.0, 0.0))
        assertFalse(stopping.sample(1.0)!!.estimated)
        assertEquals(1.0, stopping.diagnostics.lastFix!!.t, 0.0)
    }

    @Test fun wheelSpeedCanCarryAStationaryStartAndAStopStaysStoppedAfterItExpires() {
        val engine = GuidanceEngine(route)
        engine.pushFix(fix(0, 0.0, 0.0))
        for (t in 1..8) {
            engine.pushCarSpeed(t.toDouble(), 8.0)
            engine.pushFix(fix(t, 0.0, 0.0))
            engine.sample(t.toDouble())
        }
        assertEquals(64.0, engine.sample(8.0)!!.s, 1.0)
        engine.pushCarSpeed(9.0, 0.0)
        val here = engine.sample(9.0)!!
        engine.pushFix(fix(14, 0.0, 0.0))
        assertTrue(here.estimated)
        assertEquals(here.s, engine.sample(20.0)!!.s, 0.1)
    }

    @Test fun aRealStopOrAnOldJoltDoesNotTriggerAFreeze() {
        val engine = GuidanceEngine(route)
        for (t in 0..8) {
            vibrations(engine, t)
            engine.pushFix(fix(t + 1, 0.0, 0.0))
            assertFalse(engine.sample(t + 1.0)!!.estimated)
        }
        val moving = movingEngine()
        vibrations(moving, 5)
        moving.pushFix(fix(9, 75.0, 0.0))
        assertFalse(moving.sample(9.0)!!.estimated)
        assertEquals(9.0, moving.diagnostics.lastFix!!.t, 0.0)
    }

    @Test fun calibratesOnStraightAccelerationAndDiscardsStaleOrRemountedReadings() {
        val motion = DrivingMotion()
        fun sample(t: Double, x: Double, spin: Double = 0.0) {
            motion.push(MotionSample(t, Vec3(x, 0.0, 9.81), Vec3(0.0, 0.0, spin), linearAcceleration = Vec3(x, 0.0, 0.0)))
        }
        sample(0.0, 0.0)
        motion.anchor(fix(0, 0.0, 10.0))
        for (i in 1..25) sample(i * 0.04, 2.0)
        motion.anchor(fix(1, 11.0, 12.0))
        for (i in 26..50) sample(i * 0.04, -3.0)
        assertEquals(9.0, motion.speed(2.0)!!, 0.05)
        assertEquals(null, motion.speed(4.0))
        sample(2.04, 1.0, 90.0)
        assertEquals(null, motion.speed(2.04))
    }

    @Test fun noSyntheticTurnAndNoTravelForeverOnAStraight() {
        val city = buildNavRoute(listOf(cityDrive()))
        val engine = GuidanceEngine(city)
        engine.pushFix(Fix(0.0, pointAt(city, 560.0), 4.0, 15.0, 0.0))
        for (t in 1..40) {
            engine.pushCarSpeed(t.toDouble(), 15.0)
            assertTrue(engine.sample(t.toDouble())!!.s < 600.0)
        }
        val straight = movingEngine()
        for (t in 6..40) straight.sample(t.toDouble())
        val held = straight.sample(40.0)!!
        assertTrue(held.s <= 675.0)
        assertEquals(0.0, held.speed, 0.0)
        assertEquals(held.s, straight.sample(400.0)!!.s, 0.01)
    }

    @Test fun aRealFixBehindTheEstimateRejoinsSmoothlyWithoutAFalseDeparture() {
        val engine = movingEngine()
        val before = engine.sample(20.0)!!
        assertTrue(before.s > 175.0)
        engine.pushFix(fix(20, 90.0, 0.0))
        val first = engine.sample(20.0)!!
        assertFalse(first.estimated)
        assertEquals(before.s, first.s, 0.1)
        assertFalse(engine.isOffRoute)
        assertEquals(90.0, engine.sample(22.0)!!.s, 8.0)
    }

    @Test fun coastUncertaintyDoesNotDependOnDisplayFps() {
        val seed = FilterSeed(0.0, 10.0, 0.0, 4.0)
        val once = AlongRouteFilter(seed)
        val often = AlongRouteFilter(seed)
        once.coast(10.0, 10.0, 1.5)
        for (frame in 1..600) often.coast(frame / 60.0, 10.0, 1.5)
        assertEquals(once.positionSigma, often.positionSigma, 0.001)
    }
}
