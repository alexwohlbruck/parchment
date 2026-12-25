#if DEBUG
import Observation
import UIKit

/// `battery-run.ts`: battery level through a navigation run, sampled every 15 s and on each level change. Outlives the
/// Developer page, as a run does.
@MainActor
@Observable
final class BatteryRun {
    static let shared = BatteryRun()

    private static let sampleEvery: TimeInterval = 15

    private(set) var startedAt: Date?
    private(set) var readings: [BatteryReport.Reading] = []

    @ObservationIgnored private var timer: Timer?
    @ObservationIgnored private var observers: [NSObjectProtocol] = []

    var isRunning: Bool { startedAt != nil }

    func start() {
        stop()
        UIDevice.current.isBatteryMonitoringEnabled = true
        readings = []
        startedAt = .now
        let center = NotificationCenter.default
        for name in [UIDevice.batteryLevelDidChangeNotification, UIApplication.didEnterBackgroundNotification,
                     UIApplication.willEnterForegroundNotification] {
            observers.append(center.addObserver(forName: name, object: nil, queue: .main) { [weak self] _ in
                MainActor.assumeIsolated { self?.sample() }
            })
        }
        timer = Timer.scheduledTimer(withTimeInterval: Self.sampleEvery, repeats: true) { [weak self] _ in
            MainActor.assumeIsolated { self?.sample() }
        }
        sample()
    }

    func stop() {
        guard let timer else { return }
        timer.invalidate()
        self.timer = nil
        sample()
        observers.forEach(NotificationCenter.default.removeObserver)
        observers = []
        UIDevice.current.isBatteryMonitoringEnabled = false
        startedAt = nil
    }

    func report() -> String? {
        guard !readings.isEmpty else { return nil }
        let device = UIDevice.current
        return BatteryReport.report(readings, meta: .init(saver: PowerStore.shared.saving ? "system" : "off",
                                                         device: "\(device.model) iOS \(device.systemVersion)"))
    }

    private func sample() {
        guard let startedAt else { return }
        let device = UIDevice.current
        let t = Date.now.timeIntervalSince(startedAt)
        readings.append(.init(t: t, level: device.batteryLevel < 0 ? nil : Double(device.batteryLevel),
                              charging: device.batteryState == .unknown ? nil : device.batteryState != .unplugged,
                              hidden: UIApplication.shared.applicationState == .background,
                              navigating: GuidanceStore.shared.isActive, fixInterval: nil))
        if t >= BatteryReport.runDuration { stop() }
    }
}
#endif
