import Foundation
@testable import Parchment
import ParchmentKit

/// JSON as the vectors file holds it: objects keep their field order (the web wrote it in that order),
/// and a string with a lone surrogate, which Swift can't hold, is kept as a marker.
nonisolated indirect enum OrderedJSON: @unchecked Sendable {
    case null
    case bool(Bool)
    case number(Double)
    case string(String)
    case loneSurrogate
    case array([OrderedJSON])
    case object([(String, OrderedJSON)])

    static func parse(_ data: Data) -> OrderedJSON {
        var parser = Parser(bytes: [UInt8](data))
        return parser.value()
    }

    subscript(key: String) -> OrderedJSON? {
        if case .object(let fields) = self { fields.first { $0.0 == key }?.1 } else { nil }
    }

    var arrayValue: [OrderedJSON]? {
        if case .array(let items) = self { items } else { nil }
    }

    var plain: JSONValue {
        switch self {
        case .null: .null
        case .bool(let value): .bool(value)
        case .number(let value): .number(value)
        case .string(let value): .string(value)
        case .loneSurrogate: .string("\u{FFFD}")
        case .array(let items): .array(items.map(\.plain))
        case .object(let fields): .object(Dictionary(fields.map { ($0.0, $0.1.plain) }, uniquingKeysWith: { _, last in last }))
        }
    }

    /// `JSON.stringify`, in field order. Nil when a lone surrogate makes it unrepresentable here.
    var text: String? {
        switch self {
        case .loneSurrogate: return nil
        case .array(let items):
            let parts = items.map(\.text)
            return parts.contains { $0 == nil } ? nil : "[" + parts.map { $0! }.joined(separator: ",") + "]"
        case .object(let fields):
            let parts = fields.map { key, value in value.text.map { JSONText.quote(key) + ":" + $0 } }
            return parts.contains { $0 == nil } ? nil : "{" + parts.map { $0! }.joined(separator: ",") + "}"
        default: return JSONText.string(plain)
        }
    }

    var containsLoneSurrogate: Bool { text == nil }

    private struct Parser {
        let bytes: [UInt8]
        var index = 0

        mutating func value() -> OrderedJSON {
            skipSpace()
            switch bytes[index] {
            case UInt8(ascii: "{"): return object()
            case UInt8(ascii: "["): return array()
            case UInt8(ascii: "\""): return string()
            case UInt8(ascii: "t"): index += 4; return .bool(true)
            case UInt8(ascii: "f"): index += 5; return .bool(false)
            case UInt8(ascii: "n"): index += 4; return .null
            default: return number()
            }
        }

        mutating func object() -> OrderedJSON {
            index += 1
            var fields: [(String, OrderedJSON)] = []
            skipSpace()
            if bytes[index] == UInt8(ascii: "}") { index += 1; return .object(fields) }
            while true {
                skipSpace()
                guard case .string(let key) = string() else { fatalError("bad key") }
                skipSpace()
                index += 1 // :
                fields.append((key, value()))
                skipSpace()
                let next = bytes[index]
                index += 1
                if next == UInt8(ascii: "}") { return .object(fields) }
            }
        }

        mutating func array() -> OrderedJSON {
            index += 1
            var items: [OrderedJSON] = []
            skipSpace()
            if bytes[index] == UInt8(ascii: "]") { index += 1; return .array(items) }
            while true {
                items.append(value())
                skipSpace()
                let next = bytes[index]
                index += 1
                if next == UInt8(ascii: "]") { return .array(items) }
            }
        }

        mutating func string() -> OrderedJSON {
            index += 1
            var units: [UInt16] = []
            while bytes[index] != UInt8(ascii: "\"") {
                if bytes[index] == UInt8(ascii: "\\") {
                    let escape = bytes[index + 1]
                    index += 2
                    switch escape {
                    case UInt8(ascii: "u"):
                        units.append(UInt16(String(decoding: bytes[index..<index + 4], as: UTF8.self), radix: 16)!)
                        index += 4
                    case UInt8(ascii: "n"): units.append(0x0A)
                    case UInt8(ascii: "t"): units.append(0x09)
                    case UInt8(ascii: "r"): units.append(0x0D)
                    case UInt8(ascii: "b"): units.append(0x08)
                    case UInt8(ascii: "f"): units.append(0x0C)
                    default: units.append(UInt16(escape))
                    }
                } else {
                    let start = index
                    index += 1
                    while index < bytes.count, bytes[index] & 0xC0 == 0x80 { index += 1 }
                    units += String(decoding: bytes[start..<index], as: UTF8.self).utf16
                }
            }
            index += 1
            var scalars = String.UnicodeScalarView()
            var iterator = units.makeIterator()
            var decoder = UTF16()
            while true {
                switch decoder.decode(&iterator) {
                case .scalarValue(let scalar): scalars.append(scalar)
                case .emptyInput: return .string(String(scalars))
                case .error: return .loneSurrogate
                }
            }
        }

        mutating func number() -> OrderedJSON {
            let start = index
            while index < bytes.count, "+-0123456789.eE".utf8.contains(bytes[index]) { index += 1 }
            return .number(Double(String(decoding: bytes[start..<index], as: UTF8.self))!)
        }

        mutating func skipSpace() {
            while index < bytes.count, [0x20, 0x0A, 0x0D, 0x09].contains(bytes[index]) { index += 1 }
        }
    }
}
