package app.parchment.lib.guidance

import app.parchment.lib.directions.RouteEdgeSegment
import app.parchment.lib.guidance.NavRouteFixtures.instruction
import app.parchment.lib.guidance.NavRouteFixtures.polyline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class TunnelCoastTest {
    /** 5 km north on a 110 km/h road, a tunnel from 400 m to 3,500 m. */
    private val route = run {
        val line = polyline(0.0 to 5000.0)
        buildNavRoute(
            listOf(
                NavSegmentInput(
                    mode = "driving",
                    geometry = line,
                    instructions = listOf(instruction("start", line[0], 5000.0, 170.0), instruction("destination", line.last())),
                    edgeSegments = listOf(
                        RouteEdgeSegment(startDistance = 0.0, endDistance = 400.0, speedLimit = 110.0),
                        RouteEdgeSegment(startDistance = 400.0, endDistance = 3500.0, speedLimit = 110.0, roadEnvironment = "tunnel"),
                        RouteEdgeSegment(startDistance = 3500.0, endDistance = 5000.0, speedLimit = 110.0),
                    ),
                ),
            ),
        )
    }

    private fun drive(engine: GuidanceEngine, from: Int, to: Int, speed: Double, startS: Double = 0.0, startT: Int = 0) {
        for (t in from..to) {
            val s = startS + speed * (t - startT)
            engine.pushFix(Fix(t.toDouble(), pointAt(route, s), 5.0, speed, 0.0))
        }
    }

    @Test
    fun `holds the entry speed through 60 s of tunnel and lands within 100 m of the exit`() {
        val engine = GuidanceEngine(route)
        drive(engine, 0, 15, 30.0)
        val exit = 75
        val puck = engine.sample(exit.toDouble())!!
        assertTrue(puck.estimated)
        assertTrue("puck at ${puck.s}", abs(puck.s - 30.0 * exit) < 100)
        drive(engine, exit + 1, exit + 5, 30.0)
        assertEquals(30.0 * (exit + 5), engine.sample(exit + 5.0)!!.s, 20.0)
    }

    @Test
    fun `follows the car's speedometer when it slows in the tunnel`() {
        val engine = GuidanceEngine(route)
        drive(engine, 0, 15, 30.0)
        for (t in 16..75) engine.pushCarSpeed(t.toDouble(), 15.0)
        val puck = engine.sample(75.0)!!
        assertTrue("puck at ${puck.s}", abs(puck.s - (450 + 15.0 * 60)) < 100)
    }

    @Test
    fun `coasting holds the tunnel's entry speed, capped by the road, then decays after the limit`() {
        val input = CoastInput(mode = "driving", speed = 30.0, lostFor = 60.0, stepSpeed = null, still = true, tunnel = true)
        assertEquals(30.0, coastSpeed(input).speed, 0.0)
        assertEquals(20.0, coastSpeed(input.copy(maxSpeed = 20.0)).speed, 0.0)
        assertEquals(12.0, coastSpeed(input.copy(carSpeed = 12.0)).speed, 0.0)
        assertTrue(coastSpeed(input.copy(lostFor = 400.0)).speed < 10)
        assertTrue(coastSpeed(input.copy(tunnel = false, still = null)).speed < 10)
    }
}
