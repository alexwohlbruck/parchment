import Foundation
import Observation
import ParchmentKit

/// Trip planning preferences on this device, as the web's `navigation-preferences.store`: the modes the rider uses,
/// the default trip order and the routing slices. Kept in the shape 11b syncs as `navigation`.
@Observable
final class NavigationPreferencesStore {
    static let shared = NavigationPreferencesStore()

    enum Key {
        static let excludedModes = "excluded-modes"
        static let sort = "trip-sort-preference"
        static let routing = "routingPreferences"
        static let routingTab = "routingPreferencesTab"
    }

    private(set) var excludedModes: [String]
    /// Nil is balanced.
    private(set) var sortPreference: String?
    private(set) var routing: RoutingPreferenceSlices
    /// The preferences panel's last tab, for All modes.
    var routingTab: String { didSet { defaults.set(routingTab, forKey: Key.routingTab) } }

    @ObservationIgnored private let defaults: UserDefaults

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        excludedModes = defaults.stringArray(forKey: Key.excludedModes) ?? []
        sortPreference = defaults.string(forKey: Key.sort).flatMap { TripRequest.sorts.contains($0) && $0 != TripRequest.defaultSort ? $0 : nil }
        let stored = defaults.data(forKey: Key.routing).flatMap { try? JSONDecoder().decode(JSONValue.self, from: $0) }
        routing = RoutingPreferenceSlices.parse(stored)
        routingTab = defaults.string(forKey: Key.routingTab).flatMap { RoutingPreferenceSlices.routingModes.contains($0) ? $0 : nil }
            ?? SelectedMode.walking
    }

    var defaultSort: String { sortPreference ?? TripRequest.defaultSort }

    func isModeEnabled(_ token: String) -> Bool { !excludedModes.contains(token) }

    func setModeEnabled(_ token: String, _ enabled: Bool) {
        excludedModes = NavigationPreferences.withModeEnabled(excludedModes, token: token, enabled: enabled)
        defaults.set(excludedModes, forKey: Key.excludedModes)
    }

    func setDefaultSort(_ sort: String) {
        sortPreference = sort == TripRequest.defaultSort ? nil : sort
        if let sortPreference { defaults.set(sortPreference, forKey: Key.sort) } else { defaults.removeObject(forKey: Key.sort) }
    }

    /// Writes to the general slice or `mode`'s, wherever the key belongs.
    func setPreference(_ key: String, _ value: JSONValue?, mode: String) {
        routing = routing.setting(key, value, mode: mode)
        if let data = try? JSONEncoder().encode(routing.json) { defaults.set(data, forKey: Key.routing) }
    }

    var transitBufferMinutes: Double {
        routing.mode[SelectedMode.transit]?["transitBufferMinutes"]?.numberValue ?? TripAdvice.defaultBufferMinutes
    }

    var runPace: Double? { NavigationPreferences.runPace(routing) }
}
