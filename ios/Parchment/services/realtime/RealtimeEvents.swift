import Foundation
import OSLog
import ParchmentKit

/// Port of `realtime-events.ts`: owner → event → handler. Handlers live beside the store they update,
/// and run in registration order, on the main actor, in frame order.
final class RealtimeEvents {
    static let shared = RealtimeEvents()

    /// Throwing is logged and doesn't stop the other owners. Async work is a `Task` the handler owns.
    typealias Handler = (JSONValue) throws -> Void

    /// Fired by the client after every reopen, so owners can catch up on what they missed.
    static let reconnected = "realtime:reconnected"

    private var owners: [(owner: String, handlers: [String: Handler])] = []
    private let log = Logger(subsystem: "app.parchment", category: "realtime")

    /// Replaces the owner's whole map, keeping its place in the order.
    func register(_ owner: String, _ handlers: [String: Handler]) {
        if let index = owners.firstIndex(where: { $0.owner == owner }) {
            owners[index].handlers = handlers
        } else {
            owners.append((owner, handlers))
        }
    }

    func unregister(_ owner: String) {
        owners.removeAll { $0.owner == owner }
    }

    var registeredOwners: [String] { owners.map(\.owner) }

    /// An event nobody handles is a no-op.
    func dispatch(_ event: String, _ payload: JSONValue) {
        for (owner, handlers) in owners {
            guard let handler = handlers[event] else { continue }
            do {
                try handler(payload)
            } catch {
                log.error("\(owner, privacy: .public) handler for \(event, privacy: .public) threw: \(error.localizedDescription, privacy: .public)")
            }
        }
    }
}

/// The events the server sends, from the catalogue in 13a. Owners use these names; nothing else does.
nonisolated enum RealtimeEvent {
    static let catalogue = [
        "collection:created", "collection:updated", "collection:deleted", "collection:archive-changed",
        "collection:rotated", "collection:scheme-changed", "collection:public-link-changed",
        "encrypted-point:created", "encrypted-point:updated", "encrypted-point:deleted",
        "bookmark:created", "bookmark:updated", "bookmark:deleted", "bookmark:unlinked",
        "share:created", "share:revoked", "share:role-updated", "share:envelope-updated",
        "incoming-share:accepted", "incoming-share:rejected", "incoming-share:deleted",
        "friendship:created", "friendship:removed",
        "friend-invitation:created", "friend-invitation:rejected", "friend-invitation:cancelled",
        "user:profile-updated", "location:updated", "location:cleared",
        "preferences:updated",
        "integration:updated", "integration:degraded", "integration:recovered",
        "subscription:updated", "transit:vehicles",
        "device:updated", "device:removed", "device:primary-changed", "location:requested",
        "location-share:changed", "location-settings:changed",
    ]
}
