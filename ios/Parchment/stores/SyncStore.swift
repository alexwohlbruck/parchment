import Foundation
import Observation

/// The queue's state for the UI (Offline maps adds the pending-changes sheet and badge), and its door:
/// features enqueue through here.
@Observable
final class SyncStore: AccountScoped {
    static let shared = SyncStore()

    private(set) var entries: [QueuedMutation] = []
    private(set) var isFlushing = false

    var pending: [QueuedMutation] { entries.filter { $0.status != .failed } }
    var failed: [QueuedMutation] { entries.filter { $0.status == .failed } }
    var hasWork: Bool { !entries.isEmpty }

    @ObservationIgnored private var queue: MutationQueue?
    @ObservationIgnored private let registry: MutationRegistry
    @ObservationIgnored private let isOffline: () -> Bool

    init(registry: MutationRegistry = .shared, isOffline: @escaping () -> Bool = { ConnectivityService.shared.isOffline }) {
        self.registry = registry
        self.isOffline = isOffline
    }

    enum SyncError: Error { case noAccount }

    func open(_ account: AccountSession) async {
        guard let queue = try? await MutationQueue.open(account, registry: registry, isOffline: isOffline) else { return }
        self.queue?.stop()
        self.queue = queue
        queue.onChange = { [weak self, weak queue] in
            guard let self, let queue, self.queue === queue else { return }
            entries = queue.entries
            isFlushing = queue.isFlushing
        }
        entries = queue.entries
        if queue.hasPending { flush() }
    }

    /// Unsynced writes go with the account, as on the web.
    func close() {
        queue?.stop()
        queue = nil
        entries = []
        isFlushing = false
    }

    @discardableResult
    func enqueue(_ type: String, payload: JSONValue, label: String) async throws -> String {
        guard let queue else { throw SyncError.noAccount }
        return try await queue.enqueue(type, payload: payload, label: label)
    }

    @discardableResult
    func enqueueLatest(_ type: String, key: String, payload: JSONValue, label: String) async throws -> String {
        guard let queue else { throw SyncError.noAccount }
        return try await queue.enqueueLatest(type, key: key, payload: payload, label: label)
    }

    /// On reconnecting, on foreground, and when an account opens with work waiting.
    func flush() {
        guard let queue, !isOffline() else { return }
        Task { await queue.flush() }
    }

    func cancel(_ id: String) async { await queue?.cancel(id) }
    func retry(_ id: String) async { await queue?.retry(id) }
    func dismiss(_ id: String) async { await queue?.dismiss(id) }
    func hasPendingFor(_ entityId: String) -> Bool { queue?.hasPendingFor(entityId) ?? false }
    func cancelPendingCreate(_ type: String, entityId: String) async -> Bool {
        await queue?.cancelPendingCreate(type, entityId: entityId) ?? false
    }
}
