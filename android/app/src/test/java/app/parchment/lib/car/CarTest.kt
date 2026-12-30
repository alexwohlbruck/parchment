package app.parchment.lib.car

import androidx.car.app.navigation.model.LaneDirection
import androidx.car.app.navigation.model.Maneuver
import app.parchment.lib.directions.DrivingSide
import app.parchment.lib.directions.Lane
import app.parchment.lib.directions.LanePlan
import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.directions.RouteInstruction
import app.parchment.lib.directions.maneuverKind
import app.parchment.lib.guidance.CameraMode
import app.parchment.lib.guidance.DistanceUnit
import app.parchment.lib.guidance.RoundaboutShape
import app.parchment.lib.guidance.legDestination
import app.parchment.lib.i18n.Translate
import app.parchment.lib.recents.RecentPlaceEntry
import app.parchment.types.Bookmark
import app.parchment.types.TimelineSegment
import app.parchment.types.TripOption
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

private val keys = Translate { key, args, _ -> if (args.isEmpty()) key else "$key$args" }

class CarManeuverTest {
    private fun type(type: String, modifier: String? = null, exit: Int? = null): Int {
        val instruction = RouteInstruction(type = type, text = "", modifier = modifier, exitNumber = exit)
        return carManeuverType(instruction, maneuverKind(type, modifier))
    }

    @Test fun turnsMapByDirectionAndSharpness() {
        assertEquals(Maneuver.TYPE_TURN_NORMAL_LEFT, type("turn", "left"))
        assertEquals(Maneuver.TYPE_TURN_SHARP_RIGHT, type("turn", "sharp right"))
        assertEquals(Maneuver.TYPE_TURN_SLIGHT_LEFT, type("turn", "slight left"))
        assertEquals(Maneuver.TYPE_KEEP_RIGHT, type("continue", "slight right"))
        assertEquals(Maneuver.TYPE_STRAIGHT, type("continue"))
        assertEquals(Maneuver.TYPE_NAME_CHANGE, type("new name", "straight"))
        assertEquals(Maneuver.TYPE_U_TURN_LEFT, type("turn", "u-turn"))
    }

    @Test fun roundaboutsTakeTheirExitAndRampsForksAndArrivalsKeepTheirSide() {
        assertEquals(Maneuver.TYPE_ROUNDABOUT_ENTER_AND_EXIT_CCW, type("roundabout", "right", exit = 3))
        assertEquals(Maneuver.TYPE_ROUNDABOUT_ENTER_CCW, type("roundabout", "right"))
        assertEquals(3, carRoundaboutExit(RouteInstruction(type = "roundabout", text = "", exitNumber = 3)))
        assertNull(carRoundaboutExit(RouteInstruction(type = "roundabout", text = "", exitNumber = 0)))
        assertEquals(Maneuver.TYPE_OFF_RAMP_SLIGHT_RIGHT, type("off ramp", "slight right"))
        assertEquals(Maneuver.TYPE_ON_RAMP_NORMAL_LEFT, type("on ramp", "left"))
        assertEquals(Maneuver.TYPE_FORK_LEFT, type("fork", "slight left"))
        assertEquals(Maneuver.TYPE_MERGE_RIGHT, type("merge", "slight right"))
        assertEquals(Maneuver.TYPE_DESTINATION_LEFT, type("destination", "left"))
        assertEquals(Maneuver.TYPE_DESTINATION, type("destination"))
        assertEquals(Maneuver.TYPE_DEPART, type("depart"))
    }

    @Test fun aRoundaboutWithItsShapeGoesWithItsExitAngleAndTurnsTheWayTrafficDoes() {
        val instruction = RouteInstruction(type = "roundabout", text = "", modifier = "right", exitNumber = 2)
        val right = carManeuver(instruction, ManeuverKind.Roundabout, DrivingSide.Right, RoundaboutShape(92.4, clockwise = false))
        assertEquals(CarManeuverSpec(Maneuver.TYPE_ROUNDABOUT_ENTER_AND_EXIT_CCW_WITH_ANGLE, 2, 92), right)
        val left = carManeuver(instruction, ManeuverKind.Roundabout, DrivingSide.Left, RoundaboutShape(270.0, clockwise = true))
        assertEquals(CarManeuverSpec(Maneuver.TYPE_ROUNDABOUT_ENTER_AND_EXIT_CW_WITH_ANGLE, 2, 270), left)
    }

    @Test fun withoutAnExitNumberARoundaboutIsOnlyEntered() {
        val instruction = RouteInstruction(type = "roundabout", text = "", modifier = "right")
        assertEquals(CarManeuverSpec(Maneuver.TYPE_ROUNDABOUT_ENTER_CW), carManeuver(instruction, ManeuverKind.Roundabout, DrivingSide.Left, RoundaboutShape(90.0, true)))
    }

    @Test fun leftHandTrafficTurnsRoundaboutExitsAndUTurnsTheOtherWay() {
        val exit = RouteInstruction(type = "exit roundabout", text = "")
        assertEquals(Maneuver.TYPE_ROUNDABOUT_EXIT_CW, carManeuverType(exit, ManeuverKind.Straight, DrivingSide.Left))
        assertEquals(Maneuver.TYPE_U_TURN_RIGHT, carManeuverType(ManeuverKind.UTurn, DrivingSide.Left))
        assertEquals(LaneDirection.SHAPE_U_TURN_RIGHT, laneShape("uturn", DrivingSide.Left))
    }
}

class CarLaneTest {
    @Test fun theArrowTheTurnUsesIsRecommendedOnlyInLanesThatLeadOn() {
        val plan = LanePlan(listOf(
            Lane(listOf("left"), valid = true, recommended = true),
            Lane(listOf("left", "through"), valid = true, recommended = false),
            Lane(listOf("through"), valid = false, recommended = false),
        ))
        assertEquals(
            listOf(
                listOf(CarLaneDirection(LaneDirection.SHAPE_NORMAL_LEFT, true)),
                listOf(CarLaneDirection(LaneDirection.SHAPE_NORMAL_LEFT, true), CarLaneDirection(LaneDirection.SHAPE_STRAIGHT, false)),
                listOf(CarLaneDirection(LaneDirection.SHAPE_STRAIGHT, false)),
            ),
            carLanes(plan, ManeuverKind.Left),
        )
    }

    @Test fun aBendUsesTheThroughLaneWhenNoSlightArrowIsPainted() {
        val plan = LanePlan(listOf(Lane(listOf("through", "right"), valid = true, recommended = true)))
        assertEquals(
            listOf(listOf(CarLaneDirection(LaneDirection.SHAPE_STRAIGHT, true), CarLaneDirection(LaneDirection.SHAPE_NORMAL_RIGHT, false))),
            carLanes(plan, ManeuverKind.SlightRight),
        )
    }
}

class CarEstimateTest {
    @Test
    fun `the cluster refreshes on signal loss and recovery with unchanged estimates`() {
        val normal = CarTripKey(1, false, carShownEstimate(600.0, 8_000.0, metric = true), false, "I-77")
        val lost = normal.copy(currentRoad = "GPS signal lost")
        assertTrue(normal != lost)
        assertEquals(normal, lost.copy(currentRoad = "I-77"))
    }

    private val planned = 10_000_000L

    @Test fun timeColourFollowsHowLateTheArrivalRuns() {
        val now = 9_000_000L
        assertEquals(CarTimeColor.OnTime, carTimeColor(1_000.0, planned, now))
        assertEquals(CarTimeColor.OnTime, carTimeColor(1_000.0 + 4 * 60, planned, now))
        assertEquals(CarTimeColor.Late, carTimeColor(1_000.0 + 5 * 60, planned, now))
        assertEquals(CarTimeColor.VeryLate, carTimeColor(1_000.0 + 15 * 60, planned, now))
        assertEquals(CarTimeColor.OnTime, carTimeColor(99_999.0, null, now))
    }

    @Test fun distancesUseTheBannersRoundingAndUnits() {
        assertEquals(CarDistance(0.4, DistanceUnit.Mi), carDistance(640.0, metric = false))
        assertEquals(CarDistance(260.0, DistanceUnit.Ft), carDistance(80.0, metric = false))
        assertEquals(CarDistance(1.5, DistanceUnit.Km), carDistance(1_520.0, metric = true))
        assertEquals(CarDistance(250.0, DistanceUnit.M), carDistance(233.0, metric = true))
    }

    @Test fun anUpdateIsSentOnlyWhenTheShownMinuteOrDistanceChanges() {
        val a = carShownEstimate(600.0, 8_000.0, metric = true)
        assertEquals(a, carShownEstimate(590.0, 7_990.0, metric = true))
        assertTrue(a != carShownEstimate(560.0, 7_990.0, metric = true))
        assertTrue(a != carShownEstimate(590.0, 7_400.0, metric = true))
    }
}

class CarPlacesTest {
    private fun bookmark(id: String, frequent: String?) = Bookmark(id = id, name = id, lat = 35.2, lng = -80.8, frequentType = frequent)

    @Test fun frequentsListHomeWorkSchoolThenCustomInSavedOrder() {
        val places = carFrequents(
            listOf(bookmark("gym", "custom"), bookmark("school", "school"), bookmark("plain", null), bookmark("work", "work"),
                bookmark("cafe", "custom"), bookmark("home", "home")),
            keys,
        )
        assertEquals(listOf("home", "work", "school", "gym", "cafe"), places.map { it.id })
        assertEquals("library.types.home", places[0].title)
        assertEquals("gym", places[3].title)
    }

    @Test fun recentsAreNewestFirstPlacesOnly() {
        val entry = { id: String, at: Long -> RecentPlaceEntry(id = id, title = id, lat = 35.0, lng = -80.0, at = at) }
        assertEquals(listOf("new", "old"), carRecents(listOf(entry("old", 1), entry("transit-route/blue", 3), entry("new", 2))).map { it.id })
    }

    @Test fun aClosedLibraryLeavesOnlyRecents() {
        val place = CarPlace("p", "P", null, app.parchment.types.Coordinates(35.0, -80.0))
        val collection = CarCollection("c", "C")
        assertEquals(
            listOf(CarPlacesSection.Frequents(listOf(place)), CarPlacesSection.Recents(listOf(place)), CarPlacesSection.Collections(listOf(collection))),
            carPlacesSections(libraryOpen = true, listOf(place), listOf(place), listOf(collection)),
        )
        assertEquals(listOf(CarPlacesSection.Recents(listOf(place))), carPlacesSections(libraryOpen = false, listOf(place), listOf(place), listOf(collection)))
        assertEquals(emptyList<CarPlacesSection>(), carPlacesSections(libraryOpen = false, listOf(place), emptyList(), listOf(collection)))
    }
}

class CarGuidanceRegressionTest {
    @Test fun mapCentresOnTheIntersectionOfTheCardAndDockInsets() {
        val area = carSafeArea(1200, 720, CarArea(500, 0, 1200, 720), CarArea(0, 20, 1150, 600))
        assertEquals(listOf(500, 20, 50, 120), carMapPadding(1200, 720, area).toList())
        assertEquals(CarArea(0, 0, 800, 400), carSafeArea(800, 400, CarArea(900, 0, 1200, 720), null))
    }

    @Test fun keepRightUsesBothRightLanesAndNeverTheFallbackThroughLane() {
        val plan = LanePlan(listOf("through", "right", "right").map { Lane(listOf(it), true, false) })
        assertEquals(listOf(false, true, true), carLanes(plan, ManeuverKind.KeepRight).map { it.single().recommended })
        assertEquals(listOf(true, false, false), carLanes(plan, ManeuverKind.Straight).map { it.single().recommended })
    }

    @Test fun preferThePlannerPickWhenEveryLaneIsThrough() {
        val plan = LanePlan(List(3) { Lane(listOf("through"), true, it == 2) })
        assertEquals(listOf(false, false, true), carLanes(plan, ManeuverKind.KeepRight).map { it.single().recommended })
    }

    @Test fun typoSuggestionsPreserveHouseNumbersAndRejectOtherRoads() {
        val retry = requireNotNull(addressRetry("1918 randoplh"))
        assertEquals("1918 rando", retry.prefix)
        assertTrue(retry.accepts("1918 Randolph Road"))
        assertTrue(!retry.accepts("1919 Randolph Road"))
        assertTrue(!retry.accepts("1918 Random Lane"))
        assertNull(addressRetry("1918"))
    }
}

class CarProjectionTest {
    @Test fun tiltedRoadStaysAboveMarkerWithEitherSidePanel() {
        for (dx in listOf(-260, 0, 260)) {
            val pads = intArrayOf(maxOf(0, 2 * dx), 30, maxOf(0, -2 * dx), 100)
            assertEquals(2.0, resselFollowBearing(2.0, 0.0, 720, pads), 0.0)
            val yaw = Math.toRadians(2.0 - resselFollowBearing(2.0, 55.0, 720, pads))
            val focal = 360 / kotlin.math.tan(0.6435 / 2)
            val farX = (800 * dx + focal * 600 * kotlin.math.sin(yaw)) /
                (800 + 600 * kotlin.math.cos(yaw) * kotlin.math.sin(Math.toRadians(55.0)))
            assertEquals(dx.toDouble(), farX, 0.001)
        }
    }
}
