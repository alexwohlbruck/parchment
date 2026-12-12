import Foundation

/// Tiles kept for use with no connection (31l), read before the map's cache: the saved areas' packs, then the route
/// corridor. Neither is ever evicted by the cache. Safe to share between threads.
public nonisolated final class OfflineTileSource: @unchecked Sendable {
    public struct Pack: Equatable, Sendable {
        public var id: String
        public var bounds: GeoBounds
        public var variant: String
        public var scale: Int
        public var version: String?
        public var file: URL

        public init(id: String, bounds: GeoBounds, variant: String, scale: Int, version: String?, file: URL) {
            self.id = id
            self.bounds = bounds
            self.variant = variant
            self.scale = scale
            self.version = version
            self.file = file
        }
    }

    public struct Hit: Sendable {
        public var data: Data
        /// The map version it was drawn from, when known.
        public var version: String?
        /// The saved area's pack it came from; nil for the corridor.
        public var packId: String?
    }

    public let corridor: URL
    private let lock = NSLock()
    private var readers: [(pack: Pack, reader: PMTilesReader)] = []

    public init(corridor: URL) {
        self.corridor = corridor
    }

    /// Opens the packs not open yet and closes those no longer listed. A pack that won't open is skipped.
    public func use(_ packs: [Pack]) {
        lock.lock()
        defer { lock.unlock() }
        var next: [(pack: Pack, reader: PMTilesReader)] = []
        for pack in packs {
            if let open = readers.first(where: { $0.pack == pack }) {
                next.append(open)
            } else if let reader = try? PMTilesReader(url: pack.file) {
                next.append((pack, reader))
            }
        }
        readers = next
    }

    /// Whether a pack file opens and reads as PMTiles.
    public static func isReadable(_ file: URL) -> Bool {
        (try? PMTilesReader(url: file)) != nil
    }

    public func tile(_ tile: TileID, variant: String, scale: Int) -> Hit? {
        lock.lock()
        let open = readers
        lock.unlock()
        for (pack, reader) in open where pack.variant == variant && pack.scale == scale && pack.bounds.overlaps(tile) {
            if let data = reader.tile(tile) { return Hit(data: data, version: pack.version, packId: pack.id) }
        }
        let file = corridorFile(tile, variant: variant, scale: scale)
        guard let data = try? Data(contentsOf: file) else { return nil }
        return Hit(data: data, version: try? String(contentsOf: corridor.appending(path: Self.versionFile), encoding: .utf8))
    }

    // MARK: Route corridor

    static let versionFile = "version"

    public func corridorFile(_ tile: TileID, variant: String, scale: Int) -> URL {
        corridor.appending(path: "\(variant)/\(scale)/\(tile.z)/\(tile.x)/\(tile.y).tile")
    }

    public func hasCorridorTile(_ tile: TileID, variant: String, scale: Int) -> Bool {
        FileManager.default.fileExists(atPath: corridorFile(tile, variant: variant, scale: scale).path)
    }

    public func writeCorridor(_ data: Data, tile: TileID, variant: String, scale: Int, version: String) {
        let file = corridorFile(tile, variant: variant, scale: scale)
        try? FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
        try? data.write(to: file, options: .atomic)
        try? Data(version.utf8).write(to: corridor.appending(path: Self.versionFile), options: .atomic)
    }

    public func clearCorridor() {
        try? FileManager.default.removeItem(at: corridor)
    }
}
