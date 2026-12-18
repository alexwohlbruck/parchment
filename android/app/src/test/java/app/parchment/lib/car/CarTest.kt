package app.parchment.lib.car

import androidx.car.app.navigation.model.LaneDirection
import androidx.car.app.navigation.model.Maneuver
import app.parchment.lib.directions.Lane
import app.parchment.lib.directions.LanePlan
import app.parchment.lib.directions.ManeuverKind
import app.parchment.lib.directions.RouteInstruction
import app.parchment.lib.directions.maneuverKind
import app.parchment.lib.guidance.CameraMode
import app.parchment.lib.guidance.DistanceUnit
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

    @Test fun signedOutAndLockedReplaceTheLibrarySectionsWithOneLine() {
        val place = CarPlace("p", "P", null, app.parchment.types.Coordinates(35.0, -80.0))
        val collection = CarCollection("c", "C")
        assertEquals(
            listOf(CarPlacesSection.Frequents(listOf(place)), CarPlacesSection.Recents(listOf(place)), CarPlacesSection.Collections(listOf(collection))),
            carPlacesSections(CarLibrary.Open, listOf(place), listOf(place), listOf(collection), keys),
        )
        assertEquals(
            listOf(CarPlacesSection.Message("guidance.car.browse.signedOut"), CarPlacesSection.Recents(listOf(place))),
            carPlacesSections(CarLibrary.SignedOut, listOf(place), listOf(place), listOf(collection), keys),
        )
        assertEquals(
            listOf(CarPlacesSection.Message("guidance.car.browse.libraryLocked")),
            carPlacesSections(CarLibrary.Locked, listOf(place), emptyList(), listOf(collection), keys),
        )
        assertEquals(listOf(CarPlacesSection.Message("guidance.car.browse.empty")), carPlacesSections(CarLibrary.Open, emptyList(), emptyList(), emptyList(), keys))
    }
}

class CarRouteTest {
    private fun drive(id: String, seconds: Double, streets: List<Pair<String, Double>>, mode: String = "driving"): TripOption {
        val steps = JsonArray(streets.map { (name, meters) ->
            JsonObject(mapOf("type" to JsonPrimitive("turn"), "text" to JsonPrimitive(""), "streetName" to JsonPrimitive(name), "distance" to JsonPrimitive(meters)))
        })
        val segment = TimelineSegment(id = "s", legIndex = 0, mode = mode, vehicleType = mode, startTime = Instant.EPOCH, endTime = Instant.EPOCH,
            duration = seconds, distance = 0.0, raw = JsonObject(mapOf("instructions" to steps)))
        return TripOption(id = id, mode = mode, vehicleType = mode, totalDuration = seconds, totalDistance = 0.0, segments = listOf(segment),
            startTime = Instant.EPOCH, endTime = Instant.EPOCH, isRecommended = false, rank = 0)
    }

    @Test fun choicesAreAtMostThreeDrivesFastestFirst() {
        val trips = listOf(drive("slow", 1_500.0, emptyList()), drive("walk", 10.0, emptyList(), mode = "walking"),
            drive("fast", 900.0, emptyList()), drive("mid", 1_200.0, emptyList()), drive("slowest", 2_000.0, emptyList()))
        val choices = carRouteChoices(trips, keys) { "${it.toInt()}s" }
        assertEquals(listOf("fast", "mid", "slow"), choices.map { it.trip.id })
        assertEquals("guidance.car.preview.fastest", choices[0].comparison)
        assertEquals("guidance.alternatives.slower{duration=300s}", choices[1].comparison)
        assertEquals(null, carRouteChoices(trips.take(1), keys) { "${it.toInt()}s" }.single().comparison)
    }

    @Test fun aDriveWithAWalkAtTheEndCountsButTransitDoesNot() {
        val drive = drive("d", 600.0, emptyList())
        val walk = drive("w", 60.0, emptyList(), mode = "walking").segments
        val transit = drive("t", 60.0, emptyList(), mode = "transit").segments
        assertTrue(isCarDrive(drive.copy(segments = drive.segments + walk)))
        assertTrue(!isCarDrive(drive.copy(segments = drive.segments + transit)))
        assertTrue(!isCarDrive(drive("w2", 60.0, emptyList(), mode = "walking")))
    }

    @Test fun theDestinationIsNamedAfterTheChosenPlaceOverThePlannersLabel() {
        val trip = drive("d", 600.0, emptyList())
        val planned = trip.copy(segments = trip.segments.map { it.copy(end = JsonObject(mapOf("label" to JsonPrimitive("Discovery Place Science")))) })
        assertEquals("Home", legDestination(carDestinationNamed(planned, "Home").segments))
        val unlabelled = trip.copy(segments = trip.segments.map { it.copy(end = JsonObject(mapOf("label" to JsonPrimitive("")))) })
        assertEquals("Home", legDestination(carDestinationNamed(unlabelled, "Home").segments))
    }
}

class CarNavigateRequestTest {
    @Test fun pointsGoToThePreviewAndTextToSearch() {
        val labelled = carNavigateRequest("geo:0,0?q=35.22,-80.84(Home)", "Pin") as CarNavigateRequest.To
        assertEquals("Home", labelled.place.title)
        assertEquals(35.22, labelled.place.coordinates.lat, 1e-9)
        assertEquals("Pin", (carNavigateRequest("geo:35.22,-80.84", "Pin") as CarNavigateRequest.To).place.title)
        assertEquals(CarNavigateRequest.Search("coffee near me"), carNavigateRequest("geo:0,0?q=coffee%20near%20me", "Pin"))
        assertNull(carNavigateRequest("https://example.com", "Pin"))
    }
}

class CarClusterTest {
    @Test fun theClusterStaysFlatInThePhonesOrientation() {
        assertEquals(CameraMode.NorthUp, clusterCameraMode(CameraMode.NorthUp))
        assertEquals(CameraMode.HeadingUp, clusterCameraMode(CameraMode.HeadingUp))
        assertEquals(CameraMode.HeadingUp, clusterCameraMode(CameraMode.Follow3d))
    }

    @Test fun aMovingCarReachesTheManeuverAtItsSpeed() {
        assertEquals(20.0, carStepSeconds(300.0, 15.0, 3_000.0, 600.0), 1e-9)
    }

    @Test fun aStoppedCarTakesTheTripsOwnPaceToTheManeuver() {
        assertEquals(60.0, carStepSeconds(300.0, 0.0, 3_000.0, 600.0), 1e-9)
        assertEquals(600.0, carStepSeconds(5_000.0, 0.0, 3_000.0, 600.0), 1e-9)
        assertEquals(0.0, carStepSeconds(300.0, 0.0, 0.0, 0.0), 1e-9)
    }
}

class CarMapLookTest {
    @Test fun progressHidesTheDrivenShareOfTheRoute() {
        assertEquals(0.25, carRouteProgress(250.0, 1_000.0), 1e-9)
        assertEquals(1.0, carRouteProgress(1_200.0, 1_000.0), 1e-9)
        assertEquals(0.0, carRouteProgress(-5.0, 1_000.0), 1e-9)
        assertEquals(0.0, carRouteProgress(10.0, 0.0), 1e-9)
    }

    @Test fun theDrivenPartIsTrimmedEveryTenMetres() {
        assertEquals(0.01, carTrimStep(1_000.0), 1e-9)
        assertEquals(0.05, carTrimStep(50.0), 1e-9)
        assertEquals(1.0, carTrimStep(0.0), 1e-9)
    }

    @Test fun paddingKeepsTheFocusBesideTheCards() {
        assertEquals(listOf(520, 80, 24, 16), carMapPadding(1024, 600, CarArea(520, 80, 1000, 584)).toList())
        assertEquals(listOf(0, 0, 0, 0), carMapPadding(1024, 600, null).toList())
        assertEquals(listOf(0, 0, 0, 0), carMapPadding(1024, 600, CarArea(10, 10, 10, 400)).toList())
    }

    @Test fun nightIsDarkerThanDayForTheTurnCardAndRoute() {
        fun luminance(argb: Int) = (argb shr 16 and 0xFF) * 0.299 + (argb shr 8 and 0xFF) * 0.587 + (argb and 0xFF) * 0.114
        assertTrue(luminance(carMapPalette(dark = true).turnCard) < luminance(carMapPalette(dark = false).turnCard))
        assertTrue(luminance(carMapPalette(dark = true).alternate) < luminance(carMapPalette(dark = false).alternate))
    }
}
