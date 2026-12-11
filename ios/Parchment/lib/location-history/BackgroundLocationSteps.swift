import Foundation

/// The shared background location flow's step choice (18d): only the steps still undecided run, and the system's
/// prompt is the first thing shown.
nonisolated enum BackgroundLocationSteps {
    enum Reason: String, Sendable { case recording, sharing }

    enum Authorization: Sendable { case notDetermined, whenInUse, always, denied }

    enum Motion: Sendable { case notDetermined, allowed, denied }

    enum Step: Equatable, Sendable {
        /// iOS's Always prompt, or its When In Use prompt when location was never asked.
        case requestAlways
        /// Always can only be changed in Settings now.
        case settings
        case precise
        case motion
        case done
    }

    static func next(_ authorization: Authorization, alwaysAsked: Bool, precise: Bool, motion: Motion, reason: Reason) -> Step {
        switch authorization {
        case .denied: return .settings
        case .notDetermined: return .requestAlways
        case .whenInUse: return alwaysAsked ? .settings : .requestAlways
        case .always:
            if !precise && reason == .recording { return .precise }
            if reason == .recording && motion == .notDetermined { return .motion }
            return .done
        }
    }
}
