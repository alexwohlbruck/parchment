import Foundation
import ParchmentKit

nonisolated struct RichSource {
    var route: NavRoute
    /// The traveller's route distance and speed when the prompt is spoken.
    var from: Double
    var speed: Double
    /// Lane plans by step index.
    var lanes: [Int: LanePlan] = [:]
    /// The destination is the traveller's saved home.
    var home = false
    var destinationSide: RoadSide?
}

/// The web's `lib/guidance/instructions/rich-announcement.ts`: rich words for the prompts the announcer raises, where the
/// route has more to say than the standard phrasing.
nonisolated enum RichAnnouncement {
    /// Actions at something the traveller can see, which places them as a landmark would.
    private static let seen: Set<ActionKind> = [.crosswalk, .stairs, .escalator, .elevator, .station, .passage, .ramp]

    private static func instruction(_ source: RichSource, _ step: NavStep, then: NavStep?) -> RichInstruction {
        let context = InstructionContext(from: source.from, speed: source.speed, lanes: source.lanes[step.index], destinationSide: source.destinationSide)
        let first = RichInstructions.instruction(source.route, step, context)
        guard let then else { return first }
        let next = RichInstructions.instruction(source.route, then, InstructionContext(from: step.startDistance, speed: source.speed, lanes: source.lanes[then.index]))
        return RichInstructions.chained(first, next, gap: then.startDistance - step.startDistance, speed: source.speed)
    }

    /// A landmark already says where the action is, so a distance on top of it only repeats that.
    private static func placed(_ instruction: RichInstruction) -> Bool {
        instruction.anchor != nil || seen.contains(instruction.action.kind) || instruction.crossing?.first == true
    }

    private static func walking(_ source: RichSource, _ step: NavStep) -> Bool {
        GuidanceDisplay.travelMode(source.route, step.startDistance) == "walking"
    }

    /// One distance per prompt: how far to push the bike is said only where the lead distance isn't.
    private static func ahead(_ source: RichSource, _ instruction: RichInstruction, _ step: NavStep, distance: Double, metric: Bool,
                              _ translate: @escaping Translator) -> String {
        let words: DistanceWords = { Phrases.spokenDistance($0, metric: metric, translate: translate) }
        if placed(instruction) { return InstructionText.voiceText(instruction, distance: words, translate: translate) }
        let text = InstructionText.inline(InstructionText.voiceText(instruction, translate: translate))
        if walking(source, step), let blocks = Blocks.to(source.route, from: step.startDistance - distance, step) {
            return translate("guidance.rich.inBlocks", ["n": blocks, "action": text])
        }
        return translate("guidance.voice.in", ["distance": words(distance), "action": text])
    }

    /// On foot, "Continue on Sterling Place for 6 blocks", or the distance where blocks can't be counted.
    private static func continueText(_ source: RichSource, _ step: NavStep, distance: Double, metric: Bool, _ translate: Translator) -> String? {
        guard walking(source, step) else { return nil }
        let road = step.index > 0 ? source.route.steps[step.index - 1].instruction.road : nil
        if let blocks = Blocks.to(source.route, from: step.startDistance - distance, step) {
            guard let road else { return translate("guidance.rich.continueBlocksUnnamed", ["n": blocks]) }
            return translate("guidance.rich.continueBlocks", ["road": road, "n": blocks])
        }
        let length = Phrases.spokenDistance(distance, metric: metric, translate: translate)
        guard let road else { return translate("guidance.voice.continue", ["distance": length]) }
        return translate("guidance.voice.continueOn", ["road": road, "distance": length])
    }

    /// Rich words for `announcement`, or nil to hand back to the standard phrasing.
    static func text(_ announcement: Announcement, _ source: RichSource, metric: Bool, translate: @escaping Translator = appTranslate) -> String? {
        let words: DistanceWords = { Phrases.spokenDistance($0, metric: metric, translate: translate) }
        switch announcement {
        case .maneuver(let prompt):
            if prompt.phase == .continue { return continueText(source, prompt.step, distance: prompt.distance, metric: metric, translate) }
            let rich = instruction(source, prompt.step, then: prompt.then)
            if prompt.phase != .now { return ahead(source, rich, prompt.step, distance: prompt.distance, metric: metric, translate) }
            let text = InstructionText.voiceText(rich, lanes: false, distance: words, translate: translate)
            return prompt.pedestrians ? translate("guidance.voice.watchPedestrians", ["action": text]) : text
        case .start(let start):
            let opening = if let step = start.step, step.instruction.kind != .straight {
                instruction(source, step, then: nil)
            } else {
                RichInstructions.departure(source.route, start.step)
            }
            let text = InstructionText.voiceText(opening, lanes: false, distance: words, translate: translate)
            guard let then = start.then else { return text }
            let later = ahead(source, instruction(source, then, then: nil), then, distance: then.startDistance, metric: metric, translate)
            return translate("guidance.voice.then", ["action": text, "next": InstructionText.inline(later)])
        case .hazard(let hazard, _):
            guard hazard.kind == "dismount",
                  let dismount = Dismounts.at(source.route, from: hazard.startDistance - 1, to: hazard.startDistance + 1) else { return nil }
            return InstructionText.dismountText(dismount, distance: words, translate: translate)
        case .arrived(let side):
            guard source.home else { return nil }
            return InstructionText.voiceText(RichInstruction(action: .arrive(side: side, home: true), maneuver: .arrive), translate: translate)
        case .turnAround(let cardinal, let road):
            let heading = translate("guidance.voice.headings.\(cardinal.rawValue)", [:])
            guard let road else { return translate("guidance.rich.turnAround", ["heading": heading]) }
            return translate("guidance.rich.turnAroundAlong", ["heading": heading, "road": road])
        default:
            return nil
        }
    }

    /// The standard phrasing, with the lanes to use ahead of a turn.
    static func standardText(_ announcement: Announcement, lanes: [Int: LanePlan], metric: Bool, translate: Translator = appTranslate) -> String {
        let text = Phrases.text(announcement, metric: metric, translate: translate)
        guard let prompt = announcement.maneuver, prompt.phase != .now,
              let plan = lanes[prompt.step.index], let hint = Lanes.laneHint(plan) else { return text }
        let which = translate("guidance.voice.lanes.\(hint.side.rawValue)\(hint.count > 1 ? "Many" : "")", ["n": hint.count])
        return translate("guidance.voice.useLanes", ["lanes": which, "action": text])
    }

    /// What to say: rich guidance for premium travellers where it has more to say, else the standard phrasing.
    static func speech(_ announcement: Announcement, _ source: RichSource, premium: Bool, metric: Bool, translate: @escaping Translator = appTranslate) -> String {
        // Keep both decisions, omitting a sidewalk name inferred from the road beside it.
        if let prompt = announcement.maneuver, prompt.phase == .now, !prompt.pedestrians, let then = prompt.then,
           let road = then.instruction.streetName, !road.isEmpty {
            let step = prompt.step, route = source.route
            let a = step.startDistance, b = then.startDistance
            if route.segments.indices.contains(step.segmentIndex), ["cycling", "biking"].contains(route.segments[step.segmentIndex].mode),
               step.segmentIndex == then.segmentIndex, [.left, .right].contains(step.instruction.kind),
               step.instruction.kind == then.instruction.kind, b > a, b - a <= 25,
               step.instruction.streetNameSource == "geometry", then.instruction.streetNameSource == nil,
               step.instruction.destination == nil, then.instruction.destination == nil, step.crossing == nil, then.crossing == nil,
               !route.hazards.contains(where: { $0.startDistance >= a - 1 && $0.startDistance <= b + 2 }) {
                let edges = route.edges.filter { $0.startDistance < b + 2 && $0.endDistance > a + 0.5 }
                if !edges.isEmpty, edges.allSatisfy({
                    ["cycleway", "path", "footway"].contains($0.roadClass ?? "") && $0.getOffBike != true &&
                        $0.passage == nil && ($0.crossing == nil || $0.crossing == "missing")
                }) {
                    return translate("guidance.rich.pathTurns.\(step.instruction.kind.rawValue)", ["road": road])
                }
            }
        }
        return (premium ? text(announcement, source, metric: metric, translate: translate) : nil)
            ?? standardText(announcement, lanes: source.lanes, metric: metric, translate: translate)
    }
}
