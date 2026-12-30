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
    /// Where a roundabout's exit number is centred, in the 24-unit box.
    public var label = (x: 12.0, y: 10.0)

    public static func == (a: ManeuverGlyph, b: ManeuverGlyph) -> Bool {
        a.d == b.d && a.faint == b.faint && a.mirrored == b.mirrored && a.label == b.label
    }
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

    /// A roundabout drawn to its shape, else the kind's arrow; U-turns swing the way the traffic does.
    public static func glyph(_ kind: ManeuverKind, roundabout: RoundaboutShape? = nil, drivingSide: DrivingSide = .right) -> ManeuverGlyph {
        if kind == .roundabout, let roundabout { return self.roundabout(roundabout) }
        let mirrored = kind == .left || kind.rawValue.hasSuffix("-left") || (kind == .uturn && drivingSide == .left)
        let key = kind == .left ? "right" : kind.rawValue.replacingOccurrences(of: "-left", with: "-right")
        return ManeuverGlyph(d: paths[key] ?? paths["straight"]!, faint: faint[key], mirrored: mirrored)
    }

    private static let roundaboutCenter = (x: 12.0, y: 11.0)
    private static let ringRadius = 4.5
    private static let armReach = 9.5
    /// Exits are drawn no closer to the way in than this, so a U-turn's arm stays clear of the entry.
    private static let widestExit = 150.0

    /// The way in from the bottom, the part of the circle driven, and the exit arm with its head; the rest of the circle
    /// faint. Right-hand traffic goes round anticlockwise.
    static func roundabout(_ shape: RoundaboutShape) -> ManeuverGlyph {
        let (cx, cy) = roundaboutCenter
        let clockwise = shape.drivingSide == .left
        var exit = Roundabouts.normalized(shape.exitAngle)
        if abs(exit) > widestExit { exit = clockwise ? widestExit : -widestExit }
        let radians = exit * .pi / 180
        let (dx, dy) = (sin(radians), -cos(radians))
        let ringExit = (x: cx + ringRadius * dx, y: cy + ringRadius * dy)
        let tip = (x: cx + armReach * dx, y: cy + armReach * dy)
        let swept = clockwise ? exit + 180 : 180 - exit
        let large = swept > 180 ? 1 : 0
        let sweep = clockwise ? 1 : 0
        let head = 3.5, spread = 40 * Double.pi / 180
        let back = atan2(-dy, -dx)
        let wing = { (side: Double) in (x: tip.x + head * cos(back + side * spread), y: tip.y + head * sin(back + side * spread)) }
        let (w1, w2) = (wing(1), wing(-1))
        let f = { (v: Double) in String(format: "%.2f", v) }
        let entry = cy + ringRadius
        let d = "M\(f(cx)) 22V\(f(entry))A\(f(ringRadius)) \(f(ringRadius)) 0 \(large) \(sweep) \(f(ringExit.x)) \(f(ringExit.y))"
            + "L\(f(tip.x)) \(f(tip.y))M\(f(w1.x)) \(f(w1.y))L\(f(tip.x)) \(f(tip.y))L\(f(w2.x)) \(f(w2.y))"
        let ring = "M\(f(cx - ringRadius)) \(f(cy))a\(f(ringRadius)) \(f(ringRadius)) 0 1 0 \(f(2 * ringRadius)) 0a\(f(ringRadius)) \(f(ringRadius)) 0 1 0 \(f(-2 * ringRadius)) 0"
        return ManeuverGlyph(d: d, faint: ring, mirrored: false, label: roundaboutCenter)
    }
}
