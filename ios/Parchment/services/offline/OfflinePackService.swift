@preconcurrency import MapLibre
import Foundation
import OSLog

/// The engine's offline packs behind the areas: one per part, tagged with the area in its context, plus the
/// ambient cache's size. Progress is reported at most every 250 ms per area.
final class OfflinePackService {
    static let shared = OfflinePackService()

    /// The web's `map-tiles` cache holds about this much; the engine's default holds less than half.
    static let ambientCacheBytes = 128 * 1024 * 1024
    private static let progressInterval: Duration = .milliseconds(250)
    private static let log = Logger(subsystem: "app.parchment", category: "offline")

    struct Context: Codable, Equatable {
        var v = 1
        var area: String
        var part: OfflinePart
    }

    /// Called with an area whose packs moved, and once packs have loaded.
    var onChange: ((String) -> Void)?
    var onPacksLoaded: (() -> Void)?
    private(set) var packsLoaded = false

    private var storage: MLNOfflineStorage { .shared }
    private var started = false
    private var observers: [NSObjectProtocol] = []
    private var packsObservation: NSKeyValueObservation?
    private var lastError: [String: Date] = [:]
    private var lastProgress: [String: (count: UInt64, at: Date)] = [:]
    private var pending: Set<String> = []
    private var flush: Task<Void, Never>?

    func start() {
        guard !started else { return }
        started = true
        storage.delegate = BasemapAssetTransform.shared
        storage.setMaximumAmbientCacheSize(UInt(Self.ambientCacheBytes)) { error in
            if let error { Self.log.error("ambient cache size not set: \(error.localizedDescription, privacy: .public)") }
        }
        #if DEBUG
        // `-offline-clear-ambient YES`: only the packs are left, to check an area draws from them alone.
        if UserDefaults.standard.bool(forKey: "offline-clear-ambient") { storage.clearAmbientCache { _ in } }
        #endif
        let center = NotificationCenter.default
        observers.append(center.addObserver(forName: .MLNOfflinePackProgressChanged, object: nil, queue: .main) { [weak self] note in
            nonisolated(unsafe) let pack = note.object as? MLNOfflinePack
            MainActor.assumeIsolated { self?.progressChanged(pack) }
        })
        observers.append(center.addObserver(forName: .MLNOfflinePackError, object: nil, queue: .main) { [weak self] note in
            nonisolated(unsafe) let pack = note.object as? MLNOfflinePack
            nonisolated(unsafe) let error = note.userInfo?[MLNOfflinePackUserInfoKey.error] as? NSError
            MainActor.assumeIsolated { self?.errored(pack, error) }
        })
        packsObservation = storage.observe(\.packs, options: [.initial, .new]) { [weak self] storage, _ in
            guard storage.packs != nil else { return }
            Task { @MainActor in self?.loaded() }
        }
    }

    private func loaded() {
        guard !packsLoaded else { return }
        packsLoaded = true
        for pack in storage.packs ?? [] { pack.requestProgress() }
        onPacksLoaded?()
    }

    static func context(of pack: MLNOfflinePack) -> Context? {
        try? JSONDecoder().decode(Context.self, from: pack.context)
    }

    func packs(_ area: String) -> [OfflinePart: MLNOfflinePack] {
        var found: [OfflinePart: MLNOfflinePack] = [:]
        for pack in storage.packs ?? [] where pack.state != .invalid {
            guard let context = Self.context(of: pack), context.area == area else { continue }
            if let older = found[context.part], (older.regionId?.intValue ?? 0) > (pack.regionId?.intValue ?? 0) { continue }
            found[context.part] = pack
        }
        return found
    }

    /// Every area any pack names.
    var areasWithPacks: Set<String> {
        Set((storage.packs ?? []).compactMap { $0.state == .invalid ? nil : Self.context(of: $0)?.area })
    }

    func create(area: String, part: OfflinePart, bounds: OfflineBounds) async throws -> MLNOfflinePack {
        let region = MLNTilePyramidOfflineRegion(
            styleURL: RegionStyle.url(area: area, part: part),
            bounds: MLNCoordinateBounds(sw: CLLocationCoordinate2D(latitude: bounds.south, longitude: bounds.west),
                                        ne: CLLocationCoordinate2D(latitude: bounds.north, longitude: bounds.east)),
            fromZoomLevel: part.zooms.lowerBound, toZoomLevel: part.zooms.upperBound
        )
        region.includesIdeographicGlyphs = false
        let context = try JSONEncoder().encode(Context(area: area, part: part))
        return try await withCheckedThrowingContinuation { continuation in
            storage.addPack(for: region, withContext: context) { pack, error in
                if let pack { continuation.resume(returning: pack) } else { continuation.resume(throwing: error ?? CocoaError(.fileWriteUnknown)) }
            }
        }
    }

    func resume(_ area: String) {
        lastProgress[area] = (lastProgress[area]?.count ?? 0, .now)
        for pack in packs(area).values where pack.state != .complete { pack.resume() }
    }

    func suspend(_ area: String) {
        for pack in packs(area).values where pack.state == .active { pack.suspend() }
    }

    func suspendAll() {
        for pack in storage.packs ?? [] where pack.state == .active { pack.suspend() }
    }

    /// Every resource is revalidated on the next download, so unchanged tiles cost a 304.
    func invalidate(_ area: String) async {
        for pack in packs(area).values {
            await withCheckedContinuation { (continuation: CheckedContinuation<Void, Never>) in
                storage.invalidatePack(pack) { _ in continuation.resume() }
            }
        }
    }

    func remove(_ pack: MLNOfflinePack) async {
        await withCheckedContinuation { (continuation: CheckedContinuation<Void, Never>) in
            storage.removePack(pack) { _ in continuation.resume() }
        }
    }

    func remove(area: String) async {
        for pack in storage.packs ?? [] where pack.state != .invalid && Self.context(of: pack)?.area == area { await remove(pack) }
        lastError[area] = nil
        lastProgress[area] = nil
    }

    /// Once the newest tiles pack is complete, the packs an edit replaced, and those of parts it dropped, go.
    func removeSuperseded(_ area: String, keeping parts: Set<OfflinePart>) async {
        let current = packs(area)
        guard current[.tiles]?.state == .complete else { return }
        let keep = Set(current.filter { parts.contains($0.key) }.compactMap { $0.value.regionId?.intValue })
        let stale = (storage.packs ?? []).filter { pack in
            pack.state != .invalid && Self.context(of: pack)?.area == area && !keep.contains(pack.regionId?.intValue ?? -1)
        }
        for pack in stale { await remove(pack) }
    }

    func progress(_ area: String) -> [OfflineProgress.Pack] {
        let failed = isFailed(area)
        return packs(area).map { part, pack in
            let progress = pack.progress
            return OfflineProgress.Pack(part: part, completed: Int(progress.countOfResourcesCompleted),
                                        expected: Int(progress.countOfResourcesExpected),
                                        precise: progress.countOfResourcesExpected == progress.maximumResourcesExpected,
                                        bytes: Int(progress.countOfBytesCompleted), complete: pack.state == .complete,
                                        failed: failed && pack.state != .complete)
        }
    }

    func isActive(_ area: String) -> Bool { packs(area).values.contains { $0.state == .active } }

    private func isFailed(_ area: String) -> Bool {
        OfflineProgress.isFailed(lastError: lastError[area], lastProgress: lastProgress[area]?.at ?? .distantPast, now: .now,
                                 online: !ConnectivityStore.shared.isOffline)
    }

    private func progressChanged(_ pack: MLNOfflinePack?) {
        guard let pack, let area = Self.context(of: pack)?.area else { return }
        let completed = packs(area).values.reduce(UInt64(0)) { $0 + $1.progress.countOfResourcesCompleted }
        if completed != lastProgress[area]?.count { lastProgress[area] = (completed, .now) }
        report(area)
    }

    /// A dropped connection isn't a failure: the engine retries when the network returns.
    private func errored(_ pack: MLNOfflinePack?, _ error: NSError?) {
        guard let pack, let area = Self.context(of: pack)?.area else { return }
        if error?.code == MLNErrorCode.connectionFailed.rawValue { return }
        Self.log.error("offline pack error \(error?.code ?? 0): \(error?.localizedDescription ?? "unknown", privacy: .public)")
        lastError[area] = .now
        report(area)
        Task {
            try? await Task.sleep(for: .seconds(OfflineProgress.failAfter + 1))
            self.report(area)
        }
    }

    private func report(_ area: String) {
        pending.insert(area)
        guard flush == nil else { return }
        flush = Task {
            try? await Task.sleep(for: Self.progressInterval)
            let areas = pending
            pending = []
            flush = nil
            for area in areas { onChange?(area) }
        }
    }
}
