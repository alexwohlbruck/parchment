import Foundation
import Observation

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
        static let custom = "parchment-custom-server"
        static let defaultServer = "parchment-default-server"
    }

    private(set) var selected: URL
    private(set) var custom: URL?
    private(set) var status: ServerStatus?

    @ObservationIgnored private let defaults: UserDefaults
    @ObservationIgnored private var statusTask: Task<Void, Never>?

    var preset: ServerPreset? { ServerPreset(url: selected) }

    init(defaults: UserDefaults = .standard, defaultServer: URL = AppInfo.defaultServer.url) {
        self.defaults = defaults
        var stored = defaults.string(forKey: Key.selected).flatMap(ServerURL.parse) ?? defaultServer

        // A changed build default replaces the old one, but never a server the user picked.
        let previousDefault = defaults.string(forKey: Key.defaultServer).flatMap(ServerURL.parse)
        if let previousDefault, previousDefault != defaultServer, stored == previousDefault {
            stored = defaultServer
        }
        defaults.set(defaultServer.absoluteString, forKey: Key.defaultServer)

        selected = stored
        custom = defaults.string(forKey: Key.custom).flatMap(ServerURL.parse)
        ApiClient.shared.baseURL = stored
    }

    func select(_ url: URL) {
        if ServerPreset(url: url) == nil {
            custom = url
            defaults.set(url.absoluteString, forKey: Key.custom)
        }
        guard url != selected else { return }
        selected = url
        defaults.set(url.absoluteString, forKey: Key.selected)
        ApiClient.shared.baseURL = url
        checkStatus()
    }

    func checkStatus() {
        statusTask?.cancel()
        status = .checking
        statusTask = Task {
            let next: ServerStatus
            do {
                next = .reachable(version: try await HealthService.liveness().version)
            } catch {
                next = .unreachable
            }
            guard !Task.isCancelled else { return }
            status = next
        }
    }
}
