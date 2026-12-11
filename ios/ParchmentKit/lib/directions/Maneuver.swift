import Foundation

// The web's lib/directions/maneuver.ts and maneuver-icon.ts: a turn's kind, and its arrow drawn for a 24 × 24 box
// travelling up, left variants mirroring the right ones.

public nonisolated enum ManeuverKind: String, CaseIterable, Sendable {
    case straight
    case slightLeft = "slight-left", slightRight = "slight-right"
    case left, right
    case sharpLeft = "sharp-left", sharpRight = "sharp-right"
    case keepLeft = "keep-left", keepRight = "keep-right"
    case uturn, roundabout, arrive, board

    /// The type says what a maneuver is and the modifier which way; a keep is a slight `continue`.
    public init(type: String, modifier: String?) {
        if type == "board" { self = .board; return }
        if type == "destination" { self = .arrive; return }
        if type == "roundabout" { self = .roundabout; return }
        if modifier == "u-turn" { self = .uturn; return }
        let modifier = modifier ?? ""
        let side = modifier.contains("left") ? "left" : modifier.contains("right") ? "right" : nil
        guard let side else { self = .straight; return }
        let name = if type == "continue" && modifier.hasPrefix("slight") {
            "keep-\(side)"
        } else if modifier.hasPrefix("sharp") {
            "sharp-\(side)"
        } else if modifier.hasPrefix("slight") {
            "slight-\(side)"
        } else {
            side
        }
        self = ManeuverKind(rawValue: name) ?? .straight
    }
}

public nonisolated struct ManeuverGlyph: Equatable, Sendable {
    public var d: String
    /// The way not taken at a fork, drawn faintly behind the arrow.
    public var faint: String?
    public var mirrored: Bool
}

public nonisolated enum ManeuverIcon {
    public static let stroke = 2.4
    public static let faintOpacity = 0.3

    private static let paths: [String: String] = [
        "straight": "M12 21V4M8 8l4-4 4 4",
        "slight-right": "M9 21v-6.5l7.5-7.5M11 7h5.5v5.5",
        "right": "M7 21v-8a4 4 0 0 1 4-4h9M15 4l5 5-5 5",
        "sharp-right": "M6 21V9a3 3 0 0 1 5.1-2.1L18.5 14.3M18.5 8.3v6h-6",
        "keep-right": "M9 21v-6.5l7.5-7.5M11 7h5.5v5.5",
        "uturn": "M16 21V10a5 5 0 0 0-10 0v6M2.5 13 6 16.5 9.5 13",
        "roundabout": "M16 10a4 4 0 1 1-8 0 4 4 0 0 1 8 0ZM12 21v-7M15.5 7.5 20 3M16 3h4v4",
        "arrive": "M6 21V4M6 4h10l-2 4 2 4H6",
        "board": "M8 3h8a3 3 0 0 1 3 3v8a3 3 0 0 1-3 3H8a3 3 0 0 1-3-3V6a3 3 0 0 1 3-3ZM5 10h14M9 21l1.5-4M15 21l-1.5-4",
    ]

    private static let faint: [String: String] = ["keep-right": "M9 14.5V4"]

    public static func glyph(_ kind: ManeuverKind) -> ManeuverGlyph {
        let mirrored = kind == .left || kind.rawValue.hasSuffix("-left")
        let key = kind == .left ? "right" : kind.rawValue.replacingOccurrences(of: "-left", with: "-right")
        return ManeuverGlyph(d: paths[key] ?? paths["straight"]!, faint: faint[key], mirrored: mirrored)
    }
}
