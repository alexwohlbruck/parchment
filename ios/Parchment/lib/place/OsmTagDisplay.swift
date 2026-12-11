import Foundation

/// Port of `web/src/lib/place/osm-tag-display.ts`.
nonisolated enum OsmTagDisplay {
    /// Keys whose values are dates.
    static let dateKeys: Set = [
        "start_date", "end_date", "opening_date", "construction:date", "demolished:date", "check_date", "survey:date",
    ]

    /// Keys whose bare numbers are metres.
    static let lengthKeys: Set = [
        "height", "min_height", "ele", "width", "length", "depth", "diameter", "maxheight", "maxwidth", "maxlength",
    ]

    /// A bare metre value, `12`, `-3.5` or `12 m`.
    static func metres(_ value: String) -> Double? {
        guard let match = value.trimmingCharacters(in: .whitespacesAndNewlines)
            .wholeMatch(of: /(-?\d+(?:\.\d+)?)\s*m?/)
        else { return nil }
        return Double(match.1)
    }

    /// A year as it is, a month and year, or a full date, in the locale's words. Nil for anything else.
    static func formatDate(_ value: String, locale: Locale = .current) -> String? {
        if value.wholeMatch(of: /\d{4}/) != nil { return value }
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "UTC")!
        let style = Date.FormatStyle(locale: locale, calendar: calendar, timeZone: calendar.timeZone)
        if let match = value.wholeMatch(of: /(\d{4})-(\d{2})/) {
            guard let date = date(Int(match.1)!, Int(match.2)!, 1, calendar) else { return nil }
            return date.formatted(style.month(.wide).year())
        }
        if let match = value.wholeMatch(of: /(\d{4})-(\d{2})-(\d{2})/) {
            guard let date = date(Int(match.1)!, Int(match.2)!, Int(match.3)!, calendar) else { return nil }
            return date.formatted(style.month(.wide).day().year())
        }
        return nil
    }

    private static func date(_ year: Int, _ month: Int, _ day: Int, _ calendar: Calendar) -> Date? {
        let components = DateComponents(year: year, month: month, day: day)
        guard components.isValidDate(in: calendar) else { return nil }
        return calendar.date(from: components)
    }

    static let keyPriority = [
        "capacity", "seats", "rooms", "beds",
        "access", "fee", "charge", "toll", "maxstay",
        "wheelchair",
        "indoor", "covered", "lit", "surface", "level", "building:levels",
        "bicycle_parking", "parking", "cargo_bike",
        "drinking_water", "bottle", "seasonal",
        "internet_access",
        "toilets", "shower", "changing_table",
        "smoking",
        "operator", "brand", "network", "ref",
        "delivery", "takeaway", "outdoor_seating", "drive_through",
        "cuisine",
    ]

    struct Subtag: Equatable {
        var subKey: String
        var fullKey: String
        var value: String
    }

    struct TagGroup: Equatable {
        var rootKey: String
        var rootValue: String?
        var subtags: [Subtag] = []
    }

    /// `root:sub` keys under their root, in the order the tags came; groups by priority, then alphabetically.
    static func group(_ tags: [(key: String, value: String)]) -> [TagGroup] {
        var groups: [String: TagGroup] = [:]
        var order: [String] = []
        for (key, value) in tags {
            let root = key.firstIndex(of: ":").map { String(key[..<$0]) } ?? key
            if groups[root] == nil {
                groups[root] = TagGroup(rootKey: root)
                order.append(root)
            }
            if let colon = key.firstIndex(of: ":") {
                groups[root]?.subtags.append(Subtag(subKey: String(key[key.index(after: colon)...]), fullKey: key, value: value))
            } else {
                groups[root]?.rootValue = value
            }
        }
        return order.compactMap { groups[$0] }.sorted { a, b in
            switch (keyPriority.firstIndex(of: a.rootKey), keyPriority.firstIndex(of: b.rootKey)) {
            case let (ai?, bi?): ai < bi
            case (.some, nil): true
            case (nil, .some): false
            case (nil, nil): a.rootKey.localizedCompare(b.rootKey) == .orderedAscending
            }
        }
    }
}
