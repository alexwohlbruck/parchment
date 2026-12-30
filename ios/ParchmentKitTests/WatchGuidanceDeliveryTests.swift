import Foundation
import Testing
@testable import ParchmentKit

private typealias F = GuidanceFixtures

/// 1 km north, then right, with the planner's lanes for the turn: a left lane straight on, a right lane turning.
private func laneRoute() -> NavRoute {
    let line = F.polyline([(0, 1000), (90, 400)])
    let step = { (type: String, at: Coordinates, modifier: String?, distance: Double) -> JSONValue in
        var object: [String: JSONValue] = ["type": .string(type), "text": .string(type), "distance": .number(distance), "duration": .number(distance / 10),
                                           "coordinate": .object(["lat": .number(at.lat), "lng": .number(at.lng)])]
        if let modifier { object["modifier"] = .string(modifier) }
        return .object(object)
    }
    let lanes: JSONValue = .array([.object([
        "instruction": .number(1),
        "lanes": .array([
            .object(["arrows": .array([.string("through")]), "valid": .bool(false), "recommended": .bool(false)]),
            .object(["arrows": .array([.string("right")]), "valid": .bool(true), "recommended": .bool(true)]),
        ]),
    ])])
    let raw: [String: JSONValue] = [
        "instructions": .array([step("depart", line[0], nil, 1000), step("turn", line[100], "right", 400), step("arrive", line[line.count - 1], nil, 0)]),
        "lanePlan": lanes,
    ]
    return NavRoute([NavSegmentInput(F.segment("driving", geometry: line, distance: 1400, duration: 140, raw: raw))])
}

/// The card `metres` along the route at walking pace.
private func card(_ route: NavRoute, at metres: Double, status: GuidanceActivityAttributes.Status = .navigating) throws -> WatchGuidanceState {
    let engine = GuidanceEngine(route)
    let seconds = Int(metres / 2)
    for t in 0...seconds { engine.pushFix(Fix(t: Double(t), position: route.point(at: Double(t) * 2), accuracy: 5, speed: 2, heading: 0), now: Double(t)) }
    let puck = try #require(engine.sample(Double(seconds)))
    let summary = GuidanceDisplay.summarize(route, puck, durations: [140])
    return WatchLocalGuidance.state(.init(route: route, puck: puck, summary: summary, destination: "Work", mode: "driving", status: status,
                                          muted: false, cue: nil, metric: true, now: Date(timeIntervalSince1970: Double(seconds))))
}

struct WatchLanesTests {
    @Test func keepRightPrefersTheExitAcrossTheWholeApproach() throws {
        let arrows: [LaneArrow] = [.left, .through, .through, .right]
        let plan = LanePlan(lanes: arrows.map { Lane(arrows: [$0], valid: $0 != .left, recommended: false) })
        let exit = try #require(Lanes.actionable(plan, .keepRight))
        #expect(exit.lanes.map(\.valid) == [false, false, false, true])
        #expect(Lanes.actionable(plan, .left) == nil)
        let hasLitStroke = LaneGlyph.laneStrokes(plan.lanes[1], .right).contains(where: \.lit)
        #expect(!hasLitStroke)
    }

    @Test func lanesShowOnceTheTurnIsCloseEnough() throws {
        let route = laneRoute()
        #expect(try card(route, at: 200).lanes == nil)
        let lanes = try #require(try card(route, at: 600).lanes)
        #expect(lanes.lanes.map(\.valid) == [false, true])
    }

    @Test func lanesHideWhileRerouting() throws {
        #expect(try card(laneRoute(), at: 600, status: .rerouting).lanes == nil)
    }

    @Test func fasterTravelShowsLanesFurtherOut() {
        #expect(!Lanes.showsAhead(distance: 600, speed: 10))
        #expect(Lanes.showsAhead(distance: 600, speed: 25))
    }

    @Test func lanesCrossThePhoneLinkWithTheState() throws {
        var state = WatchGuidanceState(active: true, mode: "driving", destination: "Work", status: "navigating", distance: "300 m", maneuver: "right",
                                       arrival: .now, remaining: "5 min", muted: false, sentAt: .now)
        state.lanes = LanePlan(lanes: [Lane(arrows: [.left, .through], valid: false, recommended: false), Lane(arrows: [.right], valid: true, recommended: true)])
        let decoded = try JSONDecoder().decode(WatchGuidanceState.self, from: JSONEncoder().encode(state))
        #expect(decoded.lanes == state.lanes)
    }
}

struct WatchCueDeliveryTests {
    @Test func aFrontmostWatchTapsItselfRaisedOrLowered() {
        #expect(WatchCueDelivery.route(.prepare, app: .active) == .haptic)
        #expect(WatchCueDelivery.route(.now, app: .inactive) == .haptic)
    }

    @Test func inTheBackgroundOnlyTurnsGetOffAndArrivalNotify() {
        #expect(WatchCueDelivery.route(.now, app: .background) == .notification)
        #expect(WatchCueDelivery.route(.getOff, app: .background) == .notification)
        #expect(WatchCueDelivery.route(.arrive, app: .background) == .notification)
        #expect(WatchCueDelivery.route(.prepare, app: .background) == WatchCueDelivery.none)
    }

    @Test func aRerouteNeverTaps() {
        #expect(WatchCueDelivery.route(.reroute, app: .active) == WatchCueDelivery.none)
    }
}

struct WatchGuidanceGlanceTests {
    private let start = Date(timeIntervalSince1970: 1_000)

    private func state(distance: String = "300 m", maneuver: String = "right", road: String? = "6th Street") -> WatchGuidanceState {
        WatchGuidanceState(active: true, mode: "walking", destination: "Work", status: "navigating", road: road, distance: distance, maneuver: maneuver,
                           arrival: start.addingTimeInterval(600), remaining: "10 min", muted: false,
                           cue: .init(kind: .now, turn: .right, id: "1"), sentAt: start)
    }

    @Test func theCardKeepsNoCueAndNothingOnceEnded() {
        #expect(WatchGuidanceGlance.card(state())?.cue == nil)
        #expect(WatchGuidanceGlance.card(.ended(at: start)) == nil)
    }

    @Test func aNewTurnRedrawsAtOnceAndADistanceWaits() {
        let old = state()
        #expect(WatchGuidanceGlance.needsReload(from: old, to: state(maneuver: "left", road: "Trade Street"), lastReload: start, now: start))
        #expect(!WatchGuidanceGlance.needsReload(from: old, to: state(distance: "250 m"), lastReload: start, now: start.addingTimeInterval(5)))
        #expect(WatchGuidanceGlance.needsReload(from: old, to: state(distance: "250 m"), lastReload: start, now: start.addingTimeInterval(10)))
        #expect(!WatchGuidanceGlance.needsReload(from: old, to: old, lastReload: start, now: start.addingTimeInterval(60)))
    }

    @Test func startingAndEndingRedraw() {
        #expect(WatchGuidanceGlance.needsReload(from: nil, to: state(), lastReload: start, now: start))
        #expect(WatchGuidanceGlance.needsReload(from: state(), to: nil, lastReload: start, now: start))
        #expect(!WatchGuidanceGlance.needsReload(from: nil, to: nil, lastReload: start, now: start))
    }

    @Test func theSmartStackRaisesItUntilJustAfterArrival() throws {
        let window = try #require(WatchGuidanceGlance.relevantWindow(state(), now: start))
        #expect(window.start == start)
        #expect(window.end == start.addingTimeInterval(600 + WatchGuidanceGlance.relevantAfterArrival))
        #expect(WatchGuidanceGlance.relevantWindow(nil, now: start) == nil)
    }
}
