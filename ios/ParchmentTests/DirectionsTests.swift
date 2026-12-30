import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

/// The web's directions-url, waypoint-label, trip-request, plan-cache, trip-response, mode-selection and mode-estimates tests.
struct DirectionsUrlTests {
    @Test func roundTripsWaypointsModeSortAndDeparture() throws {
        let query = DirectionsUrl.serialize(DirectionsUrlState(
            waypoints: [
                DirectionsUrlWaypoint(lat: 35.2171225582967, lng: -80.82020567948554, label: "Current Location"),
                DirectionsUrlWaypoint(lat: 35.225773265, lng: -80.85278523, label: "Bank of America Stadium"),
            ],
            mode: "multi", sort: "cheapest", depart: "2026-06-12T18:00:00Z"
        ))
        #expect(query.wp == ["35.217123,-80.820206,Current Location", "35.225773,-80.852785,Bank of America Stadium"])
        let parsed = try #require(DirectionsUrl.parse(query))
        #expect(parsed.waypoints.count == 2)
        #expect(abs(parsed.waypoints[0].lat - 35.217123) < 1e-6)
        #expect(parsed.waypoints[0].label == "Current Location")
        #expect(parsed.waypoints[1].label == "Bank of America Stadium")
        #expect(parsed.mode == "multi")
        #expect(parsed.sort == "cheapest")
        #expect(parsed.depart == "2026-06-12T18:00:00Z")
    }

    @Test func keepsCommasInsideLabels() {
        #expect(DirectionsUrl.parse(wp: ["40.7,-73.9,123 Main St, Brooklyn, NY"])?.waypoints[0].label == "123 Main St, Brooklyn, NY")
    }

    @Test func handlesASingleStopWithoutALabel() {
        #expect(DirectionsUrl.parse(wp: ["40.7,-73.9"])?.waypoints == [DirectionsUrlWaypoint(lat: 40.7, lng: -73.9)])
    }

    @Test func rejectsMalformedAndOutOfRangeCoordinates() {
        #expect(DirectionsUrl.parse(wp: ["abc,def"]) == nil)
        #expect(DirectionsUrl.parse(wp: ["95,-200"]) == nil)
        #expect(DirectionsUrl.parse(wp: []) == nil)
    }

    @Test func carriesPlaceIdsAlongsideTheirStops() throws {
        let query = DirectionsUrl.serialize(DirectionsUrlState(waypoints: [
            DirectionsUrlWaypoint(lat: 40.6702, lng: -73.955, label: "Current Location"),
            DirectionsUrlWaypoint(lat: 40.684397, lng: -73.97644, label: "Target", id: "osm/node/6308438190"),
        ]))
        #expect(query.wpid == ["", "osm/node/6308438190"])
        let parsed = try #require(DirectionsUrl.parse(query))
        #expect(parsed.waypoints[0].id == nil)
        #expect(parsed.waypoints[1].id == "osm/node/6308438190")
    }

    @Test func omitsTheIdListWhenNoStopHasOne() {
        let query = DirectionsUrl.serialize(DirectionsUrlState(waypoints: [
            DirectionsUrlWaypoint(lat: 40.6702, lng: -73.955), DirectionsUrlWaypoint(lat: 40.684397, lng: -73.97644),
        ]))
        #expect(query.wpid.isEmpty)
    }

    @Test func keepsIdsAlignedWhenAStopIsUnparseable() throws {
        let parsed = try #require(DirectionsUrl.parse(wp: ["not-a-coord", "40.684397,-73.976440,Target"], wpid: ["osm/node/1", "osm/node/2"]))
        #expect(parsed.waypoints.count == 1)
        #expect(parsed.waypoints[0].id == "osm/node/2")
    }

    @Test func sharesOnlyIdsThatNameASource() {
        #expect(DirectionsUrl.shareableWaypointId("osm/node/6308438190") == "osm/node/6308438190")
        #expect(DirectionsUrl.shareableWaypointId(nil) == nil)
        #expect(DirectionsUrl.shareableWaypointId("current-location") == nil)
        #expect(DirectionsUrl.shareableWaypointId("shared-wp-0") == nil)
        #expect(DirectionsUrl.shareableWaypointId("vAzo3WtqLXuZu7Oe4FW6ok6a") == nil)
    }

    @Test func aLinksStopsAreStubsNamedByTheirLabel() {
        let stops = Waypoints.sharedLink([
            DirectionsUrlWaypoint(lat: 1, lng: 2, label: "Cafe", id: "osm/node/1"),
            DirectionsUrlWaypoint(lat: 3, lng: 4, label: "Home"),
            DirectionsUrlWaypoint(lat: 5, lng: 6),
        ])
        #expect(stops.map(\.place?.id) == ["osm/node/1", "shared-wp-1", nil])
        #expect(stops[0].place?.name?.value == "Cafe")
        #expect(stops[1].place?.placeType?.value == "shared_location")
    }

    @Test func aStopsFieldShowsItsNameElseItsCoordinates() {
        #expect(Waypoints.label(Waypoints.sharedLink([DirectionsUrlWaypoint(lat: 40.7, lng: -74.1, label: "Cafe")])[0]) == "Cafe")
        #expect(Waypoints.label(Waypoint(point: Coordinates(lat: 40.7, lng: -74.123456789))) == "40.70000, -74.12346")
        #expect(Waypoints.label(Waypoint()) == "")
        #expect(Waypoints.label(Waypoints.currentLocation(lat: 1, lng: 2)) == "")
        #expect(Waypoints.isCoordinateLabel(Waypoints.label(Waypoint(point: Coordinates(lat: 40.7, lng: -74.1)))))
        #expect(!Waypoints.isCoordinateLabel("12 Main St"))
    }
}

struct TripRequestTests {
    private func at(_ lat: Double, _ lng: Double) -> Waypoint {
        Waypoint(point: Coordinates(lat: lat, lng: lng))
    }

    private let motion = StartMotion(heading: 90, speed: 3)

    private func inputs(sort: String = "balanced", departure: String? = nil, requestId: String = "r1") -> TripRequestInputs {
        TripRequestInputs(selectedMode: "multi", sort: sort, excludedModes: ["ferry"],
                          routingPreferences: .object(["avoidHills": .bool(true)]), departureTime: departure, requestId: requestId)
    }

    private func body(_ waypoints: [Waypoint], arriveBy: String? = nil, motion: StartMotion? = nil,
                      _ inputs: TripRequestInputs) -> TripRequestBody {
        TripRequest.body(Waypoints.tripStops(waypoints, arriveBy: arriveBy, originMotion: motion), inputs)
    }

    @Test func theKeyChangesWithAnyInputAndSkipsUnplacedStops() {
        let points = [at(1, 2), Waypoint(), at(3, 4)].compactMap(\.point)
        func key(sort: String = "balanced", departure: String? = nil) -> String {
            TripRequest.key(points: points, mode: "multi", sort: sort, excludedModes: ["ferry", "bus"],
                            departureTime: departure, preferences: .object(["a": .number(1)]))
        }
        #expect(key() == "1,2;3,4|multi|balanced|ferry,bus||{\"a\":1}")
        #expect(key(departure: "T") == "1,2;3,4|multi|balanced|ferry,bus|T|{\"a\":1}")
        #expect(key() != key(sort: "fastest"))
    }

    @Test func labelsEndsAndViasAndLeavesDefaultsUnsaid() throws {
        let request = body([at(1, 2), at(3, 4), at(5, 6)], motion: motion, inputs())
        #expect(request.waypoints.map(\.type) == ["origin", "via", "destination"])
        let json = try JSONValue.encoding(request)
        #expect(json["sortPreference"] == nil)
        #expect(json["preferredDepartureTime"] == nil)
        #expect(json["waypoints"]?.arrayValue?[0]["heading"] == nil)
    }

    @Test func sendsMotionOnlyForATripFromTheCurrentLocation() {
        let request = body([Waypoints.currentLocation(lat: 1, lng: 2), Waypoints.currentLocation(lat: 3, lng: 4)],
                           motion: motion, inputs(sort: "fastest", departure: "T"))
        let origin = request.waypoints[0], destination = request.waypoints[1]
        #expect(origin.heading == 90)
        #expect(origin.speed == 3)
        #expect(origin.label == "Current location")
        #expect(destination.heading == nil)
        #expect(request.sortPreference == "fastest")
        #expect(request.preferredDepartureTime == "T")
    }

    @Test func arriveByGoesOnTheDestination() throws {
        let request = body([at(1, 2), at(3, 4)], arriveBy: "2026-12-08T14:00:00Z", inputs())
        #expect(request.waypoints[1].arriveBy == "2026-12-08T14:00:00Z")
        #expect(request.waypoints[0].arriveBy == nil)
        let json = try JSONValue.encoding(request)
        #expect(json["preferredArrivalTime"] == nil)
        #expect(json["preferredDepartureTime"] == nil)
    }

    @Test func carriesTheAddressLineTheRouterSnapsOnto() {
        var place = Place(id: "osm/node/1")
        place.name = AttributedValue(value: "Cafe", sourceId: "osm")
        place.address = AttributedValue(value: Address(street1: "", formatted: "1 Main St, Oakland"), sourceId: "osm")
        let request = body([at(1, 2), Waypoint(point: Coordinates(lat: 3, lng: 4), place: place)], inputs())
        #expect(request.waypoints[1].label == "Cafe")
        #expect(request.waypoints[1].address == "1 Main St, Oakland")
        #expect(request.waypoints[0].label == "")
    }

    @Test func carriesExcludedModesAndPreferencesAsGiven() {
        let request = body([at(1, 2), at(3, 4)], inputs())
        #expect(request.excludedModes == ["ferry"])
        #expect(request.availableVehicles.isEmpty)
        #expect(request.routingPreferences == .object(["avoidHills": .bool(true)]))
    }

    @Test func namesRequestsAsTheWebDoes() {
        let id = TripRequest.newId(now: Date(timeIntervalSince1970: 1.5))
        #expect(id.hasPrefix("frontend-1500-"))
        #expect(id.count == "frontend-1500-".count + 9)
    }

    @Test func routingPreferencesSendTheSelectedModesSliceAndCyclingsForEveryMode() {
        let defaults = RoutingPreferenceSlices.defaults
        #expect(defaults.forMode("multi")["surfaceQuality"] == .number(0.25))
        #expect(defaults.forMode("multi")["ferries"] == .number(0.5))
        #expect(defaults.forMode("transit")["maxTransfers"] == .number(3))
        #expect(defaults.forMode("transit")["hills"] == nil)
    }

    @Test func routingPreferencesOverlayStoredValuesIncludingALegacyFlatBlob() throws {
        let sliced = RoutingPreferenceSlices.parse(try JSONValue(text: #"{"general":{"ferries":0},"mode":{"walking":{"hills":1}}}"#))
        #expect(sliced.general["ferries"] == .number(0))
        #expect(sliced.mode["walking"]?["hills"] == .number(1))
        #expect(sliced.mode["biking"]?["hills"] == .number(0.5))
        let flat = RoutingPreferenceSlices.parse(try JSONValue(text: #"{"ferries":1,"hills":0}"#))
        #expect(flat.general["ferries"] == .number(1))
        #expect(flat.mode["driving"]?["hills"] == .number(0))
        #expect(RoutingPreferenceSlices.parse(nil) == .defaults)
    }
}

struct PlanCacheTests {
    private let inputs = TripRequestInputs(selectedMode: "multi", routingPreferences: .object([:]), requestId: "r1")

    private func body(_ waypoints: [Waypoint], motion: StartMotion?, requestId: String = "r1") -> TripRequestBody {
        var request = self.inputs
        request.requestId = requestId
        return TripRequest.body(Waypoints.tripStops(waypoints, originMotion: motion), request)
    }

    @Test func ignoresTheRequestIdVehiclesAndOriginMotion() {
        let here = Waypoints.currentLocation(lat: 1, lng: 2)
        let there = Waypoint(point: Coordinates(lat: 3, lng: 4))
        let a = body([here, there], motion: StartMotion(heading: 90, speed: 3))
        let b = body([here, there], motion: StartMotion(heading: 180), requestId: "r2")
        #expect(PlanCache.key(a) == PlanCache.key(b))
        #expect(PlanCache.key(a) != PlanCache.key(body([here, Waypoint(point: Coordinates(lat: 3, lng: 5))], motion: nil)))
    }

    @Test func holdsTheLatestPlanUntilItGoesStale() {
        var now = Date(timeIntervalSince1970: 0)
        let cache = PlanCache { now }
        let response = TripsResponse(trips: [], waypoints: [], earliestStart: now, latestEnd: now)
        cache.write("k", response)
        now = Date(timeIntervalSince1970: 60)
        #expect(cache.read("k", ttl: 120) == response)
        #expect(cache.read("other", ttl: 120) == nil)
        now = Date(timeIntervalSince1970: 121)
        #expect(cache.read("k", ttl: 120) == nil)
    }

    @Test func aLeaveNowPlanGoesStaleSooner() {
        #expect(PlanCache.ttl(departureTime: nil) == 120)
        #expect(PlanCache.ttl(departureTime: "2026-06-12T18:00:00Z") == 1800)
    }
}

struct TripResponseTests {
    private func object(_ text: String) throws -> [String: JSONValue] {
        try #require(try JSONValue(text: text).objectValue)
    }

    private func segment(mode: String = "driving", _ extra: String = "") -> String {
        """
        {"mode":"\(mode)","startTime":"2026-10-25T12:00:00Z","endTime":"2026-10-25T12:10:00Z","duration":600,"distance":5000,\
        "geometry":[{"lat":0,"lng":0},{"lat":0,"lng":1,"elevation":12}],"instructions":[]\(extra)}
        """
    }

    private func candidate(_ segments: [String], extraTrip: String = "") -> String {
        """
        {"rank":1,"trip":{"requestId":"r","segments":[\(segments.joined(separator: ","))],\
        "tripStats":{"totalDuration":600,"totalDistance":5000},\
        "earliestStartTime":"2026-10-25T12:00:00Z","latestEndTime":"2026-10-25T12:10:00Z"\(extraTrip)}}
        """
    }

    @Test func keepsTheLanesADrivenSegmentWasPlannedWith() throws {
        let trip = TripResponse.mapCandidate(
            try object(candidate([segment(#","drivingSide":"left","lanePlan":[{"instruction":1,"lanes":[]}]"#)])), index: 0)
        let mapped = try #require(trip.segments.first)
        #expect(mapped.raw["drivingSide"] == .string("left"))
        #expect(mapped.raw["lanePlan"] != nil)
        #expect(mapped.geometry == [Coordinates(lat: 0, lng: 0), Coordinates(lat: 0, lng: 1)])
    }

    @Test func flattensMultimodalSegmentsAndReadsTransitDetails() throws {
        let ride = segment(mode: "transit", #","details":{"transitDetails":{"shortName":"M22","headsign":"Lower East Side","route":{"type":"bus","color":"0039A6"}}}"#)
        let walk = segment(mode: "walking")
        let trip = TripResponse.mapCandidate(
            try object(candidate([segment(mode: "multi", #","details":{"multimodalSegments":[\#(walk),\#(ride)]}"#)])), index: 0)
        #expect(trip.segments.map(\.mode) == ["walking", "transit"])
        let transit = trip.segments[1]
        #expect(transit.lineName == "M22")
        #expect(transit.headsign == "Lower East Side")
        #expect(transit.routeType == "bus")
        #expect(transit.lineColor == "0039A6")
        #expect(transit.id == "segment-0-1")
        #expect(trip.id == "r-0")
        #expect(trip.isRecommended)
    }

    @Test func endsEachLegAtItsWaypointsPlace() throws {
        var cafe = Place(id: "osm/node/1")
        cafe.name = AttributedValue(value: "Cafe", sourceId: "osm")
        let trip = TripResponse.mapCandidate(
            try object(candidate([
                segment(#","segmentIndex":0,"legIndex":0,"end":{"label":"Parking"}"#),
                segment(#","segmentIndex":1,"legIndex":0,"end":{"label":"Cafe"}"#),
                segment(#","segmentIndex":2,"legIndex":1,"end":{"label":"Home","place":{"id":"osm/way/9"}}"#),
            ])),
            index: 0,
            places: [nil, cafe, Place(id: "osm/node/2")]
        )
        #expect(trip.segments.map { $0.end?["place"]?["id"]?.stringValue } == [nil, "osm/node/1", "osm/way/9"])
    }

    @Test func carriesTheDepartureProfileThrough() throws {
        let trip = TripResponse.mapCandidate(
            try object(candidate([segment()], extraTrip: #","departureProfile":{"runs":[],"plannedRunIndex":0}"#)), index: 0)
        #expect(trip.departureProfile == .object(["runs": .array([]), "plannedRunIndex": .number(0)]))
    }

    @Test func readsCostAndCanonicalModesAndSurvivesWrongTypes() throws {
        let trip = TripResponse.mapCandidate(try object("""
            {"trip":{"segments":[{"mode":"biking","duration":"slow","geometry":"polyline"}],
             "tripStats":{"totalDuration":900,"totalDistance":4000,"totalCost":{"value":2.5,"currency":"EUR"}}}}
            """), index: 3)
        #expect(trip.mode == "cycling")
        #expect(trip.rank == 4)
        #expect(trip.segments.first?.duration == 0)
        #expect(trip.segments.first?.geometry == [])
        #expect(trip.cost == CurrencyAmount(amount: 2.5, currency: "EUR"))
    }

    @Test func namesPlannedStopsByTheirPlaceElseTheServersLabel() throws {
        let data = try JSONValue(text: """
            {"request":{"waypoints":[{"label":"Server A"},{"label":"Server B"}]},"trips":[\(candidate([segment()]))],"metadata":{"processingTime":1}}
            """)
        var stadium = Place(id: "osm/node/5")
        stadium.name = AttributedValue(value: "Stadium", sourceId: "osm")
        let stops = [Waypoint(point: Coordinates(lat: 1, lng: 2)), Waypoint(point: Coordinates(lat: 3, lng: 4), place: stadium)]
        let response = TripResponse.tripsResponse(data, waypoints: stops)
        #expect(response.waypoints.map(\.name) == ["Server A", "Stadium"])
        #expect(response.earliestStart == ISODate.parse("2026-10-25T12:00:00Z"))
        #expect(response.trips.count == 1)
        #expect(response.trips.first?.cost == nil)
        #expect(response.metadata?["processingTime"] == .number(1))
    }
}

struct ModeSelectionTests {
    @Test func turnsAModeOnThenOffBackToEveryMode() {
        let transit = ModeSelection.toggle([], "transit")
        #expect(transit == ["transit"])
        #expect(ModeSelection.toggle(transit, "transit") == [])
    }

    @Test func keepsModesInAFixedOrder() {
        #expect(ModeSelection.toggle(["transit"], "biking") == ["biking", "transit"])
    }

    @Test func plansOneModeAsItselfAndSeveralAsEveryMode() {
        #expect(ModeSelection.plannedMode([]) == "multi")
        #expect(ModeSelection.plannedMode(["biking"]) == "biking")
        #expect(ModeSelection.plannedMode(["biking", "transit"]) == "multi")
    }

    @Test func leavesStandingExclusionsAloneForEveryModeOrOne() {
        #expect(ModeSelection.excluded(for: [], standing: ["driving"]) == ["driving"])
        #expect(ModeSelection.excluded(for: ["transit"], standing: ["driving"]) == ["driving"])
    }

    @Test func leavesOutEveryModeNotPickedBikeShareWithTheBike() {
        #expect(ModeSelection.excluded(for: ["biking", "transit"], standing: []) == ["driving"])
        #expect(ModeSelection.excluded(for: ["walking", "driving"], standing: []).sorted() == ["bikeshare", "biking", "transit"])
        #expect(ModeSelection.excluded(for: ["walking", "transit"], standing: []).sorted() == ["bikeshare", "biking", "driving"])
    }

    @Test func letsAPickOverrideAStandingExclusion() {
        #expect(ModeSelection.excluded(for: ["driving", "transit"], standing: ["driving", "rideshare"]).sorted()
            == ["bikeshare", "biking", "rideshare"])
    }

    @Test func dropsAWalkTheWholeWayUnlessWalkingWasPicked() {
        #expect(!ModeSelection.fits(selection: ["biking", "transit"], modes: ["walking"]))
        #expect(ModeSelection.fits(selection: ["biking", "transit"], modes: ["walking", "transit"]))
        #expect(ModeSelection.fits(selection: ["walking", "transit"], modes: ["walking"]))
        #expect(!ModeSelection.fits(selection: ["transit", "driving"], modes: ["walking"]))
    }

    @Test func readsTheSelectionFromTheStoredModeAndMix() {
        #expect(ModeSelection.selection(selectedMode: "multi", modeMix: ["walking", "transit"]) == ["walking", "transit"])
        #expect(ModeSelection.selection(selectedMode: "driving", modeMix: []) == ["driving"])
        #expect(ModeSelection.selection(selectedMode: "multi", modeMix: []) == [])
    }
}

struct ModeEstimatesTests {
    private let a = Coordinates(lat: 40.75361, lng: -73.98321)
    private let b = Coordinates(lat: 40.6782, lng: -73.9442)

    @Test func theKeyAbsorbsAFewMetresOfJitter() {
        #expect(ModeEstimates.key(points: [a, b], departureTime: nil, preferences: "{}")
            == ModeEstimates.key(points: [Coordinates(lat: 40.75362, lng: -73.98322), b], departureTime: nil, preferences: "{}"))
    }

    @Test func theKeyTellsApartStopOrderDepartureAndPreferences() {
        let key = ModeEstimates.key(points: [a, b], departureTime: nil, preferences: "{}")
        #expect(key != ModeEstimates.key(points: [b, a], departureTime: nil, preferences: "{}"))
        #expect(key != ModeEstimates.key(points: [a, b], departureTime: "2026-11-14T09:00:00Z", preferences: "{}"))
        #expect(key != ModeEstimates.key(points: [a, b], departureTime: nil, preferences: #"{"walking":{"walkingSpeed":6}}"#))
    }

    private struct Trip: Equatable {
        var seconds: Int
        var recommended = false
    }

    @Test func theLeadTripIsTheRecommendedOneElseTheFirst() {
        let first = Trip(seconds: 900), recommended = Trip(seconds: 1200, recommended: true)
        #expect(ModeEstimates.leadTrip([first, recommended], isRecommended: \.recommended) == recommended)
        #expect(ModeEstimates.leadTrip([first, Trip(seconds: 600)], isRecommended: \.recommended) == first)
        #expect(ModeEstimates.leadTrip([Trip](), isRecommended: \.recommended) == nil)
    }

    @Test func prefersAPlannedTimeOverAnEstimate() {
        #expect(ModeEstimates.travelTime(for: "driving", planned: ["driving": 700], estimated: ["driving": 600], loading: false) == .ready(700))
    }

    @Test func reportsAModeWithNoRouteEvenFromAPlanThatFoundNothing() {
        #expect(ModeEstimates.travelTime(for: "transit", planned: ["transit": nil], estimated: ["transit": 1500], loading: false) == .noRoute)
        #expect(ModeEstimates.travelTime(for: "walking", planned: nil, estimated: ["walking": nil], loading: false) == .noRoute)
    }

    @Test func showsLoadingOnlyWhileAnAnswerIsOnItsWay() {
        #expect(ModeEstimates.travelTime(for: "biking", planned: nil, estimated: nil, loading: true) == .loading)
        #expect(ModeEstimates.travelTime(for: "biking", planned: nil, estimated: nil, loading: false) == .unknown)
    }

    @Test func allModesShowsTheQuickestOnceEveryModeHasATime() {
        let all: TravelTimes = ["walking": 3060, "biking": 1080, "driving": 420, "transit": 840]
        #expect(ModeEstimates.travelTime(for: "multi", planned: nil, estimated: all, loading: true) == .ready(420))
        #expect(ModeEstimates.travelTime(for: "multi", planned: ["multi": 600], estimated: all, loading: false) == .ready(600))
    }

    @Test func estimatesSkipTheModeBeingPlannedAndAnyModeAlreadyKnown() {
        #expect(ModeEstimates.modesToEstimate(planning: "transit", planned: ["multi": 800], estimated: ["walking": nil]) == ["biking", "driving"])
        #expect(ModeEstimates.modesToEstimate(planning: "multi", planned: nil, estimated: nil) == ["walking", "biking", "driving", "transit"])
    }

    @Test func mergesIntoAnEntryWithoutTouchingTheOriginal() {
        let before = TravelTimesCache().merging(["walking": 100], at: "k")
        let after = before.merging(["biking": 50], at: "k")
        #expect(after["k"] == ["walking": 100, "biking": 50])
        #expect(before["k"] == ["walking": 100])
    }

    @Test func dropsTheLeastRecentlyWrittenEntryPastTheCap() {
        let cache = TravelTimesCache()
            .merging(["walking": 1], at: "a", max: 2)
            .merging(["walking": 2], at: "b", max: 2)
            .merging(["walking": 3], at: "a", max: 2)
            .merging(["walking": 4], at: "c", max: 2)
        #expect(cache.keys == ["a", "c"])
        #expect(cache["b"] == nil)
    }

    @Test func theFastestModeWaitsForEveryModeAndSkipsModesWithoutARoute() {
        let all: TravelTimes = ["walking": 900, "biking": 400, "driving": 300, "transit": 700]
        #expect(ModeEstimates.fastest(planned: nil, estimated: ["walking": 900], loading: true) == .loading)
        #expect(ModeEstimates.fastest(planned: nil, estimated: ["walking": 900], loading: false) == .unknown)
        #expect(ModeEstimates.fastest(planned: nil, estimated: all, loading: false) == .ready(300))
        #expect(ModeEstimates.fastest(planned: ["biking": 200], estimated: all, loading: false) == .ready(200))
        var noDriving = all
        noDriving["driving"] = .some(nil)
        #expect(ModeEstimates.fastest(planned: nil, estimated: noDriving, loading: false) == .ready(400))
        #expect(ModeEstimates.fastest(planned: nil, estimated: all.mapValues { _ -> Double? in nil }, loading: false) == .noRoute)
    }
}
