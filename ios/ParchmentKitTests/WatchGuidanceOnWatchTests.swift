import Foundation
import Testing
@testable import ParchmentKit

private typealias F = GuidanceFixtures

/// A walk as the planner sends it: 600 m north, right, 400 m east, arrive.
private func walk() -> [TimelineSegment] {
    let line = F.polyline([(0, 600), (90, 400)])
    let step = { (type: String, at: Coordinates, modifier: String?, text: String, distance: Double) -> JSONValue in
        var object: [String: JSONValue] = ["type": .string(type), "text": .string(text), "distance": .number(distance), "duration": .number(distance / 1.4),
                                           "coordinate": .object(["lat": .number(at.lat), "lng": .number(at.lng)])]
        if let modifier { object["modifier"] = .string(modifier) }
        return .object(object)
    }
    let instructions: JSONValue = .array([
        step("start", line[0], nil, "Head north on Tryon Street", 600),
        step("turn", line[60], "right", "Turn right onto 6th Street", 400),
        step("destination", line[line.count - 1], nil, "Arrive", 0),
    ])
    return [F.segment("walking", geometry: line, distance: 1000, duration: 714, raw: ["instructions": instructions])]
}

private func navRoute(_ segments: [TimelineSegment]) -> NavRoute { NavRoute(segments.map(NavSegmentInput.init)) }

struct WatchGuideRouteTests {
    @Test func aRouteSentToTheOtherDeviceGuidesTheSameSteps() throws {
        let segments = walk()
        let sent = WatchGuideRoutes.make(segments, route: navRoute(segments), routeId: "r1", planId: "plan-1")
        let message = try WatchMessage.route(sent).encoded()
        guard case .route(let received) = WatchMessage(message) else { Issue.record("not a route"); return }
        let rebuilt = try #require(WatchGuideRoutes.segments(received))
        let original = navRoute(segments), copy = navRoute(rebuilt)
        #expect(copy.steps.map(\.instruction.kind) == original.steps.map(\.instruction.kind))
        #expect(copy.steps.map(\.instruction.text) == original.steps.map(\.instruction.text))
        #expect(abs(copy.length - original.length) < 1)
        #expect(received.planId == "plan-1")
    }

    @Test func aLongRouteIsThinnedUnderThirtyKilobytes() {
        let line = F.polyline((0..<400).map { (Double($0 % 2 == 0 ? 0 : 90), 50.0) })
        let segments = [F.segment("walking", geometry: line, distance: 20_000, duration: 14_000)]
        let sent = WatchGuideRoutes.make(segments, route: navRoute(segments), routeId: "long", planId: nil)
        #expect(WatchGuideRoutes.size(sent) <= WatchGuideRoutes.maxBytes)
        #expect(sent.geometry?.first?.points.isEmpty == false)
    }

    @Test func aRouteWithoutGeometryCanOnlyBeMirrored() {
        #expect(WatchGuideRoutes.segments(WatchGuideRoute(routeId: "r", steps: [])) == nil)
    }

    @Test func handoffAndOwnershipCarryTheSpecsFields() throws {
        let handoff = WatchHandoff(route: WatchGuideRoute(routeId: "r", steps: [.init(text: "Arrive")]), planId: nil,
                                   progress: WatchProgress(stepIndex: 2, distanceAlong: 310), muted: false, voice: .taps, startedAt: 1_765_500_000_000)
        let object = try #require(JSONSerialization.jsonObject(with: JSONEncoder().encode(handoff)) as? [String: Any])
        #expect(Set(object.keys) == ["route", "progress", "muted", "voice", "startedAt"])
        #expect(object["voice"] as? String == "taps")
        let ownership = try JSONDecoder().decode(WatchOwnership.self, from: Data(#"{"owner":"none","extra":1}"#.utf8))
        #expect(ownership == WatchOwnership(owner: .none))
    }

    @Test func instructionsFromWearDecodeWithTheirDefaults() throws {
        let json = #"{"routeId":"w","steps":[{"text":"Turn right"}],"geometry":[{"mode":"walking","points":[[-80.84,35.22],[-80.84,35.23]],"instructions":[{"type":"turn","text":"Turn right"}]}]}"#
        let route = try JSONDecoder().decode(WatchGuideRoute.self, from: Data(json.utf8))
        let segment = try #require(WatchGuideRoutes.segments(route)?.first)
        #expect(segment.geometry.first == Coordinates(lat: 35.22, lng: -80.84))
        #expect(NavSegmentInput(segment).instructions.first?.coordinate == Coordinates(lat: 35.22, lng: -80.84))
    }
}

struct WatchGuidancePolicyTests {
    @Test func voiceIsPreselectedByHeadphonesAndKeptWhenChosen() {
        #expect(WatchGuidancePolicy.voice(chosen: nil, headphones: true, battery: .normal) == .all)
        #expect(WatchGuidancePolicy.voice(chosen: nil, headphones: false, battery: .normal) == .taps)
        #expect(WatchGuidancePolicy.voice(chosen: .off, headphones: true, battery: .normal) == .off)
    }

    @Test func lowBatteryDropsToTapsAndSlowsWalkingFixes() {
        #expect(WatchGuidancePolicy.battery(percent: 25) == .normal)
        #expect(WatchGuidancePolicy.battery(percent: 19) == .saving)
        #expect(WatchGuidancePolicy.battery(percent: 9) == .critical)
        #expect(WatchGuidancePolicy.battery(percent: nil) == .normal)
        #expect(WatchGuidancePolicy.voice(chosen: .all, headphones: true, battery: .saving) == .taps)
        #expect(WatchGuidancePolicy.voice(chosen: .off, headphones: true, battery: .saving) == .off)
        #expect(WatchGuidancePolicy.minFixInterval(mode: "walking", battery: .saving) == 4)
        #expect(WatchGuidancePolicy.minFixInterval(mode: "cycling", battery: .saving) == nil)
        #expect(WatchGuidancePolicy.minFixInterval(mode: "walking", battery: .normal) == nil)
    }

    @Test func reconnectRechecksTheBatteryBeforeClaimingGuidance() {
        let threshold = WatchGuidancePolicy.battery(percent: 10)
        let critical = WatchGuidancePolicy.battery(percent: 9)
        #expect(WatchGuidancePolicy.ownerWhenLinked(battery: threshold, retrace: false) == .watch)
        #expect(WatchGuidancePolicy.ownerWhenLinked(battery: critical, retrace: false) == .phone)
        #expect(WatchGuidancePolicy.ownerWhenLinked(battery: critical, retrace: true) == GuidanceOwner.none)
        #expect(WatchGuidancePolicy.ownerWhenLinked(battery: .normal, retrace: true) == GuidanceOwner.none)
    }

    @Test func guideOnDefaultsToTheWatchOnFootAndByBike() {
        #expect(WatchGuidancePolicy.defaultOwner("walking") == .watch)
        #expect(WatchGuidancePolicy.defaultOwner("biking") == .watch)
        #expect(WatchGuidancePolicy.defaultOwner("driving") == .phone)
        #expect(WatchGuidancePolicy.defaultOwner("transit") == .phone)
        #expect(!WatchGuidancePolicy.continuesOnWatchByDefault("driving"))
    }

    @Test func theWatchTakesOverAfterThirtySecondsWhenAllowed() {
        #expect(!WatchGuidancePolicy.takesOver(phoneAwayFor: 29, enabled: true))
        #expect(WatchGuidancePolicy.takesOver(phoneAwayFor: 30, enabled: true))
        #expect(!WatchGuidancePolicy.takesOver(phoneAwayFor: 300, enabled: false))
    }

    @Test func aPhoneLeftBehindYieldsAndOneCarriedAlongKeepsGuiding() {
        let now = Date(timeIntervalSince1970: 1000)
        let still = (0..<5).map { (at: now.addingTimeInterval(Double(-$0 * 20)), position: Geodesy.offset(F.origin, meters: Double($0 * 5), headingDeg: 0)) }
        #expect(WatchGuidancePolicy.phoneYields(still.reversed(), now: now))
        let walking = (0..<5).map { (at: now.addingTimeInterval(Double(-$0 * 20)), position: Geodesy.offset(F.origin, meters: Double($0 * 30), headingDeg: 0)) }
        #expect(!WatchGuidancePolicy.phoneYields(walking.reversed(), now: now))
        let longAgo = [(at: now.addingTimeInterval(-600), position: Geodesy.offset(F.origin, meters: 500, headingDeg: 0)), (at: now, position: F.origin)]
        #expect(WatchGuidancePolicy.phoneYields(longAgo, now: now))
    }
}

struct WatchLocalGuidanceTests {
    @Test func backToRoutePointsAtTheRouteAhead() throws {
        let route = navRoute(walk())
        let east = Geodesy.offset(route.point(at: 300), meters: 80, headingDeg: 90)
        let back = try #require(BackToRoute.toward(route, from: east, s: 300))
        #expect(abs(back.bearing - 270) < 10)
        #expect(abs(back.distance - 80) < 10)
    }

    @Test func theWatchsCardReadsAsThePhonesBanner() throws {
        let route = navRoute(walk())
        let engine = GuidanceEngine(route)
        for t in 0...60 { engine.pushFix(Fix(t: Double(t), position: route.point(at: Double(t) * 1.4), accuracy: 5, speed: 1.4, heading: 0), now: Double(t)) }
        let puck = try #require(engine.sample(60))
        let summary = GuidanceDisplay.summarize(route, puck, durations: [714])
        let now = Date(timeIntervalSince1970: 60)
        let state = WatchLocalGuidance.state(.init(route: route, puck: puck, summary: summary, destination: "Work", mode: "walking", status: .navigating,
                                                   muted: false, cue: nil, metric: true, now: now))
        let banner = GuidanceActivityContent.make(status: .navigating, summary: summary, route: route, puck: puck,
                                                  arrival: now.addingTimeInterval(summary.remainingSeconds), muted: false, destination: "Work", metric: true)
        #expect(state.distance == banner.distance)
        #expect(state.road == banner.road)
        #expect(state.maneuver == ManeuverKind.right.rawValue)
        #expect(state.progress != nil)
    }

    @Test func reroutingOutranksOffRouteOnTheCard() {
        #expect(WatchLocalGuidance.status(arrived: false, rerouting: true, offRoute: true, signalLost: false) == .rerouting)
        #expect(WatchLocalGuidance.status(arrived: false, rerouting: false, offRoute: true, signalLost: false) == .offRoute)
        #expect(WatchLocalGuidance.status(arrived: true, rerouting: true, offRoute: true, signalLost: false) == .arrived)
    }
}
