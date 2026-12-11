import Foundation
import Network
import ParchmentKit

/// Port of `lib/connectivity.ts`: the one place that reads the platform's network state. The path says
/// whether the device has a network; requests to the selected server say whether it is answering. While
/// it isn't, a probe retries on a bounded backoff.
final class ConnectivityService: NetworkReachability {
    static let shared = ConnectivityService()

    private(set) var status = ConnectivityStatus.online
    private(set) var pathSatisfied = true
    private var serverReachable = true

    var isOffline: Bool { status.isOffline }

    /// Resolves true when the server answered with any status.
    var probe: (() async -> Bool)?

    private var probeTask: Task<Void, Never>?
    private var probeAttempts = 0
    private var pendingCheck: Task<Bool, Never>?
    private var statusListeners: [UUID: (ConnectivityStatus) -> Void] = [:]
    private var reconnectedListeners: [UUID: () -> Void] = [:]
    private var monitor: NWPathMonitor?
    private var hasPath = false
    private var pathWaiters: [CheckedContinuation<Void, Never>] = []
    private let sleep: (TimeInterval) async throws -> Void

    init(sleep: @escaping (TimeInterval) async throws -> Void = { try await Task.sleep(for: .seconds($0)) }) {
        self.sleep = sleep
    }

    func start() {
        guard monitor == nil else { return }
        let monitor = NWPathMonitor()
        monitor.pathUpdateHandler = { [weak self] path in
            let satisfied = path.status == .satisfied
            Task { @MainActor in self?.pathUpdated(satisfied: satisfied) }
        }
        monitor.start(queue: DispatchQueue(label: "app.parchment.connectivity"))
        self.monitor = monitor
        Task {
            try? await Task.sleep(for: .seconds(1))
            releasePathWaiters()
        }
    }

    /// Returns once the platform has reported the first path, so a launch in airplane mode sends no reads.
    func firstPath() async {
        guard monitor != nil, !hasPath else { return }
        await withCheckedContinuation { pathWaiters.append($0) }
    }

    private func pathUpdated(satisfied: Bool) {
        setPath(satisfied: satisfied)
        releasePathWaiters()
    }

    private func releasePathWaiters() {
        hasPath = true
        let waiters = pathWaiters
        pathWaiters = []
        for waiter in waiters { waiter.resume() }
    }

    /// Fires on each change from offline to online.
    @discardableResult
    func onReconnected(_ handler: @escaping () -> Void) -> Subscription {
        let id = UUID()
        reconnectedListeners[id] = handler
        return Subscription { [weak self] in self?.reconnectedListeners[id] = nil }
    }

    @discardableResult
    func onStatusChange(_ handler: @escaping (ConnectivityStatus) -> Void) -> Subscription {
        let id = UUID()
        statusListeners[id] = handler
        return Subscription { [weak self] in self?.statusListeners[id] = nil }
    }

    func setPath(satisfied: Bool) {
        guard satisfied != pathSatisfied else { return }
        pathSatisfied = satisfied
        if satisfied {
            update()
            // A new path says nothing about the server.
            if !serverReachable { checkSoon() }
        } else {
            stopProbing()
            update()
        }
    }

    /// Any HTTP response, even an error status, proves the wire works.
    func reportReachable() {
        stopProbing()
        serverReachable = true
        pathSatisfied = true
        update()
    }

    /// A request to the selected server died without a response.
    func reportUnreachable() {
        guard serverReachable else { return }
        serverReachable = false
        update()
        scheduleProbe()
    }

    /// Probe now rather than on the backoff: the app came back, or the path did. True once requests can go out.
    @discardableResult
    func checkNow() async -> Bool {
        guard isOffline else { return true }
        if let pendingCheck { return await pendingCheck.value }
        let check = Task { await runProbe() }
        pendingCheck = check
        let reachable = await check.value
        pendingCheck = nil
        if reachable {
            reportReachable()
        } else if !serverReachable {
            stopProbing()
            scheduleProbe()
        }
        return reachable
    }

    func checkSoon() {
        Task { await checkNow() }
    }

    private func update() {
        let next = ConnectivityStatus(pathSatisfied: pathSatisfied, serverReachable: serverReachable)
        guard next != status else { return }
        let recovered = status.isOffline && !next.isOffline
        status = next
        for listener in statusListeners.values { listener(next) }
        if recovered { for listener in reconnectedListeners.values { listener() } }
    }

    private func runProbe() async -> Bool {
        await probe?() ?? false
    }

    /// Stops while there's no path; a new path restarts it.
    private func scheduleProbe() {
        guard probeTask == nil, probe != nil, pathSatisfied else { return }
        let delay = ConnectivityProbe.delay(attempt: probeAttempts)
        probeTask = Task { [weak self, sleep] in
            do { try await sleep(delay) } catch { return }
            guard let self else { return }
            probeTask = nil
            guard !serverReachable else { return }
            if await runProbe() {
                reportReachable()
            } else {
                probeAttempts += 1
                scheduleProbe()
            }
        }
    }

    private func stopProbing() {
        probeTask?.cancel()
        probeTask = nil
        probeAttempts = 0
    }
}

/// Undoes a registration when cancelled.
final class Subscription {
    private var onCancel: (() -> Void)?

    init(_ onCancel: @escaping () -> Void) {
        self.onCancel = onCancel
    }

    func cancel() {
        onCancel?()
        onCancel = nil
    }
}
