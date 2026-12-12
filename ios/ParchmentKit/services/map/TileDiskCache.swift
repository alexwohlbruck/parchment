import Foundation

/// Encoded tiles on disk in a byte-bounded LRU (31i: 64 MB in the caches directory). A tile is filed without its version,
/// so an older version's file is still found and shown while the current one loads.
public actor TileDiskCache {
    public static let defaultCapacity = 64 * 1024 * 1024

    public struct Hit: Sendable {
        public var data: Data
        public var isCurrent: Bool
    }

    private let directory: URL
    private var index: LRUCache<String, String>
    private var loaded = false

    public init(directory: URL, capacity: Int = defaultCapacity) {
        self.directory = directory
        index = LRUCache(capacity: capacity)
    }

    public static var standard: URL {
        FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0].appendingPathComponent("map-tiles", isDirectory: true)
    }

    /// `slot` names the tile without its version (`variant/scale/z/x/y`).
    public func read(slot: String, version: String) -> Hit? {
        loadIndex()
        guard let stored = index.value(for: slot), let data = try? Data(contentsOf: file(slot)) else { return nil }
        try? FileManager.default.setAttributes([.modificationDate: Date()], ofItemAtPath: file(slot).path)
        return Hit(data: data, isCurrent: stored == version)
    }

    public func write(_ data: Data, slot: String, version: String) {
        loadIndex()
        let url = file(slot)
        try? FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
        guard (try? data.write(to: url, options: .atomic)) != nil else { return }
        try? FileManager.default.setAttributes([.modificationDate: Date()], ofItemAtPath: url.path)
        try? Data(version.utf8).write(to: versionFile(slot), options: .atomic)
        for evicted in index.insert(version, for: slot, cost: data.count) {
            try? FileManager.default.removeItem(at: file(evicted))
            try? FileManager.default.removeItem(at: versionFile(evicted))
        }
    }

    public func wipe() {
        try? FileManager.default.removeItem(at: directory)
        index.removeAll()
    }

    private func file(_ slot: String) -> URL { directory.appendingPathComponent(slot + ".tile") }
    private func versionFile(_ slot: String) -> URL { directory.appendingPathComponent(slot + ".version") }

    /// Rebuilds the LRU from the files, oldest first, so a relaunch keeps the cache and its order.
    private func loadIndex() {
        guard !loaded else { return }
        loaded = true
        let keys: [URLResourceKey] = [.contentModificationDateKey, .fileSizeKey]
        guard let files = FileManager.default.enumerator(at: directory, includingPropertiesForKeys: keys)?.allObjects as? [URL] else { return }
        let tiles = files.filter { $0.pathExtension == "tile" }.compactMap { url -> (String, Date, Int)? in
            guard let values = try? url.resourceValues(forKeys: Set(keys)) else { return nil }
            let slot = String(url.path.dropFirst(directory.path.count + 1).dropLast(".tile".count))
            return (slot, values.contentModificationDate ?? .distantPast, values.fileSize ?? 0)
        }
        for (slot, _, size) in tiles.sorted(by: { $0.1 < $1.1 }) {
            let version = (try? String(contentsOf: versionFile(slot), encoding: .utf8)) ?? ""
            for evicted in index.insert(version, for: slot, cost: size) {
                try? FileManager.default.removeItem(at: file(evicted))
                try? FileManager.default.removeItem(at: versionFile(evicted))
            }
        }
    }
}
