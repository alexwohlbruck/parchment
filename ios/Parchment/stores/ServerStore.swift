import Foundation
import Observation
import ParchmentKit

enum ServerStatus: Equatable {
    case checking
    case reachable(version: String)
    case unreachable
}

@Observable
final class ServerStore {
    static let shared = ServerStore()

    private enum Key {
        static let selected = "parchment-selected-server"
        static let saved = "parchment-servers"
        static let defaultServer = "parchment-default-server"
    }

    /// The build's presets, which can't be removed. The first is the default.
    let presets: [URL]
    var defaultServer: URL { presets[0] }
    private(set) var selected: URL
    private(set) var saved: [URL]
    private(set) var statuses: [URL: ServerStatus] = [:]

    @ObservationIgnored private let defaults: UserDefaults
    @ObservationIgnored private var statusTasks: [URL: Task<Void, Never>] = [:]

    init(defaults: UserDefaults = .standard, presets: [URL] = AppInfo.serverPresets.map(\.url)) {
        self.defaults = defaults
        self.presets = presets
        let defaultServer = presets[0]
        var stored = defaults.string(forKey: Key.selected).flatMap(ServerURL.parse) ?? defaultServer

        // A changed build default replaces the old one, but never a server the user picked.
        let previousDefault = defaults.string(forKey: Key.defaultServer).flatMap(ServerURL.parse)
        if let previousDefault, previousDefault != defaultServer, stored == previousDefault {
            stored = defaultServer
        }
        defaults.set(defaultServer.absoluteString, forKey: Key.defaultServer)

        let custom = (defaults.stringArray(forKey: Key.saved)?.compactMap(ServerURL.parse) ?? [])
            .filter { !presets.contains($0) }
        var saved = presets + custom
        if !saved.contains(stored) { saved.append(stored) }
        self.saved = saved
        selected = stored
        ApiClient.shared.baseURL = stored
        persist()
    }

    func select(_ url: URL) {
        if !saved.contains(url) { saved.append(url) }
        selected = url
        ApiClient.shared.baseURL = url
        persist()
        OfflineStore.shared.publishToEngine()
    }

    func canRemove(_ url: URL) -> Bool {
        !presets.contains(url)
    }

    func remove(_ url: URL) {
        guard canRemove(url) else { return }
        saved.removeAll { $0 == url }
        statuses[url] = nil
        if selected == url { select(defaultServer) } else { persist() }
    }

    func checkStatus() {
        saved.forEach(checkStatus(of:))
    }

    func checkStatus(of server: URL) {
        statusTasks[server]?.cancel()
        statuses[server] = .checking
        statusTasks[server] = Task {
            let next: ServerStatus
            do {
                next = .reachable(version: try await HealthService.liveness(of: server).version)
            } catch {
                next = .unreachable
            }
            guard !Task.isCancelled else { return }
            statuses[server] = next
        }
    }

    private func persist() {
        defaults.set(selected.absoluteString, forKey: Key.selected)
        defaults.set(saved.map(\.absoluteString), forKey: Key.saved)
    }
}
