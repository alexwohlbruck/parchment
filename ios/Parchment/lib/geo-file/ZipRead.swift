import Foundation

/// Reads files out of a zip archive, enough for a KMZ's KML or a Takeout export: stored or deflated entries, found
/// through the central directory.
nonisolated enum ZipRead {
    /// The first entry whose name has `ext`, outside macOS's resource fork folder.
    static func firstEntry(_ archive: Data, withExtension ext: String) -> Data? {
        entries(archive, limit: 1) { ($0 as NSString).pathExtension.lowercased() == ext }.first?.data
    }

    /// Whether the data is a zip archive at all.
    static func isArchive(_ data: Data) -> Bool {
        endOfCentralDirectory([UInt8](data)) != nil
    }

    /// Every entry whose path `include` accepts, in archive order, outside macOS's resource fork folder.
    static func entries(_ archive: Data, limit: Int = .max, where include: (String) -> Bool) -> [(path: String, data: Data)] {
        let bytes = [UInt8](archive)
        guard let end = endOfCentralDirectory(bytes) else { return [] }
        let count = Int(u16(bytes, end + 10))
        var offset = Int(u32(bytes, end + 16))
        var found: [(path: String, data: Data)] = []
        for _ in 0..<count where found.count < limit {
            guard offset + 46 <= bytes.count, u32(bytes, offset) == 0x0201_4B50 else { break }
            let method = u16(bytes, offset + 10)
            let compressed = Int(u32(bytes, offset + 20))
            let nameLength = Int(u16(bytes, offset + 28))
            let extraLength = Int(u16(bytes, offset + 30))
            let commentLength = Int(u16(bytes, offset + 32))
            let local = Int(u32(bytes, offset + 42))
            guard offset + 46 + nameLength <= bytes.count else { break }
            let name = String(decoding: bytes[(offset + 46)..<(offset + 46 + nameLength)], as: UTF8.self)
            offset += 46 + nameLength + extraLength + commentLength
            guard !name.hasPrefix("__MACOSX/"), !name.hasSuffix("/"), include(name),
                  let data = entry(bytes, local: local, compressed: compressed, method: method)
            else { continue }
            found.append((name, data))
        }
        return found
    }

    private static func entry(_ bytes: [UInt8], local: Int, compressed: Int, method: UInt16) -> Data? {
        guard local + 30 <= bytes.count, u32(bytes, local) == 0x0403_4B50 else { return nil }
        let start = local + 30 + Int(u16(bytes, local + 26)) + Int(u16(bytes, local + 28))
        guard start + compressed <= bytes.count else { return nil }
        let data = Data(bytes[start..<(start + compressed)])
        switch method {
        case 0: return data
        case 8: return try? (data as NSData).decompressed(using: .zlib) as Data
        default: return nil
        }
    }

    private static func endOfCentralDirectory(_ bytes: [UInt8]) -> Int? {
        guard bytes.count >= 22 else { return nil }
        let floor = max(0, bytes.count - 22 - 0xFFFF)
        for index in stride(from: bytes.count - 22, through: floor, by: -1) where u32(bytes, index) == 0x0605_4B50 {
            return index
        }
        return nil
    }

    private static func u16(_ bytes: [UInt8], _ at: Int) -> UInt16 {
        UInt16(bytes[at]) | UInt16(bytes[at + 1]) << 8
    }

    private static func u32(_ bytes: [UInt8], _ at: Int) -> UInt32 {
        UInt32(bytes[at]) | UInt32(bytes[at + 1]) << 8 | UInt32(bytes[at + 2]) << 16 | UInt32(bytes[at + 3]) << 24
    }
}
