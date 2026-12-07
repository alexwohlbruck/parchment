import Foundation

/// `integrations-realtime.ts`: an integration changed on the server, so the configured list is refetched.
enum IntegrationsRealtime {
    static let owner = "integrations"

    static func register(events: RealtimeEvents = .shared, layers: LayersStore = .shared) {
        let refetch: RealtimeEvents.Handler = { _ in Task { await layers.refreshConfiguredIntegrations() } }
        events.register(owner, [
            "integration:updated": refetch,
            RealtimeEvents.reconnected: refetch,
        ])
    }
}
