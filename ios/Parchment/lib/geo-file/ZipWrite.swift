import Foundation

/// Packs files into a zip archive, deflated where that makes them smaller, as the web's `zipSync`.
nonisolated enum ZipWrite {
    struct Entry: Sendable {
        var path: String
        var data: Data
    }

    static func archive(_ entries: [Entry]) -> Data {
        var out = Data()
        var directory = Data()
        for entry in entries {
            let name = Data(entry.path.utf8)
            let crc = crc32(entry.data)
            let deflated = (try? (entry.data as NSData).compressed(using: .zlib) as Data).flatMap { $0.count < entry.data.count ? $0 : nil }
            let stored = deflated ?? entry.data
            let method: UInt16 = deflated == nil ? 0 : 8
            let offset = UInt32(out.count)

            var local = Data()
            local.append(u32: 0x0403_4B50)
            local.append(u16: 20)
            local.append(u16: 0x0800)
            local.append(u16: method)
            local.append(u16: 0)
            local.append(u16: 0x21)
            local.append(u32: crc)
            local.append(u32: UInt32(stored.count))
            local.append(u32: UInt32(entry.data.count))
            local.append(u16: UInt16(name.count))
            local.append(u16: 0)
            out.append(local)
            out.append(name)
            out.append(stored)

            directory.append(u32: 0x0201_4B50)
            directory.append(u16: 20)
            directory.append(u16: 20)
            directory.append(u16: 0x0800)
            directory.append(u16: method)
            directory.append(u16: 0)
            directory.append(u16: 0x21)
            directory.append(u32: crc)
            directory.append(u32: UInt32(stored.count))
            directory.append(u32: UInt32(entry.data.count))
            directory.append(u16: UInt16(name.count))
            directory.append(u16: 0)
            directory.append(u16: 0)
            directory.append(u16: 0)
            directory.append(u16: 0)
            directory.append(u32: 0)
            directory.append(u32: offset)
            directory.append(name)
        }
        let directoryOffset = UInt32(out.count)
        out.append(directory)
        out.append(u32: 0x0605_4B50)
        out.append(u16: 0)
        out.append(u16: 0)
        out.append(u16: UInt16(entries.count))
        out.append(u16: UInt16(entries.count))
        out.append(u32: UInt32(directory.count))
        out.append(u32: directoryOffset)
        out.append(u16: 0)
        return out
    }

    private static let table: [UInt32] = (0..<256).map { n in
        (0..<8).reduce(UInt32(n)) { c, _ in c & 1 == 1 ? 0xEDB8_8320 ^ (c >> 1) : c >> 1 }
    }

    static func crc32(_ data: Data) -> UInt32 {
        ~data.reduce(~UInt32(0)) { crc, byte in table[Int((crc ^ UInt32(byte)) & 0xFF)] ^ (crc >> 8) }
    }
}

nonisolated private extension Data {
    mutating func append(u16 value: UInt16) {
        append(contentsOf: [UInt8(value & 0xFF), UInt8(value >> 8)])
    }

    mutating func append(u32 value: UInt32) {
        append(contentsOf: [UInt8(value & 0xFF), UInt8((value >> 8) & 0xFF), UInt8((value >> 16) & 0xFF), UInt8(value >> 24)])
    }
}
