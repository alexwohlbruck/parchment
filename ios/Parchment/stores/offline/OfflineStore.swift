import Foundation
import Observation
import ParchmentKit

/// What Save an area hands the store: the frame, the chosen options and packages, and how long to keep it.
struct OfflineAreaInput {
    var bounds: OfflineBounds
    /// The chosen options, the basemap included.
    var options: [OfflineLayerOption]
    var packages: [OfflinePackageKind]
    var keepUntil: String?
    var estimatedBytes: Double
    var glyphs: String?
}

/// The saved areas (`offline.store.ts`): their records, downloads, statuses, expiry and timetable refreshes.
/// Tiles live in the engine's packs, packages in files beside the region styles.
@Observable
final class OfflineStore {
    static let shared = OfflineStore()

    /// Every area on the device, whatever its server.
    private(set) var areas: [OfflineRegion] = [] { didSet { publishToEngine() } }
    /// Each downloading area's percent, from the engine's counts.
    private(set) var percents: [String: Int] = [:]
    private(set) var freeBytes: Int64 = 0
    /// Bumped when an area becomes ready, for the page's haptic.
    private(set) var readyCount = 0

    /// The areas drawn on the map while the Offline maps page shows, with the one being pressed.
    struct MapOverlay: Equatable {
        var highlighted: String?
    }

    var overlay: MapOverlay?

    /// The square Save an area frames with, while that page shows.
    struct Frame: Equatable {
        var tooLarge = false
    }

    var frame: Frame?

    @ObservationIgnored private let repository: OfflineRegionRepository
    @ObservationIgnored private let packs: OfflinePackService
    @ObservationIgnored private let downloader: OfflinePackageDownloader
    @ObservationIgnored private let background: OfflineBackgroundTasks
    @ObservationIgnored private let sources: OfflineMapSources
    @ObservationIgnored private var packages: [String: [OfflinePackageKind: OfflineProgress.Package]] = [:]
    @ObservationIgnored private var planned: [String: [OfflinePart: Int]] = [:]
    @ObservationIgnored private var requested: Set<String> = []
    @ObservationIgnored private var refreshingTimetable: Set<String> = []
    @ObservationIgnored private var started = false
    @ObservationIgnored private var loaded = false
    @ObservationIgnored private var reconciled = false
    @ObservationIgnored private var subscriptions: [Subscription] = []
    @ObservationIgnored private var persists = true

    init(repository: OfflineRegionRepository = .shared, packs: OfflinePackService = .shared, downloader: OfflinePackageDownloader = .shared,
         background: OfflineBackgroundTasks = .shared, sources: OfflineMapSources = .shared) {
        self.repository = repository
        self.packs = packs
        self.downloader = downloader
        self.background = background
        self.sources = sources
    }

    // MARK: Reading

    /// The selected server's areas, newest first.
    var regions: [OfflineRegion] {
        let server = Self.normalized(ServerStore.shared.selected)
        return areas.filter { $0.server == server }.sorted { $0.createdAt > $1.createdAt }
    }

    func region(_ id: String) -> OfflineRegion? { areas.first { $0.id == id } }

    var usedBytes: Int { regions.reduce(0) { $0 + $1.bytes } }

    func percent(_ region: OfflineRegion) -> Int {
        percents[region.id] ?? (region.total > 0 ? min(99, (region.saved + region.failed) * 100 / region.total) : 0)
    }

    func refreshFreeSpace() { freeBytes = OfflineFiles.freeBytes() }

    private static func normalized(_ server: URL) -> String { AccountId.normalize(server.absoluteString) }

    private static func base(_ server: URL) -> String {
        var string = server.absoluteString
        while string.hasSuffix("/") { string.removeLast() }
        return string
    }

    // MARK: Lifecycle

    /// Once, at launch.
    func start() {
        guard !started else { return }
        started = true
        packs.onChange = { [weak self] in self?.refresh($0) }
        packs.onPacksLoaded = { [weak self] in Task { await self?.reconcileIfReady() } }
        downloader.onFinish = { [weak self] in self?.packageFinished($0, $1, $2) }
        background.onExpire = { [weak self] in self?.packs.suspend($0) }
        downloader.start()
        packs.start()
        let connectivity = ConnectivityService.shared
        subscriptions.append(connectivity.onReconnected { [weak self] in self?.resumeInterrupted() })
        subscriptions.append(connectivity.onStatusChange { [weak self] status in
            if status.isOffline { self?.packs.suspendAll() }
        })
        subscriptions.append(AuthBootstrap.shared.onForeground { [weak self] in self?.foreground() })
        Task {
            areas = await repository.all()
            #if DEBUG
            if UserDefaults.standard.bool(forKey: "offline-fixture-areas") {
                persists = false
                areas = OfflineFixture.areas(server: Self.normalized(ServerStore.shared.selected))
            }
            #endif
            loaded = true
            await removeExpired()
            await reconcileIfReady()
        }
    }

    func enterBackground() {
        background.enterBackground(downloading: areas.filter { $0.status == .downloading }.map(\.id))
    }

    private func foreground() {
        background.enterForeground()
        Task {
            await removeExpired()
            resumeInterrupted()
        }
    }

    /// After both the records and the engine's packs have loaded: orphaned packs go, missing ones come back.
    private func reconcileIfReady() async {
        guard loaded, packs.packsLoaded, !reconciled else { return }
        reconciled = true
        #if DEBUG
        if UserDefaults.standard.bool(forKey: "offline-fixture-areas") { return }
        #endif
        let ids = Set(areas.map(\.id))
        for orphan in packs.areasWithPacks.subtracting(ids) { await packs.remove(area: orphan) }
        let inFlight = await downloader.inFlight()
        requested = inFlight
        for area in areas {
            var states: [OfflinePackageKind: OfflineProgress.Package] = [:]
            for ref in area.packages ?? [] {
                let file = OfflineFiles.package(area.id, ref.kind)
                if OfflineFiles.exists(file) { states[ref.kind] = .saved(bytes: OfflineFiles.size(file)) }
                else { states[ref.kind] = inFlight.contains(Self.key(area.id, ref.kind)) || area.status != .failed ? .pending : .failed }
            }
            packages[area.id] = states
            let existing = packs.packs(area.id)
            var recreated = false
            for part in area.parts where existing[part] == nil && OfflineFiles.exists(OfflineFiles.style(area.id, part)) {
                if (try? await packs.create(area: area.id, part: part, bounds: area.bounds)) != nil { recreated = true }
            }
            if recreated, area.status != .paused { patch(area.id) { $0.status = .downloading } }
        }
        resumeInterrupted()
        for area in areas { refresh(area.id) }
    }

    /// Downloads a relaunch, a dropped connection or the background interrupted, then the timetables.
    private func resumeInterrupted() {
        guard !ConnectivityStore.shared.isOffline, reconciled else { return }
        for area in areas where area.status == .downloading { run(area.id) }
        refreshTimetables()
    }

    // MARK: Actions

    func create(_ input: OfflineAreaInput, name: String) async -> OfflineRegion {
        let server = ServerStore.shared.selected
        let now = ISO8601DateFormatter().string(from: .now)
        let refs = input.packages.map { OfflinePackageRef(kind: $0, url: OfflinePackages.url(server: Self.base(server), kind: $0, bounds: input.bounds)) }
        let id = UUID().uuidString.lowercased()
        let plan = RegionPlan.plan(input.bounds, options: input.options)
        let parts = writeStyles(id, bounds: input.bounds, plan: plan, glyphs: input.glyphs)
        let area = OfflineRegion(id: id, server: Self.normalized(server), name: name, bounds: input.bounds,
                                 layers: input.options.map { .init(id: $0.id, name: $0.name) }, parts: parts, packages: refs,
                                 keepUntil: input.keepUntil, status: .downloading, total: plan.total + refs.count, saved: 0, failed: 0, bytes: 0,
                                 estimatedBytes: Int(input.estimatedBytes), createdAt: now, updatedAt: now)
        areas.append(area)
        packages[id] = Dictionary(uniqueKeysWithValues: refs.map { ($0.kind, .pending) })
        await repository.save(area)
        for part in parts { _ = try? await packs.create(area: id, part: part, bounds: input.bounds) }
        run(id, starting: true)
        return area
    }

    /// Packs can't change shape, so the new contents get new packs; the old ones go once the new tiles pack is
    /// complete, so tiles both share are never fetched twice.
    func edit(_ id: String, _ input: OfflineAreaInput) async {
        guard let area = region(id) else { return }
        packs.suspend(id)
        let server = ServerStore.shared.selected
        let boundsChanged = area.bounds != input.bounds
        let oldKinds = area.packageKinds
        let refs = input.packages.map { OfflinePackageRef(kind: $0, url: OfflinePackages.url(server: Self.base(server), kind: $0, bounds: input.bounds)) }
        let refetch = Set(input.packages.filter { boundsChanged || !oldKinds.contains($0) })
        for kind in oldKinds where !input.packages.contains(kind) { OfflineFiles.remove(OfflineFiles.package(id, kind)) }
        await downloader.cancel(area: id)
        requested = requested.filter { !$0.hasPrefix("\(id)|") }
        let plan = RegionPlan.plan(input.bounds, options: input.options)
        planned[id] = nil
        let parts = writeStyles(id, bounds: input.bounds, plan: plan, glyphs: input.glyphs)
        patch(id) {
            $0.bounds = input.bounds
            $0.layers = input.options.map { .init(id: $0.id, name: $0.name) }
            $0.parts = parts
            $0.packages = refs
            $0.total = plan.total + refs.count
            $0.keepUntil = input.keepUntil
            $0.estimatedBytes = Int(input.estimatedBytes)
            $0.status = .downloading
            if !input.packages.contains(.timetable) {
                $0.timetableUntil = nil
                $0.timetableSavedAt = nil
            }
        }
        var states: [OfflinePackageKind: OfflineProgress.Package] = [:]
        for kind in input.packages {
            let file = OfflineFiles.package(id, kind)
            states[kind] = refetch.contains(kind) || !OfflineFiles.exists(file) ? .pending : .saved(bytes: OfflineFiles.size(file))
        }
        packages[id] = states
        for part in parts { _ = try? await packs.create(area: id, part: part, bounds: input.bounds) }
        run(id, starting: true)
    }

    func pause(_ id: String) {
        packs.suspend(id)
        Task { await downloader.cancel(area: id) }
        requested = requested.filter { !$0.hasPrefix("\(id)|") }
        background.end(area: id, success: false)
        patch(id) { $0.status = .paused }
    }

    func resume(_ id: String) {
        for (kind, state) in packages[id] ?? [:] where state == .failed { packages[id]?[kind] = .pending }
        patch(id) { $0.status = .downloading }
        run(id, starting: true)
    }

    /// Revalidates every saved resource (cheap 304s for what hasn't changed) and refetches the packages.
    func update(_ id: String) async {
        guard let area = region(id) else { return }
        await packs.invalidate(id)
        packages[id] = Dictionary(uniqueKeysWithValues: (area.packages ?? []).map { ($0.kind, .pending) })
        patch(id) { $0.status = .downloading }
        run(id, starting: true)
    }

    func rename(_ id: String, to name: String) {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, trimmed != region(id)?.name else { return }
        patch(id) { $0.name = trimmed }
    }

    func setKeepUntil(_ id: String, _ day: String?) {
        patch(id) { $0.keepUntil = day }
    }

    func remove(_ id: String) async {
        background.end(area: id, success: false)
        await downloader.cancel(area: id)
        await packs.remove(area: id)
        OfflineFiles.removeArea(id)
        await repository.remove(id)
        areas.removeAll { $0.id == id }
        packages[id] = nil
        planned[id] = nil
        percents[id] = nil
        if areas.isEmpty { OfflineGlyphs.shared.removeAll() }
        refreshFreeSpace()
    }

    func removeExpired() async {
        for area in areas where KeepUntil.isExpired(area.keepUntil) { await remove(area.id) }
    }

    /// Timetables are fetched again well before they run out, so offline departures stay current.
    func refreshTimetables() {
        guard !ConnectivityStore.shared.isOffline else { return }
        let server = ServerStore.shared.selected
        for area in areas where area.status == .ready && area.server == Self.normalized(server) && !refreshingTimetable.contains(area.id) {
            guard let ref = area.packages?.first(where: { $0.kind == .timetable }) else { continue }
            let savedAt = (try? Date(area.timetableSavedAt ?? area.updatedAt, strategy: .iso8601)) ?? .distantPast
            guard Date.now.timeIntervalSince(savedAt) >= OfflinePackages.timetableRefresh else { continue }
            refreshingTimetable.insert(area.id)
            downloader.request(area: area.id, kind: .timetable, url: ref.url, server: server)
        }
    }

    // MARK: Downloading

    /// Resumes the packs and asks for every package still missing; `starting` is a tap that may run on in the background.
    private func run(_ id: String, starting: Bool = false) {
        guard let area = region(id), area.status == .downloading, !ConnectivityStore.shared.isOffline else { return }
        if starting { background.begin(area: id, name: area.name, percent: percent(area)) }
        packs.resume(id)
        let server = ServerStore.shared.selected
        guard area.server == Self.normalized(server) else { return }
        for ref in area.packages ?? [] where (packages[id]?[ref.kind] ?? .pending) == .pending && !requested.contains(Self.key(id, ref.kind)) {
            requested.insert(Self.key(id, ref.kind))
            downloader.request(area: id, kind: ref.kind, url: ref.url, server: server)
        }
        refresh(id)
    }

    private func packageFinished(_ id: String, _ kind: OfflinePackageKind, _ result: OfflinePackageDownloader.Result) {
        requested.remove(Self.key(id, kind))
        guard region(id) != nil else { return OfflineFiles.remove(OfflineFiles.package(id, kind)) }
        let refreshing = refreshingTimetable.remove(id) != nil && kind == .timetable
        switch result {
        case .saved(let bytes):
            packages[id, default: [:]][kind] = .saved(bytes: bytes)
            if kind == .timetable {
                let dates = OfflinePackages.timetableDates(savedAt: .now)
                patch(id) {
                    $0.timetableSavedAt = dates.savedAt
                    $0.timetableUntil = dates.until
                }
            }
        case .failed, .unauthorized:
            if case .unauthorized = result { ApiClient.shared.onUnauthorized?(ServerStore.shared.selected) }
            if !refreshing { packages[id, default: [:]][kind] = .failed }
        case .retry(let after):
            Task {
                try? await Task.sleep(for: .seconds(after))
                if refreshing { self.refreshTimetables() } else { self.run(id) }
            }
        }
        refresh(id)
    }

    /// Folds the packs' and packages' progress into the record, at most every 250 ms per area.
    private func refresh(_ id: String) {
        guard let area = region(id) else { return }
        let parts = Set(area.parts)
        var packProgress = packs.progress(id).filter { parts.contains($0.part) }
        for part in area.parts where !packProgress.contains(where: { $0.part == part }) {
            packProgress.append(OfflineProgress.Pack(part: part, completed: 0, expected: 0, precise: false, bytes: 0, complete: false))
        }
        let states = (area.packages ?? []).map { packages[id]?[$0.kind] ?? .pending }
        let summary = OfflineProgress.summarize(packs: packProgress, planned: plannedCounts(area), packages: states)
        let status = OfflineProgress.status(summary, paused: area.status == .paused)
        if percents[id] != summary.percent { percents[id] = summary.percent }
        background.update(area: id, name: area.name, percent: summary.percent)
        if status == .ready, area.status != .ready {
            background.end(area: id, success: true)
            readyCount += 1
            refreshFreeSpace()
        }
        if status == .failed, area.status != .failed {
            packs.suspend(id)
            background.end(area: id, success: false)
        }
        Task { await packs.removeSuperseded(id, keeping: parts) }
        patch(id) {
            $0.saved = summary.saved
            $0.failed = summary.failed
            $0.bytes = summary.bytes
            if status == .ready, area.status != .ready { $0.updatedAt = ISO8601DateFormatter().string(from: .now) }
            $0.status = status
        }
    }

    private func patch(_ id: String, _ change: (inout OfflineRegion) -> Void) {
        guard let index = areas.firstIndex(where: { $0.id == id }) else { return }
        var next = areas[index]
        change(&next)
        guard next != areas[index] else { return }
        areas[index] = next
        if persists { Task { await repository.save(next) } }
    }

    /// Writes a region style per part the plan's sources fall in, and remembers each part's planned count.
    private func writeStyles(_ id: String, bounds: OfflineBounds, plan: RegionPlan.Plan, glyphs: String?) -> [OfflinePart] {
        let split = RegionStyle.split(plan.sources, bundledOrigins: sources.bundledOrigins)
        OfflineGlyphs.shared.ensure(template: glyphs, fontstacks: sources.fontstacks(), bundled: BasemapStyleService.shared.cache)
        var counts: [OfflinePart: Int] = [:]
        for (part, partSources) in split {
            try? OfflineFiles.writeStyle(RegionStyle.json(area: id, part: part, sources: partSources), area: id, part: part)
            counts[part] = partSources.reduce(0) { sum, source in sum + TileMath.countTilesByZoom(source, bounds).reduce(0) { $0 + $1.count } }
        }
        for part in OfflinePart.allCases where split[part] == nil { OfflineFiles.remove(OfflineFiles.style(id, part)) }
        planned[id] = counts
        return OfflinePart.allCases.filter { split[$0] != nil }
    }

    /// The plan's count per part, read back from the region styles after a relaunch.
    private func plannedCounts(_ area: OfflineRegion) -> [OfflinePart: Int] {
        if let known = planned[area.id] { return known }
        var counts: [OfflinePart: Int] = [:]
        for part in area.parts {
            guard let data = try? Data(contentsOf: OfflineFiles.style(area.id, part)), let style = try? JSONValue(data: data) else { continue }
            counts[part] = (style["sources"]?.objectValue ?? [:]).values.reduce(0) { sum, json in
                guard let source = LayerOptions.offlineSource(LayerOptions.StyleSource(json: json)) else { return sum }
                return sum + TileMath.countTilesByZoom(source, area.bounds).reduce(0) { $0 + $1.count }
            }
        }
        planned[area.id] = counts
        return counts
    }

    private static func key(_ id: String, _ kind: OfflinePackageKind) -> String { "\(id)|\(kind.rawValue)" }

    /// The selected server's ready areas that hold packages, for search and directions with no connection (21c, 21d).
    func publishToEngine() {
        let ready = regions.filter { $0.status == .ready && !($0.packages ?? []).isEmpty }.map { area in
            let file = { (kind: OfflinePackageKind) in
                area.packageKinds.contains(kind) && OfflineFiles.exists(OfflineFiles.package(area.id, kind)) ? OfflineFiles.package(area.id, kind) : nil
            }
            return OfflineEngine.Region(id: area.id, savedAt: "\(area.updatedAt)|\(area.timetableSavedAt ?? "")",
                                        places: file(.places), timetable: file(.timetable), streets: file(.streets))
        }
        OfflineEngine.publish(ready)
    }
}
