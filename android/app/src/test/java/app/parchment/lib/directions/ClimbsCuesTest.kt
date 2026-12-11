package app.parchment.lib.directions

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A profile sampled every 10 m from piecewise-linear (distance, elevation) corners. */
private fun profile(vararg corners: Pair<Double, Double>): List<ProfilePoint> {
    val out = mutableListOf<ProfilePoint>()
    for (c in 0 until corners.size - 1) {
        val (d0, e0) = corners[c]
        val (d1, e1) = corners[c + 1]
        var d = d0
        while (d < d1) {
            out += ProfilePoint(d, e0 + (e1 - e0) * (d - d0) / (d1 - d0))
            d += 10
        }
    }
    out += corners.last().let { ProfilePoint(it.first, it.second) }
    return out
}

class ClimbsTest {
    @Test fun `category uses length times grade floors`() {
        assertNull(climbCategory(7_999.0))
        assertEquals(ClimbCategory.Four, climbCategory(8_000.0))
        assertEquals(ClimbCategory.Three, climbCategory(20_000.0))
        assertEquals(ClimbCategory.Two, climbCategory(40_000.0))
        assertEquals(ClimbCategory.One, climbCategory(70_000.0))
        assertEquals(ClimbCategory.HC, climbCategory(120_000.0))
    }

    @Test fun `finds one steady climb between flats`() {
        val climbs = detectClimbs(profile(0.0 to 100.0, 1000.0 to 100.0, 4000.0 to 280.0, 5000.0 to 280.0))
        assertEquals(1, climbs.size)
        val climb = climbs.single()
        assertTrue(climb.length in 2800.0..3200.0)
        assertTrue(climb.gain > 170)
        assertEquals(6.0, climb.averageGrade, 0.5)
        assertEquals(ClimbCategory.Three, climb.category)
    }

    @Test fun `folds a small dip into the climb`() {
        val climbs = detectClimbs(profile(0.0 to 0.0, 1000.0 to 60.0, 1100.0 to 55.0, 2000.0 to 110.0))
        assertEquals(1, climbs.size)
        assertTrue(climbs.single().gain > 100)
    }

    @Test fun `splits climbs separated by a real descent`() {
        assertEquals(2, detectClimbs(profile(0.0 to 0.0, 1000.0 to 60.0, 2000.0 to 0.0, 3000.0 to 60.0)).size)
    }

    @Test fun `ignores bumps too short, low or gentle`() {
        assertTrue(detectClimbs(profile(0.0 to 0.0, 150.0 to 12.0, 400.0 to 12.0)).isEmpty())
        assertTrue(detectClimbs(profile(0.0 to 0.0, 500.0 to 10.0)).isEmpty())
        assertTrue(detectClimbs(profile(0.0 to 0.0, 3000.0 to 45.0)).isEmpty())
    }

    @Test fun `takes the steepest 100 m as the max grade`() {
        val climb = detectClimbs(profile(0.0 to 0.0, 500.0 to 20.0, 700.0 to 50.0, 1200.0 to 70.0)).first()
        assertTrue(climb.maxGrade > 10)
        assertTrue(climb.maxGrade > climb.averageGrade)
    }
}

class RouteCuesTest {
    private val legs = Json.parseToJsonElement(
        """[{"geometry":[[0,0],[0.01,0]],"distance":1000,"cues":[
              {"type":"start","text":"Head east","coordinate":[0,0],"startDistance":0},
              {"type":"destination","text":"Arrive at waypoint","coordinate":[0.01,0],"startDistance":1000}]},
            {"geometry":[[0.01,0],[0.02,0]],"distance":1000,"cues":[
              {"type":"start","text":"Head east","coordinate":[0.01,0],"startDistance":0},
              {"type":"turn","modifier":"left","text":"Turn left","coordinate":[0.015,0],"startDistance":500},
              {"type":"roundabout","text":"Take the 2nd exit","coordinate":[0.018,0],"startDistance":800,"exitNumber":2},
              {"type":"destination","text":"Arrive","coordinate":[0.02,0],"startDistance":1000}]}]""",
    ).jsonArray.map { it.jsonObject }
    private val along = cumulativeDistances(listOf(listOf(0.0, 0.0), listOf(0.01, 0.0), listOf(0.01, 0.0), listOf(0.02, 0.0)))

    @Test fun `drop hand-over cues and place the rest on the line`() {
        val cues = routeCues(legs, along)
        assertEquals(listOf("start", "turn", "roundabout", "destination"), cues.map { it.type })
        assertEquals(along[1] * 1.5, cues[1].startDistance, 1e-3)
        assertEquals("left", cues[1].modifier)
        assertEquals(2, cues[2].exitNumber)
    }

    @Test fun `empty for routes saved without analysis`() {
        assertTrue(routeCues(legs.map { JsonObject(it - "cues") }, along).isEmpty())
    }

    @Test fun `sliceAlong keeps inner vertices and both ends`() {
        val line = listOf(listOf(0.0, 0.0), listOf(0.01, 0.0), listOf(0.02, 0.0))
        val distances = cumulativeDistances(line)
        val slice = sliceAlong(line, distances, distances[1] / 2, distances[2] * 0.75)
        assertEquals(3, slice.size)
        assertEquals(listOf(0.01, 0.0), slice[1])
    }
}
