import Foundation
import Observation

/// `retryPendingRevocations`: delivers the revocations an identity reset left queued, whenever the identity becomes
/// ready and in sync, and on every realtime reconnect. One flush at a time; failures stay queued and nothing is shown.
final class RevocationsStore: AccountScoped {
    static let shared = RevocationsStore()

    private let identity: IdentityStore
    private let service: RevocationsService
    private var flushing: Task<Void, Never>?
    private var isOpen = false
    private var lastReadyKey: String?

    init(identity: IdentityStore = .shared, service: RevocationsService = RevocationsService()) {
        self.identity = identity
        self.service = service
    }

    static func register(events: RealtimeEvents = .shared) {
        events.register("identity", [RealtimeEvents.reconnected: { _ in Task { await RevocationsStore.shared.retry() } }])
    }

    func open(_ account: AccountSession) async {
        isOpen = true
        watchIdentity()
    }

    func close() {
        isOpen = false
        lastReadyKey = nil
        flushing?.cancel()
        flushing = nil
    }

    func retry() async {
        if let flushing { return await flushing.value }
        guard let handle = identity.handle, let key = identity.keys?.signingPrivateKey, identity.status == .ready else { return }
        let task = Task {
            guard let peers = try? await service.pending(), !peers.isEmpty,
                  let items = try? Revocations.items(peers: peers, from: handle, signingPrivateKey: key)
            else { return }
            try? await service.flush(items)
        }
        flushing = task
        await task.value
        flushing = nil
    }

    private func watchIdentity() {
        guard isOpen else { return }
        let readyKey = withObservationTracking {
            identity.status == .ready ? identity.handle.map { "\($0)|\(identity.keys?.signingPublicKeyBase64 ?? "")" } : nil
        } onChange: { [weak self] in
            Task { @MainActor in self?.watchIdentity() }
        }
        guard readyKey != lastReadyKey else { return }
        lastReadyKey = readyKey
        if readyKey != nil { Task { await retry() } }
    }
}
