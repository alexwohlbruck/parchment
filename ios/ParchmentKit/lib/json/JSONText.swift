import Foundation

/// JSON text written byte for byte as the web's `JSON.stringify` writes it: its string escapes and
/// ECMAScript number formatting. `JSONEncoder` escapes `/` and formats numbers its own way, so anything
/// that is signed, sealed or compared with the web goes through here.
public nonisolated enum JSONText {
    /// Objects without a known field order are written with sorted keys, so the output is stable.
    public static func string(_ value: JSONValue) -> String {
        var out = ""
        write(value, into: &out)
        return out
    }

    /// An object whose fields keep the given order. A nil value is left out, as `undefined` is.
    public static func object(_ fields: [(String, JSONValue?)]) -> String {
        "{" + fields.compactMap { key, value in value.map { quote(key) + ":" + string($0) } }.joined(separator: ",") + "}"
    }

    public static func quote(_ text: String) -> String {
        var out = "\""
        for scalar in text.unicodeScalars {
            switch scalar {
            case "\"": out += "\\\""
            case "\\": out += "\\\\"
            case "\u{08}": out += "\\b"
            case "\t": out += "\\t"
            case "\n": out += "\\n"
            case "\u{0C}": out += "\\f"
            case "\r": out += "\\r"
            case _ where scalar.value < 0x20: out += String(format: "\\u%04x", scalar.value)
            default: out.unicodeScalars.append(scalar)
            }
        }
        return out + "\""
    }

    /// `Number.prototype.toString`; JSON has no non-finite numbers, so those are `null`.
    public static func number(_ value: Double) -> String {
        guard value.isFinite else { return "null" }
        if value == 0 { return "0" }
        if value < 0 { return "-" + number(-value) }

        let parts = "\(value)".split(separator: "e")
        let exponent = parts.count > 1 ? Int(parts[1])! : 0
        let mantissa = parts[0].split(separator: ".", omittingEmptySubsequences: false)
        var digits = Array(mantissa[0] + (mantissa.count > 1 ? mantissa[1] : ""))
        var point = mantissa[0].count + exponent
        while digits.first == "0" { digits.removeFirst(); point -= 1 }
        while digits.last == "0" { digits.removeLast() }

        let k = digits.count, n = point
        let all = String(digits)
        if k <= n && n <= 21 { return all + String(repeating: "0", count: n - k) }
        if 0 < n && n <= 21 { return String(digits[..<n]) + "." + String(digits[n...]) }
        if -6 < n && n <= 0 { return "0." + String(repeating: "0", count: -n) + all }
        let e = n - 1
        let exponentText = (e < 0 ? "e-" : "e+") + String(abs(e))
        return k == 1 ? all + exponentText : String(digits[0]) + "." + String(digits[1...]) + exponentText
    }

    private static func write(_ value: JSONValue, into out: inout String) {
        switch value {
        case .null: out += "null"
        case .bool(let flag): out += flag ? "true" : "false"
        case .number(let number): out += Self.number(number)
        case .string(let text): out += quote(text)
        case .array(let items):
            out += "["
            for (index, item) in items.enumerated() {
                if index > 0 { out += "," }
                write(item, into: &out)
            }
            out += "]"
        case .object(let fields):
            out += "{"
            for (index, key) in fields.keys.sorted(by: utf16Order).enumerated() {
                if index > 0 { out += "," }
                out += quote(key) + ":"
                write(fields[key]!, into: &out)
            }
            out += "}"
        }
    }

    /// JavaScript sorts strings by UTF-16 code unit; Swift's `<` compares Unicode scalars.
    public static func utf16Order(_ a: String, _ b: String) -> Bool {
        a.utf16.lexicographicallyPrecedes(b.utf16)
    }
}
