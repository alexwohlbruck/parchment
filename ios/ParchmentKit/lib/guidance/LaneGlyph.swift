import Foundation

/// One arrow of a lane, as an SVG path for a 24×24 box.
public nonisolated struct LaneStroke: Equatable, Sendable {
    public var arrow: LaneArrow
    public var d: String
    /// Drawn flipped horizontally: left arrows reuse the right-hand drawings.
    public var mirrored: Bool
    public var lit: Bool
}

/// The web's `lib/guidance/lane-glyph.ts`.
public nonisolated enum LaneGlyph {
    // Drawn for a 24×24 box from one shared stem.
    public static let paths: [LaneArrow: String] = [
        .through: "M12 21V4M8 8l4-4 4 4",
        .right: "M12 21v-3.5a4.5 4.5 0 0 1 4.5-4.5H20M17 9.5l3.5 3.5-3.5 3.5",
        .slightRight: "M12 21v-4l6.5-6.5M14 10.5h4.5V15",
        .uturn: "M12 21V10a3.5 3.5 0 0 0-7 0v5M2.5 12.5 5 15l2.5-2.5",
    ]

    /// One lane's arrows as strokes off a shared stem, the ones the maneuver uses lit and drawn last.
    public static func laneStrokes(_ lane: Lane, _ kind: ManeuverKind) -> [LaneStroke] {
        let used = lane.valid ? Lanes.arrowsUsed(lane.arrows, kind) : []
        let lit = lane.valid && used.isEmpty ? lane.arrows : used
        let strokes = lane.arrows.map { arrow in
            let mirrored = arrow == .left || arrow == .slightLeft
            let drawn: LaneArrow = arrow == .left ? .right : arrow == .slightLeft ? .slightRight : arrow
            return LaneStroke(arrow: arrow, d: paths[drawn] ?? "", mirrored: mirrored, lit: lit.contains(arrow))
        }
        return strokes.filter { !$0.lit } + strokes.filter(\.lit)
    }
}
