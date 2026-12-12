import Foundation

/// The web's `lib/guidance/relocation.ts`. A fix the traveller can't have reached is a glitch until a run of good,
/// mutually consistent fixes over several seconds says the estimate is wrong.
public nonisolated struct RelocationVote: Sendable {
    private static let relocateFixes = 5
    private static let relocateSpanSec = 4.0
    private static let agreementMargin = 10.0

    private var run: [Fix] = []

    /// Adds an implausible fix; true once the run of them is strong enough to move to.
    public mutating func offer(_ fix: Fix, maxSpeed: Double) -> Bool {
        if let last = run.last, !Self.agree(last, fix, maxSpeed: maxSpeed) { run = [] }
        run.append(fix)
        guard let first = run.first else { return false }
        return run.count >= Self.relocateFixes && fix.t - first.t >= Self.relocateSpanSec
    }

    public mutating func reset() {
        run = []
    }

    private static func agree(_ a: Fix, _ b: Fix, maxSpeed: Double) -> Bool {
        let dt = b.t - a.t
        guard dt > 0 else { return false }
        return Geodesy.distanceMeters(a.position, b.position) - a.accuracy - b.accuracy <= maxSpeed * dt + agreementMargin
    }
}
