package app.parchment.lib.library

import app.parchment.lib.directions.PathStats
import app.parchment.lib.directions.TripPath
import app.parchment.lib.directions.tripPath
import app.parchment.types.RouteWaypoint
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val A = RouteWaypoint(0.0, 0.0)
private val B = RouteWaypoint(0.0, 1.0)
private val C = RouteWaypoint(1.0, 1.0)
private val D = RouteWaypoint(1.0, 0.0)
private fun straight(w: RouteWaypoint) = w.withPathMode(STRAIGHT)

/** Each leg as "from>to", with `~` when drawn straight. */
private fun legs(w: List<RouteWaypoint>): List<String> {
    fun key(p: RouteWaypoint) = listOf("A", "B", "C", "D")[listOf(A, B, C, D).indexOfFirst { it.lat == p.lat && it.lng == p.lng }]
    return w.zipWithNext { a, b -> "${key(a)}>${key(b)}${if (b.pathMode == STRAIGHT) "~" else ""}" }
}

private fun json(text: String) = Json.parseToJsonElement(text).jsonObject

class RouteWaypointsTest {
    @Test fun insertSplitsAStraightLegAndInventsNoModeAtTheEnds() {
        assertEquals(listOf("A>B~", "B>C~"), legs(insertWaypoint(listOf(A, straight(C)), 1, B)))
        assertEquals(listOf("A>B~", "B>C"), legs(insertWaypoint(listOf(A, straight(B)), 2, C)))
        assertNull(insertWaypoint(listOf(straight(B)), 0, A)[1].pathMode)
    }

    @Test fun removeKeepsTheModeIntoTheNextPointAndKeepsLoopsClosed() {
        assertEquals(listOf("A>C~"), legs(removeWaypoint(listOf(A, B, straight(C)), 1)))
        assertEquals(listOf("A>C"), legs(removeWaypoint(listOf(A, straight(B), C), 1)))
        val loop = removeWaypoint(listOf(A, B, C, straight(A)), 0)
        assertTrue(isClosedLoop(loop))
        assertEquals(listOf("B>C", "C>B~"), legs(loop))
    }

    @Test fun reverseOutAndBackAndStartLoopKeepEachLegsMode() {
        assertEquals(listOf("C>B", "B>A~"), legs(reverseWaypoints(listOf(A, straight(B), C))))
        assertEquals(listOf("A>B~", "B>C", "C>B", "B>A~"), legs(outAndBack(listOf(A, straight(B), C))))
        assertEquals(listOf("C>D", "D>A~", "A>B~", "B>C"), legs(startLoopAt(listOf(A, straight(B), C, D, straight(A)), 2)))
    }

    @Test fun turnaroundsFindTheApexOfAnOutAndBack() {
        assertEquals(listOf(2), routeTurnarounds(outAndBack(listOf(A, B, C))))
        assertTrue(routeTurnarounds(listOf(A, B, C)).isEmpty())
    }
}

class RoutePathJoinTest {
    @Test fun runsGroupConsecutiveLegsByMode() {
        assertEquals(listOf(PathRun(false, 0, 1), PathRun(true, 1, 3), PathRun(false, 3, 4)), pathRuns(listOf(A, B, straight(C), straight(D), A)))
    }

    @Test fun joinKeepsASharedVertexOnceAndFillsElevation() {
        val routed = TripPath(listOf(listOf(0.0, 0.0), listOf(1.0, 0.0)), listOf(10.0, 20.0), listOf(JsonNull), PathStats(100.0, 60.0, 10.0))
        val joined = joinPaths(listOf(routed, straightPath(listOf(B, C), "walking")))
        assertEquals(listOf(listOf(0.0, 0.0), listOf(1.0, 0.0), listOf(1.0, 1.0)), joined.geometry)
        assertEquals(listOf(10.0, 20.0, 20.0), joined.elevation)
        assertEquals(10.0, joined.stats.elevationGain)
        assertEquals(listOf(10.0, 10.0, 20.0, 30.0, 30.0), fillElevation(listOf(null, 10.0, null, 30.0, null)))
    }

    @Test fun straightLegsAreTimedAtTheModesSpeed() {
        val path = straightPath(listOf(A, B), "walking")
        assertEquals(path.stats.distance / 1.4, path.stats.duration, 1e-9)
    }
}

class TripPathTest {
    @Test fun readsLeafLegsEdgesAndCues() {
        val path = tripPath(json("""
        { "segments": [{ "mode": "walking", "totalElevationGain": 4, "details": { "multimodalSegments": [
            { "mode": "walking", "distance": 50, "duration": 40,
              "geometry": [{ "lat": 0, "lng": 0, "elevation": 1 }, { "lat": 0, "lng": 1 }],
              "edgeSegments": [{ "startDistance": 0, "endDistance": 10.04, "surface": "paved" },
                               { "startDistance": 10.04, "endDistance": 20, "surface": "paved" }],
              "instructions": [{ "type": "depart", "text": "Go", "coordinate": { "lat": 0, "lng": 0 }, "distance": 30 },
                               { "type": "arrive", "text": "Done", "coordinate": { "lat": 0, "lng": 1 }, "distance": 0 }] }] } }],
          "tripStats": { "totalDistance": 50, "totalDuration": 40 } }
        """))
        assertEquals(listOf(listOf(0.0, 0.0), listOf(1.0, 0.0)), path.geometry)
        assertEquals(listOf(1.0, 0.0), path.elevation)
        assertEquals(PathStats(50.0, 40.0, 4.0), path.stats)
        val segment = path.segments[0].jsonObject
        assertEquals(1, segment["edges"]!!.jsonArray.size)
        assertEquals(20.0, segment["edges"]!!.jsonArray[0].jsonObject["endDistance"]!!.jsonPrimitive.double, 0.0)
        assertEquals(30.0, segment["cues"]!!.jsonArray[1].jsonObject["startDistance"]!!.jsonPrimitive.double, 0.0)
    }
}

class RouteLegsTest {
    @Test fun splitsARetracedPathInTravelOrderAndFindsTheLegUnderAPoint() {
        val geometry = listOf(listOf(0.0, 0.0), listOf(1.0, 0.0), listOf(2.0, 0.0), listOf(1.0, 0.0), listOf(0.0, 0.0))
        val split = splitLegs(geometry, listOf(RouteWaypoint(0.0, 0.0), RouteWaypoint(0.0, 2.0), RouteWaypoint(0.0, 0.0)))
        assertEquals(listOf(geometry.subList(0, 3), geometry.subList(2, 5)), split)
        val legs = listOf(listOf(listOf(0.0, 0.0), listOf(0.01, 0.0)), listOf(listOf(0.01, 0.0), listOf(0.01, 0.01)))
        assertEquals(1, nearestLeg(legs, listOf(0.0101, 0.005))?.leg)
    }
}

class RouteImportTest {
    private fun zigzag(n: Int) = List(n) { listOf(it * 0.001, if (it % 2 == 1) 0.0005 else 0.0, 100.0 + it) }

    @Test fun joinsAMultiPartLineAndTakesItsName() {
        val collection = json("""
        { "type": "FeatureCollection", "features": [
          { "type": "Feature", "properties": { "name": "Summit" }, "geometry": { "type": "Point", "coordinates": [5, 5] } },
          { "type": "Feature", "properties": { "name": " Loop " },
            "geometry": { "type": "MultiLineString", "coordinates": [[[0, 0], [1, 0]], [[1, 0], [2, 0]]] } }] }
        """)
        assertEquals(ImportedTrack("Loop", listOf(listOf(0.0, 0.0), listOf(1.0, 0.0), listOf(2.0, 0.0))), trackFromCollection(collection, "file"))
        assertNull(trackFromCollection(json("""{ "features": [{ "geometry": { "type": "Point", "coordinates": [0, 0] } }] }"""), "file"))
    }

    @Test fun simplifyFitsTheLimitAndKeepsBothEnds() {
        val kept = simplifyTrack(zigzag(500), 40)
        assertTrue(kept.size in 3..40)
        assertEquals(listOf(0.0, 0.0), kept.first())
        assertEquals(listOf(0.499, 0.0005), kept.last())
        assertEquals(10, simplifyTrack(zigzag(10), 40).size)
    }

    @Test fun waypointsKeepTheTrackStraightOrLeaveItToTheRouter() {
        val track = ImportedTrack("x", zigzag(5))
        val drawn = trackWaypoints(track, followRoads = false)
        assertNull(drawn[0].pathMode)
        assertTrue(drawn.drop(1).all { it.pathMode == STRAIGHT })
        assertTrue(trackWaypoints(track, followRoads = true).all { it.pathMode == null })
    }
}

class RoutePreferencesTest {
    @Test fun drivingTakesNoneAndCyclingKeepsBikeOptions() {
        val prefs = RoutePreferences(avoidHills = true, preferPaved = true, bicycleType = "Road")
        assertEquals(JsonObject(emptyMap()), prefs.routing("driving"))
        assertNull(prefs.saved("driving"))
        assertEquals(json("""{ "hills": 0, "surfaceQuality": 1, "bicycleType": "Road" }"""), prefs.routing("cycling"))
        assertEquals(json("""{ "avoidHills": true }"""), prefs.saved("walking"))
        assertNull(RoutePreferences().saved("walking"))
        assertEquals(prefs, RoutePreferences.from(JsonObject(mapOf("avoidHills" to JsonPrimitive(true), "preferPaved" to JsonPrimitive(true),
            "bicycleType" to JsonPrimitive("Road"), "x" to JsonArray(emptyList())))))
    }
}
