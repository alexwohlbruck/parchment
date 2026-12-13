import CoreGraphics
import Foundation
import Observation
import ParchmentKit
import SwiftUI

/// The watch map's tiles (31i): the manifest, 24 decoded tiles in memory, and the requests the camera asks for.
@Observable
final class MapTileStore {
    static let shared = MapTileStore()

    static let memoryCapacity = 24
    static let fadeDuration: TimeInterval = 0.15
    /// Requests wait this long after the camera last changed while it moves, so a gesture frame never does I/O.
    static let throttle: Duration = .milliseconds(100)

    enum Status: Equatable {
        case loading
        case ready
        case unavailable
    }

    private(set) var status: Status = .loading
    /// Bumped when a tile arrives, so maps redraw.
    private(set) var revision = 0
    /// True for `fadeDuration` after a tile arrives, so maps animate its fade.
    private(set) var isFading = false
    private(set) var background = Color.black
    private(set) var credits: [String] = []
    /// The last request couldn't reach the server, so places nothing can draw show as not saved for offline (31l).
    private(set) var isOffline = false

    @ObservationIgnored private(set) var pyramid = TilePyramid()
    @ObservationIgnored private(set) var scale = 2
    /// What the map draws from, for asking for packs and the corridor in the same variant and scale.
    @ObservationIgnored private(set) var loader: RasterTileLoader?
    @ObservationIgnored private var manifest: RasterTileManifest?
    @ObservationIgnored private var source: RasterTileSource?
    @ObservationIgnored private var session: URLSession?
    @ObservationIgnored private var memory = LRUCache<TileID, CGImage>(capacity: memoryCapacity)
    @ObservationIgnored private var arrivals: [TileID: Date] = [:]
    @ObservationIgnored private var queue = TileFetchQueue()
    @ObservationIgnored private var tasks: [TileID: Task<Void, Never>] = [:]
    @ObservationIgnored private var pending: (camera: MapCamera, viewport: CGSize, still: Bool)?
    @ObservationIgnored private var lastPlanned: MapCamera?
    @ObservationIgnored private var lastPruned: MapCamera?
    @ObservationIgnored private var tick: Task<Void, Never>?
    @ObservationIgnored private var retry: Task<Void, Never>?
    @ObservationIgnored private var fadeEnd: Task<Void, Never>?
    @ObservationIgnored private var preparing: Task<Void, Never>?
    @ObservationIgnored private let disk = TileDiskCache(directory: TileDiskCache.standard)
    @ObservationIgnored private var pressure: DispatchSourceMemoryPressure?

    init() {
        let source = DispatchSource.makeMemoryPressureSource(eventMask: [.warning, .critical], queue: .main)
        source.setEventHandler { [weak self] in MainActor.assumeIsolated { self?.dropMemory() } }
        source.resume()
        pressure = source
    }

    /// Fetches the manifest once per session; maps call it as they appear.
    func prepare() {
        guard loader == nil, preparing == nil else { return }
        status = .loading
        preparing = Task {
            defer { preparing = nil }
            let source = Self.source()
            let session = RasterTileLoader.session()
            do {
                let manifest: RasterTileManifest
                do {
                    manifest = try await RasterTileLoader.manifest(from: source, session: session)
                    Self.keep(manifest)
                } catch {
                    guard let kept = Self.kept() else { throw error }
                    manifest = kept
                    isOffline = Self.isConnectivity(error)
                }
                guard Self.variant(manifest) != nil else { return status = .unavailable }
                self.manifest = manifest
                self.source = source
                self.session = session
                scale = manifest.scale(for: WatchDevice.screenScale)
                pyramid = TilePyramid(minZoom: manifest.minZoom, maxZoom: manifest.maxZoom)
                credits = manifest.creditLines
                useVariant()
                RouteCorridor.shared.loaderReady()
                status = .ready
                if let pending { request(pending.camera, viewport: pending.viewport, still: pending.still) }
            } catch {
                status = .unavailable
            }
        }
    }

    /// Standard or Outdoors (31n), dark, in feet where the user's units are imperial.
    private static func variant(_ manifest: RasterTileManifest) -> String? {
        let imperial = WatchContextStore.shared.context?.settings.units == .imperial
        return OutdoorsStore.shared.style.variant(in: manifest.variants, dark: true, imperial: imperial, standard: manifest.preferredVariant)
    }

    private func useVariant() {
        guard let manifest, let source, let session, let variant = Self.variant(manifest), variant != loader?.variant else { return }
        background = manifest.background[variant].map { Color(css: $0) } ?? .black
        loader = RasterTileLoader(manifest: manifest, variant: variant, scale: scale, source: source, session: session, disk: disk,
                                  offline: OfflineAreasStore.shared.tiles)
        OfflineAreasStore.packTarget = (variant, scale)
        OfflineAreasStore.shared.openPacks()
    }

    /// The map's style or the units changed: draw the other variant, dropping the old one's tiles.
    func styleChanged() {
        let before = loader?.variant
        useVariant()
        guard loader?.variant != before else { return }
        tasks.values.forEach { $0.cancel() }
        tasks = [:]
        queue = TileFetchQueue()
        memory.removeAll()
        arrivals = [:]
        revision &+= 1
        if let pending { request(pending.camera, viewport: pending.viewport, still: pending.still) }
    }

    /// The tile's image if it's in memory, marking it used. Called while drawing.
    func image(_ tile: TileID) -> CGImage? {
        memory.value(for: tile)
    }

    func isAvailable(_ tile: TileID) -> Bool {
        memory.contains(tile)
    }

    /// 0…1 while a tile fades in; 1 once it has.
    func opacity(_ tile: TileID, at date: Date) -> Double {
        guard let arrived = arrivals[tile] else { return 1 }
        return min(max(date.timeIntervalSince(arrived) / Self.fadeDuration, 0), 1)
    }

    /// The camera changed. Requests follow on a throttle, never in the same call, so a gesture frame does no I/O.
    func cameraChanged(_ camera: MapCamera, viewport: CGSize, still: Bool) {
        pending = (camera, viewport, still)
        guard tick == nil else { return }
        tick = Task {
            if !still { try? await Task.sleep(for: Self.throttle) }
            tick = nil
            guard let pending else { return }
            request(pending.camera, viewport: pending.viewport, still: pending.still)
        }
    }

    func wipe() {
        tasks.values.forEach { $0.cancel() }
        tasks = [:]
        queue = TileFetchQueue()
        memory.removeAll()
        arrivals = [:]
        loader = nil
        manifest = nil
        status = .loading
        try? FileManager.default.removeItem(at: Self.manifestFile)
        Task { await disk.wipe() }
    }

    private func request(_ camera: MapCamera, viewport: CGSize, still: Bool) {
        guard let loader, viewport.width > 0 else { return }
        let now = Date.now
        let level = pyramid.level(for: camera.zoom)
        if let lastPlanned, lastPlanned != camera { queue.mapMoved(now: now) }
        lastPlanned = camera
        if let lastPruned, lastPruned.distanceInTiles(to: camera, level: level) > TileFetchQueue.pruneDistance || pyramid.level(for: lastPruned.zoom) != level {
            for tile in queue.prune(keeping: pyramid.retained(camera, viewport: viewport)) { tasks.removeValue(forKey: tile)?.cancel() }
            self.lastPruned = camera
        } else if lastPruned == nil {
            lastPruned = camera
        }
        let wanted = Array(pyramid.fetchOrder(camera, viewport: viewport, still: still).prefix(Self.memoryCapacity))
        for tile in queue.start(wanted: wanted, isLoaded: { memory.contains($0) }, now: now) {
            tasks[tile] = Task { await load(tile, with: loader) }
        }
        scheduleRetry(now: now)
    }

    private func load(_ tile: TileID, with loader: RasterTileLoader) async {
        if let cached = await loader.cached(tile), Self.drawsCached(cached.packId) {
            guard !Task.isCancelled else { return }
            arrived(tile, image: cached.image, fade: false)
            if let pack = cached.packId { OfflineAreasStore.shared.touch(pack: pack) }
            if cached.isCurrent { return finished(tile) }
        }
        do {
            #if DEBUG
            if LaunchFixture.tilesOffline { throw URLError(.notConnectedToInternet) }
            #endif
            let image = try await loader.fetch(tile)
            guard !Task.isCancelled else { return }
            isOffline = false
            arrived(tile, image: image, fade: true)
            finished(tile)
        } catch is CancellationError {
            queue.cancelled(tile)
        } catch {
            guard !Task.isCancelled else { return }
            tasks[tile] = nil
            if Self.isConnectivity(error) {
                isOffline = true
                await loadSavedAncestor(of: tile, with: loader)
            }
            if case .retryAfter(let seconds) = error as? RasterTileError {
                queue.failed(tile, now: .now, retryAfter: seconds)
            } else if (error as? URLError)?.code == .cancelled {
                queue.cancelled(tile)
            } else {
                queue.failed(tile, now: .now)
            }
            scheduleRetry(now: .now)
        }
    }

    /// Past a pack's deepest zoom, nothing else asks for its tiles: with no connection, the nearest saved ancestor is
    /// loaded so the map scales it up rather than showing nothing.
    private func loadSavedAncestor(of tile: TileID, with loader: RasterTileLoader) async {
        var parent = tile.parent
        for _ in 0..<pyramid.ancestorDepth {
            guard let ancestor = parent else { return }
            if memory.contains(ancestor) { return }
            if let cached = await loader.cached(ancestor), Self.drawsCached(cached.packId) { return arrived(ancestor, image: cached.image, fade: false) }
            parent = ancestor.parent
        }
    }

    private func arrived(_ tile: TileID, image: CGImage, fade: Bool) {
        let wasShown = memory.contains(tile)
        memory.insert(image, for: tile)
        if fade, !wasShown, !WatchDevice.reduceMotion {
            arrivals[tile] = .now
            startFade()
        }
        revision &+= 1
    }

    private func finished(_ tile: TileID) {
        tasks[tile] = nil
        queue.succeeded(tile)
        if let pending { request(pending.camera, viewport: pending.viewport, still: pending.still) }
    }

    private func startFade() {
        isFading = true
        fadeEnd?.cancel()
        fadeEnd = Task {
            try? await Task.sleep(for: .milliseconds(Int(Self.fadeDuration * 1000) + 20))
            guard !Task.isCancelled else { return }
            arrivals = [:]
            isFading = false
        }
    }

    private func scheduleRetry(now: Date) {
        retry?.cancel()
        guard let due = queue.nextRetry(after: now) else { return }
        retry = Task {
            try? await Task.sleep(for: .seconds(due.timeIntervalSince(now)))
            guard !Task.isCancelled, let pending else { return }
            request(pending.camera, viewport: pending.viewport, still: pending.still)
        }
    }

    /// Whether anything (a tile, an ancestor or children) can draw the middle of the screen.
    func canDrawCentre(_ camera: MapCamera, viewport: CGSize) -> Bool {
        let point = CGSize(width: 1, height: 1)
        let slots = pyramid.cover(camera, viewport: point, level: pyramid.level(for: camera.zoom))
        return !pyramid.draws(for: slots, isAvailable: isAvailable).isEmpty
    }

    /// `-watch-tiles-offline` draws only saved areas, as a watch that never browsed here would.
    private static func drawsCached(_ packId: String?) -> Bool {
        #if DEBUG
        if LaunchFixture.tilesOffline { return packId != nil }
        #endif
        return true
    }

    nonisolated static func isConnectivity(_ error: Error) -> Bool {
        guard let code = (error as? URLError)?.code else { return false }
        return [.notConnectedToInternet, .networkConnectionLost, .cannotConnectToHost, .cannotFindHost, .timedOut, .dataNotAllowed,
                .internationalRoamingOff].contains(code)
    }

    /// The manifest is kept on disk, so the map opens from packs with no connection.
    private static var manifestFile: URL { TileDiskCache.standard.deletingLastPathComponent().appending(path: "map-manifest.json") }

    private static func keep(_ manifest: RasterTileManifest) {
        try? JSONEncoder().encode(manifest).write(to: manifestFile, options: .atomic)
    }

    private static func kept() -> RasterTileManifest? {
        (try? Data(contentsOf: manifestFile)).flatMap { try? JSONDecoder().decode(RasterTileManifest.self, from: $0) }
    }

    private func dropMemory() {
        memory.removeAll()
        revision &+= 1
    }

    /// The API's manifest, or in development `-watch-tile-manifest <url>` (any server with the same manifest shape).
    private static func source() -> RasterTileSource {
        let session = WatchSessionStore.shared
        #if DEBUG
        if let override = UserDefaults.standard.string(forKey: "watch-tile-manifest"), let url = URL(string: override) {
            return RasterTileSource(manifestURL: url, token: nil)
        }
        #endif
        return .api(session.api.baseURL, token: session.api.sessionToken(for: session.api.baseURL))
    }
}
