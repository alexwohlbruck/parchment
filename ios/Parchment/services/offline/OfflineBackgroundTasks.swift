import BackgroundTasks
import ParchmentKit
import UIKit

/// Keeps an area's tiles downloading after the user leaves the app: a continued-processing task the system shows
/// with the area's name and percent, else the usual grace period on backgrounding. A Mac app keeps running, so there
/// only the grace period applies.
final class OfflineBackgroundTasks {
    static let shared = OfflineBackgroundTasks()
    static let prefix = "app.parchment.offline.download."

    /// Called when the system takes the time back; the area's packs suspend and resume at the next foreground.
    var onExpire: ((String) -> Void)?

    private var grace: UIBackgroundTaskIdentifier = .invalid

    #if targetEnvironment(macCatalyst)
    private let tasks: [String: Never] = [:]
    func begin(area: String, name: String, percent: Int) {}
    func update(area: String, name: String, percent: Int) {}
    func end(area: String, success: Bool) {}
    #else
    private var registered: Set<String> = []
    private var tasks: [String: BGContinuedProcessingTask] = [:]

    /// On the tap that starts work. A refusal changes nothing: the download continues while the app is open.
    func begin(area: String, name: String, percent: Int) {
        let identifier = Self.prefix + area
        guard tasks[area] == nil else { return }
        if !registered.contains(identifier) {
            registered.insert(identifier)
            BGTaskScheduler.shared.register(forTaskWithIdentifier: identifier, using: nil) { [weak self] task in
                guard let task = task as? BGContinuedProcessingTask else { return task.setTaskCompleted(success: false) }
                MainActor.assumeIsolated { self?.launched(task, area: area) }
            }
        }
        let request = BGContinuedProcessingTaskRequest(identifier: identifier, title: name, subtitle: Self.subtitle(percent))
        request.strategy = .fail
        try? BGTaskScheduler.shared.submit(request)
    }

    private func launched(_ task: BGContinuedProcessingTask, area: String) {
        tasks[area] = task
        task.progress.totalUnitCount = 100
        task.expirationHandler = { [weak self] in
            MainActor.assumeIsolated {
                self?.tasks[area] = nil
                self?.onExpire?(area)
                task.setTaskCompleted(success: false)
            }
        }
    }

    func update(area: String, name: String, percent: Int) {
        guard let task = tasks[area] else { return }
        task.progress.completedUnitCount = Int64(percent)
        task.updateTitle(name, subtitle: Self.subtitle(percent))
    }

    /// Ready, failed, paused or deleted.
    func end(area: String, success: Bool) {
        tasks.removeValue(forKey: area)?.setTaskCompleted(success: success)
        BGTaskScheduler.shared.cancel(taskRequestWithIdentifier: Self.prefix + area)
    }
    #endif

    /// Without a continued-processing task, the usual grace on backgrounding; when it runs out the packs suspend.
    func enterBackground(downloading: [String]) {
        let uncovered = downloading.filter { tasks[$0] == nil }
        guard !uncovered.isEmpty, grace == .invalid else { return }
        grace = UIApplication.shared.beginBackgroundTask(withName: "offline-download") { [weak self] in
            MainActor.assumeIsolated {
                for area in uncovered { self?.onExpire?(area) }
                self?.endGrace()
            }
        }
    }

    func enterForeground() { endGrace() }

    private func endGrace() {
        guard grace != .invalid else { return }
        UIApplication.shared.endBackgroundTask(grace)
        grace = .invalid
    }

    private static func subtitle(_ percent: Int) -> String {
        t("offlineMaps.region.saving", ["percent": percent])
    }
}
