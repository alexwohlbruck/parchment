import Foundation
import ParchmentKit

/// What the phone sends the watch about a guidance route beyond each state (31c): the steps still ahead, the map
/// around the position, and when a turn should tap the wrist through the Live Activity.
nonisolated enum WatchGuidanceSync {
    /// The map is redrawn on a new step, no sooner than this after the last one…
    static let stepGap: TimeInterval = 5
    /// …and otherwise this often.
    static let mapGap: TimeInterval = 30

    static func steps(_ steps: [NavStep], after index: Int) -> [WatchRoute.Step] {
        steps.filter { $0.index > index }.map {
            WatchRoute.Step(id: $0.index, maneuver: $0.instruction.kind.rawValue, text: $0.instruction.text, distance: $0.instruction.distance)
        }
    }

    static func needsMap(step: Int, lastStep: Int?, lastAt: Date, now: Date) -> Bool {
        let gap = now.timeIntervalSince(lastAt)
        return step != lastStep ? gap >= stepGap : gap >= mapGap
    }

    /// The watch app can't tap the wrist from the background, so the phone's Live Activity alerts for the turn, the
    /// get-off and the arrival, unless the watch app is in front and taps itself. The get-off already alerts while
    /// the phone app is in the background.
    static func alertsWrist(_ cue: WatchGuidanceState.Cue, haptics: Bool, watchActive: Bool, phoneInBackground: Bool) -> Bool {
        guard haptics, !watchActive else { return false }
        switch cue.kind {
        case .now, .arrive: return true
        case .getOff: return !phoneInBackground
        case .prepare, .reroute: return false
        }
    }
}
