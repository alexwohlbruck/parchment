import Foundation
import Observation
import ParchmentKit

/// Saves each section to the account as it changes on this device, as the web's `account-sync.ts`. Sections are
/// named by their path from the preferences root (`app.theme`, `account.unitSystem`). Nothing is sent until `adopt`
/// has taken the account's copy, and paths the device keeps to itself are neither sent nor taken.
@MainActor
final class AccountSync {
    static let saveDebounce: Duration = .milliseconds(800)

    /// Each section's value on this device, absent when it has none to send.
    let sources: [String: () -> JSONValue?]
    private let save: ([String: JSONValue]) async throws -> Void
    private let deviceOnly: DeviceOnlyStore
    private let debounce: Duration

    private(set) var isLinked = false
    /// The account's copy of each section, from the last fetch or save.
    private(set) var account: [String: JSONValue] = [:]
    private(set) var pending: [String: JSONValue] = [:]
    private var sent: [String: JSONValue?] = [:]
    /// Bumped on sign-out so a save in flight can't land in the next account.
    private var session = 0
    private var flushTask: Task<Void, Never>?

    var sections: [String] { sources.keys.sorted() }

    init(sources: [String: () -> JSONValue?], deviceOnly: DeviceOnlyStore,
         debounce: Duration = AccountSync.saveDebounce, save: @escaping ([String: JSONValue]) async throws -> Void) {
        self.sources = sources
        self.deviceOnly = deviceOnly
        self.debounce = debounce
        self.save = save
        for section in sections { watch(section) }
        watchDeviceOnly()
    }

    /// Runs `apply` with the account's values, this device's standing in at its device-only paths and for any section
    /// with a save queued, then seeds the account with every section it doesn't have.
    func adopt(_ remote: [String: JSONValue], apply: ([String: JSONValue]) -> Void) {
        account = remote
        var values: [String: JSONValue] = [:]
        for section in sections {
            let kept = pending[section] != nil ? [""] : devicePaths(section)
            values[section] = SyncScope.overlayPaths(remote[section], sources[section]?(), paths: kept)
        }
        apply(values)
        for section in sections { sent[section] = sources[section]?() }
        isLinked = true
        for section in sections where remote[section] == nil || pending[section] != nil { queue(section) }
    }

    /// Forgets the account: nothing more is sent until the next `adopt`.
    func signOut() {
        isLinked = false
        pending = [:]
        account = [:]
        session += 1
        flushTask?.cancel()
    }

    /// A source changed on this device.
    func changed(_ section: String) {
        guard isLinked else { return }
        let value = sources[section]?()
        if let previous = sent[section], previous == value { return }
        sent[section] = value
        queue(section)
    }

    /// Builds the section's value, and queues it unless the account already has it.
    func queue(_ section: String) {
        let value = SyncScope.overlayPaths(sources[section]?(), account[section], paths: devicePaths(section))
        guard let value, !SyncScope.sameValue(value, account[section]) else {
            pending[section] = nil
            return
        }
        pending[section] = value
        flushTask?.cancel()
        flushTask = Task { [debounce] in
            try? await Task.sleep(for: debounce)
            guard !Task.isCancelled else { return }
            // Sent from its own task, so a newer change restarting the wait can't cancel a request in flight.
            Task { await self.send() }
        }
    }

    /// Sends every queued section now rather than after the wait.
    func flush() async {
        flushTask?.cancel()
        await send()
    }

    /// Sends every queued section in one request; on failure they wait under any newer changes.
    private func send() async {
        let patch = pending
        let queuedIn = session
        pending = [:]
        guard !patch.isEmpty else { return }
        do {
            try await save(patch)
            if queuedIn == session { account.merge(patch) { _, new in new } }
        } catch {
            if queuedIn == session { pending.merge(patch) { newer, _ in newer } }
        }
    }

    private func devicePaths(_ section: String) -> [String] {
        deviceOnly.paths(within: section)
    }

    private func watch(_ section: String) {
        withObservationTracking {
            _ = sources[section]?()
        } onChange: { [weak self] in
            Task { @MainActor in
                self?.changed(section)
                self?.watch(section)
            }
        }
    }

    /// Changing a device-only choice queues its section, so the account gets this device's value back.
    private func watchDeviceOnly() {
        let before = deviceOnly.keys
        withObservationTracking {
            _ = deviceOnly.keys
        } onChange: { [weak self] in
            Task { @MainActor in
                guard let self else { return }
                let after = self.deviceOnly.keys
                let touched = Set(before).symmetricDifference(after)
                if self.isLinked {
                    for section in self.sections where touched.contains(where: { $0 == section || $0.hasPrefix(section + ".") }) {
                        self.queue(section)
                    }
                }
                self.watchDeviceOnly()
            }
        }
    }
}
