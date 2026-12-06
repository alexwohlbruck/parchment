import Foundation
import Observation

/// Settings this device keeps to itself instead of syncing, by dot path from the preferences root
/// (`app.map.mapStyle`, `account.unitSystem`), as the web's `device-only.store.ts`.
@Observable
final class DeviceOnlyStore {
    static let shared = DeviceOnlyStore()

    private static let key = "device-only-settings"

    private(set) var keys: [String] {
        didSet { defaults.set(String(decoding: (try? JSONEncoder().encode(keys)) ?? Data("[]".utf8), as: UTF8.self), forKey: Self.key) }
    }

    @ObservationIgnored private let defaults: UserDefaults

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        keys = defaults.string(forKey: Self.key).flatMap { try? JSONDecoder().decode([String].self, from: Data($0.utf8)) } ?? []
    }

    func isDeviceOnly(_ key: String) -> Bool {
        keys.contains(key)
    }

    func setDeviceOnly(_ key: String, _ deviceOnly: Bool) {
        let others = keys.filter { $0 != key }
        keys = deviceOnly ? others + [key] : others
    }

    func paths(within prefix: String) -> [String] {
        SyncScope.pathsUnder(keys, prefix: prefix)
    }
}
