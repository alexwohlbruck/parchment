import Foundation
import Observation
import UIKit

/// `power.store.ts`: the battery saver chosen, the one the battery calls for, and the system's Low Power Mode, whichever
/// is strongest.
@Observable
final class PowerStore {
    static let shared = PowerStore()

    private enum Key {
        static let choice = "power-saver"
        static let auto = "power-saver-auto"
    }

    var choice: PowerSaver {
        didSet { defaults.set(choice.rawValue, forKey: Key.choice) }
    }

    var auto: PowerSaverAuto {
        didSet { defaults.set(try? JSONEncoder().encode(auto), forKey: Key.auto) }
    }

    private(set) var battery: BatteryState?
    private(set) var systemSaving = false

    var fromBattery: PowerSaver { .fromBattery(auto, battery) }
    var saver: PowerSaver { .effective(choice: choice, fromBattery: fromBattery, systemSaving: systemSaving) }
    var saving: Bool { saver != .off }
    /// Extreme battery saver stands in for Reduce Motion, as the web's `motion-off` does.
    var reducesMotion: Bool { saver == .extreme }

    @ObservationIgnored private let defaults: UserDefaults
    @ObservationIgnored private var observers: [NSObjectProtocol] = []

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        choice = defaults.string(forKey: Key.choice).flatMap(PowerSaver.init(rawValue:)) ?? .off
        auto = defaults.data(forKey: Key.auto).flatMap { try? JSONDecoder().decode(PowerSaverAuto.self, from: $0) } ?? PowerSaverAuto()
        UIDevice.current.isBatteryMonitoringEnabled = true
        refresh()
        let names: [Notification.Name] = [
            UIApplication.didBecomeActiveNotification,
            .NSProcessInfoPowerStateDidChange, UIDevice.batteryLevelDidChangeNotification, UIDevice.batteryStateDidChangeNotification,
        ]
        observers = names.map { name in
            NotificationCenter.default.addObserver(forName: name, object: nil, queue: .main) { [weak self] _ in
                MainActor.assumeIsolated { self?.refresh() }
            }
        }
    }

    private func refresh() {
        systemSaving = ProcessInfo.processInfo.isLowPowerModeEnabled || Self.forcedLowPower
        let device = UIDevice.current
        let next = device.batteryLevel < 0 || device.batteryState == .unknown
            ? nil : BatteryState(level: device.batteryLevel, charging: device.batteryState != .unplugged)
        if next != battery { battery = next }
    }

    private static var forcedLowPower: Bool {
        #if DEBUG
        LaunchOptions.lowPowerMode
        #else
        false
        #endif
    }

    isolated deinit {
        observers.forEach(NotificationCenter.default.removeObserver)
    }
}
