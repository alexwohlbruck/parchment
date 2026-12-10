import Foundation
import Observation
import ParchmentKit
import UIKit

/// 18d on this device: whether the phone records, how much, the points waiting to reach the user's Dawarich, and the
/// one line that says how it's going. Recording belongs to the account that turned it on.
@Observable
final class LocationRecordingStore: AccountScoped {
    static let shared = LocationRecordingStore()
    static let uploadType = "location-history.upload"
    private static let settingsKey = "location-recording"

    struct Settings: Codable, Equatable {
        var enabled = false
        var mode: RecordingMode = .routes
        var pausedUntil: Date?
        var pausedIndefinitely = false
        var lastSaved: Date?
        var refused = false

        func isPaused(at now: Date) -> Bool { pausedIndefinitely || (pausedUntil.map { $0 > now } ?? false) }
    }

    /// The main switch's second line, first match wins.
    enum Status: Equatable {
        case off, needsTracker, needsAlways, needsPrecise, trackerRefused, needsHttps, savingBattery
        case paused(until: Date?)
        case saved(Date)
        case recording
    }

    private(set) var settings = Settings()
    private(set) var waiting = 0
    private(set) var failedBatches = 0
    private(set) var permission: BackgroundLocationPermission.Outcome?
    private(set) var savingBattery = false
    private(set) var droppedOld = false
    private(set) var isTurningOn = false

    @ObservationIgnored private var account: AccountSession?
    @ObservationIgnored private let recorder = LocationRecorder()
    @ObservationIgnored private let integrations: IntegrationsStore
    @ObservationIgnored private let sync: SyncStore
    @ObservationIgnored private var observers: [NSObjectProtocol] = []

    init(integrations: IntegrationsStore = .shared, sync: SyncStore = .shared) {
        self.integrations = integrations
        self.sync = sync
        recorder.onPoints = { [weak self] points in self?.buffer(points) }
        recorder.onStay = { [weak self] in Task { await self?.batch() } }
        recorder.onLostAlways = { [weak self] in self?.permission = .needsAlways }
    }

    var hasTracker: Bool {
        #if DEBUG
        if LaunchOptions.timelineFixture { return true }
        #endif
        return integrations.isLocationHistoryActive
    }

    var trackerURL: URL? { integrations.dawarichCredentials().flatMap { URL(string: $0.url) } }

    var status: Status {
        guard hasTracker else { return .needsTracker }
        guard settings.enabled else { return .off }
        if permission == .needsAlways || permission == .denied { return .needsAlways }
        if permission == .needsPrecise { return .needsPrecise }
        if settings.refused { return .trackerRefused }
        if let url = integrations.dawarichCredentials()?.url, !Self.isHttps(url) { return .needsHttps }
        if savingBattery { return .savingBattery }
        if settings.isPaused(at: .now) { return .paused(until: settings.pausedIndefinitely ? nil : settings.pausedUntil) }
        return settings.lastSaved.map(Status.saved) ?? .recording
    }

    // MARK: Actions

    /// On asks for Always through the shared flow and starts; a refusal turns the switch back off and says why inline.
    func setEnabled(_ on: Bool) async {
        guard on else {
            update { $0.enabled = false }
            return apply()
        }
        isTurningOn = true
        defer { isTurningOn = false }
        let outcome = await BackgroundLocationPermission.shared.request(.recording)
        permission = outcome == .granted ? nil : outcome
        update { $0.enabled = true }
        apply()
    }

    func setMode(_ mode: RecordingMode) {
        update { $0.mode = mode }
        apply()
    }

    func pause(until date: Date?) {
        update {
            $0.pausedUntil = date
            $0.pausedIndefinitely = date == nil
        }
        apply()
    }

    func resume() {
        update {
            $0.pausedUntil = nil
            $0.pausedIndefinitely = false
        }
        apply()
    }

    /// Clears a refusal too, so a fixed key drains the buffer.
    func uploadNow() async {
        update { $0.refused = false }
        await batch()
        for entry in sync.failed where entry.type == Self.uploadType { await sync.retry(entry.id) }
        sync.flush()
    }

    func deleteWaiting() async {
        guard let account else { return }
        try? await RecordingBuffer(account).clear()
        for entry in sync.entries where entry.type == Self.uploadType { await sync.dismiss(entry.id) }
        await refreshCounts()
    }

    func openSettings() { BackgroundLocationPermission.shared.openSettings() }

    // MARK: Lifecycle

    func open(_ account: AccountSession) async {
        self.account = account
        if let text = try? await account.database.setting(Self.settingsKey),
           let stored = try? JSONDecoder().decode(Settings.self, from: Data(text.utf8)) {
            settings = stored
        }
        observeBattery()
        await refreshCounts()
        apply()
    }

    /// Signing out stops recording; the account's database, and its buffer with it, goes with the account.
    func close() {
        recorder.apply(nil)
        for observer in observers { NotificationCenter.default.removeObserver(observer) }
        observers = []
        account = nil
        settings = Settings()
        waiting = 0
        failedBatches = 0
        permission = nil
    }

    /// Re-reads permission and pause on every foreground, and batches what's waiting.
    func foreground() {
        if settings.enabled {
            let auth = BackgroundLocationPermission.shared
            permission = auth.authorization == .always ? (auth.isPrecise ? nil : .needsPrecise) : (auth.authorization == .denied ? .denied : .needsAlways)
        }
        apply()
        Task { await batch() }
    }

    private func apply() {
        refreshBattery()
        if settings.pausedUntil.map({ $0 <= .now }) == true { update { $0.pausedUntil = nil } }
        let running = settings.enabled && hasTracker && permission == nil && account != nil
        recorder.apply(running ? .init(mode: settings.mode, savingBattery: savingBattery, paused: settings.isPaused(at: .now)) : nil)
    }

    // MARK: Buffer and batches

    private func buffer(_ points: [(recordedAt: Date, feature: JSONValue)]) {
        guard let account else { return }
        Task {
            let buffer = RecordingBuffer(account)
            if let dropped = try? await buffer.append(points), dropped > 0 { droppedOld = true }
            let count = (try? await buffer.count()) ?? 0
            let oldest = try? await buffer.oldest()
            if RecordingUpload.isDue(count: count, oldest: oldest, now: .now) { await batch() } else { await refreshCounts() }
        }
    }

    /// Up to 500 of the oldest points into the queue, oldest first, while the tracker isn't refusing.
    func batch() async {
        guard let account, !settings.refused else { return }
        let buffer = RecordingBuffer(account)
        while let batch = try? await buffer.oldestBatch() {
            guard !batch.features.isEmpty else {
                try? await buffer.drop(through: batch.through)
                continue
            }
            let payload = JSONValue.object(["batchId": .string(UUID().uuidString.lowercased()), "points": .array(batch.features)])
            guard (try? await sync.enqueue(Self.uploadType, payload: payload, label: String(localized: "locationRecording.sectionTitle"))) != nil
            else { break }
            try? await buffer.drop(through: batch.through)
        }
        await refreshCounts()
        sync.flush()
    }

    func refreshCounts() async {
        guard let account else { return }
        let buffered = (try? await RecordingBuffer(account).count()) ?? 0
        let queued = sync.entries.filter { $0.type == Self.uploadType }
        waiting = buffered + queued.reduce(0) { $0 + ($1.payload["points"]?.arrayValue?.count ?? 0) }
        failedBatches = queued.filter { $0.status == .failed }.count
    }

    // MARK: Upload handler (`location-history.upload`)

    /// Posts one batch straight to the user's Dawarich, with the credentials opened in memory for this call only.
    func upload(_ payload: JSONValue) async throws {
        guard let credentials = integrations.dawarichCredentials(), Self.isHttps(credentials.url),
              let url = URL(string: credentials.url)?.appending(path: "api/v1/overland/batches")
        else { throw ApiError.network(.unreachable, nil) }
        let points = payload["points"]?.arrayValue ?? []
        var request = URLRequest(url: url, timeoutInterval: 30)
        request.httpMethod = "POST"
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.setValue("Bearer \(credentials.apiToken)", forHTTPHeaderField: "Authorization")
        request.httpBody = Data(JSONText.string(.object(["locations": .array(points)])).utf8)
        let status: Int
        do {
            let (_, response) = try await URLSession.shared.data(for: request)
            status = (response as? HTTPURLResponse)?.statusCode ?? 0
        } catch {
            throw ApiError.network(.unreachable, nil)
        }
        switch RecordingUpload.outcome(status: status) {
        case .saved:
            integrations.clearDegraded(DawarichConfig.integrationId)
            update { $0.lastSaved = .now }
        case .retry:
            throw ApiError.network(.unreachable, nil)
        case .refused:
            integrations.markDegraded(DawarichConfig.integrationId)
            update { $0.refused = true }
            throw ApiError.status(401, message: nil)
        case .split:
            guard points.count > 1 else { return }
            let half = points.count / 2
            for part in [Array(points[..<half]), Array(points[half...])] {
                _ = try await sync.enqueue(Self.uploadType, payload: .object(["batchId": .string(UUID().uuidString.lowercased()), "points": .array(part)]),
                                           label: String(localized: "locationRecording.sectionTitle"))
            }
        case .failed:
            throw ApiError.status(status, message: nil)
        }
        Task { await refreshCounts() }
    }

    // MARK: Helpers

    private func update(_ change: (inout Settings) -> Void) {
        var next = settings
        change(&next)
        guard next != settings else { return }
        settings = next
        guard let account else { return }
        let text = String(decoding: (try? JSONEncoder().encode(next)) ?? Data(), as: UTF8.self)
        Task { try? await account.database.setSetting(Self.settingsKey, text) }
    }

    private func observeBattery() {
        guard observers.isEmpty else { return }
        UIDevice.current.isBatteryMonitoringEnabled = true
        for name in [Notification.Name.NSProcessInfoPowerStateDidChange, UIDevice.batteryLevelDidChangeNotification, UIDevice.batteryStateDidChangeNotification] {
            observers.append(NotificationCenter.default.addObserver(forName: name, object: nil, queue: .main) { [weak self] _ in
                MainActor.assumeIsolated { self?.apply() }
            })
        }
    }

    private func refreshBattery() {
        let device = UIDevice.current
        let low = device.batteryLevel >= 0 && device.batteryLevel < 0.15 && device.batteryState == .unplugged
        savingBattery = ProcessInfo.processInfo.isLowPowerModeEnabled || low
    }

    static func isHttps(_ url: String) -> Bool {
        URL(string: url)?.scheme?.lowercased() == "https"
    }
}
