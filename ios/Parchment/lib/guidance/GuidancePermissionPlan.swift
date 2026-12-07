import Foundation

// The one permission flow a Start tap runs (14e "Asking for permission"): only the steps still undecided, and never
// Always, which belongs to 18d's flow.

nonisolated enum LocationGrant: Equatable, Sendable {
    case undecided, denied, whenInUse, always
}

nonisolated enum GuidancePermissionStep: Equatable, Sendable {
    /// Once per install, on the first Start, whatever the grant.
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
        var steps: [GuidancePermissionStep] = explainerSeen ? [] : [.explainer]
        switch grant {
        case .denied: break
        case .undecided: steps += [.requestLocation, .requestPrecise]
        case .whenInUse, .always: if !precise { steps.append(.requestPrecise) }
        }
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
