import Foundation

/// Guidance places the camera with a jump every frame, and the engine reports each jump as a move that came to rest.
/// This treats the jumps as one move, which rests `settle` seconds after the last of them.
nonisolated struct GuidedMove {
    var settle: TimeInterval = 0.25
    private var lastJump: TimeInterval?

    mutating func jumped(at now: TimeInterval) {
        lastJump = now
    }

    /// Seconds from `now` until the move may rest; 0 once no jump is recent.
    func restsIn(at now: TimeInterval) -> TimeInterval {
        lastJump.map { max($0 + settle - now, 0) } ?? 0
    }
}
