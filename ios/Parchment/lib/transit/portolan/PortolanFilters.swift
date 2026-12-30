import ParchmentKit
/// The time, class and width expressions of the web's `lib/transit/portolan/expressions.ts`.
nonisolated enum PortolanFilters {
    /// Hex digits with bit `b` set: an hour's bit test as a match label set.
    private static let hexBit: [[String]] = [
        ["1", "3", "5", "7", "9", "b", "d", "f"],
        ["2", "3", "6", "7", "a", "b", "e", "f"],
        ["4", "5", "6", "7", "c", "d", "e", "f"],
        ["8", "9", "a", "b", "c", "d", "e", "f"],
    ]
    private static let actsMaxRoutes = 16
    private static let actsStride = 43
    private static let modeCeiling: [String: (width: Double, opacity: Double)] = ["ferry": (0.45, 0.4)]

    private static let mode: JSONValue = .array([.string("coalesce"), get("mode"), .string("")])

    private static func get(_ key: String) -> JSONValue { .array([.string("get"), .string(key)]) }

    /// Where an hour sits in a 42-char weekly mask: Monday-first day, big-endian per day, hour 0 the low bit.
    static func actsDigit(day: Int, hour: Int) -> Int { day * 6 + (5 - hour / 4) }

    /// The hex digits whose bit for `hour` is set, as a match label set.
    static func hexDigits(hour: Int) -> [String] { hexBit[hour % 4] }

    /// `actsFilterExpr`: any of a ribbon's routes awake at `day` (0 Monday) and `hour`; empty `acts` is always on.
    static func acts(day: Int, hour: Int) -> JSONValue {
        let digit = actsDigit(day: day, hour: hour)
        let acts: JSONValue = .array([.string("coalesce"), get("acts"), .string("")])
        let labels: JSONValue = .array(hexBit[hour % 4].map(JSONValue.string))
        let tests = (0..<actsMaxRoutes).map { j -> JSONValue in
            let at = Double(j * actsStride + digit)
            return .array([.string("match"), .array([.string("slice"), acts, .number(at), .number(at + 1)]), labels, .bool(true), .bool(false)])
        }
        return .array([.string("case"), .array([.string("=="), acts, .string("")]), .bool(true), .array([.string("any")] + tests)])
    }

    /// `classFilterExpr`: the classes switched off, or nil when all show.
    static func classes(off: Set<String>) -> JSONValue? {
        guard !off.isEmpty else { return nil }
        let literal: JSONValue = .array([.string("literal"), .array(off.sorted().map(JSONValue.string))])
        return .array([.string("!"), .array([.string("in"), get("mode"), literal])])
    }

    /// `composeFilter`: a layer's own filter with the live clauses, or exactly its own with none.
    static func compose(_ structural: JSONValue?, _ clauses: [JSONValue]) -> JSONValue? {
        guard !clauses.isEmpty else { return structural }
        return .array([.string("all")] + (structural.map { [$0] } ?? []) + clauses)
    }

    /// The ghost's opacity: what survives where a building stands in front of the ribbon.
    static func occluded(_ base: JSONValue, _ occluded: Double) -> JSONValue {
        .array([.string("*"), base, .number(occluded)])
    }

    /// `modeExprs`: per-class width and opacity matches from a feed's `style.json`, under the ferry ceiling.
    static func modeStyle(_ style: JSONValue?) -> ModeStyle {
        let modes = style?["modes"]?.objectValue ?? [:]
        let names = Set(modes.keys).union(modeCeiling.keys).subtracting(["unknown"]).sorted()
        guard !names.isEmpty else { return ModeStyle(width: .number(1), opacity: .number(1)) }
        var width: [JSONValue] = [.string("match"), mode]
        var opacity: [JSONValue] = [.string("match"), mode]
        for name in names {
            let own = modes[name]
            let cap = modeCeiling[name]
            width += [.string(name), .number(min(own?["width"]?.numberValue ?? 1, cap?.width ?? .infinity))]
            opacity += [.string(name), .number(min(own?["opacity"]?.numberValue ?? 1, cap?.opacity ?? .infinity))]
        }
        return ModeStyle(width: .array(width + [.number(1)]), opacity: .array(opacity + [.number(1)]))
    }

    /// `maskActive`: whether a 42-char weekly mask has `day` (0 Monday) at `hour`.
    static func maskActive(_ mask: String, day: Int, hour: Int) -> Bool {
        let chars = Array(mask)
        let start = day * 6
        guard start >= 0, start + 6 <= chars.count, let bits = Int(String(chars[start..<start + 6]), radix: 16) else { return false }
        return (bits >> hour) & 1 == 1
    }
}
