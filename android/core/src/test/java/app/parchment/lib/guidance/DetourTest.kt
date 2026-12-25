package app.parchment.lib.guidance

import app.parchment.lib.geo.bearingDeg
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.geo.projectLatLng
import app.parchment.lib.guidance.NavRouteFixtures.ORIGIN
import app.parchment.lib.guidance.NavRouteFixtures.cityDrive
import app.parchment.lib.guidance.NavRouteFixtures.polyline
import app.parchment.lib.guidance.sim.FixNoise
import app.parchment.lib.guidance.sim.GpxPoint
import app.parchment.lib.guidance.sim.REALISTIC_FIX_MODEL
import app.parchment.lib.guidance.sim.pointAtTime
import app.parchment.lib.guidance.sim.synthesizeDrive
import app.parchment.types.Coordinates
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** Drives with real-looking traces: leaving the route through a car park, a parallel road, and noise on the route. */
class DetourTest {
    /** One fix a second along [path] at [speed] from [from] seconds, through [noise] when given. */
    private data class Leg(val bearing: Double, val metres: Double, val speed: Double)

    private class Trace(val fixes: List<Pair<Fix, Coordinates>>)

    private fun trace(start: Coordinates, legs: List<Leg>, noise: FixNoise? = null, from: Double = 1.0): Trace {
        val fixes = mutableListOf<Pair<Fix, Coordinates>>()
        var at = start
        var t = from
        for (leg in legs) {
            var left = leg.metres
            while (left > 0) {
                val step = minOf(leg.speed, left)
                at = projectLatLng(at, step, leg.bearing, 1.0)
                left -= step
                val truth = GpxPoint(at.lat, at.lng, t * 1000, null, leg.speed, leg.bearing)
                val noisy = noise?.next(truth, 1.0)
                val fix = if (noisy == null) {
                    if (noise != null) null else Fix(t, at, 5.0, leg.speed, leg.bearing)
                } else {
                    Fix(t, Coordinates(noisy.lat, noisy.lng), noisy.accuracy, noisy.speed, noisy.heading)
                }
                fix?.let { fixes += it to at }
                t++
            }
        }
        return Trace(fixes)
    }

    private fun Trace.then(next: (Double, Coordinates) -> Trace): Trace {
        val last = fixes.last()
        return Trace(fixes + next(last.first.t + 1, last.second).fixes)
    }

    @Test
    fun `cutting across a car park instead of the road shows the real position and course, then reroutes`() {
        // The route follows the road north then east around a car park; the driver cuts diagonally across it.
        val route = buildNavRoute(listOf(cityDrive()))
        val engine = GuidanceEngine(route)
        val split = pointAt(route, 480.0)
        val drive = trace(ORIGIN, listOf(Leg(0.0, 480.0, 12.0)), FixNoise(REALISTIC_FIX_MODEL, 5))
            .then { t, at -> trace(at, listOf(Leg(50.0, 40.0, 4.0), Leg(35.0, 120.0, 3.0)), FixNoise(REALISTIC_FIX_MODEL, 6), t) }

        var loosedAfter: Double? = null
        var offAfter: Double? = null
        for ((fix, truth) in drive.fixes) {
            engine.pushFix(fix, fix.t + 0.3)
            val puck = engine.sample(fix.t + 0.3)!!
            val past = distanceMeters(split, truth).takeIf { fix.t > 40 } ?: 0.0
            if (past == 0.0) assertTrue("on the line on the road at ${fix.t}", puck.snapped && !puck.loose)
            val free = !puck.snapped || puck.loose
            if (free && loosedAfter == null) loosedAfter = past
            if (engine.isOffRoute && offAfter == null) offAfter = past
            if (free && past > 30) {
                assertTrue("drawn where the car is at ${fix.t}", distanceMeters(puck.position, truth) < 15)
                assertTrue("faces the car's course at ${fix.t}: ${puck.bearing}", abs(angleDelta(puck.bearing, 38.0)) < 25)
            }
        }
        assertNotNull(loosedAfter)
        assertTrue("let go of the line ${loosedAfter} m in", loosedAfter!! < 35)
        assertNotNull(offAfter)
        assertTrue("rerouted ${offAfter} m in", offAfter!! < 90)
    }

    @Test
    fun `a parallel road beside the route is noticed and rerouted within about 150 m`() {
        val route = buildNavRoute(listOf(NavSegmentInput(mode = "driving", geometry = polyline(0.0 to 2000.0))))
        for (seed in listOf(2, 9, 31)) {
            val engine = GuidanceEngine(route)
            val drive = trace(ORIGIN, listOf(Leg(0.0, 300.0, 15.0)), FixNoise(REALISTIC_FIX_MODEL, seed))
                .then { t, at -> trace(at, listOf(Leg(30.0, 70.0, 14.0), Leg(0.0, 600.0, 15.0)), FixNoise(REALISTIC_FIX_MODEL, seed + 1), t) }
            val split = pointAt(route, 300.0)
            var offAfter: Double? = null
            for ((fix, truth) in drive.fixes) {
                engine.pushFix(fix, fix.t + 0.3)
                engine.sample(fix.t + 0.3)
                val along = bearingDeg(split, truth).let { abs(angleDelta(0.0, it)) < 90 }
                if (engine.isOffRoute && offAfter == null) offAfter = if (along) truth.lat.minus(split.lat) * 111_000 else 0.0
            }
            assertNotNull("seed $seed never left the route", offAfter)
            assertTrue("seed $seed rerouted ${offAfter} m past the split", offAfter!! in 20.0..150.0)
        }
    }

    @Test
    fun `GPS noise along the route never loosens the puck or reroutes`() {
        val route = buildNavRoute(listOf(cityDrive()))
        for (seed in 1..8) {
            val track = synthesizeDrive(route, "driving", 0.0, seed)
            val noise = FixNoise(REALISTIC_FIX_MODEL, seed)
            val engine = GuidanceEngine(route)
            var loose = 0
            var samples = 0
            var t = 1
            while (t <= track.last().time / 1000) {
                val truth = pointAtTime(track, t * 1000.0)!!
                noise.next(truth, 1.0)?.let { engine.pushFix(Fix(t.toDouble(), Coordinates(it.lat, it.lng), it.accuracy, it.speed, it.heading), t + 0.3) }
                engine.sample(t + 0.3)?.let { puck ->
                    samples++
                    if (!puck.snapped || puck.loose) loose++
                }
                assertFalse("seed $seed off route at $t s", engine.isOffRoute)
                t++
            }
            assertTrue("seed $seed loose for $loose of $samples fixes", loose <= samples / 100)
        }
    }

    @Test
    fun `stop-and-go on the route with a wandering low-speed course stays on the line`() {
        val route = buildNavRoute(listOf(NavSegmentInput(mode = "driving", geometry = polyline(0.0 to 800.0))))
        val engine = GuidanceEngine(route)
        var s = 0.0
        for (t in 1..240) {
            val speed = if ((t / 20) % 2 == 0) 2.5 else 0.3
            s += speed
            val wobble = if (t % 2 == 0) 6.0 else -6.0
            val course = if (t % 3 == 0) 80.0 else 350.0
            engine.pushFix(Fix(t.toDouble(), projectLatLng(pointAt(route, s), abs(wobble), if (wobble > 0) 90.0 else 270.0, 1.0), 8.0, speed, course), t + 0.3)
            assertTrue("on the line at $t", engine.sample(t + 0.3)!!.let { it.snapped && !it.loose })
            assertFalse(engine.isOffRoute)
        }
    }
}
