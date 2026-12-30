import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

/// The web's leg-plan, leg-schedule, leg-times, waypoint-time, arrival-points, navigation-preferences and PreferenceRow
/// tests, and the leg planner's logic with an injected fetch.

private let utc: Calendar = {
    var calendar = Calendar(identifier: .gregorian)
    calendar.timeZone = TimeZone(identifier: "UTC")!
    return calendar
}()

private func at(_ time: String) -> Date { ISODate.parse("2026-01-15T\(time):00Z")! }
private func iso(_ time: String) -> String { ISODate.format(at(time)) }
private func hhmm(_ date: Date?) -> String? {
    date.map { String(ISODate.format($0).dropFirst(11).prefix(5)) }
}

private func segment(_ leg: Int, _ start: String, _ end: String, id: String = "segment-0") -> TimelineSegment {
    TimelineSegment(id: id, legIndex: leg, mode: "walking", vehicleType: "foot", startTime: at(start), endTime: at(end),
                    duration: at(end).timeIntervalSince(at(start)), distance: 1000)
}

private func option(_ id: String, _ start: String, _ end: String, cost: Double? = nil, recommended: Bool = false) -> TripOption {
    TripOption(id: id, mode: "walking", vehicleType: "foot", totalDuration: 0, totalDistance: 1000, segments: [segment(0, start, end)],
               startTime: at(start), endTime: at(end), isRecommended: recommended, rank: 1,
               cost: cost.map { CurrencyAmount(amount: $0, currency: "USD") })
}

private func trip(_ legs: [(String, String)]) -> TripOption {
    TripOption(id: "t", mode: "walking", vehicleType: "foot", totalDuration: 0, totalDistance: 0,
               segments: legs.enumerated().map { segment($0.offset, $0.element.0, $0.element.1) },
               startTime: at(legs[0].0), endTime: at(legs[legs.count - 1].1), isRecommended: true, rank: 1)
}

private func response(_ from: String, _ to: String, _ trips: TripOption...) -> TripsResponse {
    let point = Coordinates(lat: 0, lng: 0)
    return TripsResponse(trips: trips, waypoints: [PlannedWaypoint(id: "wp-0", coordinate: point, name: from),
                                                   PlannedWaypoint(id: "wp-1", coordinate: point, name: to)],
                         earliestStart: trips[0].startTime, latestEnd: trips[0].endTime)
}

private func ready(_ response: TripsResponse, _ pickId: String? = nil) -> LegPlan {
    LegPlan(key: "k", status: .ready, response: response, pickId: pickId ?? response.trips[0].id)
}

private let idle = LegPlans.TimingInputs(departureTime: nil, previousArrival: nil, previousPending: false, leavingNow: false)
private func leaveAfter(_ time: String, stay: Int? = nil) -> WaypointTimeConstraint {
    WaypointTimeConstraint(mode: .departAfter, time: iso(time), dwellTime: stay)
}
private func stay(_ minutes: Int) -> WaypointTimeConstraint { WaypointTimeConstraint(mode: .departAfter, dwellTime: minutes) }
private func arriveBy(_ time: String, stay: Int? = nil) -> WaypointTimeConstraint {
    WaypointTimeConstraint(mode: .arriveBy, time: iso(time), dwellTime: stay)
}

struct LegPlanTests {
    @Test func timesEachLegFromTheStopsAtEitherEnd() {
        var inputs = idle
        inputs.departureTime = iso("08:00")
        #expect(LegPlans.timing(0, [nil, nil], inputs) == .timed(LegTiming(departAt: iso("08:00"))))
        #expect(LegPlans.timing(0, [nil, nil], idle) == .timed(LegTiming()))

        var arrived = idle
        arrived.previousArrival = at("08:30")
        #expect(LegPlans.timing(1, [nil, nil, nil], arrived) == .waiting)
        #expect(LegPlans.timing(1, [nil, stay(45), nil], arrived) == .timed(LegTiming(departAt: iso("09:15"))))
        #expect(LegPlans.timing(1, [nil, leaveAfter("10:00"), nil], arrived) == .timed(LegTiming(departAt: iso("10:00"))))
        #expect(LegPlans.timing(1, [nil, leaveAfter("08:00"), nil], arrived) == .timed(LegTiming(departAt: iso("08:30"))))

        var pending = idle
        pending.previousPending = true
        #expect(LegPlans.timing(1, [nil, stay(45), nil], pending) == .pending)
        #expect(LegPlans.timing(1, [nil, nil, arriveBy("12:00")], idle) == .timed(LegTiming(arriveBy: iso("12:00"))))

        var leaving = idle
        leaving.leavingNow = true
        #expect(LegPlans.timing(1, [nil, nil, nil], leaving) == .timed(LegTiming()))
    }

    @Test func stitchesLegsIntoOneTrip() {
        let walk = option("a", "08:00", "08:20", cost: 2.9), ride = option("b", "09:00", "09:30", cost: 2.9)
        let trip = LegPlans.stitch([walk, ride])
        #expect(trip.segments.map(\.id) == ["leg-0-segment-0", "leg-1-segment-0"])
        #expect(trip.segments.map(\.legIndex) == [0, 1])
        #expect(trip.id == "a+b")
        #expect(trip.totalDuration == 90 * 60)
        #expect(trip.totalDistance == 2000)
        #expect(abs((trip.cost?.amount ?? 0) - 5.8) < 1e-9)
        #expect(LegPlans.stitch([walk]) == walk)
    }

    @Test func listsTheActiveLegAfterTheLegsChosenBeforeIt() throws {
        let first = response("Home", "Office", option("a1", "08:00", "08:20"), option("a2", "08:00", "08:40"))
        let second = response("Office", "Bagels", option("b1", "09:00", "09:15"), option("b2", "09:00", "09:25"))
        let plans = [ready(first, "a2"), ready(second)]
        let stretch = try #require(LegPlans.stretchResponse(plans, start: LegPlans.stretchStart(plans, active: 1, leavingNow: []), active: 1))
        #expect(stretch.trips.map(\.id) == ["a2+b1", "a2+b2"])
        #expect(stretch.waypoints.map(\.name) == ["Home", "Office", "Bagels"])

        let fresh = [ready(first), ready(second)]
        #expect(LegPlans.stretchStart(fresh, active: 1, leavingNow: [1]) == 1)
        #expect(LegPlans.stretchResponse(fresh, start: 1, active: 1)?.trips.map(\.id) == ["b1", "b2"])

        #expect(LegPlans.chosenJourney([ready(first), .waiting(.waiting)])?.id == "a1")
        #expect(LegPlans.chosenJourney([ready(first), ready(second, "b2")])?.id == "a1+b2")
        #expect(LegPlans.ownOptionId("a1+b2") == "b2")
    }
}

struct LegScheduleTests {
    private let legs = trip([("08:00", "08:20"), ("08:20", "08:50")])

    @Test func windowsEachStopBetweenItsArrivalAndLaterDeadlines() {
        #expect(LegSchedule.stopWindows(nil, [nil, nil]) == [StopWindow(), StopWindow()])
        let open = LegSchedule.stopWindows(legs, [nil, nil, nil])
        #expect(hhmm(open[1].arrivesAt) == "08:20")
        #expect(hhmm(open[1].earliest) == "08:21")
        #expect(open[1].latest == nil)
        #expect(hhmm(LegSchedule.stopWindows(legs, [nil, leaveAfter("09:00"), nil])[2].arrivesAt) == "09:30")
        #expect(hhmm(LegSchedule.stopWindows(legs, [nil, leaveAfter("09:00", stay: 45), nil])[2].arrivesAt) == "10:15")
        #expect(hhmm(LegSchedule.stopWindows(legs, [nil, nil, arriveBy("10:00")])[1].latest) == "09:30")
        #expect(LegSchedule.stopWindows(legs, [nil, nil, leaveAfter("10:00")])[1].latest == nil)
        #expect(hhmm(LegSchedule.stopWindows(legs, [nil, arriveBy("09:00", stay: 20), arriveBy("11:00")])[1].latest) == "10:09")
        #expect(hhmm(LegSchedule.stopWindows(legs, [nil, leaveAfter("09:00", stay: 30), arriveBy("11:00")])[1].latest) == "10:30")
    }

    @Test func cascadesOnlyWhatTheChangeMadeImpossible() {
        #expect(hhmm(LegSchedule.cascade(legs, [nil, leaveAfter("10:00"), leaveAfter("09:00")], changedIndex: 1)[2]?.date) == "10:31")
        let wanted = leaveAfter("12:00")
        #expect(LegSchedule.cascade(legs, [nil, leaveAfter("10:00"), wanted], changedIndex: 1)[2] == wanted)
        #expect(LegSchedule.cascade(legs, [nil, leaveAfter("10:00"), nil], changedIndex: 1)[2] == nil)
        #expect(LegSchedule.cascade(legs, [nil, leaveAfter("10:00"), leaveAfter("09:00", stay: 20)], changedIndex: 1)[2]?.dwellTime == 20)
        let origin = leaveAfter("07:00")
        #expect(LegSchedule.cascade(legs, [origin, leaveAfter("10:00"), nil], changedIndex: 1)[0] == origin)
        let run = LegSchedule.cascade(trip([("08:00", "08:20"), ("08:20", "08:50"), ("08:50", "09:10")]),
                                      [nil, leaveAfter("10:00"), leaveAfter("09:00"), leaveAfter("09:05")], changedIndex: 1)
        #expect(hhmm(run[2]?.date) == "10:31")
        #expect(hhmm(run[3]?.date) == "10:52")
    }

    @Test func handsOffAtEachIntermediateStop() {
        var two = trip([("08:00", "08:20"), ("08:20", "08:45")])
        #expect(LegSchedule.handoffTimes(two) == [1: at("08:20")])
        two.segments = [segment(0, "08:00", "08:05"), segment(0, "08:05", "08:30"), segment(1, "08:30", "08:50")]
        #expect(LegSchedule.handoffTimes(two)[1] == at("08:30"))
        let three = trip([("08:00", "08:20"), ("08:20", "08:45"), ("08:45", "09:10")])
        #expect(Set(LegSchedule.handoffTimes(three).keys) == [1, 2])
        #expect(LegSchedule.handoffTimes(trip([("08:00", "08:20")])).isEmpty)
        #expect(LegSchedule.handoffTimes(nil).isEmpty)
    }
}

struct WaypointTimeTests {
    private let english = Locale(identifier: "en_US")

    /// Formatters put a narrow no-break space before AM and PM.
    private func plain(_ text: String?) -> String? { text?.replacingOccurrences(of: "\u{202F}", with: " ") }

    @Test func namesRolesAndRoundsUpToFive() {
        #expect(WaypointTime.role(0, count: 3) == .origin)
        #expect(WaypointTime.role(1, count: 3) == .via)
        #expect(WaypointTime.role(2, count: 3) == .destination)
        #expect(hhmm(WaypointTime.roundUpToFive(at("13:37"), calendar: utc)) == "13:40")
        #expect(hhmm(WaypointTime.roundUpToFive(at("13:35"), calendar: utc)) == "13:35")
        #expect(hhmm(WaypointTime.roundUpToFive(at("13:58"), calendar: utc)) == "14:00")
    }

    @Test func opensOnASavedTimesExactMinuteElseTheSuggestion() {
        #expect(hhmm(WaypointTime.draftStart(saved: at("10:23").addingTimeInterval(40), baseline: at("10:30"))) == "10:23")
        #expect(hhmm(WaypointTime.draftStart(saved: nil, baseline: at("10:30"))) == "10:30")
    }

    @Test func formatsAStayAsADuration() {
        #expect(WaypointTime.formatDwell(45, units: .english) == "45 min")
        #expect(WaypointTime.formatDwell(60, units: .english) == "1 hr")
        #expect(WaypointTime.formatDwell(90, units: .english) == "1 hr 30 min")
    }

    @Test func summarisesTheRidersTimeOverTheTripsImplication() {
        let now = at("09:00")
        let summary = { (c: WaypointTimeConstraint?, arrives: Date?, now: Date) in
            WaypointTime.summary(c, arrivesAt: arrives, now: now, calendar: utc, locale: english)
        }
        #expect(plain(summary(leaveAfter("13:30"), nil, now)?.text) == "From 1:30 PM")
        #expect(summary(leaveAfter("13:30"), nil, now)?.tone == .set)
        #expect(plain(summary(arriveBy("13:30"), nil, now)?.text) == "By 1:30 PM")
        let nextWeek = WaypointTimeConstraint(mode: .departAfter, time: ISODate.format(at("13:30").addingTimeInterval(7 * 86_400)))
        #expect(plain(summary(nextWeek, nil, at("13:30"))?.text) == "From Jan 22, 1:30 PM")
        #expect(summary(stay(30), nil, now)?.tone == .set)
        #expect(plain(summary(nil, at("13:29"), now)?.text) == "1:29 PM")
        #expect(summary(nil, at("13:29"), now)?.tone == .derived)
        #expect(plain(summary(leaveAfter("14:00"), at("13:29"), now)?.text) == "From 2:00 PM")
        #expect(summary(nil, nil, now) == nil)
    }

    @Test func warnsOfTheOneThingThatCantHold() {
        let now = at("09:00")
        let warning = { (time: Date?, dwell: Int?, previous: WaypointTimeConstraint?, next: WaypointTimeConstraint?) in
            plain(WaypointTime.warning(time: time, dwellMinutes: dwell, previous: previous, next: next, now: now, calendar: utc, locale: english))
        }
        #expect(warning(at("08:00"), nil, nil, nil) == "That time has passed.")
        #expect(warning(at("10:00"), nil, leaveAfter("10:00", stay: 30), nil) == "The stop before this one isn't free until 10:30 AM.")
        #expect(warning(at("11:00"), 30, nil, arriveBy("11:15")) == "Leaving at 11:30 AM misses the next stop.")
        #expect(warning(at("11:00"), 30, nil, leaveAfter("11:15")) == nil)
        #expect(warning(nil, 30, nil, nil) == nil)
    }

    @Test func buildsOnlyWhatTheDraftAsks() {
        #expect(WaypointTime.build(mode: .departAfter, time: nil, dwellMinutes: nil) == nil)
        #expect(WaypointTime.build(mode: .departAfter, time: nil, dwellMinutes: 0) == nil)
        #expect(WaypointTime.build(mode: .departAfter, time: nil, dwellMinutes: 30) == stay(30))
        #expect(WaypointTime.build(mode: .arriveBy, time: at("10:00"), dwellMinutes: nil) == arriveBy("10:00"))
    }
}

struct ArrivalPointsTests {
    @Test func asksAboutAStopByItsOsmIdAndPoint() {
        var place = Place(id: "osm/way/1")
        place.name = AttributedValue(value: "Airport", sourceId: "osm")
        let stop = Waypoint(point: Coordinates(lat: 35.2140912, lng: -80.9431219), place: place)
        #expect(ArrivalPoints.target(stop) == ArrivalTarget(id: "osm/way/1", lat: 35.21409, lng: -80.94312))
        #expect(ArrivalPoints.target(Waypoint(point: Coordinates(lat: 1, lng: 2), place: Place(id: "google/x")))?.id == nil)
        #expect(ArrivalPoints.target(Waypoints.currentLocation(lat: 1, lng: 2)) == nil)
        #expect(ArrivalPoints.target(Waypoint()) == nil)
    }

    @Test func offersPointsByPresetAndMode() {
        #expect(ArrivalPoints.offered(presetId: "aeroway/aerodrome", mode: "walking"))
        #expect(ArrivalPoints.offered(presetId: "amenity/university", mode: "transit"))
        #expect(!ArrivalPoints.offered(presetId: "amenity/cafe", mode: "driving"))
        #expect(!ArrivalPoints.offered(presetId: nil, mode: "driving"))
    }

    @Test func foldsAllButTheFirstSixBehindMore() {
        #expect(ArrivalPoints.visible(Array(1...7), expanded: false).hidden == 0)
        let folded = ArrivalPoints.visible(Array(1...10), expanded: false)
        #expect(folded.shown == Array(1...6))
        #expect(folded.hidden == 4)
        #expect(ArrivalPoints.visible(Array(1...10), expanded: true).hidden == 0)
    }
}

struct NavigationPreferencesTests {
    @Test func parsesSlicesAndMigratesTheFlatBlob() {
        let parsed = RoutingPreferenceSlices.parse(.object(["ferries": .number(0.2), "hills": .number(0.9)]))
        #expect(parsed.general["ferries"] == .number(0.2))
        #expect(parsed.mode[SelectedMode.walking]?["hills"] == .number(0.9))
        #expect(parsed.mode[SelectedMode.biking]?["hills"] == .number(0.9))
        #expect(parsed.mode[SelectedMode.driving]?["highways"] == .number(0.5))
        #expect(RoutingPreferenceSlices.parse(nil) == .defaults)
        #expect(RoutingPreferenceSlices.parse(parsed.json) == parsed)
    }

    @Test func writesEachKeyToItsSlice() {
        let next = RoutingPreferenceSlices.defaults
            .setting("ferries", .number(0), mode: SelectedMode.driving)
            .setting("highways", .number(0), mode: SelectedMode.driving)
        #expect(next.general["ferries"] == .number(0))
        #expect(next.mode[SelectedMode.driving]?["highways"] == .number(0))
        #expect(next.merged(SelectedMode.driving)["ferries"] == .number(0))
    }

    @Test func turnsModesOnAndOffInTokenOrder() {
        #expect(NavigationPreferences.withModeEnabled([], token: "driving", enabled: false) == ["driving"])
        #expect(NavigationPreferences.withModeEnabled(["driving", "transit"], token: "biking", enabled: false) == ["transit", "biking", "driving"])
        #expect(NavigationPreferences.withModeEnabled(["driving"], token: "driving", enabled: true) == [])
    }

    @Test @MainActor func storesWalkingSpeedInKphWhateverTheUnits() {
        let defaults = UserDefaults(suiteName: "nav-prefs-\(UUID())")!
        let store = NavigationPreferencesStore(defaults: defaults)
        store.setPreference("walkingSpeed", .number(PreferenceControls.walkingSpeedKph(3, metric: false)), mode: SelectedMode.walking)
        #expect(store.routing.mode[SelectedMode.walking]?["walkingSpeed"] == .number(4.8))
        #expect(PreferenceControls.walkingSpeed(kph: 4.8, metric: false) == 3)
        store.setModeEnabled("driving", false)
        store.setDefaultSort("cheapest")
        let reloaded = NavigationPreferencesStore(defaults: defaults)
        #expect(reloaded.excludedModes == ["driving"])
        #expect(reloaded.defaultSort == "cheapest")
        #expect(reloaded.routing.mode[SelectedMode.walking]?["walkingSpeed"] == .number(4.8))
    }
}

struct PreferenceControlsTests {
    private func engine(_ support: [String: JSONValue]?) -> RoutingEngine {
        RoutingEngine(integrationId: "e", name: "E", supportedPreferences: support)
    }

    @Test func letsTheEngineDecideEachControl() {
        #expect(PreferenceControls.weightControl(PreferenceControls.hills, engine: nil) == .range)
        #expect(PreferenceControls.weightControl(PreferenceControls.hills, engine: engine(nil)) == .range)
        #expect(PreferenceControls.weightControl(PreferenceControls.hills, engine: engine(["hills": .string("boolean")])) == .boolean)
        #expect(PreferenceControls.weightControl(PreferenceControls.safetyVsSpeed, engine: engine(["safetyVsSpeed": .string("boolean")])) == .unsupported)
        #expect(PreferenceControls.weightControl(PreferenceControls.litPaths, engine: engine(["hills": .string("range")])) == .unsupported)
        #expect(PreferenceControls.support("preferHOV", engine: engine(["preferHOV": .bool(false)])) == .unsupported)
    }

    @Test func readsAndWritesSwitchesInTheirDirection() {
        let hills = PreferenceControls.hills, lit = PreferenceControls.litPaths
        #expect(hills.isChecked(0))
        #expect(!hills.isChecked(0.5))
        #expect(lit.isChecked(1))
        #expect(!lit.isChecked(nil))
        #expect(hills.flag(true) == 0)
        #expect(hills.flag(false) == 0.5)
        #expect(PreferenceControls.surfaceQuality.flag(false) == 0.25)
    }

    @Test func hintsByTheNearestQuarter() {
        #expect(PreferenceControls.hintKey("hills", value: 0.25) == "directions.preferences.hints.hills.1")
        #expect(PreferenceControls.hintKey("hills", value: 1) == "directions.preferences.hints.hills.4")
        #expect(PreferenceControls.hintKey("hills", value: 0.1) == "directions.preferences.hints.hills.0")
    }

    @Test func picksEnginesWithAnActiveRoutingCapability() {
        let engines = RoutingEnginesService.engines([
            .object(["integrationId": .string("graphhopper"), "name": .string("GraphHopper"), "capabilities": .array([
                .object(["id": .string("routing"), "active": .bool(true), "metadata": .object(["supportedPreferences": .object(["hills": .string("range")])])]),
            ])]),
            .object(["integrationId": .string("osm"), "capabilities": .array([.object(["id": .string("search"), "active": .bool(true)])])]),
        ])
        #expect(engines.map(\.integrationId) == ["graphhopper"])
        #expect(engines.first?.supportedPreferences?["hills"] == .string("range"))
        #expect(PreferenceControls.selectedEngine(engines, stored: "missing")?.integrationId == "graphhopper")
    }
}

@MainActor
struct LegPlannerTests {
    private func stop(_ lat: Double, _ constraint: WaypointTimeConstraint? = nil) -> Waypoint {
        Waypoint(point: Coordinates(lat: lat, lng: 0), timeConstraint: constraint)
    }

    private final class Calls {
        var requests: [LegRequest] = []
        var listings: [LegListing] = []
    }

    private func planner(_ calls: Calls, answer: @escaping (LegRequest) -> TripsResponse) -> LegPlanner {
        LegPlanner(
            legKey: { pair in pair.map { "\($0.point?.lat ?? 0)" }.joined(separator: ">") },
            fetchLeg: { leg, _ in
                calls.requests.append(leg)
                return answer(leg)
            },
            departureTime: { nil },
            onShow: { calls.listings.append($0) }
        )
    }

    private func settle() async {
        for _ in 0..<20 { await Task.yield() }
    }

    @Test func plansTheFirstLegAndWaitsForTheRiderAtTheNext() async {
        let calls = Calls()
        let legs = planner(calls) { leg in
            leg.waypoints[0].point?.lat == 1 ? response("A", "B", option("a1", "08:00", "08:20")) : response("B", "C", option("b1", "09:00", "09:10"))
        }
        legs.plan([stop(1), stop(2), stop(3)])
        await settle()
        #expect(legs.plans.map(\.status) == [.ready, .waiting])
        #expect(calls.requests.count == 1)
        #expect(calls.requests[0].heldVehicle == nil)

        legs.leaveNow(1)
        await settle()
        #expect(legs.plans.map(\.status) == [.ready, .ready])
        #expect(calls.requests.last?.timing == LegTiming())
        #expect(calls.requests.last?.heldVehicle == .null)
        #expect(legs.activeLeg == 1)
        if case .trips(let trips, _, _)? = calls.listings.last { #expect(trips?.trips.map(\.id) == ["b1"]) }
    }

    @Test func plansAStayFromTheLegBeforeAndMovesOnWhenChosen() async {
        let calls = Calls()
        let legs = planner(calls) { leg in
            leg.waypoints[0].point?.lat == 1
                ? response("A", "B", option("a1", "08:00", "08:20", recommended: true), option("a2", "08:00", "08:40"))
                : response("B", "C", option("b1", "09:00", "09:10"))
        }
        legs.plan([stop(1), stop(2, stay(30)), stop(3)])
        await settle()
        #expect(legs.plans.map(\.status) == [.ready, .ready])
        #expect(calls.requests.last?.timing.departAt == iso("08:50"))

        #expect(legs.choose("a2"))
        await settle()
        #expect(legs.activeLeg == 1)
        #expect(calls.requests.last?.timing.departAt == iso("09:10"))
        #expect(legs.journey?.id.hasPrefix("a2+") == true)
        #expect(!legs.choose("a2+b1"))
    }
}
