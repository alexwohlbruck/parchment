import Foundation
import Testing
@testable import ParchmentKit

/// The web's spring, nav-route, walk-steps, ramp-steps, station-steps, route-matcher and reroute tests.
private typealias F = GuidanceFixtures

private func close(_ a: Double, _ b: Double, _ tolerance: Double) -> Bool { abs(a - b) <= tolerance }

struct GuidanceSpringTests {
    @Test func settlesWithoutOvershootIndependentOfFrameRate() {
        var at60 = DampedSpring(0), at30 = DampedSpring(0)
        var peak = 0.0
        for _ in 0..<60 { peak = max(peak, at60.step(to: 1, smoothTime: 0.3, dt: 1.0 / 60)) }
        for _ in 0..<30 { at30.step(to: 1, smoothTime: 0.3, dt: 1.0 / 30) }
        #expect(peak <= 1)
        #expect(at60.value > 0.95)
        #expect(close(at60.value, at30.value, 0.005))
    }

    @Test func angleDeltaTakesTheShortWay() {
        #expect(Bearing.delta(350, 10) == 20)
        #expect(Bearing.delta(10, 350) == -20)
    }

    @Test func angleSpringCrossesNorth() {
        var spring = DampedSpring(350)
        var seen: [Double] = []
        for _ in 0..<60 { seen.append(spring.stepAngle(to: 10, smoothTime: 0.2, dt: 1.0 / 60)) }
        #expect(seen.allSatisfy { $0 >= 340 || $0 <= 10.001 })
        #expect(close(Bearing.delta(spring.value, 10), 0, 0.5))
    }
}

struct DriveLineTests {
    @Test func eastTwelfthTurnSurvivesTheDavidsonLaneJoin() throws {
        // Two lane vertices have a 1 cm change of measure and go back 31 cm.
        let trace: [(Double, Coordinates)] = [
            (0.0000, Coordinates(lat: 35.22884950, lng: -80.82913066)),
            (22.6000, Coordinates(lat: 35.22896382, lng: -80.82934910)),
            (28.6842, Coordinates(lat: 35.22900471, lng: -80.82939260)),
            (34.3858, Coordinates(lat: 35.22902153, lng: -80.82942950)),
            (41.5127, Coordinates(lat: 35.22901008, lng: -80.82947980)),
            (50.0000, Coordinates(lat: 35.22896054, lng: -80.82955103)),
            (52.5000, Coordinates(lat: 35.22894547, lng: -80.82957148)),
            (55.0000, Coordinates(lat: 35.22892962, lng: -80.82959110)),
            (57.5000, Coordinates(lat: 35.22891323, lng: -80.82961017)),
            (59.9902, Coordinates(lat: 35.22889850, lng: -80.82962624)),
            (60.0000, Coordinates(lat: 35.22889841, lng: -80.82962287)),
            (62.5000, Coordinates(lat: 35.22889629, lng: -80.82965047)),
            (64.1698, Coordinates(lat: 35.22889506, lng: -80.82966947)),
            (65.0000, Coordinates(lat: 35.22889219, lng: -80.82967857)),
            (67.5000, Coordinates(lat: 35.22888443, lng: -80.82970448)),
            (69.4577, Coordinates(lat: 35.22887903, lng: -80.82972501)),
            (79.6947, Coordinates(lat: 35.22883500, lng: -80.82982400)),
            (130.7140, Coordinates(lat: 35.22853500, lng: -80.83024900)),
        ]
        let line = MeasuredLine(points: trace.map { $0.1 }, cumulative: trace.map { $0.0 }, length: 130.714)
        var segment = NavSegment(index: 0, mode: "driving", startDistance: 0, endDistance: line.length)
        let smooth = DriveLine.smooth(line, [segment])
        func jump(_ path: MeasuredLine) -> Double {
            var worst = 0.0
            for i in 1..<(path.points.count - 1) where (47.0...73.0).contains(path.cumulative[i]) {
                let incoming = Geodesy.bearingDeg(path.points[i - 1], path.points[i])
                let outgoing = Geodesy.bearingDeg(path.points[i], path.points[i + 1])
                worst = max(worst, abs(Bearing.delta(incoming, outgoing)))
            }
            return worst
        }
        #expect(jump(line) > 170)
        #expect(jump(smooth) < 4)
        #expect(smooth.point(at: 33.35) == line.point(at: 33.35))
        #expect(smooth.points.last == line.points.last)
        #expect(zip(smooth.cumulative, smooth.cumulative.dropFirst()).allSatisfy { $0.0 < $0.1 })
        for (s, p) in trace { #expect(Geodesy.distanceMeters(p, smooth.point(at: s)) < 2.5) }
        segment.mode = "walking"
        #expect(DriveLine.smooth(line, [segment]) == line)
    }

    @Test func laneShiftKeepsTheActualTurnAndVoicePrompt() throws {
        let path = F.polyline([(0, 60), (90, 3.5), (0, 50), (270, 60)])
        let cues = [
            F.instruction("start", path[0], distance: 60, duration: 6, streetName: "Main"),
            F.instruction("turn", path[6], modifier: "right", distance: 3.5, duration: 1, streetName: "Main"),
            F.instruction("turn", path[7], modifier: "left", distance: 50, duration: 5, streetName: "Main"),
            F.instruction("turn", path[12], modifier: "left", distance: 60, duration: 6, streetName: "Main"),
            F.instruction("destination", path[18])
        ]
        var input = NavSegmentInput(mode: "driving", geometry: path, instructions: cues)
        let route = NavRoute([input])
        #expect(route.steps.map(\.index) == [0, 1, 2])
        #expect(route.steps.first?.instruction.distance == 113.5)
        #expect(route.steps.first?.instruction.duration == 12)
        #expect(route.steps[1].instruction == cues[3])
        #expect(route.points == path)
        #expect(RouteLine.drawnLine(route).point(at: route.cumulative[12]) == path[12])
        let announcer = Announcer(route, destination: path.last)
        var spoken: [NavInstruction] = []
        for i in 0...110 {
            let s = Double(i)
            let puck = PuckState(position: route.point(at: s), bearing: 0, s: s, speed: 10, snapped: true,
                                 stepIndex: route.stepIndex(at: s), estimated: false)
            for case .maneuver(let prompt) in announcer.update(puck) { spoken.append(prompt.step.instruction) }
        }
        #expect(spoken.contains(cues[3]))
        #expect(!spoken.contains(cues[1]) && !spoken.contains(cues[2]))
        input.instructions[1].destination = "I 277"
        #expect(NavRoute([input]).steps[1].instruction.destination == "I 277")
        input.instructions = cues
        input.lanePlans[1] = LanePlan(lanes: [Lane(arrows: [.right], valid: true, recommended: true)])
        #expect(NavRoute([input]).steps[1].lanePlan != nil)
    }

    @Test func readsLaneMeasuresAndRejectsMalformedPairs() throws {
        let path = F.polyline([(0, 100)])
        let lane = path.map { Geodesy.offset($0, meters: 2, headingDeg: 90) }
        let pairs = lane.map { JSONValue.array([.number($0.lng), .number($0.lat)]) }
        let measures = lane.indices.map { JSONValue.number(Double($0) * 10) }
        let raw: JSONValue = .object(["coordinates": .array(pairs), "measures": .array(measures)])
        let segment = F.segment("driving", geometry: path, raw: ["laneGeometry": raw])
        let route = NavRoute([NavSegmentInput(segment)])
        let laneLine = try #require(route.laneLine)
        #expect(laneLine.points == lane)
        #expect(route.points == path)
        #expect(RouteLine.drawnOffsetMeters(route) == 0)
        #expect(DriveLine.decode(.object(["coordinates": .array(pairs), "measures": .array([])])) == nil)
    }
}

struct GuidanceNavRouteTests {
    let route = NavRoute([F.cityDrive()])

    @Test func measuresTheWholeLeg() {
        #expect(close(route.length, 1500, 5))
    }

    @Test func placesEachInstructionAlongTheRoute() {
        #expect(route.steps.map { Int($0.startDistance.rounded()) } == [0, 600, 1000, 1500])
    }

    @Test func rebasesEdgesAndSegments() {
        let end = F.cityDrive().geometry.last!
        let second = NavRoute([
            F.cityDrive(),
            NavSegmentInput(mode: "walking", geometry: F.polyline([(180, 100)], from: end),
                            edgeSegments: [NavEdge(startDistance: 0, endDistance: 100, speedLimit: 5)]),
        ])
        #expect(second.segment(at: 1550)?.mode == "walking")
        #expect(second.edge(at: 1550)?.speedLimit == 5)
        #expect(second.edge(at: 200)?.speedLimit == 50)
    }

    @Test func keepsOnlyTheLastSegmentsArrival() {
        let walk = F.polyline([(180, 100)], from: F.cityDrive().geometry.last!)
        let twoPart = NavRoute([
            F.cityDrive(),
            NavSegmentInput(mode: "walking", geometry: walk, instructions: [F.instruction("destination", walk.last!)]),
        ])
        #expect(twoPart.steps.filter { $0.instruction.kind == .arrive }.map(\.segmentIndex) == [1])
    }

    @Test func pointAtLandsOnThePolyline() {
        #expect(close(Geodesy.distanceMeters(route.point(at: 300), route.points[0]), 300, 5))
    }

    @Test func bearingsFollowTheLegs() {
        #expect(close(route.bearing(at: 300), 0, 0.5))
        #expect(close(route.bearing(at: 800), 90, 0.5))
    }

    @Test func smoothedBearingTurnsGraduallyThroughACorner() {
        let atCorner = route.smoothedBearing(at: 600, window: 20)
        #expect(atCorner > 30 && atCorner < 60)
    }

    @Test func stepIndexReportsTheLastManeuverPassed() {
        #expect(route.stepIndex(at: 10) == 0)
        #expect(route.stepIndex(at: 700) == 1)
        #expect(route.stepIndex(at: 1200) == 2)
    }

    @Test func aheadRunsFromTheTravellerToTheEnd() {
        let straight = NavRoute([NavSegmentInput(mode: "driving", geometry: F.polyline([(0, 1000), (90, 1000)]))])
        let ahead = straight.ahead(from: 500)
        #expect(Geodesy.distanceMeters(ahead[0], straight.point(at: 500)) < 0.5)
        #expect(ahead.last == straight.points.last)
    }

    @Test func aheadThinsLongRoutes() {
        let dense = NavRoute([NavSegmentInput(mode: "driving", geometry: F.polyline(Array(repeating: (0, 5), count: 2000)))])
        let ahead = dense.ahead(from: 0, maxPoints: 500)
        #expect(ahead.count <= 500)
        #expect(ahead.last == dense.points.last)
    }

    @Test func drivesOnTheRightUnlessTold() {
        #expect(NavRoute([F.cityDrive()]).drivingSide == .right)
        var left = F.cityDrive()
        left.drivingSide = .left
        #expect(NavRoute([left]).drivingSide == .left)
    }

    @Test func readsThePlannersSegment() {
        let line = F.polyline([(0, 100)])
        let point = { (p: Coordinates) in JSONValue.object(["lat": .number(p.lat), "lng": .number(p.lng)]) }
        let segment = F.segment("walking", geometry: line, duration: 80, raw: [
            "instructions": .array([
                .object(["type": .string("depart"), "text": .string(""), "coordinate": point(line[0]), "distance": .number(100), "streetName": .string("Elm")]),
                .object(["type": .string("destination"), "text": .string(""), "coordinate": point(line[10])]),
            ]),
            "edgeSegments": .array([.object(["startDistance": .number(0), "endDistance": .number(100), "roadClass": .string("footway")])]),
        ])
        let input = NavSegmentInput(segment)
        #expect(input.instructions.map(\.type) == ["depart", "destination"])
        #expect(input.instructions[0].streetName == "Elm")
        #expect(input.edgeSegments.first?.roadClass == "footway")
        #expect(input.duration == 80)
    }

    @Test func givesABareRideAStepToBoard() {
        let ride = F.segment("transit", geometry: F.polyline([(0, 500)]), raw: [:])
        var withStop = ride
        withStop.transitDetails = .object(["departureStop": .object(["name": .string("Franklin Av")])])
        #expect(NavSegmentInput(withStop).instructions.map(\.type) == ["board"])
        #expect(NavSegmentInput(withStop).instructions.first?.streetName == "Franklin Av")
        #expect(NavSegmentInput(F.segment("walking", geometry: F.polyline([(0, 500)]))).instructions.isEmpty)
    }
}

struct GuidanceWalkStepsTests {
    private struct Step {
        var at: Double
        var type = "turn"
        var modifier: String?
        var streetName: String?
    }

    private func walk(_ legs: [(Double, Double)], _ steps: [Step], _ edges: [NavEdge] = [], mode: String = "walking") -> NavRoute {
        let line = F.polyline(legs)
        let near = { (s: Double) in line.indices.contains(Int((s / 10).rounded())) ? line[Int((s / 10).rounded())] : line.last! }
        let length = legs.reduce(0) { $0 + $1.1 }
        return NavRoute([NavSegmentInput(
            mode: mode,
            geometry: line,
            instructions: steps.map {
                NavInstruction(type: $0.type, text: "GraphHopper", coordinate: near($0.at), distance: 10, duration: 7, streetName: $0.streetName, modifier: $0.modifier)
            } + [F.instruction("destination", line.last!)],
            edgeSegments: [NavEdge(startDistance: 0, endDistance: length, roadClass: "footway")] + edges
        )])
    }

    private func crosswalk(_ start: Double, _ end: Double, _ crossing: String, _ name: String? = nil) -> NavEdge {
        NavEdge(startDistance: start, endDistance: end, roadClass: "footway", crossing: crossing, crossingName: name)
    }

    private func summary(_ route: NavRoute) -> [String] {
        route.steps.map { "\($0.instruction.kind.rawValue) \($0.instruction.streetName ?? "-")" }
    }

    @Test func aCrosswalkThatJogsAcrossASideStreetSaysNothing() {
        let route = walk(
            [(0, 300), (330, 20), (0, 300)],
            [Step(at: 0, type: "start", streetName: "Hawthorne Lane"), Step(at: 300, modifier: "slight-right"),
             Step(at: 302, modifier: "left", streetName: "Hawthorne Lane")],
            [crosswalk(300, 320, "marked", "East 7th Street")]
        )
        #expect(summary(route) == ["straight Hawthorne Lane", "arrive -"])
    }

    @Test func crossingToTheOtherSideOfTheStreetWalkedAlongSaysSo() {
        let route = walk(
            [(0, 300), (270, 15), (0, 300)],
            [Step(at: 0, type: "start", streetName: "Sterling Place"), Step(at: 300, modifier: "left"),
             Step(at: 315, modifier: "right", streetName: "Sterling Place")],
            [crosswalk(300, 315, "traffic_signals", "Sterling Place")]
        )
        #expect(summary(route) == ["straight Sterling Place", "straight Sterling Place", "arrive -"])
        #expect(route.steps[1].crossing == StepCrossing(road: "Sterling Place", signals: true, first: true, light: true))
    }

    @Test func turningOntoAStreetSaysNothingOfCrossingTheOneItLeaves() {
        let route = walk(
            [(90, 300), (0, 15), (0, 300)],
            [Step(at: 0, type: "start", streetName: "East 39th Street"), Step(at: 300, modifier: "slight-left"),
             Step(at: 301, modifier: "left", streetName: "Madison Avenue"), Step(at: 314, modifier: "left"),
             Step(at: 315, modifier: "right", streetName: "Madison Avenue")],
            [crosswalk(301, 314, "traffic_signals", "East 39th Street")]
        )
        #expect(summary(route) == ["straight East 39th Street", "left Madison Avenue", "arrive -"])
        #expect(route.steps[1].crossing == nil)
        #expect(route.steps[1].instruction.text == "")
    }

    @Test func aTurnOntoAPathStillSaysWhichStreetItThenCrosses() {
        let route = walk(
            [(90, 300), (0, 15), (0, 300)],
            [Step(at: 0, type: "start", streetName: "East 39th Street"), Step(at: 301, modifier: "left")],
            [crosswalk(302, 314, "marked", "Park Avenue")]
        )
        #expect(route.steps[1].crossing == StepCrossing(road: "Park Avenue", signals: false, first: false))
    }

    @Test func aDiagonalCornerNamesBothStreetsInOrder() {
        let route = walk(
            [(0, 300), (0, 15), (270, 15), (0, 300)],
            [Step(at: 0, type: "start", streetName: "Rogers Avenue"), Step(at: 315, modifier: "left"),
             Step(at: 330, modifier: "right", streetName: "Rogers Avenue")],
            [crosswalk(300, 315, "traffic_signals", "Sterling Place"), crosswalk(315, 330, "traffic_signals", "Rogers Avenue")]
        )
        #expect(route.steps[1].crossing == StepCrossing(road: "Sterling Place", signals: true, first: true, then: "Rogers Avenue"))
    }

    private func across(_ edges: [NavEdge] = [], tags: (inout NavEdge) -> Void = { _ in }) -> NavRoute {
        var crossing = crosswalk(300, 315, "traffic_signals", "Madison Avenue")
        tags(&crossing)
        return walk(
            [(0, 300), (270, 15), (0, 300)],
            [Step(at: 0, type: "start", streetName: "Madison Avenue"), Step(at: 300, modifier: "left", streetName: "East 40th Street"),
             Step(at: 315, modifier: "right", streetName: "Madison Avenue")],
            [crossing] + edges
        )
    }

    @Test func crossingTheStreetWalkedAlongNamesTheCorner() {
        #expect(across().steps[1].crossing == StepCrossing(road: "Madison Avenue", signals: true, first: true, at: "East 40th Street"))
    }

    @Test func crossingTheStreetWalkedAlongNamesTheLightWhenEarlierCornersHadNone() {
        let crossing = across([crosswalk(150, 165, "marked", "East 39th Street")]).steps[1].crossing
        #expect(crossing?.at == "East 40th Street")
        #expect(crossing?.light == true)
    }

    @Test func crossingTheStreetWalkedAlongCarriesHowItIsCrossed() {
        let tagged = across { $0.crossingIsland = true; $0.buttonOperated = true; $0.crossingDiagonal = true }.steps[1].crossing
        #expect(tagged?.island == true && tagged?.button == true && tagged?.diagonal == true)
        let unmarked = across { $0.crossing = "unmarked" }.steps[1].crossing
        #expect(unmarked?.unmarked == true && unmarked?.signals == false)
    }

    @Test func doublingBackToCrossAtTheCornerIsOneManeuver() {
        let route = walk(
            [(270, 100), (0, 15), (90, 100)],
            [Step(at: 0, type: "start", streetName: "Sterling Place"), Step(at: 100, modifier: "right", streetName: "Rogers Avenue"),
             Step(at: 115, modifier: "right", streetName: "Sterling Place")],
            [crosswalk(100, 115, "traffic_signals", "Sterling Place")]
        )
        #expect(summary(route) == ["straight Sterling Place", "uturn Sterling Place", "arrive -"])
        #expect(route.steps[1].crossing == StepCrossing(signals: true, first: true, light: true, at: "Rogers Avenue"))
    }

    @Test func aNewNameStraightOnIsNoManeuver() {
        let route = walk([(0, 300), (0, 300)], [Step(at: 0, type: "start", streetName: "Rogers Avenue"),
                                                Step(at: 300, modifier: "straight", streetName: "Bedford Avenue")])
        #expect(summary(route) == ["straight Rogers Avenue", "arrive -"])
    }

    @Test func theSideOfACornerItIsCrossedOnNamesTheStreet() {
        let route = walk(
            [(0, 300), (0, 15), (270, 300)],
            [Step(at: 0, type: "start", streetName: "Madison Avenue"), Step(at: 300, modifier: "straight"),
             Step(at: 315, modifier: "left", streetName: "East 40th Street")],
            [crosswalk(300, 315, "traffic_signals")]
        )
        #expect(route.steps[1].crossing?.road == "East 40th Street")
        #expect(route.steps[1].crossing?.first == true)
        #expect(route.steps[1].instruction.kind == .left)
    }

    @Test func aSidewalkPassingADrivewayIsNotACrossing() {
        let route = walk(
            [(90, 300), (0, 300)],
            [Step(at: 0, type: "start", streetName: "Trade Street"), Step(at: 300, modifier: "left", streetName: "Tryon Street")],
            [crosswalk(300, 330, "unmarked")]
        )
        #expect(route.steps[1].crossing == nil)
        #expect(route.steps[1].instruction.text == "GraphHopper")
    }

    @Test func aForkBetweenUnnamedPathsIsStillAChoice() {
        let route = walk([(0, 300), (20, 300)], [Step(at: 0, type: "start"), Step(at: 300, type: "continue", modifier: "slight-right")])
        #expect(route.steps.map(\.instruction.kind) == [.straight, .keepRight, .arrive])
    }

    @Test func onlyWalkingIsReshaped() {
        let steps = [Step(at: 0, type: "start", streetName: "A"), Step(at: 300, modifier: "slight-right"), Step(at: 302, modifier: "left", streetName: "A")]
        #expect(walk([(0, 300), (330, 20), (0, 300)], steps, mode: "driving").steps.count == 4)
    }

    @Test func walkingStraightIntoAPassageKeepsTheStep() {
        let line = F.polyline([(0, 600)])
        let route = NavRoute([NavSegmentInput(
            mode: "walking",
            geometry: line,
            instructions: [
                F.instruction("start", line[0], distance: 300, duration: 200),
                F.instruction("continue", line[30], modifier: "straight", distance: 300, duration: 200),
                F.instruction("destination", line[60]),
            ],
            edgeSegments: [
                NavEdge(startDistance: 0, endDistance: 300, roadClass: "footway"),
                NavEdge(startDistance: 300, endDistance: 360, roadClass: "footway", passage: .arcade),
                NavEdge(startDistance: 360, endDistance: 600, roadClass: "footway"),
            ]
        )])
        #expect(summary(route) == ["straight -", "straight -", "arrive -"])
    }
}

struct GuidanceRampStepsTests {
    /// 100 m east on Jay Street, left onto a ramp that switches back twice, then 300 m north.
    private func ramp(_ edges: [NavEdge], mode: String = "walking", path: String? = nil) -> NavRoute {
        let line = F.polyline([(90, 100), (0, 60), (160, 60), (0, 360)])
        let near = { (s: Double) in line[Int((s / 10).rounded())] }
        let steps: [(at: Double, type: String, modifier: String?, street: String)] = [
            (0, "start", nil, "Jay Street"), (100, "turn", "left", ""), (160, "turn", "sharp-right", ""),
            (220, "turn", "sharp-left", ""), (280, "continue", "straight", "Manhattan Bridge Path"),
        ]
        return NavRoute([NavSegmentInput(
            mode: mode,
            geometry: line,
            instructions: steps.map { NavInstruction(type: $0.type, coordinate: near($0.at), distance: 60, duration: 40, streetName: $0.street, modifier: $0.modifier) }
                + [F.instruction("destination", line.last!)],
            edgeSegments: [
                NavEdge(startDistance: 0, endDistance: 100, roadClass: "footway", streetName: "Jay Street"),
                NavEdge(startDistance: 100, endDistance: 580, roadClass: path ?? (mode == "walking" ? "footway" : "cycleway")),
            ] + edges
        )])
    }

    @Test func switchbacksUpToABridgeAreOneInstruction() {
        let route = ramp([NavEdge(startDistance: 290, endDistance: 580, roadClass: "footway", roadEnvironment: "bridge")])
        #expect(route.steps.map(\.instruction.kind) == [.straight, .left, .sharpRight, .arrive])
        #expect(route.steps[2].ramp == RampShape(direction: .up, bridge: true))
    }

    @Test func downOffABridgeAndByTheGradeWithoutOne() {
        let off = ramp([NavEdge(startDistance: 60, endDistance: 100, roadClass: "footway", roadEnvironment: "bridge")], mode: "cycling")
        #expect(off.steps[2].ramp == RampShape(direction: .down, bridge: false))
        let graded = ramp([NavEdge(startDistance: 160, endDistance: 280, roadClass: "footway", averageSlope: 5)])
        #expect(graded.steps[2].ramp == RampShape(direction: .up, bridge: false))
        #expect(ramp([]).steps[2].ramp == RampShape(direction: nil, bridge: false))
    }

    @Test func aLoneHairpinStaysATurn() {
        let line = F.polyline([(0, 100), (160, 100)])
        let route = NavRoute([NavSegmentInput(
            mode: "walking",
            geometry: line,
            instructions: [
                F.instruction("start", line[0], distance: 100, duration: 70),
                F.instruction("turn", line[10], modifier: "sharp-right", distance: 100, duration: 70),
                F.instruction("destination", line.last!),
            ],
            edgeSegments: [NavEdge(startDistance: 0, endDistance: 200, roadClass: "footway")]
        )])
        #expect(route.steps.allSatisfy { $0.ramp == nil })
        #expect(route.steps.count == 3)
    }

    @Test func switchbacksOnAStreetAreTurns() {
        #expect(!ramp([], mode: "cycling", path: "residential").steps.contains { $0.ramp != nil })
    }
}

struct GuidanceStationStepsTests {
    /// 300 m walk north to a station, a 1 km ride north, then 300 m walk east.
    private func trip(_ before: [NavEdge], _ after: [NavEdge]) -> NavRoute {
        let walkIn = F.polyline([(0, 300)])
        let ride = F.polyline([(0, 1000)], from: walkIn.last!)
        let walkOut = F.polyline([(90, 300)], from: ride.last!)
        let walking = { (geometry: [Coordinates], edges: [NavEdge], last: Bool) in
            NavSegmentInput(
                mode: "walking", geometry: geometry,
                instructions: [F.instruction("start", geometry[0], distance: 300, duration: 220)] + (last ? [F.instruction("destination", geometry.last!)] : []),
                edgeSegments: [NavEdge(startDistance: 0, endDistance: 300, roadClass: "footway")] + edges
            )
        }
        return NavRoute([
            walking(walkIn, before, false),
            NavSegmentInput(mode: "transit", geometry: ride, instructions: [F.instruction("board", ride[0], streetName: "Franklin Av")]),
            walking(walkOut, after, true),
        ])
    }

    @Test func noEntranceNoExtraStep() {
        #expect(trip([], []).steps.count == 4)
    }

    @Test func outdoorStairsStraightOnAreNotAStep() {
        #expect(trip([NavEdge(startDistance: 100, endDistance: 110, roadClass: "steps")], []).steps.count == 4)
    }

    @Test func anEscalatorDownToThePlatformAndAnElevatorUpToTheStreet() {
        let route = trip(
            [
                NavEdge(startDistance: 200, endDistance: 230, roadClass: "footway", entrance: StationEntrance(ref: "B")),
                NavEdge(startDistance: 230, endDistance: 250, roadClass: "footway", level: "-1"),
                NavEdge(startDistance: 250, endDistance: 270, roadClass: "steps", conveying: true),
                NavEdge(startDistance: 270, endDistance: 300, roadClass: "footway", level: "-2"),
            ],
            [
                NavEdge(startDistance: 0, endDistance: 50, roadClass: "footway", level: "-2"),
                NavEdge(startDistance: 50, endDistance: 55, roadClass: "footway", elevator: true),
                NavEdge(startDistance: 55, endDistance: 80, roadClass: "footway", level: "0"),
                NavEdge(startDistance: 80, endDistance: 300, roadClass: "footway", entrance: StationEntrance(ref: "A")),
            ]
        )
        #expect(route.steps.map(\.instruction.type) == ["start", "enterStation", "escalator", "board", "start", "elevator", "exitStation", "destination"])
        #expect(route.steps[1].station == StationVisit(ref: "B", exit: false))
        #expect(route.steps[6].station == StationVisit(ref: "A", exit: true))
        let line = WalkLine(line: route.line, edges: route.edges, segments: route.segments)
        let down = VerticalClimb.at(line, from: route.steps[2].startDistance - 1, to: route.steps[2].startDistance)
        #expect(down?.floor == FloorChange(direction: .down, level: "-2", to: .platform))
        let up = VerticalClimb.at(line, from: route.steps[5].startDistance - 1, to: route.steps[5].startDistance)
        #expect(up?.floor == FloorChange(direction: .up, level: "0", to: .street))
    }

    @Test func anEscalatorBetweenNumberedLevelsAwayFromAnyStation() {
        let line = F.polyline([(0, 200)])
        let route = NavRoute([NavSegmentInput(
            mode: "walking", geometry: line,
            instructions: [F.instruction("start", line[0], distance: 200, duration: 140), F.instruction("destination", line.last!)],
            edgeSegments: [
                NavEdge(startDistance: 0, endDistance: 100, roadClass: "footway", level: "1"),
                NavEdge(startDistance: 100, endDistance: 115, roadClass: "steps", conveying: true),
                NavEdge(startDistance: 115, endDistance: 200, roadClass: "footway", level: "2"),
            ]
        )])
        #expect(route.steps.map(\.instruction.type) == ["start", "escalator", "destination"])
        let run = VerticalClimb.at(WalkLine(line: route.line, edges: route.edges, segments: route.segments), from: 99, to: 100)
        #expect(run?.floor == FloorChange(direction: .up, level: "2"))
    }
}

struct GuidanceRouteMatcherTests {
    @Test func projectsAFixBesideTheRoadOntoIt() {
        let route = NavRoute([NavSegmentInput(mode: "driving", geometry: F.polyline([(0, 500)]))])
        let match = RouteMatcher.match(route, Geodesy.offset(route.point(at: 250), meters: 8, headingDeg: 90))
        #expect(close(match?.s ?? 0, 250, 0.5))
        #expect(close(match?.offset ?? 0, 8, 0.5))
    }

    @Test func aWindowKeepsALoopFromMatchingItsOtherPass() {
        let route = NavRoute([NavSegmentInput(mode: "walking", geometry: F.polyline([(0, 300), (90, 20), (180, 300)]))])
        let fix = Geodesy.offset(route.point(at: 150), meters: 12, headingDeg: 90)
        #expect((RouteMatcher.match(route, fix)?.s ?? 0) > 320)
        #expect(close(RouteMatcher.match(route, fix, window: (100, 250))?.s ?? 0, 150, 5))
    }

    @Test func courseBreaksTiesBetweenOppositePasses() {
        let route = NavRoute([NavSegmentInput(mode: "walking", geometry: F.polyline([(0, 300), (90, 20), (180, 300)]))])
        let fix = Geodesy.offset(route.point(at: 150), meters: 10, headingDeg: 90)
        #expect((RouteMatcher.match(route, fix, course: 0, sigma: 10)?.s ?? .infinity) < 300)
    }
}

struct GuidanceRerouteTests {
    private let at = Coordinates(lat: 40.7, lng: -73.99)

    @Test func leadsTheTravellerByAFewSecondsOfTravel() {
        #expect(close(Geodesy.distanceMeters(at, Reroute.origin(at, heading: 90, speed: 10)), 80, 0.5))
    }

    @Test func staysPutWhenStoppedOrHeadingIsUnknown() {
        #expect(Reroute.origin(at, heading: nil, speed: 10) == at)
        #expect(Reroute.origin(at, heading: 90, speed: 0.2) == at)
    }

    @Test func plansFromAheadOfThePuck() {
        let origin = Reroute.puckOrigin(PuckState(position: at, bearing: 90, s: 0, speed: 10, snapped: true, stepIndex: 0, estimated: false))
        #expect(origin.position == Reroute.origin(at, heading: 90, speed: 10))
        #expect(origin.heading == 90 && origin.speed == 10)
    }

    @Test func replacesTheCurrentSegmentAndKeepsThoseAfter() {
        let leg = [F.segment("walking"), F.segment("driving"), F.segment("walking")]
        let fresh: [String: JSONValue] = ["geometry": .array([.object(["lat": .number(1), "lng": .number(1)])])]
        let result = Reroute.splice(leg, replaced: 1, fresh: fresh)
        #expect(result.map(\.mode) == ["driving", "walking"])
        #expect(result[0].geometry == [Coordinates(lat: 1, lng: 1)])
        #expect(result[0].raw["geometry"] == fresh["geometry"])
    }

    @Test func dropsTheLanesDrawnFromTheReplacedGeometry() {
        let laned = [F.segment("driving", raw: ["laneGeometry": .object([:]), "lanePlan": .array([])])]
        let result = Reroute.splice(laned, replaced: 0, fresh: ["geometry": .array([])])
        #expect(result[0].raw["laneGeometry"] == nil)
        #expect(result[0].raw["lanePlan"] == nil)
    }
}
