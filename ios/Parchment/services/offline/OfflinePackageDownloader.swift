import Foundation
import OSLog
import ParchmentKit

/// Fetches an area's packages on a background `URLSession`, which keeps going while the app is suspended or
/// terminated by the system. A package can take the server minutes to build.
final class OfflinePackageDownloader: NSObject {
    static let shared = OfflinePackageDownloader()
    static let identifier = "app.parchment.offline.packages"
    nonisolated private static let log = Logger(subsystem: "app.parchment", category: "offline")

    enum Result: Equatable {
        case saved(bytes: Int)
        case failed
        /// The session ended; the area's server signs out as any 401 does.
        case unauthorized
        /// Rate limited; ask again after this many seconds.
        case retry(after: TimeInterval)
    }

    /// Called on the main actor as each package lands or fails.
    var onFinish: ((_ area: String, _ kind: OfflinePackageKind, Result) -> Void)?
    /// The system's completion handler from a relaunch for this session's events.
    var backgroundCompletion: (() -> Void)?

    private lazy var session: URLSession = {
        let configuration = URLSessionConfiguration.background(withIdentifier: Self.identifier)
        configuration.sessionSendsLaunchEvents = true
        configuration.isDiscretionary = false
        configuration.timeoutIntervalForRequest = OfflinePackages.timeout
        configuration.timeoutIntervalForResource = 60 * 60
        configuration.httpShouldSetCookies = false
        return URLSession(configuration: configuration, delegate: self, delegateQueue: nil)
    }()

    /// Recreates the session so tasks from an earlier launch report in.
    func start() { _ = session }

    func request(area: String, kind: OfflinePackageKind, url: String, server: URL) {
        guard let url = URL(string: url) else { return }
        var request = URLRequest(url: url)
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        request.setValue("gzip", forHTTPHeaderField: "Accept-Encoding")
        request.setValue(Locale.preferredLanguages.first, forHTTPHeaderField: "Accept-Language")
        request.setValue(AppInfo.userAgent, forHTTPHeaderField: "User-Agent")
        if let token = ApiClient.shared.sessionToken(for: server) {
            request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        let task = session.downloadTask(with: request)
        task.taskDescription = "\(area)|\(kind.rawValue)"
        task.resume()
    }

    func cancel(area: String) async {
        for task in await session.allTasks where Self.parse(task.taskDescription)?.area == area { task.cancel() }
    }

    /// What's in flight, so a relaunch doesn't ask twice.
    func inFlight() async -> Set<String> {
        Set(await session.allTasks.compactMap { $0.state == .running || $0.state == .suspended ? $0.taskDescription : nil })
    }

    nonisolated static func parse(_ description: String?) -> (area: String, kind: OfflinePackageKind)? {
        guard let parts = description?.split(separator: "|"), parts.count == 2, let kind = OfflinePackageKind(rawValue: String(parts[1]))
        else { return nil }
        return (String(parts[0]), kind)
    }

    nonisolated private func finish(_ area: String, _ kind: OfflinePackageKind, _ result: Result) {
        Task { @MainActor in self.onFinish?(area, kind, result) }
    }
}

extension OfflinePackageDownloader: URLSessionDownloadDelegate {
    nonisolated func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didFinishDownloadingTo location: URL) {
        guard let (area, kind) = Self.parse(downloadTask.taskDescription),
              let response = downloadTask.response as? HTTPURLResponse
        else { return }
        switch response.statusCode {
        case 200..<300:
            let target = OfflineFiles.package(area, kind)
            do {
                try OfflineFiles.move(location, to: target)
                finish(area, kind, .saved(bytes: OfflineFiles.size(target)))
            } catch {
                finish(area, kind, .failed)
            }
        case 429:
            let after = response.value(forHTTPHeaderField: "Retry-After").flatMap(TimeInterval.init) ?? 60
            finish(area, kind, .retry(after: after))
        default:
            Self.log.info("package \(kind.rawValue, privacy: .public) failed: \(response.statusCode)")
            finish(area, kind, response.statusCode == 401 ? .unauthorized : .failed)
        }
    }

    nonisolated func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        guard let error, let (area, kind) = Self.parse(task.taskDescription) else { return }
        if (error as? URLError)?.code == .cancelled { return }
        finish(area, kind, .failed)
    }

    nonisolated func urlSessionDidFinishEvents(forBackgroundURLSession session: URLSession) {
        Task { @MainActor in
            self.backgroundCompletion?()
            self.backgroundCompletion = nil
        }
    }
}
