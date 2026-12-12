import Foundation

/// Reads tiles out of a PMTiles v3 archive (31l *What a pack is*), as the server writes them: uncompressed directories,
/// one leaf level at most. Safe to share between threads.
public nonisolated final class PMTilesReader: @unchecked Sendable {
    public enum ReadError: Error { case notPMTiles, compressed, truncated }

    private struct Entry {
        var tileId: UInt64
        var offset: UInt64
        var length: Int
        var runLength: Int
    }

    static let headerBytes = 127
    static let compressionNone: UInt8 = 1
    static let maxDepth = 4
    static let leafCacheSize = 8

    public let minZoom: Int
    public let maxZoom: Int
    public let bounds: GeoBounds
    /// 1 MVT, 2 PNG, 3 JPEG, 4 WebP.
    public let tileType: Int

    private let handle: FileHandle
    private let lock = NSLock()
    private let leafOffset: UInt64
    private let dataOffset: UInt64
    private let root: [Entry]
    private var leaves = LRUCache<UInt64, [Entry]>(capacity: leafCacheSize)

    public init(url: URL) throws {
        handle = try FileHandle(forReadingFrom: url)
        let header = try Self.read(handle, at: 0, length: Self.headerBytes)
        guard header.count == Self.headerBytes, String(decoding: header.prefix(7), as: UTF8.self) == "PMTiles", header[7] == 3 else {
            throw ReadError.notPMTiles
        }
        guard header[97] == Self.compressionNone else { throw ReadError.compressed }
        leafOffset = header.uint64(at: 40)
        dataOffset = header.uint64(at: 56)
        tileType = Int(header[99])
        minZoom = Int(header[100])
        maxZoom = Int(header[101])
        bounds = GeoBounds(west: header.degrees(at: 102), south: header.degrees(at: 106), east: header.degrees(at: 110), north: header.degrees(at: 114))
        root = try Self.directory(Self.read(handle, at: header.uint64(at: 8), length: Int(header.uint64(at: 16))))
    }

    deinit {
        try? handle.close()
    }

    /// The tile's bytes, or nil when the archive doesn't hold it.
    public func tile(_ tile: TileID) -> Data? {
        guard (minZoom...maxZoom).contains(tile.z) else { return nil }
        let id = Self.tileId(tile)
        lock.lock()
        defer { lock.unlock() }
        var directory = root
        for _ in 0..<Self.maxDepth {
            guard let entry = Self.find(directory, id) else { return nil }
            if entry.runLength == 0 {
                if let cached = leaves.value(for: entry.offset) {
                    directory = cached
                } else {
                    guard let data = try? Self.read(handle, at: leafOffset + entry.offset, length: entry.length),
                          let leaf = try? Self.directory(data) else { return nil }
                    _ = leaves.insert(leaf, for: entry.offset)
                    directory = leaf
                }
                continue
            }
            guard id < entry.tileId + UInt64(entry.runLength) else { return nil }
            return try? Self.read(handle, at: dataOffset + entry.offset, length: entry.length)
        }
        return nil
    }

    /// The tile's position on the Hilbert curve after every tile of the lower zooms, as PMTiles numbers them.
    public static func tileId(_ tile: TileID) -> UInt64 {
        var before: UInt64 = 0
        for i in 0..<tile.z { before += 1 << (2 * UInt64(i)) }
        var x = UInt64(tile.x), y = UInt64(tile.y)
        let n: UInt64 = 1 << UInt64(tile.z)
        var d: UInt64 = 0
        var s = n / 2
        while s >= 1 {
            let rx: UInt64 = x & s > 0 ? 1 : 0
            let ry: UInt64 = y & s > 0 ? 1 : 0
            d += s * s * ((3 * rx) ^ ry)
            if ry == 0 {
                if rx == 1 {
                    x = n - 1 - x
                    y = n - 1 - y
                }
                swap(&x, &y)
            }
            s /= 2
        }
        return before + d
    }

    private static func read(_ handle: FileHandle, at offset: UInt64, length: Int) throws -> Data {
        try handle.seek(toOffset: offset)
        guard let data = try handle.read(upToCount: length), data.count == length else { throw ReadError.truncated }
        return data
    }

    private static func find(_ entries: [Entry], _ id: UInt64) -> Entry? {
        var low = 0, high = entries.count - 1
        var found: Entry?
        while low <= high {
            let mid = (low + high) / 2
            if entries[mid].tileId <= id {
                found = entries[mid]
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return found
    }

    private static func directory(_ data: Data) throws -> [Entry] {
        var bytes = data.makeIterator()
        func varint() throws -> UInt64 {
            var value: UInt64 = 0
            var shift: UInt64 = 0
            while let byte = bytes.next() {
                value |= UInt64(byte & 0x7f) << shift
                if byte < 0x80 { return value }
                shift += 7
            }
            throw ReadError.truncated
        }
        let count = Int(try varint())
        var ids = [UInt64](), last: UInt64 = 0
        for _ in 0..<count {
            last += try varint()
            ids.append(last)
        }
        let runs = try (0..<count).map { _ in Int(try varint()) }
        let lengths = try (0..<count).map { _ in Int(try varint()) }
        var offsets = [UInt64]()
        for i in 0..<count {
            let value = try varint()
            offsets.append(value == 0 && i > 0 ? offsets[i - 1] + UInt64(lengths[i - 1]) : value - 1)
        }
        return (0..<count).map { Entry(tileId: ids[$0], offset: offsets[$0], length: lengths[$0], runLength: runs[$0]) }
    }
}

nonisolated private extension Data {
    func uint64(at offset: Int) -> UInt64 {
        (0..<8).reduce(UInt64(0)) { $0 | UInt64(self[startIndex + offset + $1]) << (8 * UInt64($1)) }
    }

    /// A little-endian Int32 of degrees × 10⁷.
    func degrees(at offset: Int) -> Double {
        let raw = (0..<4).reduce(UInt32(0)) { $0 | UInt32(self[startIndex + offset + $1]) << (8 * UInt32($1)) }
        return Double(Int32(bitPattern: raw)) / 1e7
    }
}
