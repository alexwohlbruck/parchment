package app.parchment.lib.directions

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class RouteTrackTest {
    private val line = listOf(listOf(0.0, 0.0), listOf(0.01, 0.0), listOf(0.02, 0.0))
    private val distances = cumulativeDistances(line)

    @Test fun `pointAlong interpolates and clamps`() {
        assertEquals(0.005, pointAlong(line, distances, distances[1] / 2)!![0], 1e-6)
        assertEquals(listOf(0.02, 0.0), pointAlong(line, distances, 1e9))
        assertEquals(listOf(0.0, 0.0), pointAlong(line, distances, -5.0))
    }

    @Test fun `routeEdges offset and scale each leg`() {
        val legs = Json.parseToJsonElement(
            """[{"geometry":[[0,0],[0.01,0]],"distance":1000,"edges":[{"startDistance":0,"endDistance":1000,"surface":"paved"}]},
                {"geometry":[[0.01,0],[0.02,0]],"distance":1000,"edges":[{"startDistance":0,"endDistance":500,"surface":"gravel"}]}]""",
        ).jsonArray.map { it.jsonObject }
        val along = cumulativeDistances(listOf(listOf(0.0, 0.0), listOf(0.01, 0.0), listOf(0.01, 0.0), listOf(0.02, 0.0)))
        val edges = routeEdges(legs, along)
        assertEquals(along[1], edges[1].startDistance, 1e-3)
        assertEquals(along[1] * 1.5, edges[1].endDistance, 1e-3)
        assertTrue(routeEdges(legs.map { JsonObject(it - "edges") }, along).isEmpty())
    }
}

class ElevationProfileTest {
    private val ramp = (0..100).map { ProfilePoint(it * 10.0, if (it < 50) it * 0.5 else 25.0) }

    @Test fun `profile keeps only vertices with an elevation`() {
        val profile = elevationProfile(listOf(listOf(0.0, 0.0), listOf(0.001, 0.0), listOf(0.002, 0.0)), listOf(10.0, 20.0))
        assertEquals(2, profile.size)
        assertEquals(ProfilePoint(0.0, 10.0), profile[0])
        assertTrue(elevationProfile(listOf(listOf(0.0, 0.0)), null).isEmpty())
    }

    @Test fun `domain pads twelve percent and a flat profile gets a band`() {
        assertEquals(-12.0 to 112.0, elevationDomain(listOf(ProfilePoint(0.0, 0.0), ProfilePoint(1.0, 100.0))))
        val flat = elevationDomain(listOf(ProfilePoint(0.0, 50.0)))
        assertEquals(47.6, flat.first, 1e-9)
        assertEquals(0.0 to 100.0, elevationDomain(emptyList()))
    }

    @Test fun `edges are half open`() {
        val edges = listOf(RouteEdgeSegment(0.0, 10.0), RouteEdgeSegment(10.0, 25.0))
        assertEquals(0, findEdgeIndex(edges, 0.0))
        assertEquals(1, findEdgeIndex(edges, 10.0))
        assertEquals(-1, findEdgeIndex(edges, 25.0))
    }

    @Test fun `runs start on the previous run's last point`() {
        val data = listOf(0.0, 5.0, 10.0, 15.0).map { ProfilePoint(it, it) }
        val runs = profileRuns(data, listOf(RouteEdgeSegment(0.0, 10.0), RouteEdgeSegment(10.0, 25.0)))
        assertEquals(listOf(listOf(0.0, 5.0), listOf(5.0, 10.0, 15.0)), runs.map { r -> r.points.map { it.distance } })
        assertEquals(listOf(-1), profileRuns(data, emptyList()).map { it.edgeIndex })
    }

    @Test fun `grades read the climb and the flat`() {
        val stretches = gradeStretches(ramp, 100.0)
        assertEquals(5.0, stretches[1].grade, 0.5)
        assertEquals(0.0, stretches.last().grade, 0.05)
        assertEquals(5.0, maxGrade(ramp), 0.5)
        assertEquals(0.0, maxGrade(listOf(ProfilePoint(0.0, 0.0), ProfilePoint(50.0, 10.0))), 0.0)
        assertEquals(0.0 to 25.0, elevationRange(ramp))
    }

    @Test fun `incline reads the elevation, other profiles pass edges through`() {
        val climb = (0..50).map { ProfilePoint(it * 10.0, it * 0.5) }
        val edges = listOf(RouteEdgeSegment(0.0, 500.0, surface = "gravel", averageSlope = 31.0))
        val incline = edgesForProfile(RouteProfileType.Incline, edges, climb)
        assertTrue(incline.size > 1)
        assertTrue(abs(incline[1].averageSlope!! - 5) < 0.5)
        assertEquals(edges, edgesForProfile(RouteProfileType.Surface, edges, climb))
    }

    @Test fun `surface breakdown groups by distance`() {
        val shares = surfaceBreakdown(listOf(
            RouteEdgeSegment(0.0, 500.0, surface = "paved"),
            RouteEdgeSegment(500.0, 700.0, surface = "paved_rough"),
            RouteEdgeSegment(700.0, 900.0, surface = "gravel"),
            RouteEdgeSegment(900.0, 950.0),
        ), 1000.0)
        assertEquals(listOf(SurfaceKind.Paved, SurfaceKind.Unpaved, SurfaceKind.Unknown), shares.map { it.kind })
        assertEquals(listOf(700.0, 200.0, 100.0), shares.map { it.distance })
        assertTrue(surfaceBreakdown(emptyList(), 1000.0).isEmpty())
    }
}
