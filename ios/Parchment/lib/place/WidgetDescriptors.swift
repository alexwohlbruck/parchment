import Foundation

/// The pure half of `useWidgets.ts`: widget keys and the data a static descriptor carries.
nonisolated enum WidgetDescriptors {
    /// The widgets this build draws. Transit waits for its own feature.
    static let supported: Set<WidgetType> = [.relatedPlaces, .osmTags, .bikeshare]

    /// `type`, or `type:<strategy>`, so several related-places widgets coexist (`descriptorKey`).
    static func key(_ descriptor: WidgetDescriptor) -> String {
        guard case .string(let strategy)? = descriptor.params["strategy"], !strategy.isEmpty else { return descriptor.type }
        return "\(descriptor.type):\(strategy)"
    }

    /// A static descriptor's response, embedded as JSON in `params.staticData`.
    static func staticData(_ descriptor: WidgetDescriptor) -> Data? {
        guard descriptor.dataType == .static, case .string(let raw)? = descriptor.params["staticData"] else { return nil }
        return Data(raw.utf8)
    }

    /// The OSM details response's tags, in the order the server sent them: sub-tags list in that order.
    static func osmTags(_ response: Data) -> [(key: String, value: String)]? {
        var scanner = JSONScanner(bytes: Array(response))
        guard let pairs = try? scanner.objectPairs(at: ["data", "value"]) else { return nil }
        return pairs.compactMap { key, value in
            guard case .string(let text) = value else { return nil }
            return (key, text)
        }
    }
}

/// Reads a JSON object's members in document order, which `JSONDecoder` doesn't keep.
private nonisolated struct JSONScanner {
    let bytes: [UInt8]
    var index = 0

    struct Malformed: Error {}

    mutating func objectPairs(at path: [String]) throws -> [(String, JSONValue)] {
        skipWhitespace()
        guard let key = path.first else { return try members() }
        try expect(UInt8(ascii: "{"))
        while true {
            skipWhitespace()
            if peek == UInt8(ascii: "}") { throw Malformed() }
            let name = try string()
            skipWhitespace()
            try expect(UInt8(ascii: ":"))
            skipWhitespace()
            if name == key { return try objectPairs(at: Array(path.dropFirst())) }
            try skipValue()
            skipWhitespace()
            if peek == UInt8(ascii: ",") { index += 1 } else { throw Malformed() }
        }
    }

    private mutating func members() throws -> [(String, JSONValue)] {
        try expect(UInt8(ascii: "{"))
        var pairs: [(String, JSONValue)] = []
        skipWhitespace()
        if peek == UInt8(ascii: "}") { return pairs }
        while true {
            skipWhitespace()
            let name = try string()
            skipWhitespace()
            try expect(UInt8(ascii: ":"))
            skipWhitespace()
            let start = index
            try skipValue()
            let value = try JSONDecoder().decode(JSONValue.self, from: Data(bytes[start..<index]))
            pairs.append((name, value))
            skipWhitespace()
            guard let next = peek else { throw Malformed() }
            index += 1
            if next == UInt8(ascii: "}") { return pairs }
            if next != UInt8(ascii: ",") { throw Malformed() }
        }
    }

    private var peek: UInt8? { index < bytes.count ? bytes[index] : nil }

    private mutating func expect(_ byte: UInt8) throws {
        guard peek == byte else { throw Malformed() }
        index += 1
    }

    private mutating func skipWhitespace() {
        while let byte = peek, byte == 0x20 || byte == 0x0A || byte == 0x0D || byte == 0x09 { index += 1 }
    }

    private mutating func string() throws -> String {
        let start = index
        try skipString()
        return try JSONDecoder().decode(String.self, from: Data(bytes[start..<index]))
    }

    private mutating func skipString() throws {
        try expect(UInt8(ascii: "\""))
        while let byte = peek {
            index += 1
            if byte == UInt8(ascii: "\\") { index += 1 } else if byte == UInt8(ascii: "\"") { return }
        }
        throw Malformed()
    }

    private mutating func skipValue() throws {
        guard let byte = peek else { throw Malformed() }
        switch byte {
        case UInt8(ascii: "\""): try skipString()
        case UInt8(ascii: "{"), UInt8(ascii: "["):
            var depth = 0
            while let next = peek {
                if next == UInt8(ascii: "\"") { try skipString(); continue }
                index += 1
                if next == UInt8(ascii: "{") || next == UInt8(ascii: "[") { depth += 1 }
                if next == UInt8(ascii: "}") || next == UInt8(ascii: "]") { depth -= 1; if depth == 0 { return } }
            }
            throw Malformed()
        default:
            while let next = peek, ![UInt8(ascii: ","), UInt8(ascii: "}"), UInt8(ascii: "]")].contains(next) { index += 1 }
        }
    }
}
