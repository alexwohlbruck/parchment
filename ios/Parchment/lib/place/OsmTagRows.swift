import Foundation
import ParchmentKit

/// The OpenStreetMap details card's rows, as `OsmTagsWidget.vue` lays them out and formats their values.
nonisolated enum OsmTagRows {
    struct Row: Equatable, Identifiable {
        var id: String
        var label: String
        var text: String
        var rawValue: String
        var link: URL?
        var nested = false
    }

    struct Group: Equatable, Identifiable {
        var id: String
        var caption: String?
        var rows: [Row]
    }

    static func groups(_ tags: [(key: String, value: String)], metric: Bool, floors: FloorNumbering = .zeroBased,
                       locale: Locale = .current) -> [Group] {
        OsmTagDisplay.group(tags).map { display($0, metric: metric, floors: floors, locale: locale) }
    }

    /// The localized label, else the English one, else the key title-cased.
    static func label(_ key: String) -> String {
        Bundle.main.localizedString(forKey: "place.osmTags.labels.\(OsmTagLabels.i18nKey(key))",
                                    value: OsmTagLabels.label(key), table: nil)
    }

    /// A label only when the key has one of its own, rather than its title-cased name.
    private static func knownLabel(_ key: String) -> String? {
        OsmTagLabels.label(key) != key.formattedWord ? label(key) : nil
    }

    /// A group with a value of its own, or several sub-tags, nests its sub-tags; a lone sub-tag is one row.
    static func display(_ group: OsmTagDisplay.TagGroup, metric: Bool, floors: FloorNumbering = .zeroBased,
                        locale: Locale = .current) -> Group {
        let rootLabel = label(group.rootKey)
        func row(_ key: String, _ label: String, _ value: String, nested: Bool = false) -> Row {
            let formatted = format(key: key, value: value, metric: metric, floors: floors, locale: locale)
            return Row(id: key, label: label, text: formatted.text, rawValue: value, link: formatted.link, nested: nested)
        }

        if group.rootValue == nil, group.subtags.count == 1, let only = group.subtags.first {
            let name = knownLabel(only.fullKey) ?? "\(rootLabel) · \(label(only.subKey))"
            return Group(id: group.rootKey, rows: [row(only.fullKey, name, only.value)])
        }
        let nested = group.subtags.map { row($0.fullKey, knownLabel($0.fullKey) ?? label($0.subKey), $0.value, nested: true) }
        guard let rootValue = group.rootValue else { return Group(id: group.rootKey, caption: rootLabel, rows: nested) }
        return Group(id: group.rootKey, rows: [row(group.rootKey, rootLabel, rootValue)] + nested)
    }

    /// `formatValue`.
    static func format(key: String, value: String, metric: Bool, floors: FloorNumbering = .zeroBased,
                       locale: Locale = .current) -> (text: String, link: URL?) {
        if let link = SafeHref.url(value) { return (value, link) }
        if key == "level", let floor = floors.level(value) { return (floor, nil) }
        if OsmTagDisplay.lengthKeys.contains(key), let metres = OsmTagDisplay.metres(value) {
            return (elevation(metres, metric: metric), nil)
        }
        if OsmTagDisplay.dateKeys.contains(key), let date = OsmTagDisplay.formatDate(value, locale: locale) {
            return (date, nil)
        }
        if value.contains(";") {
            let parts = value.split(separator: ";", omittingEmptySubsequences: false)
                .map { $0.trimmingCharacters(in: .whitespaces).formattedWord }
                .filter { !$0.isEmpty }
            return (parts.joined(separator: ", "), nil)
        }
        if key == "maxspeed", value.wholeMatch(of: /\d+/) != nil {
            return (t("place.osmTags.speedLimit", ["value": value]), nil)
        }
        let text: String = switch value {
        case "yes": String(localized: "general.yes")
        case "no": String(localized: "general.no")
        case "only": String(localized: "place.osmTags.values.only")
        case "limited": String(localized: "place.osmTags.values.limited")
        case "designated": String(localized: "place.osmTags.values.designated")
        case "permissive": String(localized: "place.osmTags.values.permissive")
        default: value.formattedWord
        }
        return (text, nil)
    }

    /// `useUnits().formatElevation`: whole metres or whole feet.
    static func elevation(_ metres: Double, metric: Bool) -> String {
        DistanceFormat.elevation(metres, metric: metric)
    }
}
