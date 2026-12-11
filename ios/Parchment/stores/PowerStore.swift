import Foundation
import Observation

/// Whether battery saver is on: the system's Low Power Mode, until the in-app levels of `power.store.ts` ship (25).
@Observable
final class PowerStore {
    static let shared = PowerStore()

    private(set) var saving = ProcessInfo.processInfo.isLowPowerModeEnabled || PowerStore.forced

    @ObservationIgnored private var observer: NSObjectProtocol?

    init() {
        observer = NotificationCenter.default.addObserver(forName: .NSProcessInfoPowerStateDidChange, object: nil, queue: .main) { [weak self] _ in
            MainActor.assumeIsolated { self?.saving = ProcessInfo.processInfo.isLowPowerModeEnabled || PowerStore.forced }
        }
    }

    private static var forced: Bool {
        #if DEBUG
        LaunchOptions.powerSaver
        #else
        false
        #endif
    }

    isolated deinit {
        observer.map(NotificationCenter.default.removeObserver)
    }
}
