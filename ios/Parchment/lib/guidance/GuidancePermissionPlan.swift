import Foundation

// The one permission flow a Start tap runs (14e "Asking for permission"): only the steps still undecided, and never
// Always, which belongs to 18d's flow.

nonisolated enum LocationGrant: Equatable, Sendable {
    case undecided, denied, whenInUse, always
}

nonisolated enum GuidancePermissionStep: Equatable, Sendable {
    /// Once per install, before the first system prompt it precedes.
    case explainer
    case requestLocation
    case requestPrecise
}

nonisolated enum GuidancePermissionOutcome: Equatable, Sendable {
    case start
    case denied
    case approximate
}

nonisolated enum GuidancePermissionPlan {
    /// The steps to run before Start, in order.
    static func steps(grant: LocationGrant, precise: Bool, explainerSeen: Bool) -> [GuidancePermissionStep] {
        var steps: [GuidancePermissionStep] = []
        switch grant {
        case .denied: return []
        case .undecided: steps = [.requestLocation, .requestPrecise]
        case .whenInUse, .always: if !precise { steps = [.requestPrecise] }
        }
        if steps.contains(.requestLocation), !explainerSeen { steps.insert(.explainer, at: 0) }
        return steps
    }

    /// Whether guidance can start once the steps have run.
    static func outcome(grant: LocationGrant, precise: Bool) -> GuidancePermissionOutcome {
        switch grant {
        case .undecided, .denied: .denied
        case .whenInUse, .always: precise ? .start : .approximate
        }
    }
}
