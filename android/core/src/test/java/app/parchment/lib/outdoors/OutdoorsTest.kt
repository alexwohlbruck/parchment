package app.parchment.lib.outdoors

import app.parchment.lib.geo.projectLatLng
import app.parchment.lib.guidance.buildNavRoute
import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val origin = Coordinates(35.25, -80.81)

/** Points every 10 m along legs of (bearing, metres), wobbling a metre either side as GPS does. */
private fun walk(vararg legs: Pair<Double, Double>): List<Coordinates> {
    val points = mutableListOf(origin)
    var cursor = origin
    var n = 0
    for ((bearing, metres) in legs) {
        repeat((metres / 10).toInt()) {
            cursor = projectLatLng(cursor, 10.0, bearing, 1.0)
            points += projectLatLng(cursor, if (n++ % 2 == 0) 1.0 else -1.0, bearing + 90, 1.0)
        }
    }
    return points
}

class WatchMapStyleTest {
    private val all = listOf("watch-light", "watch-dark", "outdoors-light", "outdoors-dark", "outdoors-light-ft", "outdoors-dark-ft")

    @Test fun `outdoors picks the feet copy for imperial units`() {
        assertEquals("outdoors-dark-ft", WatchMapStyle.outdoors.variant(all, dark = true, imperial = true, standard = "watch-dark"))
        assertEquals("outdoors-light", WatchMapStyle.outdoors.variant(all, dark = false, imperial = false, standard = "watch-light"))
    }

    @Test fun `missing variants fall back to metric, then to the standard map`() {
        assertEquals("outdoors-dark", WatchMapStyle.outdoors.variant(listOf("watch-dark", "outdoors-dark"), dark = true, imperial = true, standard = "watch-dark"))
        assertEquals("watch-dark", WatchMapStyle.outdoors.variant(listOf("watch-dark"), dark = true, imperial = false, standard = "watch-dark"))
        assertEquals("watch-dark", WatchMapStyle.standard.variant(all, dark = true, imperial = true, standard = "watch-dark"))
    }
}

class RouteElevationTest {
    private val hill = RouteElevation(listOf(0.0, 100.0, 200.0, 300.0), listOf(100.0, 140.0, 180.0, 120.0), 80.0, 60.0)

    @Test fun `heights between samples are interpolated`() {
        assertEquals(160.0, hill.elevationAt(150.0)!!, 1e-9)
        assertEquals(120.0, hill.elevationAt(900.0)!!, 1e-9)
    }

    @Test fun `the top is ahead until it's reached`() {
        assertEquals(150.0, hill.toTop(50.0)!!, 1e-9)
        assertNull(hill.toTop(200.0))
        assertNull(hill.toTop(250.0))
    }

    @Test fun `the way back swaps climb and drop`() {
        val back = hill.reversed()
        assertEquals(listOf(0.0, 100.0, 200.0, 300.0), back.distances)
        assertEquals(listOf(120.0, 180.0, 140.0, 100.0), back.elevations)
        assertEquals(60.0, back.ascent, 0.0)
        assertEquals(80.0, back.descent, 0.0)
    }

    @Test fun `noise under 3 m doesn't count as climbing`() {
        assertEquals(10.0 to 0.0, RouteElevation.climb(listOf(100.0, 101.0, 99.0, 102.0, 105.0, 110.0)))
    }

    @Test fun `a long recording is sampled to at most 200 heights`() {
        val line = walk(0.0 to 3000.0)
        val profile = RouteElevation.sampled(line.mapIndexed { i, p -> p to i * 0.5 })!!
        assertEquals(200, profile.distances.size)
        assertEquals(150.0, profile.ascent, 1.0)
        assertEquals(profile.length, profile.distances.last(), 1e-9)
    }
}

class BacktrackTest {
    private fun fix(point: Coordinates, t: Long, altitude: Double? = null) = BacktrackFix(point.lat, point.lng, altitude, t)

    @Test fun `a fix is kept every 5 s once it has moved 10 m`() {
        val path = BacktrackPath(startedAt = 0)
        val a = path.record(fix(origin, 0), 5.0)!!
        assertNull(a.record(fix(projectLatLng(origin, 20.0, 0.0, 1.0), 3_000), 5.0))
        assertNull(a.record(fix(projectLatLng(origin, 4.0, 0.0, 1.0), 6_000), 5.0))
        assertNull(a.record(fix(projectLatLng(origin, 20.0, 0.0, 1.0), 6_000), 80.0))
        assertEquals(2, a.record(fix(projectLatLng(origin, 20.0, 0.0, 1.0), 6_000), 5.0)!!.fixes.size)
    }

    @Test fun `a stopped recording expires after 24 hours`() {
        val stopped = BacktrackPath(startedAt = 0, stoppedAt = 1_000)
        assertFalse(stopped.isExpired(1_000 + BacktrackPath.KEEP_FOR_MS - 1))
        assertTrue(stopped.isExpired(1_000 + BacktrackPath.KEEP_FOR_MS))
        assertFalse(BacktrackPath(startedAt = 0).isExpired(Long.MAX_VALUE))
        assertNull(stopped.record(fix(origin, 2_000), 5.0))
    }

    @Test fun `simplifying drops the wobble but keeps the corner`() {
        val line = walk(0.0 to 200.0, 90.0 to 150.0)
        val simple = simplifyPath(line)
        assertTrue(simple.size in 3..6)
        assertEquals(lineLength(line), lineLength(simple), 10.0)
    }

    @Test fun `the way back turns left where the walk turned right`() {
        val walked = walk(0.0 to 200.0, 90.0 to 150.0)
        val path = BacktrackPath(walked.mapIndexed { i, p -> fix(p, i * 6_000L) }, startedAt = 0, stoppedAt = 1)
        val back = path.retrace
        assertEquals(walked.last(), back.first())
        assertEquals(walked.first(), back.last())
        val turns = bends(back)
        assertEquals(1, turns.size)
        assertEquals("left", turns.single().modifier)
    }

    @Test fun `the retrace guides a start, each bend and the end`() {
        val back = simplifyPath(walk(0.0 to 200.0, 90.0 to 150.0, 0.0 to 100.0).reversed())
        val segment = backtrackSegment(back) { "w:$it" }
        assertEquals(listOf("start", "turn", "turn", "destination"), segment.instructions.map { it.type })
        assertEquals(listOf("w:straight", "w:right", "w:left", "w:arrive"), segment.instructions.map { it.text })
        assertEquals(lineLength(back), segment.instructions.sumOf { it.distance }, 1e-6)
        assertEquals(4, buildNavRoute(listOf(segment)).steps.size)
    }

    @Test fun `gentle curves under 45 degrees are not turns`() {
        assertTrue(bends(walk(0.0 to 100.0, 30.0 to 100.0, 60.0 to 100.0)).isEmpty())
        assertEquals("sharp-right", bends(walk(0.0 to 100.0, 160.0 to 100.0)).single().modifier)
    }

    @Test fun `the way back carries the walk's heights reversed`() {
        val walked = walk(0.0 to 200.0)
        val path = BacktrackPath(walked.mapIndexed { i, p -> fix(p, i * 6_000L, 100.0 + i) }, startedAt = 0)
        val profile = path.retraceProfile!!
        assertEquals(120.0, profile.elevations.first(), 1e-6)
        assertEquals(20.0, profile.descent, 1e-6)
        assertNull(BacktrackPath(listOf(fix(origin, 0), fix(walked.last(), 6_000, 5.0)), startedAt = 0).retraceProfile)
    }
}

class MarkedLocationsTest {
    @Test fun `the newest comes first and the 51st pushes out the oldest`() {
        var list = emptyList<MarkedLocation>()
        repeat(51) { list = addingMarked(MarkedLocation("m$it", 0.0, 0.0, createdAt = it.toLong()), list) }
        assertEquals(MARKED_LOCATIONS_LIMIT, list.size)
        assertEquals("m50", list.first().id)
        assertFalse(list.any { it.id == "m0" })
        assertEquals(50, addingMarked(list.last(), list).size)
    }

    @Test fun `coordinates read with hemispheres`() {
        assertEquals("40.7128° N, 74.0060° W", coordinateText(Coordinates(40.7128, -74.006)))
    }
}

class TrailTextTest {
    @Test fun `a route reads its length and climb, and its length alone with no climb`() {
        assertEquals("12.8 km · ↑ 140 m", trailText(app.parchment.types.TrailSummary(12_800.0, 140.0), metric = true))
        assertEquals("6.5 km", trailText(app.parchment.types.TrailSummary(6_500.0, null), metric = true))
        assertNull(trailText(app.parchment.types.TrailSummary(), metric = true))
    }
}

class RouteElevationParseTest {
    @Test fun `the profile beside a trip is read, and too few samples is none`() {
        val entry = kotlinx.serialization.json.Json.parseToJsonElement(
            """{"trip":{},"elevationProfile":{"distances":[0,50,100],"elevations":[210,214,212],"ascent":4,"descent":2}}""",
        ) as kotlinx.serialization.json.JsonObject
        assertEquals(4.0, RouteElevation.from(entry)!!.ascent, 0.0)
        val thin = kotlinx.serialization.json.Json.parseToJsonElement("""{"elevationProfile":{"distances":[0],"elevations":[1],"ascent":0,"descent":0}}""") as kotlinx.serialization.json.JsonObject
        assertNull(RouteElevation.from(thin))
        assertTrue(RouteElevation.isShown("biking") && !RouteElevation.isShown("transit"))
    }
}

class OutdoorsTripTest {
    private fun walk(vararg edges: Triple<Double, Double, String>) = buildNavRoute(
        listOf(
            app.parchment.lib.guidance.NavSegmentInput(
                mode = "walking",
                geometry = walk(0.0 to edges.last().second),
                edgeSegments = edges.map { (start, end, road) -> app.parchment.lib.directions.RouteEdgeSegment(start, end, roadClass = road) },
            ),
        ),
    )

    @Test fun `a walk mostly on paths and tracks switches to outdoors`() {
        assertEquals(WatchMapStyle.outdoors, WatchMapStyle.forTrip(walk(Triple(0.0, 100.0, "residential"), Triple(100.0, 400.0, "path"), Triple(400.0, 600.0, "track"))))
        assertNull(WatchMapStyle.forTrip(walk(Triple(0.0, 400.0, "residential"), Triple(400.0, 600.0, "path"))))
    }
}
