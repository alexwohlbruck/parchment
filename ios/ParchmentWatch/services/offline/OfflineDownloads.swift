import Foundation
import ParchmentKit

/// Makes and fetches each area's pack (31l *Downloading*): asks the server for it, polls while it's drawn, then hands
/// the file to a background download the system runs on Wi-Fi and the charger, resuming after interruptions.
final class OfflineDownloads: NSObject {
    static let shared = OfflineDownloads()
    static let identifier = "app.parchment.watchkitapp.packs"
    /// After a refused or failed request, try again this much later.
    static let retryDelay: Duration = .seconds(60)

    private struct CreateBody: Encodable {
        var bounds: GeoBounds
        var variant: String
        var scale: Int
        var format: String
    }

    private struct Created: Decodable {
        var packId: String
    }

    private struct State: Decodable {
        var status: String
        var progress: Double?
        var bytes: Int64?
        var version: String
    }

    private var running: Task<Void, Never>?
    private var again = false
    private var lastPercent: [String: Int] = [:]
    private var backgroundCompletion: (() -> Void)?

    /// `-offline-any-network YES` downloads on any network and off the charger, for simulators.
    private static var anyNetwork: Bool { UserDefaults.standard.bool(forKey: "offline-any-network") }

    private lazy var session: URLSession = {
        let configuration: URLSessionConfiguration
        if Self.anyNetwork {
            configuration = .default
        } else {
            configuration = .background(withIdentifier: Self.identifier)
            configuration.isDiscretionary = true
            configuration.allowsCellularAccess = false
            configuration.sessionSendsLaunchEvents = true
        }
        return URLSession(configuration: configuration, delegate: self, delegateQueue: .main)
    }()

    private static var resumeDirectory: URL { OfflineAreasStore.directory.appending(path: "resume", directoryHint: .isDirectory) }

    /// Works through every area that needs its pack; a call while running runs once more after.
    func run() {
        guard running == nil else { return again = true }
        running = Task {
            repeat {
                again = false
                await work()
            } while again
            running = nil
        }
    }

    /// The system woke the app for this session's events.
    func handleBackgroundEvents(_ completion: @escaping () -> Void) {
        backgroundCompletion = completion
        _ = session
    }

    func cancel(_ packId: String) {
        session.getAllTasks { tasks in tasks.filter { $0.taskDescription == packId }.forEach { $0.cancel() } }
        try? FileManager.default.removeItem(at: Self.resumeFile(packId))
    }

    func cancelAll() {
        running?.cancel()
        session.getAllTasks { tasks in tasks.forEach { $0.cancel() } }
    }

    private func work() async {
        let session = WatchSessionStore.shared
        guard session.isSignedIn else { return }
        let store = OfflineAreasStore.shared
        store.updateCharging()
        let current = MapTileStore.shared.loader?.manifest.version
        for area in store.areas {
            guard !Task.isCancelled else { return }
            if area.hasPack, area.refresh == nil, let version = area.version, let downloaded = area.downloadedAt,
               OfflinePacks.needsRefresh(packVersion: version, current: current, downloadedAt: downloaded) {
                await prepare(area, refreshing: true, api: session.api)
            } else if !area.hasPack || area.refresh != nil {
                await prepare(area, refreshing: area.hasPack, api: session.api)
            }
        }
    }

    /// Asks for the area's pack (or its refresh), waits while it's drawn, then starts its download.
    private func prepare(_ area: OfflineArea, refreshing: Bool, api: ApiClient) async {
        let store = OfflineAreasStore.shared
        var packId = refreshing ? area.refresh?.packId : area.packId
        if packId == nil {
            let target = OfflineAreasStore.packTarget
            let body = CreateBody(bounds: area.bounds, variant: target.variant, scale: target.scale, format: RasterTileLoader.packFormat)
            do {
                let created: Created = try await api.post("/tiles/raster/packs", body: body, timeout: 15)
                packId = created.packId
                store.update(area.id) { area in
                    if refreshing { area.refresh = .init(packId: created.packId, version: "") } else { area.packId = created.packId; area.stage = .rendering(0) }
                }
            } catch {
                if !refreshing, Self.isRefusal(error) { store.update(area.id) { $0.stage = .failed } }
                return
            }
        }
        guard let packId else { return }
        if await hasTask(packId) { return }
        while !Task.isCancelled {
            guard let state: State = try? await api.get("/tiles/raster/packs/\(packId)", timeout: 10) else {
                store.update(area.id) { area in
                    if refreshing { area.refresh = nil } else { area.packId = nil; area.stage = .requesting }
                }
                return
            }
            switch state.status {
            case "ready":
                store.update(area.id) { area in
                    if refreshing { area.refresh?.version = state.version } else { area.version = state.version; area.stage = .downloading(0) }
                }
                return start(packId, api: api)
            case "failed":
                if !refreshing { store.update(area.id) { $0.stage = .failed } }
                return
            default:
                if !refreshing { store.update(area.id) { $0.stage = .rendering(state.progress ?? 0) } }
                try? await Task.sleep(for: OfflinePacks.pollInterval)
            }
        }
    }

    private func start(_ packId: String, api: ApiClient) {
        if let resume = try? Data(contentsOf: Self.resumeFile(packId)) {
            try? FileManager.default.removeItem(at: Self.resumeFile(packId))
            let task = session.downloadTask(withResumeData: resume)
            task.taskDescription = packId
            return task.resume()
        }
        var request = URLRequest(url: api.baseURL.appending(path: "tiles/raster/packs/\(packId)/file"))
        if let token = api.sessionToken(for: api.baseURL) { request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization") }
        let task = session.downloadTask(with: request)
        task.taskDescription = packId
        task.resume()
    }

    private func hasTask(_ packId: String) async -> Bool {
        await session.allTasks.contains { $0.taskDescription == packId && $0.state == .running || $0.taskDescription == packId && $0.state == .suspended }
    }

    /// The pack arrived whole: its area is ready, the old one (on a refresh) goes, and the oldest unused areas go past
    /// the storage cap.
    private func finished(_ packId: String) {
        let store = OfflineAreasStore.shared
        let file = OfflineAreasStore.packFile(packId)
        guard OfflineTileSource.isReadable(file) else {
            try? FileManager.default.removeItem(at: file)
            return run()
        }
        let bytes = (try? FileManager.default.attributesOfItem(atPath: file.path)[.size] as? Int64) ?? 0
        for area in store.areas where area.packId == packId || area.refresh?.packId == packId {
            let old = area.refresh?.packId == packId ? area.packId : nil
            store.update(area.id) { area in
                if let refresh = area.refresh, refresh.packId == packId {
                    area.packId = packId
                    area.version = refresh.version
                    area.refresh = nil
                }
                area.stage = .ready
                area.bytes = bytes
                area.downloadedAt = .now
                area.usedAt = .now
            }
            if let old, !store.areas.contains(where: { $0.packId == old }) { try? FileManager.default.removeItem(at: OfflineAreasStore.packFile(old)) }
            let others = store.areas.filter { $0.id != area.id && $0.hasPack }
                .map { OfflinePacks.Stored(id: $0.id, bytes: $0.bytes ?? 0, usedAt: $0.usedAt) }
            for id in OfflinePacks.toEvict(others, incoming: bytes) { store.delete(id) }
        }
        lastPercent[packId] = nil
        store.openPacks()
    }

    private func progressed(_ packId: String, written: Int64, expected: Int64) {
        let store = OfflineAreasStore.shared
        store.downloadStarted(packId)
        guard expected > 0 else { return }
        let fraction = Double(written) / Double(expected)
        let percent = Int(fraction * 100)
        guard lastPercent[packId] != percent else { return }
        lastPercent[packId] = percent
        for area in store.areas where area.packId == packId && !area.hasPack { store.update(area.id) { $0.stage = .downloading(fraction) } }
    }

    private func failed(_ packId: String, resumeData: Data?) {
        if let resumeData {
            try? FileManager.default.createDirectory(at: Self.resumeDirectory, withIntermediateDirectories: true)
            try? resumeData.write(to: Self.resumeFile(packId), options: .atomic)
        }
        Task {
            try? await Task.sleep(for: Self.retryDelay)
            run()
        }
    }

    private static func resumeFile(_ packId: String) -> URL { resumeDirectory.appending(path: packId) }

    /// Too large, not a pack, or refused outright, as opposed to busy or offline.
    private static func isRefusal(_ error: Error) -> Bool {
        guard let code = (error as? ApiError)?.statusCode else { return false }
        return (400..<500).contains(code) && code != 429
    }
}

extension OfflineDownloads: URLSessionDownloadDelegate {
    /// The file is moved before this returns, as the system deletes it after.
    nonisolated func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didFinishDownloadingTo location: URL) {
        guard let packId = downloadTask.taskDescription,
              let status = (downloadTask.response as? HTTPURLResponse)?.statusCode, (200..<300).contains(status) else { return }
        let file = OfflineAreasStore.packFile(packId)
        try? FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
        try? FileManager.default.removeItem(at: file)
        guard (try? FileManager.default.moveItem(at: location, to: file)) != nil else { return }
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        var excluded = file
        try? excluded.setResourceValues(values)
        MainActor.assumeIsolated { finished(packId) }
    }

    nonisolated func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didWriteData bytesWritten: Int64,
                                totalBytesWritten: Int64, totalBytesExpectedToWrite: Int64) {
        guard let packId = downloadTask.taskDescription else { return }
        MainActor.assumeIsolated { progressed(packId, written: totalBytesWritten, expected: totalBytesExpectedToWrite) }
    }

    nonisolated func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        guard let error, let packId = task.taskDescription else { return }
        let resume = (error as NSError).userInfo[NSURLSessionDownloadTaskResumeData] as? Data
        guard (error as? URLError)?.code != .cancelled || resume != nil else { return }
        MainActor.assumeIsolated { failed(packId, resumeData: resume) }
    }

    nonisolated func urlSessionDidFinishEvents(forBackgroundURLSession session: URLSession) {
        MainActor.assumeIsolated {
            backgroundCompletion?()
            backgroundCompletion = nil
        }
    }
}
