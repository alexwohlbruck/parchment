/// What the Timeline can show. A link opened on a cold start arrives before the integrations do, so their
/// absence only means "no tracker" once they've settled.
nonisolated enum TimelineGate: Equatable, Sendable {
    case locked, waiting, noIntegration, open

    static func of(hasAccess: Bool, integrationsSettled: Bool, locationHistoryActive: Bool) -> TimelineGate {
        if !hasAccess { return .locked }
        if locationHistoryActive { return .open }
        return integrationsSettled ? .noIntegration : .waiting
    }
}
