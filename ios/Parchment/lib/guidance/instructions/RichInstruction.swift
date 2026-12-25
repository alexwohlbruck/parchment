import Foundation
import ParchmentKit

nonisolated struct InstructionContext: Equatable, Sendable {
    /// The traveller's route distance: landmarks are counted from here.
    var from: Double
    var speed: Double
    var lanes: LanePlan?
    var destinationSide: RoadSide?
    var home = false
}

/// The web's `lib/guidance/instructions/rich-instruction.ts`: a route step read into a structured instruction, what the
/// traveller does, onto what, by which landmark and lane. Words come later, in `InstructionText`.
nonisolated enum RichInstructions {
    /// Just past the maneuver, where the road taken is read.
    private static let pastTurnMeters = 8.0
    private static let crossingReachMeters = 20.0
    /// How far ahead an unnamed path is named by where it leads, past its next maneuver.
    private static let leadsToMeters = 300.0
    private static let roundaboutProbeMeters = 10.0
    private static let throughDegrees = 25.0
    /// A crossing this close before the destination is the one that reaches its side.
    private static let arrivalAfterCrossingMeters = 150.0
    private static let immediateMeters = 40.0
    private static let immediateSec = 5.0

    private static let motorways: Set<String> = ["motorway", "trunk"]
    private static let paths: Set<String> = ["footway", "path", "pedestrian", "cycleway"]
    private static let crossings: Set<String> = ["marked", "unmarked", "traffic_signals", "uncontrolled"]
    /// Unnamed road classes a walker or rider can be told to follow.
    private static let followable: Set<String> = [
        "path", "pedestrian", "cycleway", "steps", "track", "crosswalk", "railCrossing", "footbridge", "underpass", "parkPath",
    ]
    private static let onFoot: Set<String> = ["walking", "cycling", "biking"]
    private static let cycling: Set<String> = ["cycling", "biking"]
    private static let majorRoads: Set<String> = ["trunk", "primary", "secondary", "tertiary"]
    /// A turn onto a named street is told as the turn, whatever it crosses on the way.
    private static let turning: Set<ManeuverKind> = [.left, .right, .sharpLeft, .sharpRight, .uturn]

    private static func side(_ kind: ManeuverKind) -> RoadSide? {
        if kind.rawValue.hasSuffix("left") { return .left }
        return kind.rawValue.hasSuffix("right") ? .right : nil
    }

    private static func roadClass(_ route: NavRoute, _ s: Double) -> String { route.edge(at: s)?.roadClass ?? "" }

    private static func stepName(_ step: NavStep) -> String { step.instruction.road ?? "" }

    private static func step(_ route: NavRoute, _ index: Int) -> NavStep? {
        route.steps.indices.contains(index) ? route.steps[index] : nil
    }

    /// The road the step leads onto: where sidewalks gain their street's name, or names change along a step, this reads them.
    static func targetRoad(_ route: NavRoute, _ step: NavStep) -> RoadLabel? {
        let road = GuidanceDisplay.stepRoad(route, step, min(route.length, step.startDistance + pastTurnMeters))
        if case .generic(let key) = road, !followable.contains(key) { return nil }
        return road
    }

    private static func sameRoad(_ route: NavRoute, _ step: NavStep) -> Bool {
        guard let name = step.instruction.road, let before = self.step(route, step.index - 1) else { return false }
        return before.instruction.road == name
    }

    private static func roundaboutAction(_ route: NavRoute, _ step: NavStep) -> InstructionAction {
        let entry = step.startDistance
        let exit = step.instruction.distance > 0 ? entry + step.instruction.distance : self.step(route, step.index + 1)?.startDistance
        let through = exit.map { exit in
            exit + roundaboutProbeMeters < route.length
                && abs(Bearing.delta(route.bearing(at: entry - roundaboutProbeMeters), route.bearing(at: exit + roundaboutProbeMeters))) <= throughDegrees
        } ?? false
        return .roundabout(exit: step.instruction.exitNumber, through: through)
    }

    /// On foot or by bike: the path's own shape, when it's stairs, a footbridge or a crossing.
    private static func pathAction(_ route: NavRoute, _ step: NavStep, _ kind: ManeuverKind, _ mode: String) -> InstructionAction? {
        if let ramp = step.ramp { return .ramp(ramp) }
        let s = step.startDistance
        if let climb = VerticalClimb.at(route.walkLine, from: s, to: s + VerticalClimb.lookaheadMeters) {
            switch climb.via {
            case .stairs: return .stairs(side: kind == .uturn ? nil : side(kind), climb.floor)
            case .escalator: return .escalator(climb.floor)
            case .elevator: return .elevator(climb.floor)
            }
        }
        let past = route.edge(at: s + pastTurnMeters)
        // Setting off already inside, there's nothing to enter.
        let start = route.segments.indices.contains(step.segmentIndex) ? route.segments[step.segmentIndex].startDistance : 0
        if let passage = WalkSteps.passageInto(route.edge(at: max(start, s - pastTurnMeters)), past) { return .passage(passage) }
        if past?.roadEnvironment == "bridge" && paths.contains(past?.roadClass ?? "") { return .footbridge }
        // Walking steps already know their crossing; only a straight one, or a fork onto a crosswalk, is the crossing itself.
        if mode == "walking" {
            guard var crossing = step.crossing, kind == .straight || kind == .keepLeft || kind == .keepRight else { return nil }
            crossing.first = false
            return .crosswalk(crossing)
        }
        // Roads carry the crossing tag of junctions they pass through; only a crossing path is one to cross.
        guard let edge = route.edges.first(where: {
            $0.startDistance >= s - 1 && $0.startDistance <= s + crossingReachMeters
                && paths.contains($0.roadClass ?? "") && crossings.contains($0.crossing?.lowercased() ?? "")
        }) else { return nil }
        if step.instruction.road != nil && (turning.contains(kind) || edge.startDistance > s + pastTurnMeters) { return nil }
        let signals = edge.crossing?.lowercased() == "traffic_signals"
        return .crosswalk(StepCrossing(road: edge.crossingName?.nilIfEmpty, signals: signals, first: false, light: signals))
    }

    /// The road taken; a path that only carries a crossing's tag isn't the crosswalk itself.
    private static func walkedRoad(_ route: NavRoute, _ step: NavStep) -> RoadLabel? {
        let target = targetRoad(route, step)
        return target == .generic("crosswalk") && step.crossing == nil ? .generic("path") : target
    }

    /// The first name ahead of `from`, other than `except`, through the next maneuver or some way further: a street
    /// crossed, a park entered, a road taken.
    private static func nameAhead(_ route: NavRoute, _ from: Double, except: String = "") -> String? {
        let next = route.steps.first { $0.startDistance > from + pastTurnMeters }
        let until = max(next?.startDistance ?? 0, from + leadsToMeters)
        let inPark = route.edge(at: from + pastTurnMeters)?.parkName
        func named(_ name: String?) -> String? { name.flatMap { !$0.isEmpty && $0 != except ? $0 : nil } }
        func edgeName(_ e: NavEdge) -> String? {
            named(paths.contains(e.roadClass ?? "") ? e.crossingName : nil) ?? named(e.parkName != inPark ? e.parkName : nil)
        }
        let edge = route.edges.first { $0.startDistance > from && $0.startDistance <= until && edgeName($0) != nil }
        let step = route.steps.first { $0.startDistance > from + pastTurnMeters && $0.startDistance <= until && named(stepName($0)) != nil }
        if let edge, step.map({ edge.startDistance <= $0.startDistance }) ?? true { return edgeName(edge) }
        return step.map(stepName)
    }

    /// The park a walker steps into at the maneuver.
    private static func enteredPark(_ route: NavRoute, _ step: NavStep) -> NamedPlace? {
        guard let after = route.edge(at: step.startDistance + pastTurnMeters), after.inPark == true,
              route.edge(at: step.startDistance - pastTurnMeters)?.inPark != true else { return nil }
        return NamedPlace(name: after.parkName?.nilIfEmpty)
    }

    /// The plaza a walker sets off across at `s`, named as the router names the way through it.
    private static func plaza(_ route: NavRoute, _ s: Double, name: String?) -> NamedPlace? {
        guard route.edge(at: s + pastTurnMeters)?.plaza == true, !(s > 0 && route.edge(at: s - pastTurnMeters)?.plaza == true) else { return nil }
        return NamedPlace(name: name?.nilIfEmpty)
    }

    private static func nearSide(_ route: NavRoute) -> RoadSide { route.drivingSide == .left ? .left : .right }
    private static func farSide(_ route: NavRoute) -> RoadSide { route.drivingSide == .left ? .right : .left }

    /// Leaving a protected lane on the near side of a major road, a turn across it is made in two crossings.
    private static func twoStage(_ route: NavRoute, _ step: NavStep, _ kind: ManeuverKind) -> Bool {
        let far = farSide(route)
        guard side(kind) == far, kind == .left || kind == .right || kind == .sharpLeft || kind == .sharpRight else { return false }
        let before = route.edge(at: step.startDistance - pastTurnMeters)
        return before?.cycleway == "track" && before?.cyclewaySide == nearSide(route).rawValue && majorRoads.contains(before?.roadClass ?? "")
    }

    /// The far side, where the road taken has its bike lane there and the rider isn't already in it.
    private static func farBikeLane(_ route: NavRoute, _ step: NavStep) -> RoadSide? {
        let far = farSide(route).rawValue
        let after = route.edge(at: step.startDistance + pastTurnMeters)
        let before = route.edge(at: step.startDistance - pastTurnMeters)
        return after?.cyclewaySide == far && before?.cyclewaySide != far ? farSide(route) : nil
    }

    /// Lanes turn both ways and none goes on: the road ends at the junction.
    private static func endsAhead(_ plan: LanePlan) -> Bool {
        let arrows = Set(plan.lanes.flatMap(\.arrows))
        return !arrows.contains(.through) && arrows.contains { $0.rawValue.hasSuffix("left") } && arrows.contains { $0.rawValue.hasSuffix("right") }
    }

    private static func isExit(_ route: NavRoute, _ step: NavStep, _ mode: String) -> Bool {
        guard mode == "driving" else { return false }
        if step.instruction.exitRef?.isEmpty == false { return true }
        return motorways.contains(roadClass(route, step.startDistance - pastTurnMeters))
            && roadClass(route, step.startDistance + pastTurnMeters).hasSuffix("_link")
    }

    private static func action(_ route: NavRoute, _ step: NavStep, _ kind: ManeuverKind, _ context: InstructionContext) -> InstructionAction {
        let mode = GuidanceDisplay.travelMode(route, step.startDistance)
        if kind == .arrive { return .arrive(side: context.destinationSide, home: context.home) }
        if kind == .roundabout { return roundaboutAction(route, step) }
        if let station = step.station { return .station(station) }
        if cycling.contains(mode) && twoStage(route, step, kind) { return .twoStage(farSide(route)) }
        if onFoot.contains(mode), let onPath = pathAction(route, step, kind, mode) { return onPath }
        let keeps = kind == .keepLeft || kind == .keepRight
        if let side = side(kind), keeps || kind == .slightLeft || kind == .slightRight, isExit(route, step, mode) {
            return .exit(side, number: step.instruction.exitRef?.nilIfEmpty)
        }
        if keeps, let side = side(kind) { return sameRoad(route, step) ? .stay(kind) : .fork(side) }
        if kind == .left || kind == .right, let lanes = context.lanes, endsAhead(lanes) { return .endOfRoad(kind == .left ? .left : .right) }
        if kind == .straight && sameRoad(route, step) { return .stay(kind) }
        return .turn(kind)
    }

    /// The lanes to be in, when not every lane will do.
    static func laneAdvice(_ plan: LanePlan) -> LaneAdvice? {
        guard let hint = Lanes.laneHint(plan) else { return nil }
        if hint.count > 1 { return .lanes(side: hint.side, count: hint.count) }
        guard let index = plan.lanes.firstIndex(where: \.valid) else { return nil }
        let fromLeft = index + 1
        let fromRight = plan.lanes.count - index
        if fromLeft == fromRight { return .lanes(side: .middle, count: 1) }
        return fromLeft < fromRight ? .lane(from: .left, ordinal: fromLeft) : .lane(from: .right, ordinal: fromRight)
    }

    static func instruction(_ route: NavRoute, _ step: NavStep, _ context: InstructionContext) -> RichInstruction {
        let maneuver = step.instruction.kind
        var instruction = RichInstruction(action: action(route, step, maneuver, context), maneuver: maneuver)
        if maneuver == .arrive || instruction.action.kind == .station { return instruction }
        let mode = GuidanceDisplay.travelMode(route, step.startDistance)
        let walks = onFoot.contains(mode)
        let target = walkedRoad(route, step)
        let named = if case .named = target { true } else { false }
        instruction.target = target
        if !named && walks { instruction.park = enteredPark(route, step) }
        let plaza = walks ? plaza(route, step.startDistance, name: stepName(step)) : nil
        instruction.plaza = plaza
        if let crossing = step.crossing, instruction.action.kind != .crosswalk {
            instruction.crossing = crossing
            if !named { instruction.target = nil }
        }
        if cycling.contains(mode) {
            instruction.bikeLane = farBikeLane(route, step)
            let says = step.index > 0 && instruction.action.kind != .stairs
            let next = self.step(route, step.index + 1)?.startDistance ?? .infinity
            let to = min(step.startDistance + Hazards.turnHazardMeters, next - Hazards.dismountLeadMeters - 0.01)
            if says { instruction.dismount = Dismounts.at(route, from: step.startDistance - Hazards.dismountLeadMeters, to: to) }
        }
        instruction.toward = step.instruction.destination?.nilIfEmpty
        if instruction.action.kind == .crosswalk, let side = context.destinationSide, let arrival = self.step(route, step.index + 1),
           arrival.instruction.kind == .arrive, arrival.startDistance - step.startDistance <= arrivalAfterCrossingMeters {
            instruction.arrival = side
        }
        if let plaza {
            instruction.leadsTo = nameAhead(route, step.startDistance, except: plaza.name ?? "")
        } else if walks && instruction.crossing == nil && !named && instruction.action.kind != .crosswalk {
            instruction.leadsTo = nameAhead(route, step.startDistance)
        }
        let anchor = Anchors.landmark(route, step, from: context.from, speed: context.speed, mode: mode)
        let saysLight = if case .crosswalk(let way) = instruction.action { way.signals } else { false }
        if let anchor, !(saysLight && anchor.kind == .trafficSignals) { instruction.anchor = anchor }
        if anchor?.corner == true, let crossing = instruction.crossing, crossing.first {
            // A plain crosswalk is the light's "after"; one with an island or a button keeps its own words.
            if plainCrossing(crossing) { instruction.crossing = nil } else { instruction.anchor = nil }
        }
        instruction.lanes = context.lanes.flatMap(laneAdvice)
        return instruction
    }

    private static func plainCrossing(_ c: StepCrossing) -> Bool {
        !c.unmarked && !c.island && !c.button && !c.diagonal && c.then == nil && c.at == nil
    }

    /// How the route sets off: the heading, and the road it follows.
    static func departure(_ route: NavRoute, _ step: NavStep?) -> RichInstruction {
        let walks = onFoot.contains(GuidanceDisplay.travelMode(route, 0))
        let target = step.flatMap { walkedRoad(route, $0) }
        var instruction = RichInstruction(action: .depart(heading: Cardinal(bearing: route.bearing(at: 0)), along: walks), maneuver: .straight, target: target)
        guard walks else { return instruction }
        let plaza = plaza(route, 0, name: step.map(stepName))
        instruction.plaza = plaza
        let targetName: String? = if case .named(let name, _) = target { name } else { nil }
        instruction.leadsTo = nameAhead(route, 0, except: plaza?.name ?? targetName ?? "")
        return instruction
    }

    /// `first` followed by `next`, which comes `gap` metres later.
    static func chained(_ first: RichInstruction, _ next: RichInstruction, gap: Double, speed: Double) -> RichInstruction {
        let immediately = gap <= immediateMeters || (speed > 0.5 && gap / speed <= immediateSec)
        var bare = next
        bare.anchor = nil
        bare.lanes = nil
        bare.then = nil
        bare.crossing = nil
        bare.bikeLane = nil
        bare.dismount = nil
        var chained = first
        chained.then = RichInstruction.Then(instruction: bare, immediately: immediately)
        return chained
    }
}
