@preconcurrency import MapLibre
import CarPlay
import Foundation
import Testing
@testable import Parchment
@testable import ParchmentKit

struct CarManeuverTests {
    private func step(_ type: String, _ modifier: String? = nil, exit: Int? = nil) -> NavInstruction {
        var instruction = GuidanceFixtures.instruction(type, GuidanceFixtures.origin, modifier: modifier)
        instruction.exitNumber = exit
        return instruction
    }

    @Test func turnsMapByDirectionAndSharpness() {
        #expect(CarManeuvers.type(step("turn", "left")) == .leftTurn)
        #expect(CarManeuvers.type(step("turn", "sharp right")) == .sharpRightTurn)
        #expect(CarManeuvers.type(step("turn", "slight left")) == .slightLeftTurn)
        #expect(CarManeuvers.type(step("turn", "u-turn")) == .uTurn)
        #expect(CarManeuvers.type(step("continue", "slight right")) == .keepRight)
        #expect(CarManeuvers.type(step("continue")) == .followRoad)
        #expect(CarManeuvers.type(step("new name", "straight")) == .followRoad)
    }

    @Test func roundaboutsCarryTheirExitUpTo19() {
        #expect(CarManeuvers.type(step("roundabout", "right", exit: 1)) == .roundaboutExit1)
        #expect(CarManeuvers.type(step("roundabout", "right", exit: 3)) == .roundaboutExit3)
        #expect(CarManeuvers.type(step("roundabout", "right", exit: 19)) == .roundaboutExit19)
        #expect(CarManeuvers.type(step("roundabout", "right", exit: 20)) == .enterRoundabout)
        #expect(CarManeuvers.type(step("roundabout", "right")) == .enterRoundabout)
        #expect(CarManeuvers.type(step("exit roundabout", "right")) == .exitRoundabout)
    }

    @Test func rampsForksEndsAndArrivalsKeepTheirSide() {
        #expect(CarManeuvers.type(step("off ramp", "slight right")) == .highwayOffRampRight)
        #expect(CarManeuvers.type(step("off ramp")) == .offRamp)
        #expect(CarManeuvers.type(step("on ramp", "left")) == .onRamp)
        #expect(CarManeuvers.type(step("fork", "slight left")) == .keepLeft)
        #expect(CarManeuvers.type(step("end of road", "right")) == .rightTurnAtEnd)
        #expect(CarManeuvers.type(step("destination", "left")) == .arriveAtDestinationLeft)
        #expect(CarManeuvers.type(step("destination")) == .arriveAtDestination)
        #expect(CarManeuvers.type(step("depart")) == .startRoute)
    }

    @Test func exitLabelIsTheRefElseTheNumberButNeverARoundaboutExit() {
        var ramp = step("off ramp", "right", exit: 12)
        #expect(CarManeuvers.exitLabel(ramp) == "12")
        ramp.exitRef = "12A"
        #expect(CarManeuvers.exitLabel(ramp) == "12A")
        #expect(CarManeuvers.exitLabel(step("roundabout", "right", exit: 2)) == nil)
    }

    @Test func instructionVariantsShortenToTheRoad() {
        let variants = CarManeuvers.instructionVariants(road: "Main Street", action: "Turn left")
        #expect(variants.count == 2)
        #expect(variants.last == "Main Street")
        #expect(variants[0].contains("Main Street") && variants[0].count > variants[1].count)
        #expect(CarManeuvers.instructionVariants(road: nil, action: "Turn left") == ["Turn left"])
    }

    @Test func anUnnamedRoadReadsAsTheActionAlone() {
        #expect(CarManeuvers.instructionVariants(road: "Unnamed road", named: false, action: "Keep right") == ["Keep right"])
    }

    private func drive(streetName: String?) -> NavRoute {
        let line = GuidanceFixtures.polyline([(0, 300), (90, 300)])
        return NavRoute([NavSegmentInput(mode: "driving", geometry: line, instructions: [
            GuidanceFixtures.instruction("start", line[0], distance: 300, streetName: "Tryon Street"),
            GuidanceFixtures.instruction("fork", line[30], modifier: "slight right", distance: 300, streetName: streetName),
            GuidanceFixtures.instruction("destination", line[line.count - 1]),
        ])])
    }

    @Test func aStepOntoARoadWithNoNameOrNumberIsUnnamed() {
        let unnamed = drive(streetName: nil)
        #expect(!CarManeuvers.namesRoad(unnamed, unnamed.steps[1], s: 0))
        let named = drive(streetName: "Trade Street")
        #expect(CarManeuvers.namesRoad(named, named.steps[1], s: 0))
    }

    @Test func theExitAngleIsTheTurnFromTheWayIn() throws {
        let right = drive(streetName: nil)
        let angle = try #require(CarManeuvers.exitAngle(right, at: right.steps[1].startDistance))
        #expect(abs(angle - 90) < 3)
        let left = NavRoute([NavSegmentInput(mode: "driving", geometry: GuidanceFixtures.polyline([(0, 300), (270, 300)]), instructions: [])])
        #expect(abs(try #require(CarManeuvers.exitAngle(left, at: 300)) + 90) < 3)
        let straight = NavRoute([NavSegmentInput(mode: "driving", geometry: GuidanceFixtures.polyline([(0, 600)]), instructions: [])])
        #expect(abs(try #require(CarManeuvers.exitAngle(straight, at: 300))) < 1)
        #expect(CarManeuvers.exitAngle(straight, at: 0) == nil)
    }

    @Test func anglesWrapIntoAHalfTurnEitherSide() {
        #expect(CarManeuvers.normalizedAngle(270) == -90)
        #expect(CarManeuvers.normalizedAngle(-270) == 90)
        #expect(CarManeuvers.normalizedAngle(180) == 180)
        #expect(CarManeuvers.normalizedAngle(-180) == 180)
    }

    @Test func clusterAndDashboardStayFlatInThePhonesOrientation() {
        #expect(CarManeuvers.flatMode(.northUp) == .northUp)
        #expect(CarManeuvers.flatMode(.headingUp) == .headingUp)
        #expect(CarManeuvers.flatMode(.follow3d) == .headingUp)
    }

    @Test func trafficSideFollowsTheRoute() {
        #expect(CarManeuvers.trafficSide(.left) == .left)
        #expect(CarManeuvers.trafficSide(.right) == .right)
    }
}

struct CarLaneTests {
    @Test func lanesThatLeadOnAreGoodAndThePlannersPickPreferred() {
        let plan = LanePlan(lanes: [
            Lane(arrows: [.left], valid: true, recommended: true),
            Lane(arrows: [.left, .through], valid: true, recommended: false),
            Lane(arrows: [.through], valid: false, recommended: false),
            Lane(arrows: [.right], valid: false, recommended: false),
        ])
        let lanes = CarManeuvers.lanes(plan, kind: .left)
        #expect(lanes.map(\.status) == [.preferred, .good, .notGood, .notGood])
        #expect(lanes[0] == CarLane(angles: [], highlighted: -90, status: .preferred))
        #expect(lanes[1] == CarLane(angles: [0], highlighted: -90, status: .good))
        #expect(lanes[2] == CarLane(angles: [0], highlighted: nil, status: .notGood))
        #expect(lanes[3] == CarLane(angles: [90], highlighted: nil, status: .notGood))
    }

    @Test func aBendUsesTheThroughLaneWhenNoSlightArrowIsPainted() {
        let plan = LanePlan(lanes: [Lane(arrows: [.through, .right], valid: true, recommended: true)])
        #expect(CarManeuvers.lanes(plan, kind: .slightRight) == [CarLane(angles: [90], highlighted: 0, status: .preferred)])
    }
}

struct CarEstimateTests {
    private let planned = Date(timeIntervalSince1970: 10_000)

    @Test func timeColourFollowsHowLateTheArrivalRuns() {
        let now = Date(timeIntervalSince1970: 9_000)
        #expect(CarEstimates.timeColor(remainingSeconds: 1_000, plannedArrival: planned, now: now) == .onTime)
        #expect(CarEstimates.timeColor(remainingSeconds: 1_000 + 4 * 60, plannedArrival: planned, now: now) == .onTime)
        #expect(CarEstimates.timeColor(remainingSeconds: 1_000 + 5 * 60, plannedArrival: planned, now: now) == .late)
        #expect(CarEstimates.timeColor(remainingSeconds: 1_000 + 15 * 60, plannedArrival: planned, now: now) == .veryLate)
        #expect(CarEstimates.timeColor(remainingSeconds: 99_999, plannedArrival: nil, now: now) == .onTime)
    }

    @Test func distancesUseTheBannersRoundingAndUnits() {
        #expect(CarEstimates.displayed(640, metric: false) == Measurement(value: 0.4, unit: .miles))
        #expect(CarEstimates.displayed(80, metric: false) == Measurement(value: 260, unit: .feet))
        #expect(CarEstimates.displayed(1_520, metric: true) == Measurement(value: 1.5, unit: .kilometers))
        #expect(CarEstimates.displayed(233, metric: true) == Measurement(value: 250, unit: .meters))
    }

    @Test func anUpdateIsSentOnlyWhenTheShownMinuteOrDistanceChanges() {
        let a = CarEstimates.shown(remainingSeconds: 600, remainingMeters: 8_000, metric: true)
        let b = CarEstimates.shown(remainingSeconds: 590, remainingMeters: 7_990, metric: true)
        let c = CarEstimates.shown(remainingSeconds: 560, remainingMeters: 7_990, metric: true)
        let d = CarEstimates.shown(remainingSeconds: 590, remainingMeters: 7_400, metric: true)
        #expect(a == b)
        #expect(a != c)
        #expect(a != d)
    }
}

struct CarPlacesTests {
    private func bookmark(_ id: String, frequent: String?, lat: Double? = 35.2) -> Bookmark {
        var row: [String: JSONValue] = ["id": .string(id), "name": .string(id), "lng": .number(-80.8)]
        if let lat { row["lat"] = .number(lat) }
        if let frequent { row["frequentType"] = .string(frequent) }
        return Bookmark(json: .object(row))!
    }

    @Test func frequentsListHomeWorkSchoolThenCustomInSavedOrder() {
        let places = CarPlaces.frequents([
            bookmark("gym", frequent: "custom"), bookmark("school", frequent: "school"), bookmark("plain", frequent: nil),
            bookmark("work", frequent: "work"), bookmark("cafe", frequent: "custom"), bookmark("home", frequent: "home"),
            bookmark("nowhere", frequent: "custom", lat: nil),
        ])
        #expect(places.map(\.id) == ["home", "work", "school", "gym", "cafe"])
    }

    @Test func recentsAreNewestFirstPlacesOnly() {
        let entry = { (id: String, at: Double) in
            RecentPlaceEntry(["id": .string(id), "title": .string(id), "at": .number(at), "lat": .number(35), "lng": .number(-80)])
        }
        let recents = CarPlaces.recents([entry("old", 1), entry("transit-route/blue", 3), entry("new", 2)])
        #expect(recents.map(\.id) == ["new", "old"])
    }

    @Test func signedOutAndLockedReplaceTheLibrarySectionsWithOneLine() {
        let place = CarPlace(id: "p", title: "P", coordinates: GuidanceFixtures.origin)
        let collection = CarPlaces.Collection(id: "c", name: "C", look: IconLook(icon: nil, iconPack: .lucide, color: "cobalt"))
        let open = CarPlaces.sections(library: .open, frequents: [place], recents: [place], collections: [collection])
        #expect(open == [.frequents([place]), .recents([place]), .collections([collection])])
        let signedOut = CarPlaces.sections(library: .signedOut, frequents: [place], recents: [place], collections: [collection])
        #expect(signedOut.count == 2)
        #expect(signedOut[1] == .recents([place]))
        if case .message = signedOut[0] {} else { Issue.record("expected the signed-out line first") }
        let empty = CarPlaces.sections(library: .open, frequents: [], recents: [], collections: [])
        #expect(empty.count == 1)
    }
}

struct CarDashboardTests {
    private func place(_ id: String, _ frequent: FrequentType?) -> CarPlace {
        CarPlace(id: id, title: id, coordinates: GuidanceFixtures.origin, frequent: frequent)
    }

    @Test func theFirstTwoFrequentsBecomeShortcutsWithTheirIcons() {
        let shortcuts = CarDashboard.shortcuts([place("home", .home), place("work", .work), place("school", .school)], driveTimes: [:])
        #expect(shortcuts.map(\.place.id) == ["home", "work"])
        #expect(shortcuts.map(\.symbol) == ["house.fill", "briefcase.fill"])
        #expect(CarDashboard.shortcuts([place("gym", .custom)], driveTimes: [:]).map(\.symbol) == ["star.fill"])
    }

    @Test func aShortcutShowsItsDriveTimeOnceKnown() {
        let shortcuts = CarDashboard.shortcuts([place("home", .home), place("work", .work)], driveTimes: ["home": 25 * 60.0])
        #expect(shortcuts[0].subtitle?.contains("25") == true)
        #expect(shortcuts[1].subtitle == nil)
    }
}

struct CarRouteTests {
    private func drive(_ id: String, seconds: Double, streets: [(String, Double)]) -> TripOption {
        let steps: [JSONValue] = streets.map { name, meters in
            .object(["type": .string("turn"), "streetName": .string(name), "distance": .number(meters),
                     "coordinate": .object(["lat": .number(35), "lng": .number(-80)])])
        }
        var trip = GuidanceFixtures.trip([GuidanceFixtures.segment("driving", raw: ["instructions": .array(steps)])])
        trip.id = id
        trip.totalDuration = seconds
        return trip
    }

    @Test func viaIsTheLongestNamedRoad() {
        #expect(RouteVia.street(drive("a", seconds: 600, streets: [("Elm", 300), ("I-77", 9_000), ("Elm", 400)])) == "I-77")
        #expect(RouteVia.street(drive("b", seconds: 600, streets: [])) == nil)
    }

    @Test func choicesAreAtMostThreeDrivesFastestFirst() {
        var walk = GuidanceFixtures.trip([GuidanceFixtures.segment("walking")])
        walk.totalDuration = 10
        let trips = [drive("slow", seconds: 1_500, streets: []), walk, drive("fast", seconds: 900, streets: []),
                     drive("mid", seconds: 1_200, streets: []), drive("slowest", seconds: 2_000, streets: [])]
        let choices = CarRoutes.choices(trips, metric: true)
        #expect(choices.map(\.trip.id) == ["fast", "mid", "slow"])
        #expect(choices[0].comparison != choices[1].comparison)
    }

    @Test func choicesLeaveOutDrivesThatEndOnFoot() {
        let park = GuidanceFixtures.trip([GuidanceFixtures.segment("driving"), GuidanceFixtures.segment("walking")])
        #expect(CarRoutes.choices([park], metric: true).isEmpty)
    }
}

struct CarTripsTests {
    private let cafe = Coordinates(lat: 35.22714, lng: -80.84313)

    private func segment(_ mode: String, to end: Coordinates? = nil, label: String? = nil) -> TimelineSegment {
        var segment = GuidanceFixtures.segment(mode, geometry: [Coordinates(lat: 35.2, lng: -80.8), end ?? cafe])
        segment.end = label.map { .object(["label": .string($0)]) }
        return segment
    }

    @Test func selectingParkingKeepsTheDriveAndHandsOffTheWalk() {
        let parking = AddedStop(label: "Garage", location: cafe)
        let parts = Reroute.parkAndWalk([segment("driving")], index: 0, toLot: [:], walk: [:], lot: parking)
        #expect(CarTrips.guides(parts, at: 0))
        #expect(!CarTrips.guides(parts, at: 1))
        #expect(CarTrips.offer(.init(source: .guidance, segments: parts), dismissed: [], unnamed: "") == nil)
        #expect(!CarTrips.guides([segment("driving"), segment("walking")], at: 0))
    }

    @Test func onlyAllDrivingTripsAreCarTrips() {
        #expect(CarTrips.isCarTrip([segment("driving"), segment("driving")]))
        #expect(!CarTrips.isCarTrip([segment("driving"), segment("walking")]))
        #expect(!CarTrips.isCarTrip([segment("walking"), segment("driving")]))
        #expect(!CarTrips.isCarTrip([segment("transit")]))
        #expect(!CarTrips.isCarTrip([segment("biking")]))
        #expect(!CarTrips.isCarTrip([]))
    }

    @Test func guidanceComesBeforeAPreviewAndAPreviewBeforeDirections() {
        let walk = [segment("walking")]
        let drive = [segment("driving")]
        #expect(CarTrips.phoneTrip(guiding: walk, previewing: drive, planned: drive) == CarTrips.PhoneTrip(source: .guidance, segments: walk))
        #expect(CarTrips.phoneTrip(guiding: nil, previewing: walk, planned: drive) == CarTrips.PhoneTrip(source: .plan, segments: walk))
        #expect(CarTrips.phoneTrip(guiding: [], previewing: nil, planned: drive) == CarTrips.PhoneTrip(source: .plan, segments: drive))
        #expect(CarTrips.phoneTrip(guiding: nil, previewing: nil, planned: nil) == nil)
    }

    @Test func aNonCarTripOffersDrivingDirectionsToItsDestination() {
        let trip = CarTrips.PhoneTrip(source: .guidance, segments: [segment("walking"), segment("transit", label: "Joe's Coffee")])
        let offer = CarTrips.offer(trip, dismissed: [], unnamed: "your destination")
        #expect(offer?.place.title == "Joe's Coffee")
        #expect(offer?.place.coordinates == cafe)
    }

    @Test func aParkAndRideOffersTheWholeTripByCar() {
        let trip = CarTrips.PhoneTrip(source: .plan, segments: [segment("driving"), segment("walking", label: "Stadium")])
        #expect(CarTrips.offer(trip, dismissed: [], unnamed: "")?.place.title == "Stadium")
    }

    @Test func aCarTripOrNoTripOffersNothing() {
        #expect(CarTrips.offer(CarTrips.PhoneTrip(source: .guidance, segments: [segment("driving")]), dismissed: [], unnamed: "") == nil)
        #expect(CarTrips.offer(nil, dismissed: [], unnamed: "") == nil)
    }

    @Test func anUnnamedDestinationTakesTheFallback() {
        let trip = CarTrips.PhoneTrip(source: .plan, segments: [segment("cycling")])
        #expect(CarTrips.offer(trip, dismissed: [], unnamed: "your destination")?.place.title == "your destination")
    }

    @Test func aDismissalSticksForThatDestinationUntilGuidanceStarts() {
        let planned = CarTrips.PhoneTrip(source: .plan, segments: [segment("walking")])
        let key = CarTrips.offer(planned, dismissed: [], unnamed: "")!.key
        #expect(CarTrips.offer(planned, dismissed: [key], unnamed: "") == nil)
        #expect(CarTrips.offer(CarTrips.PhoneTrip(source: .guidance, segments: planned.segments), dismissed: [key], unnamed: "") != nil)
        let elsewhere = CarTrips.PhoneTrip(source: .plan, segments: [segment("walking", to: Coordinates(lat: 36, lng: -81))])
        #expect(CarTrips.offer(elsewhere, dismissed: [key], unnamed: "") != nil)
    }

    @Test func carRoutingDrivesToTheDoor() {
        let routing = CarTrips.routing(.object(["useKnownParkingLocations": .bool(true), "avoidTolls": .bool(true)]))
        #expect(routing["useKnownParkingLocations"] == .bool(false))
        #expect(routing["useKnownVehicleLocations"] == .bool(false))
        #expect(routing["avoidTolls"] == .bool(true))
    }
}

@MainActor
struct CarMapPowerTests {
    @Test func changingSaverRepacesTheConnectedMapWithoutAnotherGesture() async throws {
        guard MapEngineStore.shared.current == .maplibre else { return }
        let suite = UUID().uuidString
        let defaults = try #require(UserDefaults(suiteName: suite))
        defer { defaults.removePersistentDomain(forName: suite) }
        let power = PowerStore(defaults: defaults)
        let controller = CarMapController(dark: false, power: power)
        defer { controller.tearDown() }
        let map = try #require(controller.view.subviews.compactMap { $0 as? MLNMapView }.first)

        for choice in [PowerSaver.normal, .off, .extreme, .off] {
            // Start each transition from a different cap, even on a hot simulator.
            map.preferredFramesPerSecond = MLNMapViewPreferredFramesPerSecond(rawValue: 15)
            power.choice = choice
            let expected = FrameCap.carFps(gesture: false, guiding: false, lowPower: power.saving,
                                           thermal: ThermalTier(ProcessInfo.processInfo.thermalState),
                                           heavy3d: MapSettingsStore.shared.terrain3d)
            for _ in 0..<100 {
                if map.preferredFramesPerSecond.rawValue == expected { break }
                try await Task.sleep(for: .milliseconds(10))
            }
            #expect(map.preferredFramesPerSecond.rawValue == expected)
        }
    }
}

struct CarCameraTests {
    @Test func zoomStepsAddUpWithinBoundsAndResetForGuidance() {
        var camera = CarCamera()
        camera.zoom(by: 1)
        camera.zoom(by: 1)
        #expect(camera.zoomOffset == 2)
        for _ in 0..<10 { camera.zoom(by: -1) }
        #expect(camera.zoomOffset == CarCamera.zoomSteps.lowerBound)
        camera.resetZoom()
        #expect(camera.zoomOffset == 0)
    }

    @Test func idleFollowsHeadingUpUntilTheDriverPicksNorthUp() {
        var camera = CarCamera()
        #expect(camera.idleMode == .headingUp)
        camera.toggleIdleView()
        #expect(camera.idleMode == .northUp)
        camera.toggleIdleView()
        #expect(camera.idleMode == .headingUp)
    }

    @Test func zoomButtonsStayWhileOnlyTheViewButtonBecomesRecenter() {
        #expect(CarCamera.buttons(following: true) == [.view, .pan, .zoomIn, .zoomOut])
        #expect(CarCamera.buttons(following: false) == [.recenter, .pan, .zoomIn, .zoomOut])
    }

    @Test func theArrowsKeepZoomInTheTwoButtonsTheyLeave() {
        #expect(CarCamera.buttons(following: false, panning: true) == [.zoomIn, .zoomOut])
    }
}

struct CarGestureTests {
    @Test func aDragMovesTheMapByEachChangeAgainstTheFinger() {
        var drag = CarDrag()
        drag.begin()
        #expect(drag.update(CGPoint(x: 10, y: 0), at: 0) == CGVector(dx: -10, dy: 0))
        #expect(drag.update(CGPoint(x: 30, y: -5), at: 0.016) == CGVector(dx: -20, dy: 5))
    }

    @Test func aDragWithNoBeginStillMovesFromItsFirstUpdate() {
        var drag = CarDrag()
        #expect(drag.update(CGPoint(x: 0, y: 12), at: 5) == CGVector(dx: 0, dy: -12))
        #expect(drag.update(CGPoint(x: 0, y: 20), at: 5.016) == CGVector(dx: 0, dy: -8))
    }

    @Test func withNoBeginOrEndANewDragStartsWhenTheTranslationRestarts() {
        var drag = CarDrag()
        _ = drag.update(CGPoint(x: 200, y: 0), at: 1)
        #expect(drag.update(CGPoint(x: 5, y: 0), at: 2) == CGVector(dx: -5, dy: 0))
    }

    @Test func aFingerHeldStillMidDragDoesNotJump() {
        var drag = CarDrag()
        drag.begin()
        _ = drag.update(CGPoint(x: 200, y: 0), at: 1)
        #expect(drag.update(CGPoint(x: 205, y: 0), at: 3) == CGVector(dx: -5, dy: 0))

        var unannounced = CarDrag()
        _ = unannounced.update(CGPoint(x: 200, y: 0), at: 1)
        #expect(unannounced.update(CGPoint(x: 205, y: 0), at: 3) == CGVector(dx: -5, dy: 0))
    }

    @Test func aPinchZoomsByTheChangeInItsScale() {
        var pinch = CarPinch()
        pinch.begin()
        #expect(pinch.update(scale: 2, at: 0) == 1)
        #expect(pinch.update(scale: 4, at: 0.016) == 1)
        pinch.end()
        #expect(pinch.update(scale: 0.5, at: 0.05) == -1)
    }

    @Test func aFlingCoastsTheWayTheFingerWentAndSlowsToAStop() {
        var fling = CarFling(velocity: CGPoint(x: 1000, y: 0))!
        let first = fling.step(1.0 / 60)
        #expect(first.dx < 0 && first.dy == 0)
        var travelled = -first.dx
        var frames = 1
        while fling.isMoving {
            let step = fling.step(1.0 / 60)
            #expect(-step.dx < -first.dx)
            travelled -= step.dx
            frames += 1
        }
        #expect(abs(travelled - (1000 - CarFling.stopSpeed) / -log(CarFling.decay)) < 2)
        #expect(frames < 200)
    }

    @Test func aSlowReleaseDoesNotCoastAndAWildOneIsCapped() {
        #expect(CarFling(velocity: CGPoint(x: 20, y: 20)) == nil)
        let capped = CarFling(velocity: CGPoint(x: 0, y: 50000))!
        #expect(abs(capped.velocity.dy - CarFling.maxSpeed) < 0.001)
    }
}

struct SpeedReadoutTests {
    private let driving = ModeProfile.of("driving")

    @Test func showsWhatTheSettingAsksFor() {
        let both = SpeedReadout.of(limitKmh: 80, speed: 20, profile: driving, display: .both, metric: true)
        #expect(both == SpeedReadout(limit: 80, current: 72))
        #expect(SpeedReadout.of(limitKmh: 80, speed: 20, profile: driving, display: .limit, metric: true) == SpeedReadout(limit: 80, current: nil))
        #expect(SpeedReadout.of(limitKmh: 80, speed: 20, profile: driving, display: .speedometer, metric: true) == SpeedReadout(limit: nil, current: 72))
        #expect(SpeedReadout.of(limitKmh: 80, speed: 20, profile: driving, display: .none, metric: true) == nil)
    }

    @Test func withNoLimitKnownOnlyTheSpeedShowsInTheUsersUnits() {
        #expect(SpeedReadout.of(limitKmh: nil, speed: 13.4, profile: driving, display: .both, metric: false) == SpeedReadout(limit: nil, current: 30))
    }

    @Test func speedingComparesAgainstTheShownLimit() {
        #expect(SpeedReadout(limit: 50, current: 56).speeding == .farOver)
        #expect(SpeedReadout(limit: nil, current: 90).speeding == .under)
    }
}
