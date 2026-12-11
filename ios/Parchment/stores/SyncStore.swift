import Foundation
import Observation
import ParchmentKit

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
    /// The Pending changes sheet, opened from the chip or the failure banner's Review.
    var reviewOpen = false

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
            let failedBefore = Set(failed.map(\.id))
            entries = queue.entries
            isFlushing = queue.isFlushing
            announceFailures(since: failedBefore)
            if entries.isEmpty { reviewOpen = false }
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

    /// Runs `online`, or `offline` (which applies locally and enqueues) when there's no connection or the call dies
    /// on the network; any other failure throws as before.
    func queueing<T>(online: () async throws -> T, offline: () async throws -> T) async rethrows -> T {
        if isOffline() { return try await offline() }
        do {
            return try await online()
        } catch where error.networkErrorKind.isRetriable {
            return try await offline()
        }
    }

    /// One banner at a time for writes the server refused, the newest replacing it, with Review.
    private func announceFailures(since before: Set<String>) {
        let fresh = failed.filter { !before.contains($0.id) }
        guard let last = fresh.last else { return }
        let text = failed.count > 1 ? t("offline.sync.failedManyToast", ["count": failed.count]) : t("offline.sync.failedToast", ["label": last.label])
        BannerStore.shared.show(text, systemImage: "exclamationmark.triangle.fill", actions: [
            .init(title: String(localized: "offline.sync.reviewAction")) { [weak self] in self?.reviewOpen = true },
        ])
    }

    /// The chip's words: offline, reconnecting, syncing, failed, else pending (`SyncStatus.vue`).
    func chipLabel(status: ConnectivityStatus) -> String {
        switch status {
        case .offline: String(localized: "offline.badge")
        case .reconnecting: String(localized: "offline.reconnecting")
        case .online where isFlushing: String(localized: "offline.sync.syncing")
        case .online where !failed.isEmpty: String(localized: "offline.sync.failed")
        case .online: String(localized: "offline.sync.title")
        }
    }

    var pendingCount: Int { entries.filter { $0.status == .pending }.count }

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
