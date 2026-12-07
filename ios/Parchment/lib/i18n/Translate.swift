import Foundation

/// The web's message format (vue-i18n), for strings with arguments or a count (00b): `{name}` and `{0}`
/// interpolation, `a | b` and `a | b | c` plural choices, `{n}` and `{count}` filled with the count, and `@:key`
/// linked messages. The catalogue holds the web's raw values.
nonisolated enum Translate {
    static func translate(_ key: String, _ args: [String: String] = [:], count: Int? = nil, bundle: Bundle = .main) -> String {
        format(Localized.string(key, bundle: bundle) ?? key, args, count: count) { Localized.string($0, bundle: bundle) }
    }

    static func format(_ message: String, _ args: [String: String] = [:], count: Int? = nil,
                       lookup: (String) -> String? = { _ in nil }) -> String {
        var text = message
        if let count { text = choose(text, count: count) }
        text = linked(text, lookup: lookup)
        var values = args
        if let count {
            values["n"] = values["n"] ?? String(count)
            values["count"] = values["count"] ?? String(count)
        }
        return interpolate(text, values)
    }

    /// With two choices, 1 picks the first; with three, 0 the first and 1 the second; anything else the last.
    static func choose(_ message: String, count: Int) -> String {
        let choices = message.split(separator: "|", omittingEmptySubsequences: false).map { $0.trimmingCharacters(in: .whitespaces) }
        switch choices.count {
        case 2: return count == 1 ? choices[0] : choices[1]
        case 3: return count == 0 ? choices[0] : count == 1 ? choices[1] : choices[2]
        default: return message
        }
    }

    private static func interpolate(_ text: String, _ values: [String: String]) -> String {
        var out = ""
        var rest = Substring(text)
        while let open = rest.firstIndex(of: "{") {
            out += rest[..<open]
            guard let close = rest[open...].firstIndex(of: "}") else { break }
            let name = rest[rest.index(after: open)..<close].trimmingCharacters(in: .whitespaces)
            out += values[name] ?? String(rest[open...close])
            rest = rest[rest.index(after: close)...]
        }
        return out + rest
    }

    private static func linked(_ text: String, lookup: (String) -> String?) -> String {
        guard text.contains("@:") else { return text }
        return text.replacing(/@:([A-Za-z0-9_.\-]+)/) { match in lookup(String(match.output.1)) ?? String(match.output.0) }
    }
}

/// `t("key", ["name": value], count: n)`, the one formatter for strings with arguments.
nonisolated func t(_ key: String, _ args: [String: String] = [:], count: Int? = nil) -> String {
    Translate.translate(key, args, count: count)
}
