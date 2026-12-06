import Foundation

/// A random id for this device, kept across sign-outs and server switches, as the web's `getOrCreateDeviceId`.
enum DeviceId {
    static let key = "parchment-device-id"

    static func get(_ defaults: UserDefaults = .standard) -> String {
        if let existing = defaults.string(forKey: key) { return existing }
        let id = UUID().uuidString.lowercased()
        defaults.set(id, forKey: key)
        return id
    }
}
