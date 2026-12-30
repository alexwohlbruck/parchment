import Foundation

/// The web's `lib/guidance/phrases.ts`: the words for an announcement, from the `guidance.voice.*`,
/// `guidance.transit.voice.*` and `guidance.handoff.*` strings.
public nonisolated enum Phrases {
    /// Miles or kilometres as said aloud: quarters under one, halves under ten, whole beyond.
    private static func longDistance(_ value: Double, unit: String, _ translate: Translator) -> String {
        func u(_ key: String, _ args: [String: Any]) -> String { translate("guidance.voice.units.\(key)", args) }
        if value < 0.9 {
            let quarters = min(3, max(1, Int((value * 4).rounded())))
            return u("\(unit)Fraction.\(quarters)", [:])
        }
        let whole = value >= 9.75 ? value.rounded() : (value * 2).rounded() / 2
        if whole == 1 { return u(unit, [:]) }
        if whole == 1.5 { return u("\(unit)AndHalf", [:]) }
        if whole.truncatingRemainder(dividingBy: 1) != 0 { return u("\(unit)sAndHalf", ["value": Int(whole.rounded(.down))]) }
        return u("\(unit)s", ["value": Int(whole)])
    }

    /// A distance as a person would say it: feet and metres as the banner shows them, "half a mile" beyond.
    public static func spokenDistance(_ meters: Double, metric: Bool, translate: Translator = appTranslate) -> String {
        let distance = GuidanceDisplay.bannerDistance(meters, metric: metric)
        let value = Double(distance.value) ?? 0
        switch distance.unit {
        case .mi: return longDistance(value, unit: "mile", translate)
        case .km: return longDistance(value, unit: "kilometer", translate)
        case .ft: return translate("guidance.voice.units.feet", ["value": distance.value])
        case .m: return translate("guidance.voice.units.meters", ["value": distance.value])
        }
    }

    private static func maneuverPhrase(_ instruction: NavInstruction, _ translate: Translator) -> String {
        let kind = instruction.kind
        if kind == .board { return translate("guidance.voice.maneuvers.boardAt", ["stop": instruction.streetName ?? ""]) }
        if StationSteps.types.contains(instruction.type) { return translate("guidance.voice.maneuvers.\(instruction.type)", [:]) }
        let action = if kind == .roundabout, let exit = instruction.exitNumber {
            translate("guidance.voice.maneuvers.roundaboutExit", ["exit": exit])
        } else {
            translate("guidance.voice.maneuvers.\(kind.rawValue)", [:])
        }
        guard let road = instruction.road else { return action }
        return translate("guidance.voice.onto", ["action": action, "road": road])
    }

    private static func heading(_ cardinal: Cardinal, _ translate: Translator) -> String {
        translate("guidance.voice.headings.\(cardinal.rawValue)", [:])
    }

    /// The words on the handoff card, which are also what's spoken.
    public static func handoffText(_ handoff: Handoff, translate: Translator = appTranslate) -> String {
        let parts = handoffParts(handoff, translate: translate)
        return "\(parts.action), \(parts.then)"
    }

    /// The handoff card's two lines: what to do now, and what comes after it.
    public static func handoffParts(_ handoff: Handoff, translate: Translator = appTranslate) -> (action: String, then: String) {
        func unit(_ key: String) -> String { translate("directions.duration.\(key)", [:]) }
        let units = DurationUnits(minutes: unit("minutes"), hours: unit("hours"), hourMinutes: unit("hourMinutes"), hoursLong: unit("hoursLong"))
        let duration = DurationFormat.long(handoff.nextDuration, units: units)
        let mode = translate("guidance.handoff.modes.\(TravelMode.canonical(handoff.nextMode))", [:])
        let base = translate("guidance.handoff.\(handoff.kind.rawValue)", ["station": handoff.station ?? "", "mode": mode])
        let then = if let place = handoff.nextEnd {
            translate("guidance.handoff.thenTo", ["mode": mode, "duration": duration, "place": place])
        } else {
            translate("guidance.handoff.then", ["mode": mode, "duration": duration])
        }
        return (base, then)
    }

    /// "Board near the front for the Canal St exit", or the walk there while the train is a few minutes off.
    public static func boardingCueText(_ cue: BoardingCue, translate: Translator = appTranslate) -> String {
        let section = translate("directions.station.section.\(cue.section)", [:])
        let target = cue.target.map { translate("guidance.transit.voice.target.\($0.kind)", ["name": $0.name]) }
        if let wait = cue.waitSeconds {
            func unit(_ key: String) -> String { translate("directions.duration.\(key)", [:]) }
            let units = DurationUnits(minutes: unit("minutes"), hours: unit("hours"), hourMinutes: unit("hourMinutes"), hoursLong: unit("hoursLong"))
            let duration = DurationFormat.long(Double(StationGuidance.waitMinutes(wait)) * 60, units: units)
            guard let target else { return translate("guidance.transit.voice.waitWalk", ["duration": duration, "section": section]) }
            return translate("guidance.transit.voice.waitWalkFor", ["duration": duration, "section": section, "target": target])
        }
        guard let target else { return translate("guidance.transit.voice.boardNear", ["section": section]) }
        return translate("guidance.transit.voice.boardNearFor", ["section": section, "target": target])
    }

    private static func transitText(_ prompt: TransitPrompt, _ translate: Translator) -> String {
        let line = prompt.line
        guard prompt.event == .wait else { return translate("guidance.transit.voice.\(prompt.event.rawValue)", ["line": line, "stop": prompt.stop]) }
        let board = if let direction = prompt.direction?.nilIfEmpty {
            translate("guidance.transit.voice.boardSigned", ["line": line, "direction": direction])
        } else if let headsign = prompt.headsign?.nilIfEmpty {
            translate("guidance.transit.voice.boardToward", ["line": line, "headsign": headsign])
        } else {
            translate("guidance.transit.voice.board", ["line": line])
        }
        return prompt.boarding.map { "\(board). \(boardingCueText($0, translate: translate))" } ?? board
    }

    public static func text(_ announcement: Announcement, metric: Bool, translate: Translator = appTranslate) -> String {
        let inline = InstructionText.inline
        func distance(_ meters: Double) -> String { spokenDistance(meters, metric: metric, translate: translate) }
        switch announcement {
        case .start(let start):
            let action = if let step = start.step, step.instruction.kind != .straight {
                maneuverPhrase(step.instruction, translate)
            } else if let road = start.road {
                translate("guidance.voice.headOn", ["heading": heading(start.heading, translate), "road": road])
            } else {
                translate("guidance.voice.head", ["heading": heading(start.heading, translate)])
            }
            guard let then = start.then else { return action }
            let next = translate("guidance.voice.in", [
                "distance": distance(then.startDistance), "action": inline(maneuverPhrase(then.instruction, translate)),
            ])
            return translate("guidance.voice.then", ["action": action, "next": inline(next)])
        case .reroute:
            return translate("guidance.voice.rerouting", [:])
        case .turnAround(let cardinal, let road):
            let named = heading(cardinal, translate)
            guard let road else { return translate("guidance.voice.turnAround", ["heading": named]) }
            return translate("guidance.voice.turnAroundOn", ["heading": named, "road": road])
        case .handoff(let handoff):
            return handoffText(handoff, translate: translate)
        case .stationStep(let text):
            return text
        case .transit(let prompt):
            return transitText(prompt, translate)
        case .vehicleQuestion(let vehicle):
            return translate("guidance.transit.whichVehicle.\(vehicle)", [:])
        case .dockSwitch(let station):
            return translate("guidance.docks.voice.switched", ["station": station])
        case .hazard(let hazard, _):
            return translate("guidance.voice.hazards.\(hazard.kind)", [:])
        case .arrived(let side):
            guard let side else { return translate("guidance.voice.arrived", [:]) }
            return translate("guidance.voice.arrivedSide.\(side.rawValue)", [:])
        case .arrive(let meters, let side):
            guard let side else { return translate("guidance.voice.arrive", ["distance": distance(meters)]) }
            return translate("guidance.voice.arriveSide.\(side.rawValue)", ["distance": distance(meters)])
        case .maneuver(let prompt):
            if prompt.phase == .continue {
                let length = distance(prompt.distance)
                guard let road = prompt.step.instruction.road else { return translate("guidance.voice.continue", ["distance": length]) }
                return translate("guidance.voice.continueOn", ["road": road, "distance": length])
            }
            let action = maneuverPhrase(prompt.step.instruction, translate)
            guard prompt.phase == .now else {
                return translate("guidance.voice.in", ["distance": distance(prompt.distance), "action": inline(action)])
            }
            let spoken = prompt.then.map {
                translate("guidance.voice.then", ["action": action, "next": inline(maneuverPhrase($0.instruction, translate))])
            } ?? action
            return prompt.pedestrians ? translate("guidance.voice.watchPedestrians", ["action": spoken]) : spoken
        }
    }

    private static let turnKinds: Set<ManeuverKind> = [.left, .right, .slightLeft, .slightRight, .sharpLeft, .sharpRight, .uturn, .keepLeft, .keepRight]

    /// The prompt at a maneuver minus what the warning before it already said: the bare turn ("Turn left") in place of
    /// the sentence heard, or nil for nothing. `own` is the prompt without the maneuver chained after it.
    public static func unrepeated(_ text: String, own: String, said: String?, kind: ManeuverKind,
                                  translate: Translator = appTranslate) -> String? {
        guard let said, said.lowercased().contains(InstructionText.inline(own).lowercased()), text.hasPrefix(own) else { return text }
        let rest = String(text.dropFirst(own.count))
        if turnKinds.contains(kind) {
            let bare = translate("guidance.voice.maneuvers.\(kind.rawValue)", [:])
            if bare != own { return bare + rest }
        }
        // A chained maneuver can't be said without the one before it.
        return rest.isEmpty ? nil : text
    }
}
