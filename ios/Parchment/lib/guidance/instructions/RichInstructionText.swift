import Foundation
import ParchmentKit

/// A distance in words, as "250 feet".
typealias DistanceWords = (_ meters: Double) -> String

/// The rich half of the web's `lib/guidance/instructions/instruction-text.ts`: the full spoken form of a structured
/// instruction, and the short banner forms.
nonisolated extension InstructionText {
    private static let k = "guidance.rich"
    private static let maxOrdinal = 8
    private static let sayPushDistanceMeters = 30.0
    private static let onto: Set<ActionKind> = [.turn, .endOfRoad, .fork, .roundabout, .twoStage]
    /// Turns told as turns into a plaza; anything gentler just crosses it.
    private static let turnsIntoPlaza: Set<ManeuverKind> = [.left, .right, .sharpLeft, .sharpRight, .uturn]
    private static let crossesPlaza: Set<ActionKind> = [.turn, .stay, .fork, .depart]
    /// Actions the banner names over the road they lead onto.
    private static let ownTitle: Set<ActionKind> = [.crosswalk, .station]
    private static let signposted: Set<ActionKind> = [.fork, .stay, .exit]
    private static let decides: Set<ActionKind> = [.fork, .stay, .exit]
    private static let infinitives: Set<ActionKind> = [.turn, .fork, .endOfRoad, .stay, .exit]
    private static let turns: Set<ManeuverKind> = [.left, .right, .slightLeft, .slightRight, .sharpLeft, .sharpRight, .uturn]

    /// "second", or in Spanish "segundo"/"segunda" by the noun's gender.
    private static func ordinal(_ n: Int, feminine: Bool, _ translate: Translator) -> String? {
        n >= 1 && n <= maxOrdinal ? translate("\(k).ordinals.\(feminine ? "f" : "m").\(n)", [:]) : nil
    }

    private static func maneuverWords(_ maneuver: ManeuverKind, _ translate: Translator) -> String {
        translate("guidance.voice.maneuvers.\(maneuver.rawValue)", [:])
    }

    private static func headingWords(_ heading: Cardinal, _ translate: Translator) -> String {
        translate("guidance.voice.headings.\(heading.rawValue)", [:])
    }

    private static func roadText(_ road: RoadLabel, _ translate: Translator) -> String {
        switch road {
        case .named(let name, _): name
        case .generic(let key): translate("\(k).roads.\(key)", [:])
        }
    }

    /// `bare` inside a turn, where the corner already says which crosswalk.
    private static func crossingText(_ crossing: StepCrossing, bare: Bool = false, _ translate: Translator) -> String {
        let road = crossing.road?.nilIfEmpty
        func way(_ key: String, _ named: [String: Any] = [:]) -> String {
            guard let road else { return translate("\(k).crossings.\(key)", named) }
            return translate("\(k).crossings.\(key)Road", named.merging(["road": road]) { a, _ in a })
        }
        if crossing.diagonal { return translate("\(k).crossings.diagonal", [:]) }
        if crossing.button { return way("button") }
        if crossing.island { return way(crossing.signals ? "median" : "island") }
        if crossing.unmarked {
            if bare, let road { return translate("\(k).crossings.carefully", ["road": road]) }
            return way("unmarked")
        }
        if let next = crossing.then?.nilIfEmpty, let road { return translate("\(k).crossings.then", ["road": road, "next": next]) }
        if let street = crossing.at?.nilIfEmpty { return way(crossing.light ? "atLight" : "at", ["street": street]) }
        if bare, let road, !crossing.light { return translate("\(k).crossings.bare", ["road": road]) }
        let key = crossing.light ? "crosswalkSignals" : "crosswalk"
        guard let road else { return translate("\(k).\(key)", [:]) }
        return translate("\(k).\(key)Road", ["road": road])
    }

    /// "Take the stairs up on your left", "Take the escalator down to the platform", "Take the elevator to level 2".
    private static func climbText(_ via: VerticalVia, side: RoadSide?, _ floor: FloorChange, _ translate: Translator) -> String {
        let destination = floor.to?.rawValue ?? (floor.level != nil ? "level" : nil)
        let way = via == .elevator && destination == "level" ? nil : floor.direction?.rawValue
        let place = destination == nil && via == .stairs ? side?.rawValue ?? "ahead" : "ahead"
        let text = if via == .stairs {
            translate(way.map { "\(k).stairs.\($0).\(place)" } ?? "\(k).stairs.\(place)", [:])
        } else {
            translate("\(k).\(via.rawValue).\(way ?? "ahead")", [:])
        }
        guard let destination else { return text }
        var args: [String: Any] = ["action": text]
        if let level = floor.level { args["level"] = level }
        return translate("\(k).floorTo.\(destination)", args)
    }

    private static func stationText(_ visit: StationVisit, _ translate: Translator) -> String {
        let key = "\(k).station.\(visit.exit ? "exit" : "enter")"
        let name = visit.name?.nilIfEmpty
        if let ref = visit.ref?.nilIfEmpty {
            guard let name else { return translate("\(key).ref", ["ref": ref]) }
            return translate("\(key).refName", ["ref": ref, "name": name])
        }
        guard let name else { return translate("\(key).plain", [:]) }
        return translate("\(key).name", ["name": name])
    }

    private static func baseAction(_ action: InstructionAction, _ maneuver: ManeuverKind, _ translate: Translator) -> String {
        switch action {
        case .turn, .stay:
            return maneuverWords(maneuver, translate)
        case .fork(let side):
            return translate("\(k).fork.\(side.rawValue)", [:])
        case .endOfRoad(let side):
            return translate("\(k).endOfRoad.\(side.rawValue)", [:])
        case .exit(let side, let number):
            guard let number else { return translate("\(k).exit.\(side.rawValue)", [:]) }
            return translate("\(k).exitNumber", ["number": number])
        case .roundabout(let exit, let through):
            if through { return translate("\(k).roundaboutThrough", [:]) }
            guard let exit else { return translate("guidance.voice.maneuvers.roundabout", [:]) }
            guard let nth = ordinal(exit, feminine: true, translate) else { return translate("\(k).roundaboutExit", ["exit": exit]) }
            return translate("\(k).roundabout", ["ordinal": nth])
        case .stairs(let side, let floor):
            return climbText(.stairs, side: side, floor, translate)
        case .escalator(let floor):
            return climbText(.escalator, side: nil, floor, translate)
        case .elevator(let floor):
            return climbText(.elevator, side: nil, floor, translate)
        case .station(let visit):
            return stationText(visit, translate)
        case .footbridge:
            return translate("\(k).footbridge", [:])
        case .ramp(let ramp):
            return translate("\(k).ramp.\(ramp.bridge ? "bridge" : ramp.direction?.rawValue ?? "ahead")", [:])
        case .passage(let passage):
            if maneuver == .straight { return translate("\(k).passage.\(passage.rawValue)", [:]) }
            return translate("\(k).intoPassage.\(passage.rawValue)", ["action": maneuverWords(maneuver, translate)])
        case .twoStage(let side):
            return translate("\(k).twoStage.\(side.rawValue)", [:])
        case .crosswalk(let crossing):
            return crossingText(crossing, translate)
        case .arrive(let side, let home):
            if home { return translate(side.map { "\(k).homeSide.\($0.rawValue)" } ?? "\(k).home", [:]) }
            return translate(side.map { "guidance.voice.arrivedSide.\($0.rawValue)" } ?? "guidance.voice.arrived", [:])
        case .depart(let heading, _):
            return translate("guidance.voice.head", ["heading": headingWords(heading, translate)])
        }
    }

    /// "Walk your bike through the plaza for 250 feet", "Carry your bike up the stairs".
    static func dismountText(_ dismount: Dismount, distance: DistanceWords? = nil, translate: Translator = appTranslate) -> String {
        if dismount.place == .stairs { return translate("\(k).dismount.carry.\(dismount.direction?.rawValue ?? "any")", [:]) }
        let place = translate("\(k).dismount.places.\(dismount.place.rawValue)", [:])
        guard let distance, dismount.meters >= sayPushDistanceMeters else { return translate("\(k).dismount.walk", ["place": place]) }
        return translate("\(k).dismount.walkFor", ["place": place, "distance": distance(dismount.meters)])
    }

    /// The instruction itself, with its road, signs and the street crossed on the way: "Take exit 12 toward Brooklyn".
    static func actionText(_ instruction: RichInstruction, distance: DistanceWords? = nil, translate: Translator = appTranslate) -> String {
        var text = crossedText(instruction, translate)
        if let side = instruction.bikeLane { text = translate("\(k).bikeLane.\(side.rawValue)", ["action": text]) }
        if let dismount = instruction.dismount {
            text = translate("guidance.voice.then", ["action": text, "next": inline(dismountText(dismount, distance: distance, translate: translate))])
        }
        guard let side = instruction.arrival else { return text }
        return translate("\(k).thenArrive.\(side.rawValue)", ["action": text])
    }

    private static func crossedText(_ instruction: RichInstruction, _ translate: Translator) -> String {
        guard let crossing = instruction.crossing else { return maneuverText(instruction, translate) }
        let cross = crossingText(crossing, bare: true, translate)
        if !crossing.first {
            return translate("\(k).crossAfter", ["action": maneuverText(instruction, translate), "crossing": inline(cross)])
        }
        let road: String? = if case .named(let name, _) = instruction.target { name } else { nil }
        let text: String
        if instruction.maneuver == .uturn && crossing.road?.nilIfEmpty == nil {
            // Crossed the street it then heads back along: doubling back to cross at the corner.
            text = road.map { translate("\(k).headBack", ["road": $0]) } ?? translate("\(k).headBackUnnamed", [:])
        } else if let road, road == crossing.road {
            var untargeted = instruction
            untargeted.target = nil
            text = translate("\(k).ontoIt", ["action": maneuverText(untargeted, translate)])
        } else {
            text = maneuverText(instruction, translate)
        }
        return translate("\(k).crossFirst", ["crossing": cross, "action": inline(text)])
    }

    /// What the banner leads with: the road taken, else the maneuver in words.
    static func bannerTitle(_ instruction: RichInstruction, translate: Translator = appTranslate) -> String {
        if case .named(let name, _) = instruction.target, !ownTitle.contains(instruction.action.kind) { return name }
        return maneuverText(instruction, translate)
    }

    /// "Cross Foley Square", "Turn left across the plaza", "Head south across Foley Square toward Duane Street".
    private static func plazaText(_ instruction: RichInstruction, _ plaza: NamedPlace, _ translate: Translator) -> String {
        let suffix = plaza.name == nil ? "Unnamed" : ""
        var args: [String: Any] = [:]
        if let name = plaza.name { args["plaza"] = name }
        let text: String
        if case .depart(let heading, _) = instruction.action {
            args["heading"] = headingWords(heading, translate)
            text = translate("\(k).headAcrossPlaza\(suffix)", args)
        } else if turnsIntoPlaza.contains(instruction.maneuver) {
            args["action"] = maneuverWords(instruction.maneuver, translate)
            text = translate("\(k).acrossPlaza\(suffix)", args)
        } else {
            text = translate("\(k).crossPlaza\(suffix)", args)
        }
        guard let leadsTo = instruction.leadsTo else { return text }
        return translate("\(k).toward", ["action": text, "destination": leadsTo])
    }

    /// A walker's corner light, said within the turn: "Turn right before the light onto Rogers Avenue".
    private static func saysCorner(_ instruction: RichInstruction) -> Bool {
        instruction.anchor?.corner == true && instruction.action.kind == .turn && instruction.plaza == nil && instruction.park == nil
    }

    private static func maneuverText(_ instruction: RichInstruction, _ translate: Translator) -> String {
        let action = instruction.action, maneuver = instruction.maneuver, kind = action.kind
        let toward = instruction.toward, leadsTo = instruction.leadsTo
        if let plaza = instruction.plaza, crossesPlaza.contains(kind) { return plazaText(instruction, plaza, translate) }
        let road = instruction.target.map { roadText($0, translate) }
        let generic = if case .generic = instruction.target { true } else { false }
        if case .depart(let heading, let along) = action {
            if along, let leadsTo {
                guard let road else { return translate("\(k).headToward", ["destination": leadsTo]) }
                return translate("\(k).headAlongToward", ["road": road, "destination": leadsTo])
            }
            if let road {
                return translate(along ? "\(k).headAlong" : "guidance.voice.headOn", ["heading": headingWords(heading, translate), "road": road])
            }
        }
        if let park = instruction.park, kind == .turn {
            if maneuver == .straight {
                guard let name = park.name else { return translate("\(k).enterParkUnnamed", [:]) }
                return translate("\(k).enterPark", ["park": name])
            }
            let base = baseAction(action, maneuver, translate)
            guard let name = park.name else { return translate("\(k).intoParkUnnamed", ["action": base]) }
            return translate("\(k).intoPark", ["action": base, "park": name])
        }
        if kind == .turn && maneuver == .straight && generic {
            guard let leadsTo else { return translate("\(k).followPath", [:]) }
            return translate("\(k).followPathToward", ["destination": leadsTo])
        }
        if case .fork(let side) = action, let leadsTo, toward == nil {
            return translate("\(k).forkToward.\(side.rawValue)", ["destination": leadsTo])
        }
        if kind == .stay, let road { return translate("\(k).stay", ["action": baseAction(action, maneuver, translate), "road": road]) }
        if let toward, signposted.contains(kind) {
            if kind == .exit { return translate("\(k).toward", ["action": baseAction(action, maneuver, translate), "destination": toward]) }
            return translate("\(k).followSigns", ["action": maneuverWords(maneuver, translate), "destination": toward])
        }
        if maneuver == .board, case .named(let stop, _) = instruction.target { return translate("guidance.voice.maneuvers.boardAt", ["stop": stop]) }
        let base = if saysCorner(instruction), let side = instruction.anchor?.relation {
            translate("\(k).cornerLight.\(side.rawValue)", ["action": baseAction(action, maneuver, translate)])
        } else {
            baseAction(action, maneuver, translate)
        }
        let through = if case .roundabout(_, true) = action { true } else { false }
        if let road, onto.contains(kind), !through {
            if let leadsTo, generic { return translate("\(k).ontoToward", ["action": base, "road": road, "destination": leadsTo]) }
            return translate("guidance.voice.onto", ["action": base, "road": road])
        }
        guard let destination = toward ?? leadsTo, kind == .turn else { return base }
        return translate("\(k).toward", ["action": base, "destination": destination])
    }

    private static func lanesText(_ lanes: LaneAdvice, _ translate: Translator) -> String {
        switch lanes {
        case .lane(let from, let n):
            if n == 1 { return translate("\(k).lanes.edge.\(from.rawValue)", [:]) }
            return translate("\(k).lanes.nth.\(from.rawValue)", ["ordinal": ordinal(n, feminine: false, translate) ?? ""])
        case .lanes(.middle, let count):
            return translate(count > 1 ? "\(k).lanes.middleMany" : "\(k).lanes.middle", ["n": count])
        case .lanes(let side, let count):
            return translate(count == 2 ? "\(k).lanes.either.\(side.rawValue)" : "\(k).lanes.any.\(side.rawValue)", ["n": count])
        }
    }

    /// The action as an infinitive, for "Use the right lane to turn right".
    private static func infinitive(_ instruction: RichInstruction, _ translate: Translator) -> String? {
        let kind = instruction.action.kind
        guard infinitives.contains(kind), instruction.maneuver != .arrive else { return nil }
        if let plaza = instruction.plaza {
            var bare = instruction
            bare.leadsTo = nil
            return inline(plazaText(bare, plaza, translate))
        }
        let base = translate(kind == .exit ? "\(k).infinitive.exit" : "\(k).infinitive.\(instruction.maneuver.rawValue)", [:])
        guard let target = instruction.target, onto.contains(kind) else { return base }
        return translate("guidance.voice.onto", ["action": base, "road": roadText(target, translate)])
    }

    /// The landmark on its own, as the banner shows it: "At the second light".
    static func anchorText(_ anchor: Anchor, translate: Translator = appTranslate) -> String {
        if anchor.relation != .past && anchor.kind == .trafficSignals, let n = anchor.ordinal, n > 1 {
            return translate("\(k).anchors.\(anchor.relation.rawValue)Ordinal", ["ordinal": ordinal(n, feminine: false, translate) ?? ""])
        }
        return translate("\(k).anchors.\(anchor.relation.rawValue).\(anchor.kind.rawValue)", [:])
    }

    /// The full spoken instruction: landmark, lanes, action, and what follows. `lanes` is false at the turn, where lane
    /// advice is too late; without `distance`, how far to push a bike goes unsaid.
    static func voiceText(_ instruction: RichInstruction, lanes: Bool = true, distance: DistanceWords? = nil,
                          translate: Translator = appTranslate) -> String {
        var text = if lanes, let advice = instruction.lanes, let verb = infinitive(instruction, translate) {
            translate("\(k).useLanes", ["lanes": lanesText(advice, translate), "action": verb])
        } else {
            actionText(instruction, distance: distance, translate: translate)
        }
        if let anchor = instruction.anchor, !saysCorner(instruction) {
            if anchor.relation == .past {
                text = translate("\(k).past", ["action": inline(text)])
            } else if anchor.kind == .overpass {
                text = translate("\(k).underOverpass", ["action": inline(text)])
            } else {
                text = translate("\(k).anchored", ["anchor": anchorText(anchor, translate: translate), "action": inline(text)])
            }
        }
        guard let then = instruction.then else { return text }
        let next = inline(actionText(then.instruction, translate: translate))
        if then.immediately && decides.contains(then.instruction.action.kind) && turns.contains(instruction.maneuver)
            && instruction.action.kind == .turn && instruction.anchor == nil {
            return translate("\(k).afterTurning.\(instruction.maneuver.rawValue)", ["action": next])
        }
        return translate(then.immediately ? "\(k).thenImmediately" : "guidance.voice.then", ["action": text, "next": next])
    }

    /// The banner's second line: the street crossed, the landmark, else the exit or where the signs point.
    static func bannerCue(_ instruction: RichInstruction, translate: Translator = appTranslate) -> String? {
        if let anchor = instruction.anchor, anchor.corner { return anchorText(anchor, translate: translate) }
        if let crossing = instruction.crossing { return crossingText(crossing, bare: true, translate) }
        if instruction.action.kind == .twoStage { return translate("\(k).cues.twoStage", [:]) }
        if let anchor = instruction.anchor { return anchorText(anchor, translate: translate) }
        if let side = instruction.bikeLane { return translate("\(k).cues.bikeLane.\(side.rawValue)", [:]) }
        if instruction.dismount != nil { return translate("\(k).cues.dismount", [:]) }
        let toward = instruction.toward
        if case .exit(_, let number?) = instruction.action {
            guard let toward else { return translate("\(k).cues.exit", ["number": number]) }
            return translate("\(k).cues.exitToward", ["number": number, "destination": toward])
        }
        if case .roundabout(let exit?, false) = instruction.action { return translate("\(k).cues.roundaboutExit", ["exit": exit]) }
        return toward.map { translate("\(k).cues.toward", ["destination": $0]) }
    }

    /// A step in the steps list: rich words for premium travellers, the router's otherwise.
    static func listedStepText(_ route: NavRoute, _ step: NavStep, rich: Bool, translate: Translator = appTranslate) -> String {
        guard rich, step.instruction.kind != .arrive else { return stepText(step.instruction, translate: translate) }
        let instruction = RichInstructions.instruction(route, step, InstructionContext(from: step.startDistance, speed: 0))
        return actionText(instruction, translate: translate)
    }
}
