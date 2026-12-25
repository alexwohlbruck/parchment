import Foundation
import Testing
@testable import Parchment
@testable import ParchmentKit

// The web's rich-instruction, rich-announcement, blocks and dismount tests.

private let en = GuidanceTranslator.en
private let es = GuidanceTranslator.es
private typealias F = GuidanceFixtures

private func voice(_ instruction: RichInstruction, _ translate: Translator = en, lanes: Bool = true, distance: DistanceWords? = nil) -> String {
    InstructionText.voiceText(instruction, lanes: lanes, distance: distance, translate: translate)
}

private func cue(_ instruction: RichInstruction) -> String? { InstructionText.bannerCue(instruction, translate: en) }
private func title(_ instruction: RichInstruction) -> String { InstructionText.bannerTitle(instruction, translate: en) }

private func hazard(_ kind: String, _ s: Double, end: Double? = nil) -> RouteHazard {
    RouteHazard(kind: kind, severity: "low", startDistance: s, endDistance: end, coordinate: F.origin)
}

/// 600 m north on Tryon, right onto Trade, 400 m east, left onto College, 500 m north.
private func city(hazards: [(String, Double)] = [], edges: [NavEdge] = [], mode: String = "driving",
                  right: (inout NavInstruction) -> Void = { _ in }, left: (inout NavInstruction) -> Void = { _ in }) -> NavRoute {
    let geometry = F.polyline([(0, 600), (90, 400), (0, 500)])
    var turnRight = F.instruction("turn", geometry[60], modifier: "right", distance: 400, duration: 40, streetName: "Trade Street")
    var turnLeft = F.instruction("turn", geometry[100], modifier: "left", distance: 500, duration: 50, streetName: "College Street")
    right(&turnRight)
    left(&turnLeft)
    return NavRoute([NavSegmentInput(
        mode: mode,
        geometry: geometry,
        instructions: [
            F.instruction("start", geometry[0], distance: 600, duration: 60, streetName: "Tryon Street"),
            turnRight, turnLeft,
            F.instruction("destination", geometry[150]),
        ],
        edgeSegments: edges,
        hazards: hazards.map { hazard($0.0, $0.1) }
    )])
}

private func unnamed(_ i: inout NavInstruction) { i.streetName = nil }
private func slightRight(_ i: inout NavInstruction) {
    i.type = "continue"
    i.modifier = "slight-right"
}

private func turnRight(_ route: NavRoute, from: Double = 300, speed: Double = 12, lanes: LanePlan? = nil) -> RichInstruction {
    RichInstructions.instruction(route, route.steps[1], InstructionContext(from: from, speed: speed, lanes: lanes))
}

private func plan(_ lanes: ([LaneArrow], Bool)...) -> LanePlan {
    LanePlan(lanes: lanes.map { Lane(arrows: $0.0, valid: $0.1, recommended: false) })
}

struct RichAnchorTests {
    @Test func lightAtTheTurn() {
        #expect(voice(turnRight(city(hazards: [("traffic_signals", 596)]))) == "At the light, turn right onto Trade Street")
    }

    @Test func countsLightsFromTheTraveller() {
        let route = city(hazards: [("traffic_signals", 420), ("traffic_signals", 596)])
        #expect(voice(turnRight(route)) == "At the second light, turn right onto Trade Street")
        #expect(voice(turnRight(route, from: 450)) == "At the light, turn right onto Trade Street")
    }

    @Test func lightsBeforeTheTurn() {
        #expect(voice(turnRight(city(hazards: [("traffic_signals", 530)]))) == "After the light, turn right onto Trade Street")
        let route = city(hazards: [("traffic_signals", 350), ("traffic_signals", 450), ("traffic_signals", 530)])
        #expect(voice(turnRight(route)) == "After the third light, turn right onto Trade Street")
        #expect(voice(turnRight(route), es) == "Después del tercer semáforo, gira a la derecha hacia Trade Street")
        #expect(voice(turnRight(route, from: 470)) == "After the light, turn right onto Trade Street")
        let many = city(hazards: [150.0, 250, 350, 450, 530].map { ("traffic_signals", $0) })
        #expect(turnRight(many, from: 100).anchor?.kind != .trafficSignals)
    }

    @Test func neverNamesOneOfTwoLightsCloseTogether() {
        #expect(turnRight(city(hazards: [("traffic_signals", 565), ("traffic_signals", 596)])).anchor == nil)
        let uncountable = city(hazards: [("traffic_signals", 400), ("traffic_signals", 430), ("traffic_signals", 596)])
        #expect(turnRight(uncountable).anchor?.kind != .trafficSignals)
    }

    @Test func signsBridgesAndOverpasses() {
        #expect(voice(turnRight(city(hazards: [("stop", 598)]))) == "At the stop sign, turn right onto Trade Street")
        #expect(voice(turnRight(city(hazards: [("give_way", 540)]))) == "After the yield sign, turn right onto Trade Street")
        #expect(turnRight(city(hazards: [("stop", 598)], mode: "walking"), speed: 1.4).anchor == nil)
        #expect(voice(turnRight(city(edges: [NavEdge(startDistance: 400, endDistance: 540, roadEnvironment: "bridge")])))
            == "After the bridge, turn right onto Trade Street")
        let overpass = city(edges: [NavEdge(startDistance: 520, endDistance: 530, overpass: "road")])
        #expect(voice(turnRight(overpass)) == "Go under the overpass, then turn right onto Trade Street")
        #expect(voice(turnRight(overpass), es) == "Pasa por debajo del paso elevado y luego gira a la derecha hacia Trade Street")
        #expect(cue(turnRight(overpass)) == "After the overpass")
        let two = city(edges: [NavEdge(startDistance: 420, endDistance: 430, overpass: "rail"), NavEdge(startDistance: 520, endDistance: 530, overpass: "road")])
        #expect(turnRight(two).anchor == nil)
    }

    @Test func pastThisIntersection() {
        #expect(voice(turnRight(city(hazards: [("traffic_signals", 470)]), from: 420)) == "Go past this intersection, then turn right onto Trade Street")
    }

    @Test func prefersTheLightTheTurnIsAt() {
        let route = city(hazards: [("traffic_signals", 596)], edges: [NavEdge(startDistance: 400, endDistance: 540, roadEnvironment: "bridge")])
        let anchor = turnRight(route).anchor
        #expect(anchor?.kind == .trafficSignals && anchor?.relation == .at)
    }
}

struct RichRoadTests {
    @Test func roadShape() {
        #expect(voice(turnRight(city(right: slightRight))) == "At the fork, bear right onto Trade Street")
        #expect(voice(turnRight(city(), lanes: plan(([.left], false), ([.right], true))), lanes: false)
            == "At the end of the road, turn right onto Trade Street")
        let stay = city { $0.type = "continue"; $0.modifier = "straight"; $0.streetName = "Tryon Street" }
        #expect(voice(turnRight(stay)) == "Continue straight to stay on Tryon Street")
    }

    @Test func lanes() {
        let second = plan(([.through], false), ([.through], false), ([.right], true), ([.right, .through], false))
        #expect(voice(turnRight(city(), lanes: second)) == "Use the second lane from the right to turn right onto Trade Street")
        #expect(voice(turnRight(city(), lanes: plan(([.through, .right], true), ([.right], true), ([.through], false))))
            == "Use either of the two left lanes to turn right onto Trade Street")
        #expect(voice(turnRight(city(), lanes: plan(([.left], false), ([.through, .right], true), ([.right, .through], false))))
            == "Use the middle lane to turn right onto Trade Street")
        let route = city(hazards: [("traffic_signals", 420), ("traffic_signals", 596)])
        #expect(voice(turnRight(route, lanes: second), es)
            == "En el segundo semáforo, usa el segundo carril por la derecha para girar a la derecha hacia Trade Street")
    }

    @Test func signsAndExits() {
        let numbered = turnRight(city { slightRight(&$0); $0.exitRef = "12"; $0.destination = "Brooklyn"; $0.streetName = nil })
        #expect(voice(numbered) == "Take exit 12 toward Brooklyn")
        #expect(cue(numbered) == "Exit 12 · Brooklyn")
        let motorway = city(edges: [NavEdge(startDistance: 0, endDistance: 600, roadClass: "motorway"),
                                    NavEdge(startDistance: 600, endDistance: 1000, roadClass: "motorway_link")]) { slightRight(&$0); $0.streetName = nil }
        #expect(voice(turnRight(motorway)) == "Take the exit on the right")
        #expect(voice(turnRight(city { slightRight(&$0); $0.destination = "Downtown" })) == "Keep right, following signs for Downtown")
    }

    @Test func chainedManeuvers() {
        let route = city()
        let first = RichInstructions.instruction(route, route.steps[1], InstructionContext(from: 580, speed: 12))
        let next = RichInstructions.instruction(route, route.steps[2], InstructionContext(from: 600, speed: 12))
        #expect(voice(RichInstructions.chained(first, next, gap: 30, speed: 12)) == "Turn right onto Trade Street, then immediately turn left onto College Street")
        #expect(voice(RichInstructions.chained(first, next, gap: 300, speed: 12)) == "Turn right onto Trade Street, then turn left onto College Street")
        let keep = city(left: { $0.type = "continue"; $0.modifier = "slight-left"; $0.streetName = "Trade Street" })
        let turn = RichInstructions.instruction(keep, keep.steps[1], InstructionContext(from: 580, speed: 12))
        let stay = RichInstructions.instruction(keep, keep.steps[2], InstructionContext(from: 600, speed: 12))
        #expect(voice(RichInstructions.chained(turn, stay, gap: 30, speed: 12)) == "After turning right, keep left to stay on Trade Street")
    }

    private func roundabout(_ legs: [(bearing: Double, meters: Double)], exit: Int) -> NavRoute {
        let points = F.polyline(legs)
        var entry = F.instruction("roundabout", points[30], distance: 40, duration: 8, streetName: "Main Street")
        entry.exitNumber = exit
        return NavRoute([NavSegmentInput(mode: "driving", geometry: points, instructions: [
            F.instruction("start", points[0], distance: 300, duration: 30), entry, F.instruction("destination", points[points.count - 1]),
        ])])
    }

    @Test func roundabouts() {
        let third = roundabout([(0, 300), (45, 20), (90, 20), (90, 300)], exit: 3)
        let instruction = RichInstructions.instruction(third, third.steps[1], InstructionContext(from: 100, speed: 10))
        #expect(voice(instruction) == "Enter the roundabout and take the third exit onto Main Street")
        #expect(voice(instruction, es) == "Entra en la rotonda y toma la tercera salida hacia Main Street")
        #expect(cue(instruction) == "Exit 3")
        let through = roundabout([(0, 300), (40, 20), (-40, 20), (0, 300)], exit: 2)
        #expect(voice(RichInstructions.instruction(through, through.steps[1], InstructionContext(from: 100, speed: 10))) == "Continue straight through the roundabout")
    }

    @Test func arrival() {
        let route = city()
        func arrive(_ side: RoadSide?, home: Bool = false) -> RichInstruction {
            RichInstructions.instruction(route, route.steps[3], InstructionContext(from: 1400, speed: 10, destinationSide: side, home: home))
        }
        #expect(voice(arrive(.left)) == "You have arrived. Your destination is on the left")
        #expect(voice(arrive(.right, home: true)) == "Welcome home. Your destination is on the right")
        #expect(voice(arrive(nil, home: true), es) == "Bienvenido a casa")
    }
}

struct RichOnFootTests {
    private func walk(edges: [NavEdge] = [], right: (inout NavInstruction) -> Void = { _ in }, left: (inout NavInstruction) -> Void = { _ in }) -> NavRoute {
        city(edges: edges, mode: "walking", right: right, left: left)
    }

    private func step(_ route: NavRoute) -> RichInstruction {
        RichInstructions.instruction(route, route.steps[1], InstructionContext(from: 560, speed: 1.4))
    }

    /// 1200 m north along a path, with a step straight on at 600 m.
    private func ahead(_ edges: [NavEdge], streetName: String? = nil) -> NavRoute {
        let line = F.polyline([(0, 1200)])
        return NavRoute([NavSegmentInput(mode: "walking", geometry: line, instructions: [
            F.instruction("start", line[0], distance: 600, duration: 430),
            F.instruction("continue", line[60], modifier: "straight", distance: 600, duration: 430, streetName: streetName),
            F.instruction("destination", line[120]),
        ], edgeSegments: edges)])
    }

    @Test func stairsBridgesAndCrossings() {
        #expect(voice(step(walk(edges: [NavEdge(startDistance: 600, endDistance: 640, roadClass: "steps")], right: unnamed))) == "Take the stairs on your right")
        #expect(voice(step(walk(edges: [NavEdge(startDistance: 600, endDistance: 700, roadClass: "footway", roadEnvironment: "bridge")], right: unnamed)))
            == "Use the pedestrian bridge")
        let signalled = ahead([NavEdge(startDistance: 0, endDistance: 600, roadClass: "path"),
                               NavEdge(startDistance: 600, endDistance: 615, roadClass: "footway", crossing: "traffic_signals")])
        #expect(voice(step(signalled)) == "Cross at the crosswalk")
        #expect(voice(step(signalled), es) == "Cruza por el paso de peatones")
        func crossing(_ value: String) -> NavRoute {
            ahead([NavEdge(startDistance: 600, endDistance: 615, roadClass: "footway", crossing: value, crossingName: "7th Avenue")])
        }
        #expect(voice(step(crossing("traffic_signals"))) == "Cross 7th Avenue at the crosswalk")
        #expect(voice(step(crossing("marked")), es) == "Cruza 7th Avenue por el paso de peatones")
        #expect(voice(step(crossing("unmarked"))) == "Cross 7th Avenue carefully, there's no crosswalk")
        #expect(voice(step(ahead([NavEdge(startDistance: 0, endDistance: 600, roadClass: "path"),
                                  NavEdge(startDistance: 600, endDistance: 1200, roadClass: "steps")]))) == "Take the stairs")
    }

    @Test func crossingsAlongATurn() {
        let onto = walk(edges: [NavEdge(startDistance: 612, endDistance: 625, roadClass: "footway", crossing: "marked")])
        #expect(voice(step(onto)) == "Turn right onto Trade Street")
        #expect(cue(step(onto)) == nil)
        let path = walk(edges: [NavEdge(startDistance: 612, endDistance: 625, roadClass: "footway", crossing: "traffic_signals", crossingName: "Church Street")],
                        right: unnamed)
        #expect(voice(step(path)) == "Turn right, then cross Church Street")
        #expect(title(step(path)) == "Turn right")
        #expect(cue(step(path)) == "Cross Church Street")
        let ride = city(edges: [NavEdge(startDistance: 600, endDistance: 1000, roadClass: "tertiary", crossing: "traffic_signals")], mode: "cycling")
        #expect(voice(step(ride)) == "Turn right onto Trade Street")
    }

    @Test func turningAtALightWithoutCrossingFirstIsBeforeIt() {
        let route = walk(edges: [NavEdge(startDistance: 612, endDistance: 625, roadClass: "footway", crossing: "traffic_signals")])
        #expect(voice(step(route)) == "Turn right before the light onto Trade Street")
        #expect(voice(step(route), es) == "Gira a la derecha antes del semáforo hacia Trade Street")
        #expect(cue(step(route)) == "Before the light")
        #expect(voice(step(city(hazards: [("traffic_signals", 598)], mode: "walking"))) == "Turn right before the light onto Trade Street")
    }

    /// North on Tryon, across Trade at the corner, then right onto Trade.
    private func acrossFirst(hazards: [(String, Double)] = [], crossing: String = "traffic_signals", island: Bool? = nil) -> NavRoute {
        let line = F.polyline([(0, 600), (0, 15), (90, 400)])
        return NavRoute([NavSegmentInput(mode: "walking", geometry: line, instructions: [
            F.instruction("start", line[0], distance: 600, duration: 430, streetName: "Tryon Street"),
            F.instruction("continue", line[60], modifier: "straight", distance: 15, duration: 10),
            F.instruction("turn", line[62], modifier: "right", distance: 400, duration: 290, streetName: "Trade Street"),
            F.instruction("destination", line[line.count - 1]),
        ], edgeSegments: [NavEdge(startDistance: 600, endDistance: 615, roadClass: "footway", crossing: crossing, crossingName: "Trade Street",
                                  crossingIsland: island)],
        hazards: hazards.map { hazard($0.0, $0.1) })])
    }

    @Test func crossingTheStreetTurnedOntoFirst() {
        let route = acrossFirst(crossing: "marked")
        #expect(voice(step(route)) == "Cross Trade Street, then turn right onto it")
        #expect(voice(step(route), es) == "Cruza Trade Street y luego gira a la derecha por esa calle")
    }

    @Test func crossingAtTheLightFirstThenTurningIsAfterIt() {
        let route = acrossFirst(hazards: [("traffic_signals", 605)])
        #expect(voice(step(route)) == "Turn right after the light onto Trade Street")
        #expect(voice(step(route), es) == "Gira a la derecha después del semáforo hacia Trade Street")
        #expect(title(step(route)) == "Trade Street")
        #expect(cue(step(route)) == "After the light")
    }

    @Test func aSignalledCrossingWithItsOwnInstructionsKeepsThem() {
        let route = acrossFirst(island: true)
        #expect(voice(step(route)) == "Cross Trade Street to the median, then wait for the next light, then turn right onto it")
        #expect(step(route).anchor == nil)
    }

    @Test func parksAndPlazas() {
        let park = NavEdge(startDistance: 600, endDistance: 1000, roadClass: "path", inPark: true)
        var named = park
        named.parkName = "Freedom Park"
        #expect(voice(step(ahead([named]))) == "Enter Freedom Park and follow the path")
        #expect(voice(step(walk(edges: [park], right: unnamed))) == "Turn right into the park")
        #expect(voice(step(walk(edges: [park], right: unnamed)), es) == "Gira a la derecha para entrar en el parque")

        let plaza = NavEdge(startDistance: 600, endDistance: 1000, roadClass: "pedestrian", plaza: true)
        let foley = walk(edges: [plaza]) { $0.streetName = "Foley Square" }
        #expect(voice(step(foley)) == "Turn right across Foley Square toward College Street")
        #expect(voice(step(foley), es) == "Gira a la derecha y cruza Foley Square en dirección a College Street")
        #expect(title(step(foley)) == "Foley Square")
        #expect(title(step(walk(edges: [plaza], right: unnamed))) == "Turn right across the plaza toward College Street")
        #expect(voice(step(walk(edges: [plaza]) { slightRight(&$0); $0.streetName = nil })) == "Cross the plaza toward College Street")

        #expect(step(walk(edges: [NavEdge(startDistance: 500, endDistance: 1000, roadClass: "pedestrian", plaza: true)], right: unnamed)).plaza == nil)
        #expect(step(walk(edges: [NavEdge(startDistance: 500, endDistance: 1000, roadClass: "path", inPark: true)], right: unnamed)).park == nil)
    }

    @Test func sidewalksTakeTheirStreetsName() {
        let sidewalk = NavEdge(startDistance: 600, endDistance: 1000, roadClass: "footway", streetName: "Trade Street", streetNameSource: "geometry")
        #expect(voice(step(walk(edges: [sidewalk], right: unnamed))) == "Turn right onto Trade Street")
    }

    @Test func departures() {
        let geometry = F.polyline([(0, 600), (90, 400), (0, 500)])
        let beside = NavRoute([NavSegmentInput(mode: "walking", geometry: geometry, instructions: [
            F.instruction("start", geometry[0], distance: 600, duration: 430), F.instruction("destination", geometry[60]),
        ], edgeSegments: [NavEdge(startDistance: 0, endDistance: 600, roadClass: "footway", streetName: "Tryon Street", streetNameSource: "geometry")])])
        #expect(voice(RichInstructions.departure(beside, beside.steps[0])) == "Head north along Tryon Street")

        let plaza = ahead([NavEdge(startDistance: 0, endDistance: 600, roadClass: "pedestrian", plaza: true)])
        #expect(voice(RichInstructions.departure(plaza, plaza.steps[0])) == "Head north across the plaza")
        #expect(voice(RichInstructions.departure(plaza, plaza.steps[0]), es) == "Ve hacia el norte cruzando la plaza")

        let along = walk()
        #expect(voice(RichInstructions.departure(along, along.steps[0])) == "Head along Tryon Street toward Trade Street")
        #expect(voice(RichInstructions.departure(along, along.steps[0]), es) == "Ve por Tryon Street en dirección a Trade Street")
        let crossed = walk(edges: [NavEdge(startDistance: 300, endDistance: 315, roadClass: "footway", crossing: "marked", crossingName: "5th Street")])
        #expect(voice(RichInstructions.departure(crossed, crossed.steps[0])) == "Head along Tryon Street toward 5th Street")
    }

    @Test func unnamedPathsAndForks() {
        let path = NavEdge(startDistance: 600, endDistance: 1000, roadClass: "path")
        #expect(voice(step(walk(edges: [path], right: unnamed))) == "Turn right onto the path toward College Street")
        var short = path
        short.endDistance = 900
        let park = walk(edges: [short, NavEdge(startDistance: 900, endDistance: 1500, roadClass: "path", inPark: true, parkName: "Marshall Park")],
                        right: unnamed, left: unnamed)
        #expect(voice(step(park)) == "Turn right onto the path toward Marshall Park")

        let fork = walk(edges: [NavEdge(startDistance: 0, endDistance: 1500, roadClass: "path", inPark: true, parkName: "Freedom Park"),
                                NavEdge(startDistance: 800, endDistance: 812, roadClass: "footway", crossing: "marked", crossingName: "East Boulevard")]) {
            slightRight(&$0); $0.streetName = nil
        }
        #expect(voice(step(fork)) == "At the fork, keep right toward East Boulevard")
        let crosswalk = walk(edges: [NavEdge(startDistance: 600, endDistance: 612, roadClass: "footway", crossing: "marked", crossingName: "Kings Drive")]) {
            slightRight(&$0); $0.streetName = nil
        }
        #expect(voice(step(crosswalk)) == "Cross Kings Drive at the crosswalk")
        let tagged = walk(edges: [NavEdge(startDistance: 600, endDistance: 1000, roadClass: "footway", crossing: "unmarked")],
                          right: { slightRight(&$0); $0.streetName = nil }, left: unnamed)
        #expect(voice(step(tagged)) == "At the fork, bear right onto the path")
    }

    @Test func stairsSayWhichWay() {
        func stairs(_ slope: Double, _ length: Double = 40) -> RichInstruction {
            step(walk(edges: [NavEdge(startDistance: 600, endDistance: 600 + length, roadClass: "steps", averageSlope: slope)], right: unnamed))
        }
        #expect(voice(stairs(10)) == "Take the stairs up on your right")
        #expect(voice(stairs(-25, 10)) == "Take the stairs down on your right")
        #expect(voice(stairs(10), es) == "Sube por las escaleras a tu derecha")
        #expect(voice(stairs(10, 5)) == "Take the stairs on your right")
        let levels = walk(edges: [
            NavEdge(startDistance: 560, endDistance: 600, roadClass: "footway", level: "1"),
            NavEdge(startDistance: 600, endDistance: 615, roadClass: "steps", averageSlope: 10),
            NavEdge(startDistance: 615, endDistance: 700, roadClass: "footway", level: "0"),
        ], right: unnamed)
        #expect(voice(step(levels)) == "Take the stairs down to level 0")
    }

    @Test func passages() {
        func through(_ edge: NavEdge) -> RichInstruction {
            step(walk(edges: [NavEdge(startDistance: 500, endDistance: 600, roadClass: "footway"), edge], right: unnamed))
        }
        func into(_ passage: Passage) -> RichInstruction { through(NavEdge(startDistance: 600, endDistance: 700, roadClass: "footway", passage: passage)) }
        #expect(voice(into(.building)) == "Turn right into the passage")
        #expect(voice(into(.arcade)) == "Turn right into the arcade")
        #expect(voice(into(.indoor)) == "Turn right and go inside")
        #expect(voice(into(.indoor), es) == "Gira a la derecha y entra en el edificio")
        #expect(voice(through(NavEdge(startDistance: 600, endDistance: 700, roadClass: "footway", roadEnvironment: "tunnel"))) == "Turn right into the underpass")
        let inside = walk(edges: [NavEdge(startDistance: 500, endDistance: 700, roadClass: "footway", passage: .arcade)], right: unnamed)
        #expect(step(inside).action.kind == .turn)
        let setOff = walk(edges: [NavEdge(startDistance: 0, endDistance: 100, roadClass: "footway", passage: .indoor)])
        #expect(RichInstructions.instruction(setOff, setOff.steps[0], InstructionContext(from: 0, speed: 1.4)).action.kind != .passage)
    }
}

struct RichCrossingWordsTests {
    private func cross(_ way: StepCrossing) -> RichInstruction { RichInstruction(action: .crosswalk(way), maneuver: .straight) }

    @Test func theLightOnlyWhereItSaysWhichCrossing() {
        #expect(voice(cross(StepCrossing(road: "Franklin Avenue", signals: true, first: false))) == "Cross Franklin Avenue at the crosswalk")
        #expect(voice(cross(StepCrossing(road: "Franklin Avenue", signals: true, first: false, light: true))) == "Cross Franklin Avenue at the light")
        #expect(voice(cross(StepCrossing(road: "Madison Avenue", signals: true, first: false, light: true, at: "East 40th Street")))
            == "Cross Madison Avenue at the light at East 40th Street")
        #expect(voice(cross(StepCrossing(road: "Madison Avenue", signals: true, first: false, at: "East 40th Street")), es)
            == "Cruza Madison Avenue a la altura de East 40th Street")
        #expect(voice(cross(StepCrossing(road: "Bedford Avenue", signals: true, first: false, then: "Sterling Place"))) == "Cross Bedford Avenue, then Sterling Place")
    }

    @Test func howToMakeTheCrossing() {
        #expect(voice(cross(StepCrossing(road: "Flatbush Avenue", signals: true, first: false, island: true)))
            == "Cross Flatbush Avenue to the median, then wait for the next light")
        #expect(voice(cross(StepCrossing(road: "Ocean Avenue", signals: false, first: false, island: true))) == "Cross Ocean Avenue using the island halfway")
        #expect(voice(cross(StepCrossing(road: "Atlantic Avenue", signals: true, first: false, button: true))) == "Press the button to cross Atlantic Avenue")
        #expect(voice(cross(StepCrossing(signals: true, first: false, diagonal: true))) == "Cross diagonally when all traffic stops")
        #expect(voice(cross(StepCrossing(signals: false, first: false, unmarked: true)), es) == "Cruza con cuidado, no hay paso de peatones")
        let turn = RichInstruction(action: .turn(.left), maneuver: .left, target: .named("Clement Avenue"),
                                   crossing: StepCrossing(road: "Bay Street", signals: false, first: true, unmarked: true))
        #expect(voice(turn) == "Carefully cross Bay Street, then turn left onto Clement Avenue")
    }

    @Test func doublingBackToTheLightNamesTheCorner() {
        let back = RichInstruction(action: .turn(.uturn), maneuver: .uturn, target: .named("Sterling Place"),
                                   crossing: StepCrossing(signals: true, first: true, light: true, at: "Rogers Avenue"))
        #expect(voice(back) == "Cross at the light at Rogers Avenue, then head back along Sterling Place")
    }
}

struct RichBikeTests {
    private func ride(_ edges: [NavEdge]) -> NavRoute { city(edges: edges, mode: "cycling") }
    private func turnLeft(_ route: NavRoute) -> RichInstruction {
        RichInstructions.instruction(route, route.steps[2], InstructionContext(from: 960, speed: 5))
    }
    private let track = NavEdge(startDistance: 600, endDistance: 1000, roadClass: "secondary", cycleway: "track", cyclewaySide: "right")

    @Test func bikeLaneOnTheFarSide() {
        let route = ride([NavEdge(startDistance: 600, endDistance: 1000, roadClass: "residential", cycleway: "lane", cyclewaySide: "left")])
        #expect(voice(turnRight(route)) == "Turn right onto Trade Street and use the bike lane on the left")
        #expect(cue(turnRight(route)) == "Bike lane on the left")
        #expect(voice(turnRight(route), es) == "Gira a la derecha hacia Trade Street y usa el carril bici de la izquierda")
        #expect(turnRight(ride([NavEdge(startDistance: 600, endDistance: 1000, cyclewaySide: "right")])).bikeLane == nil)
        #expect(turnRight(ride([NavEdge(startDistance: 0, endDistance: 1000, cyclewaySide: "left")])).bikeLane == nil)
    }

    @Test func twoStageTurns() {
        #expect(voice(turnLeft(ride([track]))) == "Go straight across, then turn left onto College Street")
        #expect(cue(turnLeft(ride([track]))) == "Two-stage turn")
        #expect(voice(turnLeft(ride([track])), es) == "Cruza recto y luego gira a la izquierda hacia College Street")
        var painted = track, side = track, unknown = track
        painted.cycleway = "lane"
        side.roadClass = "residential"
        unknown.cyclewaySide = nil
        for edge in [painted, side, unknown] { #expect(turnLeft(ride([edge])).action.kind == .turn) }
    }
}

// MARK: - Walking the bike

struct RichDismountTests {
    /// The city route ridden: right onto Trade Street at 600 m, left onto College Street at 1000 m.
    private func ride(_ edges: [NavEdge], hazards: [RouteHazard] = []) -> NavRoute {
        var drive = F.cityDrive()
        drive.mode = "cycling"
        drive.instructions[1].streetName = "Trade Street"
        drive.edgeSegments = [NavEdge(startDistance: 0, endDistance: 598, roadClass: "residential")] + edges
        drive.hazards = hazards
        return NavRoute([drive])
    }

    private let sidewalk = NavEdge(startDistance: 598, endDistance: 700, roadClass: "footway", getOffBike: true, streetName: "Trade Street")
    private func turn(_ route: NavRoute) -> RichInstruction { turnRight(route, from: 560, speed: 5) }
    private func source(_ route: NavRoute, _ from: Double) -> RichSource { RichSource(route: route, from: from, speed: 5) }
    private func feet(_ m: Double) -> String { "\(Int((m * 3.28084 / 50).rounded()) * 50) feet" }

    @Test func offATurn() {
        let route = ride([sidewalk])
        #expect(voice(turn(route)) == "Turn right onto Trade Street, then walk your bike on the sidewalk")
        #expect(voice(turn(route), distance: feet) == "Turn right onto Trade Street, then walk your bike on the sidewalk for 350 feet")
        #expect(voice(turn(route), es, distance: { "\(Int($0.rounded())) metros" })
            == "Gira a la derecha hacia Trade Street y luego bájate y lleva la bici por la acera durante 102 metros")
        let approach = Announcement.maneuver(ManeuverPrompt(phase: .approach, step: route.steps[1], distance: 200))
        #expect(RichAnnouncement.speech(approach, source(route, 400), premium: true, metric: false, translate: en)
            == "In 650 feet, turn right onto Trade Street, then walk your bike on the sidewalk")
        #expect(cue(turn(route)) == "Walk your bike")
    }

    @Test func throughAPlazaAcrossABridgeUpTheStairs() {
        func through(_ change: (inout NavEdge) -> Void) -> DismountPlace? {
            var edge = sidewalk
            edge.streetName = nil
            change(&edge)
            return turn(ride([edge])).dismount?.place
        }
        #expect(through { $0.roadClass = "pedestrian" } == .plaza)
        #expect(through { $0.roadEnvironment = "bridge" } == .bridge)
        let stairs = ride([NavEdge(startDistance: 598, endDistance: 610, roadClass: "steps", getOffBike: true, averageSlope: 20)])
        let climb = Dismounts.at(stairs, from: 590, to: 630)
        #expect(climb?.place == .stairs && climb?.direction == .up)
        #expect(climb.map { InstructionText.dismountText($0, translate: en) } == "Carry your bike up the stairs")
    }

    @Test func aCrosswalkWalkedAcrossIsNotWorthAWord() {
        #expect(turn(ride([NavEdge(startDistance: 598, endDistance: 606, roadClass: "footway", getOffBike: true, crossing: "marked")])).dismount == nil)
    }

    @Test func partwayAlongARoadThePushIsItsOwnAlert() throws {
        let plaza = ride([NavEdge(startDistance: 598, endDistance: 750, roadClass: "residential"),
                          NavEdge(startDistance: 750, endDistance: 830, roadClass: "pedestrian", getOffBike: true)],
                         hazards: [hazard("dismount", 750, end: 830)])
        let ahead = try #require(Hazards.upcomingHazard(plaza, s: 700, speed: 5))
        let alert = Announcement.hazard(ahead.hazard, distance: ahead.distance)
        #expect(RichAnnouncement.speech(alert, source(plaza, 700), premium: true, metric: false, translate: en) == "Walk your bike through the plaza for 260 feet")
        #expect(RichAnnouncement.speech(alert, source(plaza, 700), premium: false, metric: false, translate: en) == "Walk your bike ahead")
        #expect(Hazards.upcomingHazard(ride([sidewalk], hazards: [hazard("dismount", 598, end: 700)]), s: 560, speed: 5) == nil)
    }
}

// MARK: - Blocks

struct RichBlocksTests {
    private func grid(_ starts: Double...) -> [(s: Double, name: String)] {
        starts.enumerated().map { ($0.element, "Street \($0.offset + 1)") }
    }

    private func blocks(_ route: NavRoute, from: Double = 0) -> Int? { Blocks.to(route, from: from, route.steps[1]) }

    @Test func countsTheCornersOnARegularGrid() {
        #expect(blocks(F.gridWalk(grid(200, 400, 600, 800)), from: 20) == 5)
        #expect(blocks(F.gridWalk(grid(200, 400, 600, 800)), from: 520) == 3)
    }

    @Test func aParkwaysServiceRoadsAreOneJunction() {
        let parkway: [(s: Double, name: String)] = [(480, "Eastern Parkway Service Road"), (510, "Eastern Parkway"), (545, "Eastern Parkway Service Road")]
        #expect(blocks(F.gridWalk([(200, "Lincoln Place")] + parkway + [(800, "Union Street")])) == 4)
    }

    @Test func crossingTheStreetWalkedAlongIsNoBlock() {
        #expect(blocks(F.gridWalk(grid(200, 500, 800) + [(600, "Rogers Avenue")])) == 4)
    }

    @Test func givesUpWhereTheGridIsIrregular() {
        #expect(blocks(F.gridWalk(grid(200, 400, 600)), from: 20) == nil)
        #expect(blocks(F.gridWalk(grid(700, 850)), from: 20) == nil)
        #expect(blocks(F.gridWalk(grid(500)), from: 400) == nil)
    }
}

// MARK: - Announcements

struct RichAnnouncementTests {
    private func withLight() -> NavRoute {
        var drive = F.cityDrive()
        drive.instructions[1].streetName = "Trade Street"
        drive.hazards = [RouteHazard(kind: "traffic_signals", severity: "low", startDistance: 596, coordinate: drive.geometry[59])]
        return NavRoute([drive])
    }

    private func source(_ route: NavRoute, from: Double = 400, speed: Double = 12, lanes: [Int: LanePlan] = [:], home: Bool = false,
                        side: RoadSide? = nil) -> RichSource {
        RichSource(route: route, from: from, speed: speed, lanes: lanes, home: home, destinationSide: side)
    }

    private func approach(_ route: NavRoute, distance: Double = 200) -> Announcement {
        .maneuver(ManeuverPrompt(phase: .approach, step: route.steps[1], distance: distance))
    }

    private func speech(_ a: Announcement, _ s: RichSource, premium: Bool = true, metric: Bool = false, _ translate: @escaping Translator = en) -> String {
        RichAnnouncement.speech(a, s, premium: premium, metric: metric, translate: translate)
    }

    @Test func landmarksStandInForTheDistance() {
        let route = withLight()
        #expect(speech(approach(route), source(route)) == "At the light, turn right onto Trade Street")
        #expect(speech(approach(route), source(route), metric: true, es) == "En el semáforo, gira a la derecha hacia Trade Street")
        #expect(speech(approach(route), source(route, from: 590)) == "In 650 feet, turn right onto Trade Street")
    }

    @Test func everyoneElseHearsTheStandardPhrasingWithLanes() {
        let route = withLight()
        let lanes = [1: plan(([.through], false), ([.right], true))]
        #expect(speech(approach(route), source(route), premium: false) == "In 650 feet, turn right onto Trade Street")
        #expect(speech(approach(route), source(route, lanes: lanes), premium: false) == "In 650 feet, turn right onto Trade Street. Use the right lane")
    }

    @Test func fallsBackWhereRichGuidanceHasNothingMore() {
        let route = withLight()
        var rail = route.hazards[0]
        rail.kind = "rail_crossing"
        #expect(speech(.hazard(rail, distance: 100), source(route)) == "Railroad crossing ahead")
        #expect(speech(.arrived(side: .right), source(route)) == "You have arrived. Your destination is on the right")
        #expect(speech(.arrived(side: .right), source(route, home: true)) == "Welcome home. Your destination is on the right")
        #expect(speech(.turnAround(heading: .west, road: "Trade Street"), source(route))
            == "Turn around to begin your route, then head west along Trade Street")
    }

    @Test func blocksOnFoot() {
        let route = F.gridWalk([(200, "Lincoln Place"), (400, "Saint Johns Place"), (600, "Sterling Place"), (800, "Park Place")])
        let walker = source(route, from: 20, speed: 1.4)
        let ahead = Announcement.maneuver(ManeuverPrompt(phase: .approach, step: route.steps[1], distance: 980))
        #expect(speech(ahead, walker) == "In 5 blocks, turn right onto Bedford Avenue")
        #expect(speech(ahead, walker, metric: true, es) == "En 5 manzanas, gira a la derecha hacia Bedford Avenue")
        let keepOn = Announcement.maneuver(ManeuverPrompt(phase: .continue, step: route.steps[1], distance: 980))
        #expect(speech(keepOn, walker) == "Continue on Rogers Avenue for 5 blocks")
        let irregular = F.gridWalk([(200, "Lincoln Place"), (700, "Park Place")])
        let far = Announcement.maneuver(ManeuverPrompt(phase: .continue, step: irregular.steps[1], distance: 980))
        #expect(speech(far, source(irregular, from: 20, speed: 1.4)) == "Continue on Rogers Avenue for half a mile")
    }

    private func across(_ length: Double) -> NavRoute {
        let line = F.polyline([(0, 100 + length)])
        return NavRoute([NavSegmentInput(mode: "walking", geometry: line, instructions: [
            F.instruction("start", line[0], distance: 100, duration: 70),
            F.instruction("continue", line[10], modifier: "straight", distance: length, duration: 70),
            F.instruction("destination", line[line.count - 1]),
        ], edgeSegments: [NavEdge(startDistance: 100, endDistance: 115, roadClass: "footway", crossing: "marked", crossingName: "Franklin Avenue")])])
    }

    @Test func theLastCrossingSaysWhichSideTheDestinationIsOn() {
        let near = across(60)
        #expect(speech(approach(near, distance: 40), source(near, from: 60, speed: 1.4, side: .right))
            == "Cross Franklin Avenue at the crosswalk; your destination is on the right")
        let far = across(600)
        #expect(speech(approach(far, distance: 40), source(far, from: 60, speed: 1.4, side: .right)) == "Cross Franklin Avenue at the crosswalk")
    }

    @Test func listedStepsUseRichWordsForPremium() {
        let route = withLight()
        #expect(InstructionText.listedStepText(route, route.steps[1], rich: true, translate: en) == "Turn right onto Trade Street")
        #expect(InstructionText.listedStepText(route, route.steps[1], rich: false, translate: en) == "Turn right")
        #expect(InstructionText.listedStepText(route, route.steps[3], rich: true, translate: en) == "Arrive")
    }
}

// MARK: - Borders

struct RichBorderTests {
    private func route(_ edges: [NavEdge]) -> NavRoute {
        var drive = F.cityDrive()
        drive.edgeSegments = edges
        return NavRoute([drive])
    }

    private func welcomes(_ route: NavRoute, _ countryName: (String) -> String?, _ translate: Translator = en) -> [String] {
        let crossings = Borders.crossings(route)
        var spoken = Set<Int>()
        var heard: [String] = []
        for s in stride(from: 0.0, through: route.length, by: 5) {
            guard let crossing = Borders.due(crossings, s: s), spoken.insert(Int(crossing.s.rounded())).inserted,
                  let region = Borders.regionName(crossing, countryName: countryName) else { continue }
            heard.append(Borders.welcome(region, translate: translate))
        }
        return heard
    }

    private let canada: (String) -> String? = { $0 == "CAN" ? "Canada" : nil }

    @Test func welcomesOnceOnEnteringAnotherCountry() {
        let crossing = route([NavEdge(startDistance: 0, endDistance: 800, country: "USA"), NavEdge(startDistance: 800, endDistance: 1500, country: "CAN")])
        #expect(welcomes(crossing, canada) == ["Welcome to Canada"])
    }

    @Test func welcomesAnotherState() {
        let states = route([NavEdge(startDistance: 0, endDistance: 800, country: "USA", state: "New York"),
                            NavEdge(startDistance: 800, endDistance: 1500, country: "USA", state: "New Jersey")])
        #expect(welcomes(states, { _ in "United States" }, es) == ["Bienvenido a New Jersey"])
    }

    @Test func aCountryEnteredIsNotWelcomedAgainForItsProvince() {
        let both = route([NavEdge(startDistance: 0, endDistance: 800, country: "USA", state: "New York"),
                          NavEdge(startDistance: 800, endDistance: 820, country: "CAN", state: "New York"),
                          NavEdge(startDistance: 820, endDistance: 1500, country: "CAN", state: "Ontario")])
        #expect(Borders.crossings(both) == [BorderCrossing(s: 800, region: .country("CAN"))])
        #expect(welcomes(both, canada) == ["Welcome to Canada"])
    }

    @Test func namesCountriesFromTheirAlpha3Code() {
        #expect(CountryCodes.alpha2("can") == "CA")
        #expect(CountryCodes.name("CAN", locale: Locale(identifier: "en_US")) == "Canada")
        #expect(CountryCodes.name("XXX") == nil)
    }
}
