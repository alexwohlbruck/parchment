package app.parchment.lib.guidance

import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.geo.projectLatLng
import app.parchment.lib.guidance.NavRouteFixtures.cityDrive
import app.parchment.lib.guidance.NavRouteFixtures.polyline
import app.parchment.lib.guidance.sim.FixNoise
import app.parchment.lib.guidance.sim.REALISTIC_FIX_MODEL
import app.parchment.lib.guidance.sim.createRandom
import app.parchment.lib.guidance.sim.pointAtTime
import app.parchment.lib.guidance.sim.synthesizeDrive
import app.parchment.lib.guidance.sim.syntheticAcceleration
import app.parchment.lib.directions.LaneGeometry
import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.floor

class GuidanceEngineTest {
    private class Replay(val errors: List<Double>, val maxStepBack: Double, val route: NavRoute, val engine: GuidanceEngine)

    private fun replay(seed: Int): Replay {
        val route = buildNavRoute(listOf(cityDrive()))
        val track = synthesizeDrive(route, "driving", 0.0, seed)
        val noise = FixNoise(REALISTIC_FIX_MODEL, seed)
        val engine = GuidanceEngine(route)
        val end = track.last().time / 1000
        val errors = mutableListOf<Double>()
        var lastS = Double.NEGATIVE_INFINITY
        var maxStepBack = 0.0

        var fixT = 1
        while (fixT <= end) {
            val truth = pointAtTime(track, fixT * 1000.0)!!
            noise.next(truth, 1.0)?.let { noisy ->
                engine.pushFix(Fix(fixT.toDouble(), Coordinates(noisy.lat, noisy.lng), noisy.accuracy, noisy.speed, noisy.heading), fixT + 0.3)
            }
            for (frame in 0 until 60) {
                val t = fixT + 0.3 + frame / 60.0
                val puck = engine.sample(t) ?: continue
                maxStepBack = maxOf(maxStepBack, lastS - puck.s)
                lastS = puck.s
                pointAtTime(track, t * 1000)?.let { errors += distanceMeters(puck.position, it.position) }
            }
            fixT++
        }
        return Replay(errors.sorted(), maxStepBack, route, engine)
    }

    private fun drive(engine: GuidanceEngine, route: NavRoute, until: Int, speed: Double = 10.0) {
        for (t in 1..until) engine.pushFix(Fix(t.toDouble(), pointAt(route, speed * t), 5.0, speed, 0.0))
    }

    private fun leaveWest(engine: GuidanceEngine, route: NavRoute): Coordinates {
        var position = pointAt(route, 100.0)
        for (t in 11..16) {
            position = projectLatLng(position, 15.0, 270.0, 1.0)
            engine.pushFix(Fix(t.toDouble(), position, 5.0, 15.0, 270.0))
        }
        return position
    }

    @Test
    fun `follows a noisy drive closely and never runs backwards`() {
        for (seed in listOf(1, 7, 42)) {
            val (errors, maxStepBack) = replay(seed).let { it.errors to it.maxStepBack }
            val median = errors[errors.size / 2]
            val p95 = errors[floor(errors.size * 0.95).toInt()]
            assertTrue("seed $seed median $median", median < 4)
            assertTrue("seed $seed p95 $p95", p95 < 12)
            assertEquals("seed $seed", 0.0, maxStepBack, 0.0)
        }
    }

    @Test
    fun `keeps the puck on the route line as drawn, half a lane right of a driven centreline`() {
        val r = replay(3)
        val puck = r.engine.sample(1e6)!!
        assertTrue(puck.snapped)
        assertTrue(distanceMeters(puck.position, drawnPoint(r.route, puck.s)) < 0.01)
        assertEquals(1.8, distanceMeters(puck.position, pointAt(r.route, puck.s)), 0.05)
    }

    @Test
    fun `rides the lane line where the route has one`() {
        val centre = buildNavRoute(listOf(NavSegmentInput(mode = "cycling", geometry = polyline(0.0 to 300.0))))
        val lanes = LaneGeometry(centre.points.map { projectLatLng(it, 3.0, 90.0, 1.0) }, centre.cumulative.toList())
        val route = buildNavRoute(listOf(NavSegmentInput(mode = "cycling", geometry = centre.points, laneGeometry = lanes)))
        val engine = GuidanceEngine(route)
        drive(engine, route, 10)
        val puck = engine.sample(10.0)!!
        assertTrue(distanceMeters(puck.position, pointAt(route.laneLine!!, puck.s)) < 0.01)
        assertEquals(3.0, distanceMeters(puck.position, pointAt(route, puck.s)), 0.5)
    }

    @Test
    fun `leaves the route after sustained fixes away from it`() {
        val route = buildNavRoute(listOf(cityDrive()))
        val engine = GuidanceEngine(route)
        drive(engine, route, 10)
        leaveWest(engine, route)
        assertTrue(engine.isOffRoute)
        assertEquals(false, engine.sample(16.0)?.snapped)
    }

    @Test
    fun `snaps to a new route after a reroute, keeping its speed`() {
        val route = buildNavRoute(listOf(cityDrive()))
        val engine = GuidanceEngine(route)
        drive(engine, route, 10)
        val position = leaveWest(engine, route)
        val detour = buildNavRoute(listOf(NavSegmentInput(mode = "driving", geometry = polyline(270.0 to 300.0, 0.0 to 500.0, origin = position))))
        engine.setRoute(detour)
        val firstFrame = engine.sample(16.5)!!
        assertEquals(15.0, firstFrame.speed, 0.01)
        assertEquals(7.5, firstFrame.s, 0.1)
        engine.pushFix(Fix(17.0, pointAt(detour, 15.0), 5.0, 15.0, 270.0))
        val puck = engine.sample(17.5)!!
        assertTrue(puck.snapped)
        assertTrue(puck.s > 5)
        assertTrue(puck.speed > 5)
    }

    @Test
    fun `picks the vehicle up far along the route when it comes out of a tunnel`() {
        val route = buildNavRoute(listOf(NavSegmentInput(mode = "transit", geometry = polyline(0.0 to 4000.0))))
        val engine = GuidanceEngine(route)
        drive(engine, route, 20)
        for (t in 200..203) {
            engine.pushFix(Fix(t.toDouble(), pointAt(route, 2000.0 + 10 * (t - 200)), 8.0, 10.0, 0.0))
            assertFalse(engine.isOffRoute)
        }
        assertTrue(engine.sample(203.5)!!.s > 2000)
    }

    @Test
    fun `holds the puck where it is pinned until released`() {
        val route = buildNavRoute(listOf(cityDrive()))
        val engine = GuidanceEngine(route)
        drive(engine, route, 10)
        engine.hold(40.0)
        val held = engine.sample(12.0)!!
        assertEquals(40.0, held.s, 0.0)
        assertEquals(0.0, held.speed, 0.0)
        assertTrue(held.snapped)
        engine.hold(null)
        assertTrue(engine.sample(12.0)!!.s > 100)
    }
}

class GuidanceEngineSignalTest {
    private val walk = 1.4
    private fun walkingRoute() = buildNavRoute(listOf(cityDrive().copy(mode = "walking")))

    private fun walkTo(engine: GuidanceEngine, route: NavRoute, until: Int, from: Int = 1) {
        for (t in from..until) engine.pushFix(Fix(t.toDouble(), pointAt(route, walk * t), 5.0, walk, null))
    }

    private fun steps(engine: GuidanceEngine, from: Double, to: Double, speed: Double, seed: Int = 3) {
        val random = createRandom(seed)
        var t = from
        while (t < to) {
            engine.pushMotion(MotionSample(t, syntheticAcceleration(t, speed, random), Vec3(0.0, 0.0, 0.0)))
            t += 0.02
        }
    }

    private fun scattered(route: NavRoute, t: Int, s: Double, random: () -> Double): Fix {
        val accuracy = 30 + random() * 470
        val along = (s + (random() * 2 - 0.5) * 600).coerceIn(0.0, route.length)
        val position = projectLatLng(pointAt(route, along), random() * accuracy, random() * 360, 1.0)
        val speed = if (random() < 0.5) null else random() * 4
        return Fix(t.toDouble(), position, accuracy, speed, null)
    }

    @Test
    fun `coarse fixes scattered hundreds of metres never fling the puck`() {
        val route = walkingRoute()
        val engine = GuidanceEngine(route)
        steps(engine, 0.0, 120.0, walk)
        walkTo(engine, route, 60)
        val random = createRandom(11)
        var furthest = 0.0
        for (t in 61..120) {
            engine.pushFix(scattered(route, t, walk * t, random))
            for (f in 0 until 4) furthest = maxOf(furthest, engine.sample(t + f / 4.0)!!.s - walk * (t + f / 4.0))
        }
        assertTrue(furthest < 40)
        assertTrue(abs(engine.sample(120.0)!!.s - walk * 120) < 30)
    }

    @Test
    fun `a run of agreeing ghost fixes far ahead is not a relocation`() {
        val route = walkingRoute()
        val engine = GuidanceEngine(route)
        walkTo(engine, route, 60)
        var furthest = 0.0
        for (t in 61..70) {
            if (t <= 64) engine.pushFix(Fix(t.toDouble(), pointAt(route, walk * t + 150), 20.0, walk, null))
            else walkTo(engine, route, t, t)
            furthest = maxOf(furthest, engine.sample(t + 0.5)!!.s - walk * (t + 0.5))
        }
        assertTrue(furthest < 15)
    }

    @Test
    fun `relocates once good fixes keep agreeing somewhere out of reach`() {
        val route = walkingRoute()
        val engine = GuidanceEngine(route)
        walkTo(engine, route, 30)
        for (t in 31..40) engine.pushFix(Fix(t.toDouble(), pointAt(route, 900 + walk * t), 8.0, walk, null))
        assertTrue(engine.sample(40.0)!!.s > 900)
    }

    @Test
    fun `a relocation moves the puck at once, held or not, and later fixes carry on from there`() {
        val route = walkingRoute()
        val engine = GuidanceEngine(route)
        walkTo(engine, route, 30)
        engine.hold(20.0)
        engine.relocate(600.0, 31.0)
        assertFalse(engine.holding)
        assertEquals(600.0, engine.sample(31.0)!!.s, 0.5)
        for (t in 32..40) engine.pushFix(Fix(t.toDouble(), pointAt(route, 600 + walk * (t - 31)), 8.0, walk, null))
        assertTrue(abs(engine.sample(40.0)!!.s - (600 + walk * 9)) < 10)
    }

    @Test
    fun `marks the puck estimated while lost, with uncertainty that grows`() {
        val route = buildNavRoute(listOf(cityDrive()))
        val engine = GuidanceEngine(route)
        for (t in 1..10) engine.pushFix(Fix(t.toDouble(), pointAt(route, 10.0 * t), 5.0, 10.0, 0.0))
        assertFalse(engine.sample(11.0)!!.estimated)
        assertTrue(engine.sample(20.0)!!.estimated)
        val early = engine.diagnostics.sigma
        engine.sample(40.0)
        assertTrue(engine.diagnostics.sigma > early)
        engine.pushFix(Fix(41.0, pointAt(route, 380.0), 5.0, 10.0, 0.0))
        assertFalse(engine.sample(41.0)!!.estimated)
    }

    @Test
    fun `steps hold the puck to the walk while canyon fixes drift ahead`() {
        val route = walkingRoute()
        val engine = GuidanceEngine(route)
        steps(engine, 0.0, 100.0, walk)
        walkTo(engine, route, 60)
        for (t in 61..100) {
            val drift = 3.0 * (t - 60)
            engine.pushFix(Fix(t.toDouble(), pointAt(route, walk * t + drift), 30.0 + (t % 4) * 5, walk + 3, null))
        }
        assertTrue(engine.sample(100.0)!!.s - walk * 100 < 40)
    }

    @Test
    fun `waits for a fix at the next stop of a dead-reckoned walk`() {
        val route = walkingRoute()
        val engine = GuidanceEngine(route)
        steps(engine, 0.0, 600.0, walk)
        walkTo(engine, route, 400)
        assertTrue(engine.sample(600.0)!!.s <= 600.0 + 15)
    }

    @Test
    fun `after a gap, a fix beyond walking reach does not move the puck there`() {
        val route = walkingRoute()
        val engine = GuidanceEngine(route)
        walkTo(engine, route, 60)
        engine.pushFix(Fix(120.0, pointAt(route, 1450.0), 40.0, 1.0, null))
        engine.pushFix(Fix(121.0, pointAt(route, 1452.0), 40.0, 1.0, null))
        assertTrue(engine.sample(121.0)!!.s < walk * 121 + 2.5 * 60)
    }

    @Test
    fun `steps carry the puck through a long gap`() {
        val route = walkingRoute()
        val engine = GuidanceEngine(route)
        steps(engine, 0.0, 150.0, walk)
        walkTo(engine, route, 60)
        assertTrue(abs(engine.sample(150.0)!!.s - walk * 150) < 15)
    }

    @Test
    fun `standing still holds the puck while there is no fix`() {
        val route = walkingRoute()
        val engine = GuidanceEngine(route)
        steps(engine, 0.0, 60.0, walk)
        walkTo(engine, route, 60)
        steps(engine, 60.0, 120.0, 0.0)
        assertTrue(engine.sample(120.0)!!.s - walk * 60 < 8)
    }

    @Test
    fun `leaving a walk faster than walking pace goes off route, not to the later leg it nears`() {
        val line = polyline(0.0 to 600.0, 90.0 to 250.0, 180.0 to 500.0)
        val route = buildNavRoute(listOf(NavSegmentInput(mode = "walking", geometry = line)))
        val engine = GuidanceEngine(route)
        walkTo(engine, route, 200)
        val from = pointAt(route, walk * 200)
        for (t in 202..210 step 2) engine.pushFix(Fix(t.toDouble(), projectLatLng(from, 20.0 * (t - 200), 90.0, 1.0), 5.0, null, null))
        val puck = engine.sample(210.0)!!
        assertTrue(engine.isOffRoute)
        assertFalse(puck.snapped)
        assertTrue(puck.s < 600)
    }

    @Test
    fun `coasting without sensors stops short of the next maneuver`() {
        val route = buildNavRoute(listOf(cityDrive()))
        val engine = GuidanceEngine(route)
        for (t in 1..30) engine.pushFix(Fix(t.toDouble(), pointAt(route, 15.0 * t), 5.0, 15.0, 0.0))
        for (t in 30..150 step 5) assertTrue(engine.sample(t.toDouble())!!.s <= 600.0 + 15)
    }
}

class GuidanceEngineRideTest {
    private val walk = polyline(0.0 to 300.0)
    private val route = buildNavRoute(
        listOf(
            NavSegmentInput(mode = "walking", geometry = walk),
            NavSegmentInput(mode = "transit", geometry = polyline(90.0 to 6000.0, origin = walk.last())),
        ),
    )

    private fun waitThenVanish(): GuidanceEngine {
        val engine = GuidanceEngine(route)
        for (t in 0 until 60) engine.pushFix(Fix(t.toDouble(), pointAt(route, 300.0), 8.0, 0.0, null))
        for (t in 60 until 300) engine.sample(t.toDouble())
        return engine
    }

    private fun farDownTheLine(speed: Double) {
        val engine = waitThenVanish()
        for (t in 300 until 310) engine.pushFix(Fix(t.toDouble(), pointAt(route, 2000.0), 10.0, speed, null))
        assertFalse(engine.isOffRoute)
        assertTrue(engine.sample(310.0)!!.s > 1950)
    }

    @Test
    fun `good fixes far down the line move the puck there when moving`() = farDownTheLine(10.0)

    @Test
    fun `good fixes far down the line move the puck there when dwelling at a station`() = farDownTheLine(0.0)
}
