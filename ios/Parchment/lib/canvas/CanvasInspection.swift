import Foundation
import ParchmentKit

/// `feature-inspection.ts`: a tapped feature's properties as a titled list of readable rows.
nonisolated enum CanvasInspection {
    enum Value: Equatable {
        case text(String)
        case number(String)
        case link(String, URL)

        var text: String {
            switch self {
            case .text(let text), .number(let text), .link(let text, _): text
            }
        }
    }

    struct Row: Equatable, Identifiable {
        var key: String
        var label: String
        var value: Value
        var id: String { key }
    }

    struct Feature: Equatable {
        var title: String?
        var rows: [Row]
    }

    static let inspectable: Set<CanvasLayer.Kind> = [.data, .library, .style, .collection]

    private static let titleKeys = ["name", "title", "label"]
    private static let hiddenKeys: Set<String> = [
        "id", "fid", "ogc_fid", "objectid", "cartodb_id", "globalid", "shape_area", "shape_length", "shape_leng", "parchment", "styleurl",
        "stylehash", "stylemaphash", "marker-color", "marker-size", "marker-symbol", "stroke", "stroke-width", "stroke-opacity", "fill",
        "fill-opacity", "icon", "iconpack", "iconcolor", "visibility", "tessellate", "extrude",
    ]
    private static let maxRows = 40

    static func isHidden(_ key: String) -> Bool {
        hiddenKeys.contains(key.lowercased()) || key.hasPrefix("_") || key.hasPrefix("@")
    }

    static func label(_ key: String) -> String {
        let spaced = key.replacingOccurrences(of: "([a-z\\d])([A-Z])", with: "$1 $2", options: .regularExpression)
            .replacingOccurrences(of: "[_\\-.:]+", with: " ", options: .regularExpression)
            .trimmingCharacters(in: .whitespaces).lowercased()
        guard let first = spaced.first else { return key }
        return first.uppercased() + spaced.dropFirst()
    }

    static func value(_ key: String, _ raw: JSONValue, locale: Locale = .current, yes: String, no: String) -> Value? {
        switch raw {
        case .null, .object: return nil
        case .bool(let flag): return .text(flag ? yes : no)
        case .number(let number):
            guard number.isFinite else { return nil }
            let year = number == number.rounded() && number >= 1000 && number <= 2100
            let ungrouped = key.range(of: "year|code|zip|postal|fips|phone|ref|^id|_id$", options: [.regularExpression, .caseInsensitive]) != nil
            let style = FloatingPointFormatStyle<Double>.number.locale(locale)
                .precision(.fractionLength(0...(abs(number) < 1 ? 4 : 2))).grouping(ungrouped || year ? .never : .automatic)
            return .number(number.formatted(style))
        case .array(let items):
            let parts = items.compactMap { value(key, $0, locale: locale, yes: yes, no: no)?.text }
            return parts.isEmpty ? nil : .text(parts.joined(separator: ", "))
        case .string(let string):
            let text = string.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !text.isEmpty else { return nil }
            if text.first == "[" || text.first == "{", let parsed = try? JSONValue(text: text) {
                if case .array = parsed { return value(key, parsed, locale: locale, yes: yes, no: no) }
                return nil
            }
            if text.range(of: "^https?://\\S+$", options: [.regularExpression, .caseInsensitive]) != nil, let url = URL(string: text) {
                let shown = text.replacingOccurrences(of: "^https?://(www\\.)?", with: "", options: [.regularExpression, .caseInsensitive])
                return .link(shown.hasSuffix("/") ? String(shown.dropLast()) : shown, url)
            }
            if text.range(of: "^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$", options: .regularExpression) != nil, let url = URL(string: "mailto:\(text)") {
                return .link(text, url)
            }
            return .text(text)
        }
    }

    static func inspect(_ properties: [String: JSONValue], locale: Locale = .current, yes: String = "Yes", no: String = "No") -> Feature {
        let entries = properties.sorted { $0.key < $1.key }
        let titleKey = titleKeys.lazy.compactMap { wanted in
            entries.first { $0.key.lowercased() == wanted && $0.value != .null && $0.value != .string("") }?.key
        }.first
        let title = titleKey.flatMap { properties[$0] }.map { value -> String in
            if case .string(let text) = value { return text }
            return JSONText.string(value)
        }
        var rows: [Row] = []
        for (key, raw) in entries where key != titleKey && !isHidden(key) {
            guard let value = value(key, raw, locale: locale, yes: yes, no: no) else { continue }
            rows.append(Row(key: key, label: label(key), value: value))
            if rows.count >= maxRows { break }
        }
        return Feature(title: title, rows: rows)
    }

    /// The canvas layer that drew a map layer: the longest id the rest of the map layer's id starts with.
    static func owner(of mapLayerId: String, prefix: String, layers: [CanvasLayer]) -> CanvasLayer? {
        guard mapLayerId.hasPrefix(prefix) else { return nil }
        let rest = mapLayerId.dropFirst(prefix.count)
        return layers.filter { rest == $0.id || rest.hasPrefix("\($0.id)-") }.max { $0.id.count < $1.id.count }
    }

    /// An engine feature's attributes as JSON.
    static func json(_ attributes: [String: Any]) -> [String: JSONValue] {
        attributes.compactMapValues(jsonValue)
    }

    private static func jsonValue(_ value: Any) -> JSONValue? {
        switch value {
        case let number as NSNumber:
            return CFGetTypeID(number) == CFBooleanGetTypeID() ? .bool(number.boolValue) : .number(number.doubleValue)
        case let string as String: return .string(string)
        case let array as [Any]: return .array(array.compactMap(jsonValue))
        case let object as [String: Any]: return .object(object.compactMapValues(jsonValue))
        default: return nil
        }
    }
}
