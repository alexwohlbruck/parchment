import Foundation
import Testing
@testable import ParchmentKit

private typealias F = GuidanceFixtures

private let departure = Date(timeIntervalSince1970: 1_800_000_000)
private let departureMs = departure.timeIntervalSince1970 * 1000

private func stop(_ name: String, _ at: Coordinates, departs: Date? = nil, arrives: Date? = nil) -> JSONValue {
    var object: [String: JSONValue] = ["id": .string(name), "name": .string(name),
                                       "location": .object(["lat": .number(at.lat), "lng": .number(at.lng)])]
    if let departs { object["departureTime"] = .string(ISODate.format(departs)) }
    if let arrives { object["arrivalTime"] = .string(ISODate.format(arrives)) }
    return .object(object)
}

/// 300 m on foot to Tryon, the 11 for 2 km past Stonewall to Carson, 200 m on foot.
private func trip() -> [TimelineSegment] {
    let walk = F.polyline([(0, 300)])
    let ride = F.polyline([(90, 2000)], from: walk.last!)
    let walkOff = F.polyline([(0, 200)], from: ride.last!)
    let arrival = departure.addingTimeInterval(480)
    let details: JSONValue = .object([
        "trip": .object(["id": .string("run-1")]),
        "departureStop": stop("Tryon", ride[0], departs: departure),
        "arrivalStop": stop("Carson", ride.last!, arrives: arrival),
        "stops": .array([stop("Tryon", ride[0], departs: departure), stop("Stonewall", ride[100], arrives: departure.addingTimeInterval(240)),
                         stop("Carson", ride.last!, arrives: arrival)]),
    ])
    let transit = TimelineSegment(id: "ride", legIndex: 0, mode: "transit", vehicleType: "bus", startTime: departure, endTime: arrival,
                                  duration: 480, distance: 2000, geometry: ride, lineName: "11", headsign: "Uptown", transitDetails: details)
    return [F.segment("walking", geometry: walk, distance: 300, duration: 230), transit,
            F.segment("walking", geometry: walkOff, distance: 200, duration: 150)]
}

private func puck(_ route: NavRoute, _ s: Double, speed: Double) -> PuckState {
    PuckState(position: route.point(at: s), bearing: 0, s: s, speed: speed, snapped: true, stepIndex: route.stepIndex(at: s), estimated: false)
}

private func run(_ at: Date, scheduled: Date, live: Bool, trip: String? = nil, line: String = "11") -> NearbyDeparture {
    NearbyDeparture(tripId: trip, shortName: line, headsign: "Uptown", departureTime: ISODate.format(at),
                    scheduledDepartureTime: ISODate.format(scheduled), realTime: live)
}

private func event(_ announcement: Announcement?) -> TransitEvent? {
    if case .transit(let prompt) = announcement { prompt.event } else { nil }
}

struct WatchTransitStagesTests {
    private let segments = trip()
    private var route: NavRoute { NavRoute(segments.map(NavSegmentInput.init)) }

    @Test func walksWaitsRidesAndGetsOffFromTheWatchsFixes() {
        let route = route
        var stages = WatchTransitStages()
        stages.start(route, segments: segments)
        let before = departureMs - 120_000

        #expect(stages.track(puck(route, 100, speed: 1.4), nowMs: before) == nil)
        #expect(stages.poll == nil)
        #expect(!stages.holdsTurns)

        #expect(event(stages.track(puck(route, 295, speed: 0), nowMs: before)) == .wait)
        #expect(stages.poll == .init(index: 1, riding: false))
        #expect(stages.holdsTurns)
        #expect(stages.track(puck(route, 295, speed: 0), nowMs: before + 1000) == nil)

        _ = stages.track(puck(route, 900, speed: 10), nowMs: departureMs + 60_000)
        #expect(stages.stage?.ride?.alight == "Carson")
        #expect(stages.poll == .init(index: 1, riding: true))

        #expect(event(stages.track(puck(route, 2000, speed: 10), nowMs: departureMs + 300_000)) == .alightNext)
        #expect(event(stages.track(puck(route, 2250, speed: 2), nowMs: departureMs + 400_000)) == .alightNow)

        _ = stages.track(puck(route, 2400, speed: 1.4), nowMs: departureMs + 500_000)
        #expect(stages.stage == nil)
        #expect(stages.poll == nil)
    }

    @Test func aLiveRunMovesTheWaitByItsDelay() {
        let route = route
        var stages = WatchTransitStages()
        stages.start(route, segments: segments)
        _ = stages.track(puck(route, 295, speed: 0), nowMs: departureMs - 120_000)
        let poll = try! #require(stages.poll)
        let query = try! #require(stages.query(poll, nowMs: departureMs - 120_000))
        #expect(query.at.meters(to: segments[1].geometry[0]) < 1)
        #expect(query.from < departure)

        stages.receive([run(departure.addingTimeInterval(120), scheduled: departure, live: true, trip: "run-1"),
                        run(departure.addingTimeInterval(600), scheduled: departure.addingTimeInterval(600), live: false)], for: poll)
        #expect(stages.live == true)
        #expect(stages.stage?.boarding?.departureMs == departureMs)
        _ = stages.track(puck(route, 295, speed: 0), nowMs: departureMs - 60_000)
        #expect(stages.stage?.boarding?.departureMs == departureMs + 120_000)

        let state = WatchLocalGuidance.state(.init(route: route, puck: puck(route, 295, speed: 0), summary: nil, destination: "Work",
                                                   mode: "transit", status: .navigating, muted: false, cue: nil, metric: true,
                                                   now: Date(timeIntervalSince1970: (departureMs - 60_000) / 1000), transit: stages))
        #expect(state.transit?.stage == .waiting)
        #expect(state.transit?.departure == departure.addingTimeInterval(120))
        #expect(state.scheduled == nil)
    }

    @Test func withNoAnswerTheTimetableShowsMarkedScheduled() {
        let route = route
        var stages = WatchTransitStages()
        stages.start(route, segments: segments)
        _ = stages.track(puck(route, 295, speed: 0), nowMs: departureMs - 120_000)
        stages.receive(nil, for: try! #require(stages.poll))
        #expect(stages.live == false)
        let state = WatchLocalGuidance.state(.init(route: route, puck: puck(route, 295, speed: 0), summary: nil, destination: "Work",
                                                   mode: "transit", status: .navigating, muted: false, cue: nil, metric: true,
                                                   now: Date(timeIntervalSince1970: (departureMs - 120_000) / 1000), transit: stages))
        #expect(state.transit?.departure == departure)
        #expect(state.scheduled == true)
    }

    @Test func aRouteHandedOverWithoutItsPlanHasNoStages() {
        let bare = segments.map { F.segment($0.mode, geometry: $0.geometry, distance: $0.distance, duration: $0.duration) }
        let route = NavRoute(bare.map(NavSegmentInput.init))
        var stages = WatchTransitStages()
        stages.start(route, segments: bare)
        #expect(!stages.hasRides)
        #expect(stages.track(puck(route, 295, speed: 0), nowMs: departureMs) == nil)
    }

    @Test func theBookedRunIsItsTripElseTheOneTimetabledWithin45Seconds() {
        let runs = [DepartureBoard.Option(ms: departureMs + 60_000, realTime: true, scheduledMs: departureMs + 30_000, tripId: "a"),
                    DepartureBoard.Option(ms: departureMs + 200_000, realTime: false, scheduledMs: departureMs + 200_000, tripId: "b")]
        #expect(DepartureBoard.booked(runs, tripId: "b", plannedMs: departureMs)?.tripId == "b")
        #expect(DepartureBoard.booked(runs, tripId: "gone", plannedMs: departureMs)?.tripId == "a")
        #expect(DepartureBoard.booked(runs, tripId: nil, plannedMs: departureMs - 60_000) == nil)
    }
}
