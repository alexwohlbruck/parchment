import Foundation

// The plain parts of the web's `lib/guidance/instructions/instruction-text.ts`: a step in words, and what the banner
// names. Rich instructions (premium guidance) add their own title through `bannerRoad`'s `richTitle`.

/// The app's `t`, injected so phrase builders can be tested against a fixed catalogue.
public typealias Translator = (_ key: String, _ args: [String: Any]) -> String

public nonisolated func appTranslate(_ key: String, _ args: [String: Any]) -> String {
    t(key, args)
}

nonisolated extension StationSteps {
    /// The step types station guidance adds, each spoken by its own `guidance.voice.maneuvers` key.
    public static let types: Set<String> = ["enterStation", "exitStation", "escalator", "elevator", "stairs"]
}

public nonisolated enum InstructionText {
    /// An action read mid-sentence: "In 500 feet, turn right".
    public static func inline(_ text: String) -> String {
        guard let first = text.first else { return text }
        return first.lowercased() + text.dropFirst()
    }

    /// A step in the router's words, or in ours where merging steps left it none.
    public static func stepText(_ instruction: NavInstruction, translate: Translator = appTranslate) -> String {
        if !instruction.text.isEmpty { return instruction.text }
        if StationSteps.types.contains(instruction.type) { return translate("guidance.voice.maneuvers.\(instruction.type)", [:]) }
        let action = translate("guidance.voice.maneuvers.\(instruction.kind.rawValue)", [:])
        guard let road = instruction.road else { return action }
        return translate("guidance.voice.onto", ["action": action, "road": road])
    }

    /// What the banner names under the distance: the destination on arrival, else the road or the maneuver.
    public static func bannerRoad(_ step: NavInstruction, richTitle: String? = nil, destination: String?, translate: Translator = appTranslate) -> String {
        if step.kind == .arrive { return destination?.nilIfEmpty ?? translate("guidance.banner.arrive", [:]) }
        if let richTitle { return richTitle }
        return step.road ?? stepText(step, translate: translate)
    }
}

nonisolated extension NavInstruction {
    /// The road's name, else its number; JavaScript's `streetName || streetRef`.
    public var road: String? {
        streetName?.nilIfEmpty ?? streetRef?.nilIfEmpty
    }
}
