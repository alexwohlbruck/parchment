import Foundation

/// Reads one file out of a zip archive, enough for a KMZ's KML: stored or deflated entries, found through the central
/// directory.
nonisolated enum ZipRead {
    /// The first entry whose name has `ext`, outside macOS's resource fork folder.
    static func firstEntry(_ archive: Data, withExtension ext: String) -> Data? {
        let bytes = [UInt8](archive)
        guard let end = endOfCentralDirectory(bytes) else { return nil }
        let count = Int(u16(bytes, end + 10))
        var offset = Int(u32(bytes, end + 16))
        for _ in 0..<count {
            guard offset + 46 <= bytes.count, u32(bytes, offset) == 0x0201_4B50 else { return nil }
            let method = u16(bytes, offset + 10)
            let compressed = Int(u32(bytes, offset + 20))
            let nameLength = Int(u16(bytes, offset + 28))
            let extraLength = Int(u16(bytes, offset + 30))
            let commentLength = Int(u16(bytes, offset + 32))
            let local = Int(u32(bytes, offset + 42))
            guard offset + 46 + nameLength <= bytes.count else { return nil }
            let name = String(decoding: bytes[(offset + 46)..<(offset + 46 + nameLength)], as: UTF8.self)
            offset += 46 + nameLength + extraLength + commentLength
            guard (name as NSString).pathExtension.lowercased() == ext, !name.hasPrefix("__MACOSX/") else { continue }
            return entry(bytes, local: local, compressed: compressed, method: method)
        }
        return nil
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
