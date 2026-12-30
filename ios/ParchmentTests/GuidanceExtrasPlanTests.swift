import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

/// The web's alternatives, parking, dock-watch, free-roam and vehicle-indicator tests.
private typealias F = GuidanceFixtures

private func close(_ a: Double, _ b: Double, _ tolerance: Double) -> Bool { abs(a - b) <= tolerance }

private func puckAt(_ s: Double, snapped: Bool = true, speed: Double = 12) -> PuckState {
    PuckState(position: Coordinates(lat: 0, lng: 0), bearing: 0, s: s, speed: speed, snapped: snapped, stepIndex: 0, estimated: false)
}

private func segment(_ mode: String, ownership: String = "personal", geometry: [Coordinates] = [], end: (label: String, location: Coordinates)? = nil,
                     shared: [String: JSONValue]? = nil) -> TimelineSegment {
    var s = F.segment(mode, geometry: geometry, ownership: ownership)
    if let end {
        s.end = .object(["label": .string(end.label), "location": .object(["lat": .number(end.location.lat), "lng": .number(end.location.lng)])])
    }
    s.sharedMobilityDetails = shared.map(JSONValue.object)
    return s
}

struct AlternativesTests {
    private func metrics(duration: Double = 1000, protectedShare: Double = 0.1, majorRoadShare: Double = 0.5, via: String? = nil) -> RouteMetrics {
        RouteMetrics(duration: duration, distance: 5000, turns: 5, protectedShare: protectedShare, majorRoadShare: majorRoadShare, crossings: 40, via: via)
    }

    private func candidate(_ name: String, _ overlap: Double, _ m: RouteMetrics) -> AlternativeCandidate<String> {
        AlternativeCandidate(route: name, metrics: m, overlap: overlap)
    }

    private var current: AlternativeCandidate<String> { candidate("current", 0.95, metrics()) }

    @Test func offersAClearlyFasterRoute() {
        let offer = Alternatives.chooseOffer([current, candidate("fast", 0.2, metrics(duration: 800, via: "Elm St"))], mode: "driving", remainingSec: 1000)
        #expect(offer == AlternativeOffer(route: "fast", reason: .faster, saved: 200, via: "Elm St"))
    }

    @Test func aSmallSavingIsNotWorthInterruptingFor() {
        #expect(Alternatives.chooseOffer([current, candidate("bit faster", 0.2, metrics(duration: 950))], mode: "driving", remainingSec: 1000) == nil)
    }

    @Test func cyclistsGetAMoreProtectedRouteAtASmallCost() {
        let track = candidate("track", 0.3, metrics(duration: 1040, protectedShare: 0.5))
        let offer = Alternatives.chooseOffer([current, track], mode: "cycling", remainingSec: 1000)
        #expect(offer?.route == "track")
        #expect(offer?.reason == .protected)
        #expect(Alternatives.chooseOffer([current, track], mode: "driving", remainingSec: 1000) == nil)
    }

    @Test func walkersGetAQuieterRouteButNotAMuchSlowerOne() {
        let quiet = candidate("quiet", 0.3, metrics(duration: 1030, majorRoadShare: 0.2))
        let slow = candidate("slow", 0.3, metrics(duration: 1200, majorRoadShare: 0.1))
        #expect(Alternatives.chooseOffer([current, quiet], mode: "walking", remainingSec: 1000)?.reason == .quieter)
        #expect(Alternatives.chooseOffer([current, slow], mode: "walking", remainingSec: 1000) == nil)
    }

    @Test func withoutTheCurrentRouteComparesTimeAgainstWhatIsLeft() {
        #expect(Alternatives.chooseOffer([candidate("fast", 0.1, metrics(duration: 700))], mode: "driving", remainingSec: 1000)?.saved == 300)
    }

    @Test func theRouteItselfOverlapsFullyAParallelStreetNotAtAll() {
        let line = F.polyline([(0, 1000)])
        let route = NavRoute([NavSegmentInput(mode: "driving", geometry: line)])
        let parallel = F.polyline([(0, 1000)], from: F.polyline([(90, 200)]).last!)
        #expect(Alternatives.overlapShare(line, route: route, from: 0) == 1)
        #expect(Alternatives.overlapShare(parallel, route: route, from: 0) == 0)
    }

    @Test func checksOnlyOnALongStretchWithoutATurnComing() {
        #expect(Alternatives.shouldCheck(remainingSec: 1200, toManeuverSec: 120))
        #expect(!Alternatives.shouldCheck(remainingSec: 300, toManeuverSec: 120))
        #expect(!Alternatives.shouldCheck(remainingSec: 1200, toManeuverSec: 30))
    }
}

struct ParkingTests {
    private let door = Coordinates(lat: 35.2271, lng: -80.8431)

    private func lot(_ id: String, _ lat: Double, _ tags: [String: String] = [:], name: String? = nil) -> Place {
        var place = Place(id: id)
        place.name = name.map { AttributedValue(value: $0, sourceId: "osm") }
        place.geometry = AttributedValue(value: PlaceGeometry(type: .point, center: Coordinates(lat: lat, lng: door.lng)), sourceId: "osm")
        place.tags = tags
        return place
    }

    @Test func keepsOnlyAccessibleParkingAisles() {
        let aisle = ["highway": "service", "service": "parking_aisle"]
        var restricted = aisle
        restricted["motor_vehicle"] = "private"
        let options = Parking.options([lot("restricted", door.lat, restricted), lot("aisle", door.lat, aisle)], destination: door)
        #expect(options.count == 1)
        #expect(options.first?.kind == .aisle)
    }

    @Test func listsTheShortestWalkFirst() {
        let options = Parking.options([lot("far", door.lat + 0.004), lot("near", door.lat + 0.001)], destination: door)
        #expect(options.map(\.id) == ["near", "far"])
        #expect(options[0].walkSeconds > 60)
    }

    @Test func leavesOutPrivateLotsAndLotsTooFarToWalkFrom() {
        let options = Parking.options([
            lot("staff", door.lat + 0.001, ["access": "private"]),
            lot("across town", door.lat + 0.05),
            lot("public", door.lat + 0.001, ["access": "yes"]),
        ], destination: door)
        #expect(options.map(\.id) == ["public"])
    }

    @Test func namesAnUnnamedLotAfterWhoeverRunsIt() {
        #expect(Parking.options([lot("deck", door.lat + 0.001, ["operator": "SP+"])], destination: door).first?.name == "SP+")
    }

    @Test func readsTheNameKindAndFeeFromTheTags() {
        let option = Parking.options([lot("deck", door.lat + 0.001, ["parking": "multi-storey", "fee": "yes"], name: "Plaza Deck")], destination: door).first
        #expect(option?.name == "Plaza Deck")
        #expect(option?.kind == .garage)
        #expect(option?.paid == true)
    }

    @Test func keepsBikeRacksCloserToTheDoorThanCarParks() {
        let rack = lot("rack", door.lat + 0.004, ["amenity": "bicycle_parking"])
        #expect(Parking.options([rack], destination: door, vehicle: .car).count == 1)
        #expect(Parking.options([rack], destination: door, vehicle: .bike).isEmpty)
    }

    @Test func tellsGaragesStreetSpacesAndLotsApart() {
        #expect(Parking.kind(["parking": "underground"]) == .underground)
        #expect(Parking.kind(["parking": "street_side"]) == .street)
        #expect(Parking.kind(["parking": "surface"]) == .lot)
        #expect(Parking.kind(nil) == .lot)
    }

    @Test func tellsRacksLockersAndCoveredBikeParkingApart() {
        #expect(Parking.kind(["amenity": "bicycle_parking", "bicycle_parking": "stands"]) == .rack)
        #expect(Parking.kind(["amenity": "bicycle_parking", "bicycle_parking": "lockers"]) == .lockers)
        #expect(Parking.kind(["amenity": "bicycle_parking", "covered": "yes"]) == .shelter)
    }

    @Test func leadsToWhereTheDriveWasGoing() {
        let destination = Parking.destination([segment("driving", end: ("Bakery", door))], index: 0)
        #expect(destination == ParkingDestination(location: door, label: "Bakery", vehicle: .car))
    }

    @Test func parksYourOwnBikeButNotASharedOne() {
        #expect(Parking.destination([segment("cycling", end: ("Bakery", door))], index: 0)?.vehicle == .bike)
        #expect(Parking.destination([segment("cycling", ownership: "shared", end: ("Bakery", door))], index: 0) == nil)
    }

    @Test func leadsPastTheLotTheLegAlreadyParksAt() {
        let segments = [segment("driving", end: ("Lot", Coordinates(lat: 0, lng: 0))), segment("walking", end: ("Bakery", door))]
        #expect(Parking.destination(segments, index: 0)?.label == "Bakery")
    }

    @Test func hasNothingToOfferOffTheRoad() {
        #expect(Parking.destination([segment("walking", end: ("Bakery", door))], index: 0) == nil)
    }

    @Test func offersOnTheFinalApproachOfADriveToTheDoor() {
        #expect(Parking.offersParking([segment("driving")], index: 0, metersLeft: 800))
        #expect(!Parking.offersParking([segment("driving")], index: 0, metersLeft: ParkedVehicle.car.parking.offerMeters + 1))
    }

    @Test func waitsUntilABikeIsCloserBeforeOffering() {
        #expect(Parking.offersParking([segment("cycling")], index: 0, metersLeft: ParkedVehicle.bike.parking.offerMeters))
        #expect(!Parking.offersParking([segment("cycling")], index: 0, metersLeft: 800))
    }

    @Test func staysQuietWhenTheLegAlreadyParks() {
        #expect(!Parking.offersParking([segment("driving"), segment("walking")], index: 0, metersLeft: 800))
    }
}

struct DockWatchTests {
    private let minute = 60.0

    private func samples(_ counts: Int...) -> [DockSample] {
        counts.enumerated().map { DockSample(t: Double($0.offset) * minute, available: $0.element) }
    }

    @Test func followsTheTrendToTheArrivalTime() {
        #expect(close(DockWatch.projectAvailability(samples(10, 8, 6), at: 6 * minute), 0, 1e-9))
        #expect(DockWatch.projectAvailability(samples(4, 4, 4), at: 10 * minute) == 4)
    }

    @Test func neverGoesBelowZeroAndASingleSampleIsTakenAsIs() {
        #expect(DockWatch.projectAvailability(samples(3, 1), at: 20 * minute) == 0)
        #expect(DockWatch.projectAvailability(samples(5), at: 20 * minute) == 5)
    }

    @Test func okAtRiskWhenTheTrendRunsShortGoneAtZero() {
        #expect(DockWatch.risk(samples(12, 12), eta: 5 * minute) == .ok)
        #expect(DockWatch.risk(samples(9, 7, 5), eta: 5 * minute) == .atRisk)
        #expect(DockWatch.risk(samples(2, 0), eta: 2 * minute) == .gone)
    }

    private let walk = segment("walking", geometry: [Coordinates(lat: 0, lng: 0), Coordinates(lat: 0, lng: 1)])
    private func ride(ownership: String = "shared") -> TimelineSegment {
        segment("cycling", ownership: ownership, geometry: [Coordinates(lat: 0, lng: 1), Coordinates(lat: 0, lng: 2)],
                shared: ["stationName": .string("W 3 St"), "toStationName": .string("College St")])
    }

    @Test func watchesThePickupBikeWhileWalkingToIt() {
        #expect(DockWatch.watchedDock([walk, ride(), walk], current: 0)
            == WatchedDock(boundary: 0, need: .bike, location: Coordinates(lat: 0, lng: 1), name: "W 3 St"))
    }

    @Test func watchesTheDropoffDockWhileRiding() {
        #expect(DockWatch.watchedDock([walk, ride(), walk], current: 1)
            == WatchedDock(boundary: 1, need: .dock, location: Coordinates(lat: 0, lng: 2), name: "College St"))
    }

    @Test func nothingToWatchOnAPersonalBike() {
        #expect(DockWatch.watchedDock([walk, ride(ownership: "personal")], current: 1) == nil)
    }

    @Test func pollsEvery30SecondsOnceCloseElseEveryMinute() {
        #expect(DockWatch.pollInterval(distanceM: 3000, etaSec: 900) == 60)
        #expect(DockWatch.pollInterval(distanceM: 800, etaSec: 900) == 30)
        #expect(DockWatch.pollInterval(distanceM: 3000, etaSec: 200) == 30)
    }

    @Test func replansIntoAndOutOfTheNewStationRenamingItOnBoth() {
        let station = StationSwitch(name: "College St", location: Coordinates(lat: 1, lng: 1))
        let full = segment("cycling", ownership: "shared", shared: ["toStationName": .string("Full St")])
        let home = segment("walking", end: ("Home", Coordinates(lat: 2, lng: 2)))
        let last = segment("walking")
        let point: JSONValue = .object(["lat": .number(1), "lng": .number(1)])
        let switched = DockWatch.switchStation([full, home, last], boundary: 0, intoStation: ["geometry": .array([])],
                                               outOfStation: ["geometry": .array([point])], station: station)
        #expect(switched.count == 3)
        #expect(switched[0].geometry.isEmpty)
        #expect(switched[0].sharedMobilityDetails?["toStationName"]?.stringValue == "College St")
        #expect(switched[1].geometry == [station.location])
        #expect(switched[1].end?["label"]?.stringValue == "Home")
        #expect(switched[2] == last)
    }

    private func alternative(_ stationId: String, _ lat: Double, _ toTarget: Double?) -> DockAlternative {
        DockAlternative(stationId: stationId, name: stationId, location: Coordinates(lat: lat, lng: 0), available: 5, fromOriginal: 100, toTarget: toTarget)
    }

    @Test func dropsOffWhereTheWalkOnIsShortest() {
        let options = DockWatch.stationOptions([alternative("far", 0, 600), alternative("near", 0, 150)], need: .dock, rider: nil)
        #expect(options.map(\.id) == ["near", "far"])
        #expect(options[0].walkSeconds > 150 / 2)
    }

    @Test func picksUpWhereTheWalkFromTheRiderIsShortest() {
        let options = DockWatch.stationOptions([alternative("behind", 0.004, 50), alternative("beside", 0.001, 900)], need: .bike,
                                               rider: Coordinates(lat: 0, lng: 0))
        #expect(options.map(\.id) == ["beside", "behind"])
    }

    @Test func decodesTheServerAlternative() throws {
        let json = #"{"stationId":"a","name":"A","location":{"lat":1,"lng":2},"available":4,"fromOriginal":120,"toTarget":null}"#
        let decoded = try JSONDecoder().decode(DockAlternative.self, from: Data(json.utf8))
        #expect(decoded == DockAlternative(stationId: "a", name: "A", location: Coordinates(lat: 1, lng: 2), available: 4, fromOriginal: 120, toTarget: nil))
    }
}

struct FreeRoamTests {
    @Test func mapsStreetModesAndRejectsTheRest() {
        #expect(FreeRoam.freeMode(for: "biking") == .cycling)
        #expect(FreeRoam.freeMode(for: "walking") == .walking)
        #expect(FreeRoam.freeMode(for: "transit") == nil)
    }

    @Test func looksFurtherAheadTheFasterTheMode() {
        let from = Coordinates(lat: 35, lng: -80)
        #expect(close(Geodesy.distanceMeters(from, FreeRoam.horizonTarget(from, heading: 90, mode: .driving)), 3000, 5))
        #expect(close(Geodesy.distanceMeters(from, FreeRoam.horizonTarget(from, heading: 90, mode: .walking)), 500, 5))
    }

    @Test func thePathsTurnsNoLongerPullTheCameraIn() {
        let planned = NavRoute([F.cityDrive()])
        let ahead = NavRoute([FreeRoam.horizonSegment(F.cityDrive(), mode: .driving)])
        func frame(_ route: NavRoute) -> CameraTarget {
            CameraFraming.frame(FramingInput(route: route, puck: puckAt(560), mode: .follow3d, bearingMode: .straight, travelMode: "driving", visibleHeight: 800))
        }
        #expect(frame(planned).secondsToManeuver < .infinity)
        #expect(frame(ahead).secondsToManeuver == .infinity)
        #expect(ahead.steps.count == planned.steps.count)
    }

    @Test func replansNearTheEndOfThePathOrOnceOffIt() {
        let horizon = NavRoute([F.cityDrive()])
        #expect(!FreeRoam.needsHorizon(horizon, puck: puckAt(200), mode: .driving))
        #expect(FreeRoam.needsHorizon(horizon, puck: puckAt(600), mode: .driving))
        #expect(FreeRoam.needsHorizon(horizon, puck: puckAt(200, snapped: false), mode: .driving))
        #expect(FreeRoam.needsHorizon(nil, puck: nil, mode: .driving))
    }

    @Test func replansWhenTheModeChanges() {
        #expect(FreeRoam.needsHorizon(NavRoute([F.cityDrive()]), puck: puckAt(200), mode: .walking))
    }

    @Test func buildsAFollowableLineWithNoRoadOnIt() {
        let route = NavRoute([FreeRoam.straightSegment(Coordinates(lat: 35, lng: -80), heading: 0, mode: .walking)])
        #expect(close(route.length, 500, 5))
        #expect(route.steps.isEmpty)
    }

    @Test func carriesTheSpeedLimitAndNothingAboutAnEnd() {
        let horizon = NavRoute([F.cityDrive()])
        let progress = FreeRoam.roamProgress(horizon, puck: puckAt(100))
        #expect(progress.speedLimitKmh == 50)
        #expect(progress.next == nil)
        #expect(progress.remainingMeters == 0)
        #expect(FreeRoam.roamProgress(horizon, puck: puckAt(100, snapped: false)).speedLimitKmh == nil)
    }

    private func crossing(_ startDistance: Double) -> RouteHazard {
        RouteHazard(kind: "rail_crossing", severity: "high", startDistance: startDistance, coordinate: Coordinates(lat: 35.23, lng: -80.84))
    }

    private func drive(hazards: [RouteHazard]) -> NavRoute {
        var input = F.cityDrive()
        input.hazards = hazards
        return NavRoute([input])
    }

    @Test func raisesAHazardOnceEvenWhenThePathIsReplanned() {
        var watch = HazardWatch()
        let first = drive(hazards: [crossing(250)])
        let replanned = drive(hazards: [crossing(150)])
        check(watch.update(first, puck: puckAt(200))?.hazard.kind == "rail_crossing")
        check(watch.update(first, puck: puckAt(210)) == nil)
        check(watch.update(replanned, puck: puckAt(100)) == nil)
    }

    @Test func staysQuietOffThePath() {
        var watch = HazardWatch()
        check(watch.update(drive(hazards: [crossing(250)]), puck: puckAt(200, snapped: false)) == nil)
    }

    private let from = Coordinates(lat: 40.7, lng: -73.99)
    private let to = Coordinates(lat: 40.7005, lng: -73.99)

    @Test func countsTheDistanceMovedWhileUnderWay() {
        #expect(close(FreeRoam.odometerAdvance(from: from, position: to, speed: 5), Geodesy.distanceMeters(from, to), 1e-9))
    }

    @Test func countsNothingWhileIdlingOrBeforeTheFirstPosition() {
        #expect(FreeRoam.odometerAdvance(from: from, position: to, speed: 0.5) == 0)
        #expect(FreeRoam.odometerAdvance(from: nil, position: to, speed: 5) == 0)
    }
}

struct VehicleIndicatorTests {
    private typealias V = VehicleIndicators

    @Test func defaultsEveryModeToABlueArrow() {
        for mode in ["driving", "cycling", "walking", "transit"] {
            #expect(V.choice(V.defaultPreferences, travelMode: mode) == VehicleChoice(indicator: .arrow, color: V.defaultColor))
        }
        #expect(V.choice(nil, travelMode: "driving").indicator == .arrow)
    }

    @Test func mapsTravelModesOntoTheThreePuckModes() {
        #expect(V.puckMode("truck") == .driving)
        #expect(V.puckMode("biking") == .cycling)
        #expect(V.puckMode("transit") == .walking)
    }

    @Test func keepsAStoredChoiceTheModeOffers() {
        var prefs = V.defaultPreferences
        prefs[.driving] = VehicleChoice(indicator: .pickup, color: "#e5383b")
        #expect(V.choice(prefs, travelMode: "motorcycle") == VehicleChoice(indicator: .pickup, color: "#e5383b"))
    }

    @Test func fallsBackToTheArrowAndDefaultColourForChoicesAModeCannotUse() {
        var prefs = V.defaultPreferences
        prefs[.walking] = VehicleChoice(indicator: .suv, color: "red")
        #expect(V.choice(prefs, travelMode: "walking") == VehicleChoice(indicator: .arrow, color: V.defaultColor))
    }

    @Test func trustsTheRouteBearingAndAnUnsnappedOneOnlyWhileMoving() {
        #expect(V.headingKnown(snapped: true, speed: 0))
        #expect(!V.headingKnown(snapped: false, speed: 0.3))
        #expect(V.headingKnown(snapped: false, speed: 4))
    }

    @Test func putsDarkInkOnLightPaintAndWhiteOnDark() {
        #expect(V.inkOn("#f2f2f2") == "#1c1c1e")
        #expect(V.inkOn("#007aff") == "#ffffff")
        #expect(V.inkOn("#3a3d42") == "#ffffff")
    }

    @Test func holdsASteadyScreenSizeHalvingTheEnlargementPerZoomLevel() {
        let z17 = V.vehicleScale(.hatchback, length: 4, zoom: 17, lat: 40)
        let z18 = V.vehicleScale(.hatchback, length: 4, zoom: 18, lat: 40)
        #expect(close(z17 / z18, 2, 0.005))
    }

    @Test func neverDrawsBelowLifeSizeOrPastTheCap() {
        #expect(V.vehicleScale(.hatchback, length: 4, zoom: 22, lat: 40) == 1)
        #expect(V.vehicleScale(.hatchback, length: 4, zoom: 10, lat: 40) == 10)
    }

    @Test func changesOneModeAndFillsTheRestWithDefaults() {
        let next = V.withVehicle([:], mode: .driving, indicator: .suv)
        #expect(next[.driving] == VehicleChoice(indicator: .suv, color: V.defaultColor))
        #expect(next[.cycling] == V.defaultPreferences[.cycling])
    }

    @Test func keepsWhatOtherModesWereSetTo() {
        let cycling = VehicleChoice(indicator: .arrow, color: "#123456")
        #expect(V.withVehicle([.cycling: cycling], mode: .driving, indicator: .suv)[.cycling] == cycling)
    }

    private let suv = VehicleChoice(indicator: .suv, color: VehicleIndicators.defaultColor)

    @Test func drawsTheChosenModelWhen3DIsAllowed() {
        #expect(V.drawnVehicle(suv, allow3d: true) == suv)
    }

    @Test func fallsBackToAnArrowInTheSameColourWhenItIsNot() {
        #expect(V.drawnVehicle(suv, allow3d: false) == VehicleChoice(indicator: .arrow, color: suv.color))
    }
}

struct AlongRouteCategoriesTests {
    private let categories = AlongRouteCategories(
        driving: [AlongRouteCategory(id: "amenity/fuel", name: "Gas Station", shortName: "Gas")],
        cycling: [AlongRouteCategory(id: "group/bike_repair", name: "Bike Repair Shop", shortName: "Bike repair")],
        walking: [AlongRouteCategory(id: "group/food", name: "Food", shortName: "Food")]
    )

    @Test func picksCategoriesPerModeAndDrivesForTheRest() {
        #expect(categories.categories(for: "biking").map(\.id) == ["group/bike_repair"])
        #expect(categories.categories(for: "walking").map(\.id) == ["group/food"])
        #expect(categories.categories(for: "transit") == categories.driving)
    }

    @Test func decodesTheServerList() throws {
        let json = #"{"driving":[{"id":"amenity/fuel","name":"Gas Station","shortName":"Gas","iconName":"Fuel","iconPack":"lucide","iconCategory":"transportation","tags":{}}],"cycling":[],"walking":[]}"#
        let decoded = try JSONDecoder().decode(AlongRouteCategories.self, from: Data(json.utf8))
        #expect(decoded.driving == [AlongRouteCategory(id: "amenity/fuel", name: "Gas Station", shortName: "Gas", iconName: "Fuel", iconPack: "lucide", iconCategory: "transportation")])
    }
}

struct OfferCountdownTests {
    private let start = Date(timeIntervalSince1970: 1_000)

    @Test func runsOutOverItsDuration() {
        let countdown = OfferCountdown(duration: 10, now: start)
        #expect(countdown.remaining(at: start + 4) == 6)
        #expect(countdown.progress(at: start + 20) == 1)
    }

    @Test func holdsStillWhileAway() {
        var countdown = OfferCountdown(duration: 10, now: start)
        countdown.pause(at: start + 3)
        #expect(countdown.remaining(at: start + 60) == 7)
        countdown.resume(at: start + 60)
        #expect(countdown.remaining(at: start + 62) == 5)
    }

    @Test func startsPausedWhenFoundInTheBackground() {
        var countdown = OfferCountdown(duration: 10, now: start, paused: true)
        #expect(countdown.remaining(at: start + 30) == 10)
        countdown.resume(at: start + 30)
        #expect(countdown.remaining(at: start + 31) == 9)
    }
}

struct AddedStopTests {
    private let stop = AddedStop(label: "Cafe", location: Coordinates(lat: 1, lng: 2))
    private let door = AddedStop(label: "Bakery", location: Coordinates(lat: 2, lng: 2))
    private let lot = AddedStop(label: "Deck", location: Coordinates(lat: 1, lng: 1))

    private func ended(_ s: TimelineSegment, _ end: AddedStop) -> TimelineSegment {
        var s = s
        s.end = end.end
        return s
    }

    private func line(_ points: [Coordinates]) -> [String: JSONValue] {
        ["geometry": .array(points.map { .object(["lat": .number($0.lat), "lng": .number($0.lng)]) })]
    }

    @Test func endsThisLegAtTheStopAndCarriesTheRestOn() throws {
        let segments = [ended(F.segment("driving"), AddedStop(label: "Home", location: Coordinates(lat: 0, lng: 0))),
                        ended(F.segment("walking"), door)]
        let split = try #require(Reroute.splitAtStop(segments, index: 0, toStop: line([]), fromStop: line([stop.location]), stop: stop))
        #expect(split.leg.count == 1)
        #expect(split.leg[0].end == stop.end)
        #expect(split.continuation.map(\.mode) == ["driving", "walking"])
        #expect(split.continuation[0].end?["label"]?.stringValue == "Home")
        #expect(split.continuation[0].geometry == [stop.location])
    }

    @Test func endsADriveToTheDoorAtTheLotAndWalksOn() {
        var drive = ended(F.segment("driving", legIndex: 1), door)
        drive.raw["drivingSide"] = .string("left")
        let result = Reroute.parkAndWalk([drive], index: 0, toLot: line([Coordinates(lat: 0, lng: 0), lot.location]),
                                         walk: line([lot.location, door.location]), lot: lot)
        #expect(result.map(\.mode) == ["driving", "walking"])
        #expect(result[0].end == lot.end)
        #expect(result[1].legIndex == 1)
        #expect(result[1].end == door.end)
        #expect(result[1].geometry == [lot.location, door.location])
        #expect(result[1].raw["drivingSide"] == nil)
    }

    @Test func replacesTheWalkFromALotTheLegAlreadyParksAt() {
        let leg = [ended(F.segment("driving"), AddedStop(label: "Far lot", location: lot.location)), ended(F.segment("walking"), door),
                   F.segment("transit")]
        let result = Reroute.parkAndWalk(leg, index: 0, toLot: line([]), walk: line([lot.location, door.location]), lot: lot)
        #expect(result.map(\.mode) == ["driving", "walking", "transit"])
        #expect(result[1].end == door.end)
    }
}

struct RouteAheadTests {
    @Test func startsAtTheTravellerAndRunsToTheEnd() {
        let route = NavRoute([NavSegmentInput(mode: "driving", geometry: F.polyline([(0, 1000), (90, 1000)]))])
        let ahead = route.ahead(of: 500)
        #expect(Geodesy.distanceMeters(ahead[0], route.point(at: 500)) < 0.5)
        #expect(ahead.last == route.points.last)
    }

    @Test func thinsLongRoutesToThePointBudget() {
        let dense = NavRoute([NavSegmentInput(mode: "driving", geometry: F.polyline(Array(repeating: (0, 5), count: 2000)))])
        let ahead = dense.ahead(of: 0, maxPoints: 500)
        #expect(ahead.count <= 500)
        #expect(ahead.last == dense.points.last)
    }

    @Test func framesFoundPlacesInTheWindowLeft() {
        let bounds = MapBounds(north: 35.23, south: 35.22, east: -80.84, west: -80.85)
        let frame = PreviewCamera.fitting(bounds, width: 400, height: 200, top: 250)
        #expect(Geodesy.distanceMeters(frame.center, Coordinates(lat: 35.225, lng: -80.845)) < 0.01)
        let span = (bounds.north - bounds.south) * GeoLine.metersPerDegree
        #expect(CameraFraming.metersPerPixel(zoom: frame.zoom, lat: 35.225) * (200 - 64) >= span * 0.99)
    }
}

struct FreeRoamTripTests {
    @Test func turnsARerouteIntoAOneLegTripToThePlacePicked() {
        let now = Date(timeIntervalSince1970: 1_000)
        let fresh: [String: JSONValue] = ["duration": .number(300), "distance": .number(2400), "mode": .string("cycling"),
                                          "geometry": .array([.object(["lat": .number(0), "lng": .number(0)]), .object(["lat": .number(0.01), "lng": .number(0)])])]
        let stop = AddedStop(label: "Cafe", location: Coordinates(lat: 0.01, lng: 0))
        let segment = FreeRoam.segment(fresh, mode: .driving, end: stop.end, now: now)
        #expect(segment.mode == "driving")
        #expect(segment.endTime == now.addingTimeInterval(300))
        #expect(segment.end?["label"]?.stringValue == "Cafe")
        let trip = FreeRoam.trip([segment], mode: .driving, now: now)
        #expect(trip.totalDistance == 2400)
        #expect(LegNavigation.segments(trip, legIndex: 0).count == 1)
    }
}

struct AdoptItineraryTests {
    @Test func takesTheLegIndexOfTheSegmentReplacedAndEndsWhereTheLegDid() {
        let home: JSONValue = .object(["label": .string("Home")])
        var ride = F.segment("transit", legIndex: 2)
        ride.end = home
        let old = [F.segment("walking", legIndex: 2), ride]
        let leg = Reroute.adoptItinerary(old, from: 0, fresh: [F.segment("walking"), F.segment("transit")])
        #expect(leg.map(\.legIndex) == [2, 2])
        #expect(leg[1].end == home)
        #expect(leg[0].end == nil)
    }
}

struct AlightEarlyTests {
    private func stop(_ id: String, _ lat: Double, _ seconds: Double) -> JSONValue {
        .object(["id": .string(id), "name": .string("Stop \(id)"), "location": .object(["lat": .number(lat), "lng": .number(0)]),
                 "arrivalTime": .string(ISODate.format(Date(timeIntervalSince1970: seconds))),
                 "departureTime": .string(ISODate.format(Date(timeIntervalSince1970: seconds)))])
    }

    private var leg: [TimelineSegment] {
        var ride = F.segment("transit", geometry: (0...4).map { Coordinates(lat: Double($0) * 0.01, lng: 0) }, duration: 400)
        ride.lineName = "4"
        ride.transitDetails = .object(["departureStop": stop("a", 0, 0), "arrivalStop": stop("e", 0.04, 400),
                                       "stops": .array([stop("a", 0, 0), stop("b", 0.01, 100), stop("c", 0.02, 200), stop("d", 0.03, 300),
                                                        stop("e", 0.04, 400)])])
        return [F.segment("walking"), ride, F.segment("walking", duration: 120)]
    }

    @Test func ridesToTheExitAndWalksOnFromWhenItGetsIn() throws {
        let segments = leg
        let candidate = VehicleCandidate(tripId: "t2", line: "2", departureMs: 0, calls: [.init(stop: "b", timeMs: 90_000),
                                                                                           .init(stop: "c", timeMs: 180_000)])
        let ride = try #require(VehicleSwitch.endedAt(VehicleSwitch.retargetedRide(TransitSegmentInput(segments[1]), candidate: candidate,
                                                                                    known: ["b", "c", "d", "e"]), exit: "c", atMs: 180_000))
        let walk: [String: JSONValue] = ["geometry": .array([.object(["lat": .number(0.02), "lng": .number(0.001)])]), "duration": .number(420)]
        let result = try #require(Reroute.alightEarly(segments, index: 1, ride: ride, walk: walk))

        #expect(result.map { $0.lineName ?? $0.mode } == ["walking", "2", "walking"])
        let cut = TransitSegmentInput(result[1])
        #expect(cut.arrivalStop?.key == "c" && cut.arrivalStop?.location?.lat == 0.02)
        #expect(cut.intermediateStops.map(\.key) == ["b"])
        #expect(result[1].endTime == Date(timeIntervalSince1970: 180))
        #expect(result[1].geometry.last?.lat == 0.02)
        #expect(result[2].duration == 420 && result[2].endTime == Date(timeIntervalSince1970: 600))
    }

    @Test func onlyWhenAWalkToTheEndFollowsTheRide() {
        let ride = TransitSegmentInput(leg[1])
        #expect(Reroute.alightEarly(Array(leg.prefix(2)), index: 1, ride: ride, walk: [:]) == nil)
    }
}
