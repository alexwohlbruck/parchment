import Foundation

// The system prompts a Start tap runs (14e "Asking for permission"): only those still undecided, never Always (18d's).

nonisolated enum LocationGrant: Equatable, Sendable {
    case undecided, denied, whenInUse, always
}

nonisolated enum GuidancePermissionStep: Equatable, Sendable {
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
    static func steps(grant: LocationGrant, precise: Bool) -> [GuidancePermissionStep] {
        switch grant {
        case .denied: []
        case .undecided: [.requestLocation, .requestPrecise]
        case .whenInUse, .always: precise ? [] : [.requestPrecise]
        }
    }

    /// Whether guidance can start once the steps have run.
    static func outcome(grant: LocationGrant, precise: Bool) -> GuidancePermissionOutcome {
        switch grant {
        case .undecided, .denied: .denied
        case .whenInUse, .always: precise ? .start : .approximate
        }
    }
}
