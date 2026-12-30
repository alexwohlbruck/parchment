import Foundation
import Testing
@testable import ParchmentKit

private typealias F = GuidanceFixtures

private let departure = Date(timeIntervalSince1970: 1_800_000_000)

private func stop(_ name: String, _ at: Coordinates, departs: Date? = nil, arrives: Date? = nil) -> JSONValue {
    var object: [String: JSONValue] = ["id": .string(name), "name": .string(name),
                                       "location": .object(["lat": .number(at.lat), "lng": .number(at.lng)])]
    if let departs { object["departureTime"] = .string(ISODate.format(departs)) }
    if let arrives { object["arrivalTime"] = .string(ISODate.format(arrives)) }
    return .object(object)
}

private func ended(_ segment: TimelineSegment, at label: String) -> TimelineSegment {
    var segment = segment
    segment.end = .object(["label": .string(label)])
    return segment
}

/// Park and ride: 1 km by car to the station's car park, 100 m on foot, the Blue Line for 2 km, 200 m on foot.
private func parkAndRide() -> [TimelineSegment] {
    let drive = F.polyline([(0, 1000)])
    let walk = F.polyline([(90, 100)], from: drive.last!)
    let ride = F.polyline([(0, 2000)], from: walk.last!)
    let walkOff = F.polyline([(90, 200)], from: ride.last!)
    let arrival = departure.addingTimeInterval(300)
    let details: JSONValue = .object([
        "trip": .object(["id": .string("blue-1")]),
        "departureStop": stop("Parkwood", ride[0], departs: departure),
        "arrivalStop": stop("7th St", ride.last!, arrives: arrival),
        "stops": .array([stop("Parkwood", ride[0], departs: departure), stop("7th St", ride.last!, arrives: arrival)]),
        "route": .object(["color": .string("0074D9")]),
    ])
    let transit = TimelineSegment(id: "ride", legIndex: 0, mode: "transit", vehicleType: "tram", startTime: departure, endTime: arrival,
                                  duration: 300, distance: 2000, geometry: ride, lineName: "Blue", lineColor: "#0074D9", headsign: "Uptown",
                                  routeType: "0", transitDetails: details)
    return [ended(F.segment("driving", geometry: drive, distance: 1000, duration: 120), at: "Parking"),
            ended(F.segment("walking", geometry: walk, distance: 100, duration: 70), at: "Parkwood Station"),
            transit,
            ended(F.segment("walking", geometry: walkOff, distance: 200, duration: 150), at: "Work")]
}

/// A share bike from a dock to the stop, then the bus.
private func bikeShareThenBus() -> [TimelineSegment] {
    let walk = F.polyline([(0, 80)])
    let bike = F.polyline([(0, 900)], from: walk.last!)
    var cycling = F.segment("biking", geometry: bike, distance: 900, duration: 240, ownership: "shared")
    cycling.sharedMobilityDetails = .object(["stationName": .string("36th St dock"), "toStationName": .string("Tryon dock"),
                                             "availableDocks": .number(4), "vehicleType": .string("bike")])
    return [ended(F.segment("walking", geometry: walk, distance: 80, duration: 60), at: "36th St dock"), ended(cycling, at: "Tryon dock"),
            F.segment("transit", geometry: F.polyline([(0, 1500)], from: bike.last!), distance: 1500, duration: 300)]
}

private func puck(_ route: NavRoute, _ s: Double, speed: Double) -> PuckState {
    PuckState(position: route.point(at: s), bearing: 0, s: s, speed: speed, snapped: true, stepIndex: route.stepIndex(at: s), estimated: false)
}

struct WatchHandoffTests {
    private let segments = parkAndRide()
    private var route: NavRoute { NavRoute(segments.map(NavSegmentInput.init)) }

    @Test func parkingTakesTheTurnsPlaceOnTheCard() throws {
        let route = route
        let at = puck(route, 975, speed: 3)
        let handoff = try #require(Handoffs.due(route, at, segments.map(HandoffSegment.init), slowForSec: 0))
        #expect(handoff.kind == .park)
        #expect(handoff.nextEnd == "Parkwood Station")
        let state = WatchLocalGuidance.state(.init(route: route, puck: at, summary: GuidanceDisplay.summarize(route, at, durations: segments.map(\.duration)),
                                                   destination: "Work", mode: "transit", status: .navigating, muted: false, cue: nil, metric: true,
                                                   now: departure, handoff: handoff))
        #expect(WatchGuidanceDisplay.card(state) == .handoff(.park))
        #expect(state.distance.isEmpty)
        #expect(state.headline == Phrases.handoffParts(handoff).action)
        #expect(state.road == Phrases.handoffParts(handoff).then)
        #expect(state.thenRoad == nil && state.lanes == nil)
    }

    @Test func aShareBikeIsUnlockedAtItsDockAndTheRideLeftToTransitGuidance() throws {
        let segments = bikeShareThenBus()
        let route = NavRoute(segments.map(NavSegmentInput.init))
        let unlock = try #require(Handoffs.due(route, puck(route, 70, speed: 1.4), segments.map(HandoffSegment.init), slowForSec: 0))
        #expect(unlock.kind == .unlockBike)
        #expect(unlock.station == "36th St dock")
        #expect(Handoffs.due(route, puck(route, 960, speed: 5), segments.map(HandoffSegment.init), slowForSec: 0) == nil)
    }

    @Test func aHandoffTapsTheWristOncePerSegment() throws {
        let handoff = try #require(Handoffs.describe(segments.map(HandoffSegment.init), from: 0))
        let cue = try #require(WatchCues.cue(.handoff(handoff)))
        #expect(cue.kind == .now)
        #expect(cue.id == "handoff:0")
        #expect(WatchHaptic(cue) == .navigationGenericManeuver)
    }

    @Test func theCardsTwoLinesAreWhatsSpoken() throws {
        let handoff = try #require(Handoffs.describe(segments.map(HandoffSegment.init), from: 0))
        let parts = Phrases.handoffParts(handoff)
        #expect(Phrases.handoffText(handoff) == "\(parts.action), \(parts.then)")
    }
}

struct WatchMixedModeHandOverTests {
    @Test func aHandedOverTripKeepsItsRideAndItsBike() throws {
        let segments = parkAndRide() + bikeShareThenBus().dropFirst().prefix(1)
        let route = NavRoute(segments.map(NavSegmentInput.init))
        let sent = WatchGuideRoutes.make(segments, route: route, routeId: "r", planId: "p")
        let decoded = try JSONDecoder().decode(WatchGuideRoute.self, from: JSONEncoder().encode(sent))
        let back = try #require(WatchGuideRoutes.segments(decoded))
        #expect(back.map(\.mode) == segments.map(\.mode))
        let ride = back[2]
        #expect(ride.startTime == departure)
        #expect(ride.lineName == "Blue" && ride.headsign == "Uptown" && ride.routeType == "0")
        #expect(ride.transitDetails?["trip"]?["id"]?.stringValue == "blue-1")
        #expect(ride.transitDetails?["route"] == nil)
        #expect(back[1].end?["label"]?.stringValue == "Parkwood Station")
        #expect(back[4].ownership == "shared" && back[4].sharedMobilityDetails?["stationName"]?.stringValue == "36th St dock")

        var stages = WatchTransitStages()
        stages.start(NavRoute(back.map(NavSegmentInput.init)), segments: back)
        #expect(stages.hasRides)
    }

    @Test func aRouteFromAnOlderPhoneStillDecodes() throws {
        let json = #"{"routeId":"r","steps":[],"geometry":[{"mode":"walking","points":[[-80.8,35.2],[-80.81,35.21]]}]}"#
        let route = try JSONDecoder().decode(WatchGuideRoute.self, from: Data(json.utf8))
        let segment = try #require(WatchGuideRoutes.segments(route)?.first)
        #expect(segment.ownership == "personal" && segment.transitDetails == nil)
    }
}

struct WatchTripSnapshotTests {
    @Test func aTripCutShortResumesWithinHalfAnHour() throws {
        let snapshot = WatchTripSnapshot(segments: parkAndRide(), destination: "Work", planId: "p", startedAt: departure, muted: true,
                                         distanceAlong: 1234, writtenAt: departure)
        let decoded = try JSONDecoder().decode(WatchTripSnapshot.self, from: JSONEncoder().encode(snapshot))
        #expect(decoded.segments.map(\.mode) == ["driving", "walking", "transit", "walking"])
        #expect(decoded.segments[2].transitDetails == snapshot.segments[2].transitDetails)
        #expect(decoded.distanceAlong == 1234 && decoded.muted)
        #expect(decoded.isResumable(now: departure.addingTimeInterval(29 * 60)))
        #expect(!decoded.isResumable(now: departure.addingTimeInterval(31 * 60)))
    }
}

struct WatchTripTypeTests {
    private func route(_ segments: [TimelineSegment]) -> WatchRoute {
        let trip = TripOption(id: "t", mode: "transit", vehicleType: "transit", totalDuration: 0, totalDistance: 0, segments: segments,
                              startTime: departure, endTime: departure, isRecommended: true, rank: 0)
        return WatchRoute(plan: LeavePlan(leave: departure, arrive: departure, mode: "transit"), steps: [], trip: trip)
    }

    @Test func aMixedTripSaysWhatKindItIs() {
        #expect(route(parkAndRide()).typeLabel(mode: "transit") == t("directions.tripTypes.parkAndRide"))
        #expect(route(bikeShareThenBus()).typeLabel(mode: "transit") == t("directions.tripTypes.transitBikeShare"))
    }

    @Test func aPlainTripInItsOwnModeSaysNothingMore() {
        let walk = F.segment("walking", geometry: F.polyline([(0, 300)]), distance: 300, duration: 200)
        let bus = F.segment("transit", geometry: F.polyline([(0, 2000)]), distance: 2000, duration: 400)
        #expect(route([walk, bus, walk]).typeLabel(mode: "transit") == nil)
        #expect(route([walk]).typeLabel(mode: "walking") == nil)
    }
}
