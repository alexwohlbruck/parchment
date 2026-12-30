package app.parchment.components.map

import app.parchment.lib.location.RoadMatcher
import app.parchment.lib.location.TrackedPosition
import app.parchment.types.Coordinates
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.maplibre.geojson.Feature
import org.junit.Test

class RoadFeaturesTest {
    private val car = Coordinates(35.2, -80.80005)

    @Test fun localTileLinesFeedTheFreeRoamMatcher() {
        val roads = nativeRoads(car) { layer, bounds ->
            assertEquals("transportation", layer)
            assertArrayEquals(doubleArrayOf(-80.80355, 35.1975, -80.79655, 35.2025), bounds, 1e-9)
            """{"type":"FeatureCollection","features":[
                {"type":"Feature","properties":{"class":"primary","oneway":1},"geometry":{"type":"LineString","coordinates":[[-80.8,35.199,2],[-80.8,35.201,2]]}},
                {"type":"Feature","properties":{"class":"minor","oneway":-1},"geometry":{"type":"MultiLineString","coordinates":[[[-80.802,35.199],[-80.802,35.201]],[[-80.802,35.201],[-80.801,35.202]]]}},
                {"type":"Feature","properties":{"class":"service","service":"parking_aisle"},"geometry":{"type":"LineString","coordinates":[[-80.80005,35.199],[-80.80005,35.201]]}},
                {"type":"Feature","properties":{"class":"path"},"geometry":{"type":"LineString","coordinates":[[-80.80005,35.199],[-80.80005,35.201]]}}
            ]}"""
        }
        assertEquals(listOf(1, -1, -1), roads.map { it.oneway })
        val fix = TrackedPosition(1.0, car, 15.0, 1.0, 4.0, 6.0, false)
        val snap = requireNotNull(RoadMatcher().match(fix, roads))
        assertEquals(-80.8, snap.position.lng, 1e-7)
        assertEquals(0.0, snap.bearing, 1e-4)
    }

    @Test fun groupedFeaturesKeepOnlyLocalLinesIncludingCrossingsWithBothEndsOutside() {
        val roads = nativeRoads(car) { _, _ ->
            """{"type":"FeatureCollection","features":[
                {"type":"Feature","properties":{"class":"minor"},"geometry":{"type":"MultiLineString","coordinates":[
                    [[-80.7,35.199],[-80.7,35.201]], [[-80.8,35.1],[-80.8,35.3]], [[-80.9,35.4],[-80.7,35.4]]
                ]}}
            ]}"""
        }
        assertEquals(listOf(Coordinates(35.1, -80.8), Coordinates(35.3, -80.8)), roads.single().points)
    }

    @Test fun renderedLanesPreserveGroupDirectionAndTurnRestrictions() {
        val response = """{"type":"FeatureCollection","more":false,"features":[
            {"type":"Feature","properties":{"group":"road-N","lane":0,"width":3.3,"class":"tertiary","oneway":1,"turnOnly":true},"geometry":{"type":"LineString","coordinates":[[-80.8,35.199],[-80.8,35.201]]}}
        ]}"""
        val lane = nativeMotorLanes(car) { response }.single()
        assertEquals("road-N", lane.group)
        assertEquals(0, lane.lane)
        assertEquals(3.3, lane.width, 1e-6)
        assertTrue(lane.turnOnly)
        assertEquals(Coordinates(35.199, -80.8), lane.points.first())
        assertTrue(nativeMotorLanes(car) { response.replace("3.3", "-1") }.isEmpty())
        assertTrue(nativeMotorLanes(car) { "" }.isEmpty())
    }

    @Test fun mapLibreUsesTaggedCarriagewayWidthAndItsOwnCenterline() {
        val feature = Feature.fromJson("""{"type":"Feature","properties":{"class":"tertiary","lanes":4,"lanes:forward":3,
            "lanes:backward":1,"width":14,"driving_side":"right"},"geometry":{"type":"LineString","coordinates":[[-80.8,35.199],[-80.8,35.201]]}}""")
        val lanes = requireNotNull(roads(feature).single().lanes)
        assertEquals(listOf(-1.75, 1.75, 5.25), lanes.forward)
        assertEquals(listOf(5.25), lanes.backward)
    }

    @Test fun noTilesOrInvalidResponseLeavesTheGpsFixAlone() {
        for (reply in listOf("", "{", """{"type":"FeatureCollection","features":[]}""")) {
            assertTrue(nativeRoads(car) { _, _ -> reply }.isEmpty())
        }
    }
}
