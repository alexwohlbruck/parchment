import CoreGraphics
import Foundation

/// How a map tool places points (`placement-mode.ts`): under a fixed centre crosshair, or where the pointer clicks.
nonisolated enum PlacementMode: Sendable {
    case crosshair, tap

    /// The input behind a gesture, from `UITouch.type`.
    enum Input: Sendable { case touch, pencil, pointer }

    struct Media: Sendable {
        /// A mouse or trackpad is attached.
        var anyFine: Bool
        /// The primary input is a finger.
        var primaryCoarse: Bool
    }

    /// A pencil places as imprecisely as a finger once the hand covers the spot, so it counts as touch.
    static func `for`(_ input: Input?, media: Media) -> PlacementMode {
        switch input {
        case .touch, .pencil: return .crosshair
        case .pointer: return .tap
        case nil: break
        }
        if !media.anyFine { return .crosshair }
        return media.primaryCoarse ? .crosshair : .tap
    }

    /// Where the crosshair sits: the centre of the map left visible around the status bar and whatever covers it.
    static func crosshairPoint(in visible: CGRect) -> CGPoint {
        CGPoint(x: visible.midX, y: visible.origin.y + max(visible.size.height, 0) / 2)
    }
}
