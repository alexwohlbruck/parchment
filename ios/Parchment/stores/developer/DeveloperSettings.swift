#if DEBUG
import Foundation
import Observation

/// The Developer page's switches, kept on this device only and never synced.
@Observable
final class DeveloperSettings {
    static let shared = DeveloperSettings()
    static let speeds: [Double] = [1, 2, 4, 8, 16]

    private enum Key {
        static let simulate = "developer:simulate"
        static let speed = "developer:simulate-speed"
    }

    @ObservationIgnored private let defaults: UserDefaults

    var simulateNavigation: Bool { didSet { defaults.set(simulateNavigation, forKey: Key.simulate) } }
    var speed: Double { didSet { defaults.set(speed, forKey: Key.speed) } }

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        simulateNavigation = defaults.bool(forKey: Key.simulate)
        let stored = defaults.double(forKey: Key.speed)
        speed = Self.speeds.contains(stored) ? stored : 1
    }

    /// The replay speed for a guidance session: a `--simulate` launch option wins over the page's switch.
    var replaySpeed: Double? {
        LaunchOptions.simulate ?? (simulateNavigation ? speed : nil)
    }
}
#endif
