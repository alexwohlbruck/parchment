import Foundation
import ParchmentKit

/// The planned route's tiles, z13–z16 within 300 m (31l), fetched when guidance starts on the watch or a route over
/// 1 km is previewed, and kept until the trip ends. Up to 40 MB on Wi-Fi, 8 MB on cellular.
@MainActor
final class RouteCorridor {
    static let shared = RouteCorridor()
    nonisolated static let concurrency = 4

    private var task: Task<Void, Never>?
    private var line: [Coordinates] = []
    /// Asked for before the map's manifest loaded.
    private var pending: (line: [Coordinates], guiding: Bool)?

    /// Fetches the corridor for `line`. A preview replaces the last one; while guiding, a reroute's adds to it. A line
    /// already fetched, or a preview under 1 km, is left.
    func prefetch(_ line: [Coordinates], guiding: Bool) {
        guard line.count > 1, line != self.line, guiding || OfflinePacks.length(line) > OfflinePacks.corridorMinLength else { return }
        guard let loader = MapTileStore.shared.loader else {
            pending = (line, guiding)
            return MapTileStore.shared.prepare()
        }
        pending = nil
        task?.cancel()
        if !guiding, !self.line.isEmpty { OfflineAreasStore.shared.tiles.clearCorridor() }
        self.line = line
        let tiles = OfflineAreasStore.shared.tiles
        task = Task.detached(priority: .utility) {
            await Self.fetch(line, loader: loader, into: tiles)
        }
    }

    /// The map's manifest loaded: fetch what was asked for before it.
    func loaderReady() {
        if let pending { prefetch(pending.line, guiding: pending.guiding) }
    }

    /// The trip ended: its corridor goes.
    func clear() {
        pending = nil
        task?.cancel()
        task = nil
        line = []
        OfflineAreasStore.shared.tiles.clearCorridor()
    }

    private nonisolated static func fetch(_ line: [Coordinates], loader: RasterTileLoader, into tiles: OfflineTileSource) async {
        guard let cover = OfflinePacks.corridorTiles(line) else { return }
        let variant = loader.variant, scale = loader.scale, version = loader.manifest.version
        let pending = cover.filter { !tiles.hasCorridorTile($0, variant: variant, scale: scale) }
        var cap = OfflinePacks.corridorCapWiFi
        var session = Self.session(cellular: false)
        var bytes = 0
        var index = 0
        while index < pending.count, bytes < cap, !Task.isCancelled {
            let batch = Array(pending[index..<min(index + concurrency, pending.count)])
            index += batch.count
            let results = await withTaskGroup(of: (TileID, Result<Data, Error>).self) { group in
                for tile in batch {
                    group.addTask { [session] in
                        do { return (tile, .success(try await loader.data(tile, session: session))) } catch { return (tile, .failure(error)) }
                    }
                }
                var out: [(TileID, Result<Data, Error>)] = []
                for await result in group { out.append(result) }
                return out
            }
            for (tile, result) in results {
                switch result {
                case .success(let data):
                    tiles.writeCorridor(data, tile: tile, variant: variant, scale: scale, version: version)
                    bytes += data.count
                case .failure(let error):
                    guard (error as? URLError)?.networkUnavailableReason == .cellular, cap == OfflinePacks.corridorCapWiFi else { continue }
                    cap = OfflinePacks.corridorCapCellular
                    session = Self.session(cellular: true)
                    index -= batch.count
                }
            }
            if results.allSatisfy({ if case .failure(let error) = $0.1 { MapTileStore.isConnectivity(error) } else { false } }) { return }
        }
    }

    /// Wi-Fi first; the cellular session is used only when that one is refused for being on cellular.
    private nonisolated static func session(cellular: Bool) -> URLSession {
        let configuration = URLSessionConfiguration.default
        configuration.allowsCellularAccess = cellular
        configuration.httpMaximumConnectionsPerHost = concurrency
        configuration.urlCache = nil
        configuration.timeoutIntervalForRequest = 15
        return URLSession(configuration: configuration)
    }
}
