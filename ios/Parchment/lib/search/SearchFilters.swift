import Foundation
import ParchmentKit

// Port of `web/src/lib/search/search-filters.ts` and the pure parts of `web/src/stores/search.store.ts`.

/// What a filter stores: a toggle's bool, a select's or the hours filter's string, a multi-select's strings.
nonisolated enum FilterValue: Hashable, Sendable, Encodable {
    case bool(Bool)
    case string(String)
    case strings([String])

    var bool: Bool { if case .bool(let value) = self { value } else { false } }
    var string: String? { if case .string(let value) = self { value } else { nil } }
    var strings: [String] { if case .strings(let values) = self { values } else { [] } }

    func encode(to encoder: Encoder) throws {
        var container = encoder.singleValueContainer()
        switch self {
        case .bool(let value): try container.encode(value)
        case .string(let value): try container.encode(value)
        case .strings(let values): try container.encode(values)
        }
    }
}

nonisolated struct SearchFilter: Identifiable, Sendable {
    /// A `custom` filter has its own control instead of a row in the filters menu.
    enum Kind: Sendable {
        case toggle, select, multiSelect, custom
    }

    struct Option: Hashable, Sendable, Identifiable {
        var label: String
        var value: String
        var id: String { value }
    }

    typealias Match = @Sendable (_ place: Place, _ value: FilterValue?, _ now: Date) -> Bool
    typealias ServerForm = @Sendable (_ value: FilterValue?) -> [String: FilterValue]?

    let id: String
    let kind: Kind
    let label: String
    let defaultValue: FilterValue?
    let options: [Option]
    private let match: Match
    private let serverForm: ServerForm?

    init(id: String, kind: Kind, label: String = "", defaultValue: FilterValue? = nil, options: [Option] = [],
         match: @escaping Match = { _, _, _ in true }, serverForm: ServerForm? = nil) {
        self.id = id
        self.kind = kind
        self.label = label
        self.defaultValue = defaultValue
        self.options = options
        self.match = match
        self.serverForm = serverForm
    }

    func matches(_ place: Place, _ value: FilterValue?, now: Date = .now) -> Bool {
        match(place, value ?? defaultValue, now)
    }

    /// What narrows a category search on the server; `tag:<key>` entries go to its `tags`.
    func serverFilter(_ value: FilterValue?) -> [String: FilterValue]? {
        serverForm?(value ?? defaultValue)
    }

    /// Set to something other than its default.
    func isActive(_ value: FilterValue?) -> Bool {
        guard let value, value != defaultValue else { return false }
        return value != .strings([])
    }

    func value(in values: [String: FilterValue]) -> FilterValue? {
        values[id] ?? defaultValue
    }
}

nonisolated enum SearchSort: String, CaseIterable, Sendable {
    case relevance, distance, rating

    func label(locale: Locale = .current) -> String {
        String(localized: String.LocalizationValue("search.sort." + rawValue), locale: locale)
    }

    var serverValue: String? { self == .rating ? nil : rawValue }

    func isAvailable(in places: [Place]) -> Bool {
        self != .rating || places.contains { $0.ratings != nil }
    }

    static func available(in places: [Place]) -> [SearchSort] {
        allCases.filter { $0.isAvailable(in: places) }
    }

    /// Stable, so ties keep the server's order. Best match leaves the order alone.
    func sorted(_ places: [Place], from origin: Coordinates) -> [Place] {
        let key: (Place) -> Double
        switch self {
        case .relevance: return places
        case .distance: key = { SearchFilters.distance(from: origin, to: SearchFilters.center(of: $0)) }
        case .rating: key = { -($0.ratings?.rating.value ?? -1) }
        }
        return places.enumerated()
            .map { (key: key($0.element), index: $0.offset, place: $0.element) }
            .sorted { ($0.key, $0.index) < ($1.key, $1.index) }
            .map(\.place)
    }
}

nonisolated enum SearchContext: String, Sendable {
    case map, nearby

    /// Where distance is measured from: the user in Near me, else the map centre.
    func distanceOrigin(mapCenter: Coordinates, user: Coordinates?) -> Coordinates {
        self == .nearby ? user ?? mapCenter : mapCenter
    }
}

/// What an hours filter would leave of the results: places it keeps, and places with no hours to check.
nonisolated struct HoursPreview: Equatable, Sendable {
    var matches = 0
    var unlisted = 0
}

/// The body params a category search sends (`serverFilterParams`), each nil when empty.
nonisolated struct ServerFilterParams: Equatable, Sendable, Encodable {
    var sort: String?
    var filter: [String: FilterValue]?
    var tags: [String: String]?
}

nonisolated enum SearchFilters {
    static let hoursId = "hours"

    private static let accessValues = ["private", "permissive", "customers", "permit", "destination"]
    private static let builtInTagKeys: Set<String> = ["access", "fee"]
    private static let filterableFieldTypes: Set<String> = ["combo", "check", "semiCombo", "radio"]
    private static let earthRadius = 6_371_008.8

    static func builtIn(locale: Locale = .current) -> [SearchFilter] {
        let text = { (key: String) in String(localized: String.LocalizationValue(key), locale: locale) }
        return [
            SearchFilter(
                id: hoursId, kind: .custom, label: text("search.hours.label"),
                match: { place, value, now in
                    guard let filter = HoursFilter(value?.string) else { return true }
                    return filter.matches(place, now: now) != false
                },
                serverForm: { HoursFilter($0?.string) == nil ? nil : ["hasHours": .bool(true)] }
            ),
            SearchFilter(
                id: "access", kind: .multiSelect, label: text("place.osmTags.labels.access"), defaultValue: .strings([]),
                options: [SearchFilter.Option(label: text("search.filters.access.public"), value: "yes")]
                    + accessValues.map { SearchFilter.Option(label: text("search.filters.access." + $0), value: $0) },
                match: { place, value, _ in
                    let selected = value?.strings ?? []
                    return selected.isEmpty || selected.contains(place.tags?["access"] ?? "")
                },
                serverForm: { value in
                    let selected = value?.strings ?? []
                    return selected.isEmpty ? nil : ["access": .strings(selected)]
                }
            ),
            SearchFilter(
                id: "fee", kind: .select, label: text("place.osmTags.labels.fee"),
                options: [
                    SearchFilter.Option(label: text("search.filters.fee.free"), value: "free"),
                    SearchFilter.Option(label: text("search.filters.fee.paid"), value: "paid"),
                ],
                match: { place, value, _ in
                    switch value?.string {
                    case "free": place.tags?["fee"] == "no"
                    case "paid": place.tags?["fee"] == "yes"
                    default: true
                    }
                },
                serverForm: { value in
                    guard let fee = value?.string, !fee.isEmpty else { return nil }
                    return ["fee": .string(fee == "free" ? "no" : "yes")]
                }
            ),
        ]
    }

    /// Whether a preset field becomes a filter (`isFilterableField`).
    static func isFilterable(_ field: CategoryFieldDefinition) -> Bool {
        filterableFieldTypes.contains(field.type) && (field.type == "check" || field.options != nil)
    }

    /// `generateFiltersFromFields`: one filter per filterable field, skipping access, fee and repeated keys.
    static func fromFields(_ fields: [CategoryFieldDefinition]) -> [SearchFilter] {
        var seen = Set<String>()
        return fields.compactMap { field in
            guard isFilterable(field), !builtInTagKeys.contains(field.key), seen.insert(field.key).inserted else { return nil }
            switch field.type {
            case "check": return checkFilter(field)
            case "semiCombo": return semiComboFilter(field)
            default: return comboFilter(field)
            }
        }
    }

    static func all(fields: [CategoryFieldDefinition], locale: Locale = .current) -> [SearchFilter] {
        builtIn(locale: locale) + fromFields(fields)
    }

    /// `filteredSearchResults`: filter, sort unless Best match, then with an hours filter the matching places
    /// first and those with no hours after.
    static func filtered(_ places: [Place], filters: [SearchFilter], values: [String: FilterValue],
                         sort: SearchSort, origin: Coordinates, now: Date = .now) -> [Place] {
        let kept = places.filter { place in filters.allSatisfy { $0.matches(place, values[$0.id], now: now) } }
        let sorted = sort.sorted(kept, from: origin)
        guard let hours = HoursFilter(values[hoursId]?.string) else { return sorted }
        var listed: [Place] = [], unlisted: [Place] = []
        for place in sorted {
            if hours.matches(place, now: now) == true { listed.append(place) } else { unlisted.append(place) }
        }
        return listed + unlisted
    }

    /// Where results that list no hours begin, while filtering by hours.
    static func unlistedHoursStart(_ results: [Place], values: [String: FilterValue], now: Date = .now) -> Int? {
        guard let hours = HoursFilter(values[hoursId]?.string) else { return nil }
        return results.firstIndex { hours.matches($0, now: now) == nil }
    }

    /// `previewHoursFilter`: what `value` would leave of `places` with the other filters applied.
    static func previewHours(_ value: String, places: [Place], filters: [SearchFilter],
                             values: [String: FilterValue], now: Date = .now) -> HoursPreview {
        var preview = HoursPreview()
        guard let hours = HoursFilter(value) else { return preview }
        let others = filters.filter { $0.id != hoursId }
        for place in places where others.allSatisfy({ $0.matches(place, values[$0.id], now: now) }) {
            switch hours.matches(place, now: now) {
            case true?: preview.matches += 1
            case nil: preview.unlisted += 1
            case false?: break
            }
        }
        return preview
    }

    /// The Filters badge: active filters other than hours.
    static func activeCount(filters: [SearchFilter], values: [String: FilterValue]) -> Int {
        filters.count { $0.kind != .custom && $0.isActive(values[$0.id]) }
    }

    static func hasActive(filters: [SearchFilter], values: [String: FilterValue], sort: SearchSort) -> Bool {
        sort != .relevance || filters.contains { $0.isActive(values[$0.id]) }
    }

    static func serverParams(filters: [SearchFilter], values: [String: FilterValue], sort: SearchSort) -> ServerFilterParams {
        var filter: [String: FilterValue] = [:]
        var tags: [String: String] = [:]
        for definition in filters {
            for (key, value) in definition.serverFilter(values[definition.id]) ?? [:] {
                if key.hasPrefix("tag:") {
                    tags[String(key.dropFirst(4))] = value.string
                } else {
                    filter[key] = value
                }
            }
        }
        return ServerFilterParams(sort: sort.serverValue, filter: filter.isEmpty ? nil : filter, tags: tags.isEmpty ? nil : tags)
    }

    /// Great-circle distance in metres, on the sphere turf uses.
    static func distance(from a: Coordinates, to b: Coordinates) -> Double {
        let radians = Double.pi / 180
        let dLat = (b.lat - a.lat) * radians, dLng = (b.lng - a.lng) * radians
        let h = pow(sin(dLat / 2), 2) + cos(a.lat * radians) * cos(b.lat * radians) * pow(sin(dLng / 2), 2)
        return 2 * earthRadius * atan2(sqrt(h), sqrt(1 - h))
    }

    static func center(of place: Place) -> Coordinates {
        place.geometry?.value.center ?? Coordinates(lat: 0, lng: 0)
    }

    private static func checkFilter(_ field: CategoryFieldDefinition) -> SearchFilter {
        let key = field.key
        return SearchFilter(
            id: "tag:" + key, kind: .toggle, label: field.label.isEmpty ? OsmTagLabels.label(key) : field.label,
            defaultValue: .bool(false),
            match: { place, value, _ in value?.bool != true || place.tags?[key] == "yes" },
            serverForm: { $0?.bool == true ? ["tag:" + key: .string("yes")] : nil }
        )
    }

    private static func comboFilter(_ field: CategoryFieldDefinition) -> SearchFilter {
        let key = field.key
        return SearchFilter(
            id: "tag:" + key, kind: .select, label: OsmTagLabels.label(key), options: options(field),
            match: { place, value, _ in
                guard let selected = value?.string, !selected.isEmpty else { return true }
                return place.tags?[key] == selected
            },
            serverForm: { value in
                guard let selected = value?.string, !selected.isEmpty else { return nil }
                return ["tag:" + key: .string(selected)]
            }
        )
    }

    private static func semiComboFilter(_ field: CategoryFieldDefinition) -> SearchFilter {
        let key = field.key
        return SearchFilter(
            id: "tag:" + key, kind: .multiSelect, label: OsmTagLabels.label(key), defaultValue: .strings([]),
            options: options(field),
            match: { place, value, _ in
                let selected = value?.strings ?? []
                guard !selected.isEmpty else { return true }
                guard let tag = place.tags?[key], !tag.isEmpty else { return false }
                let values = tag.split(separator: ";").map { $0.trimmingCharacters(in: .whitespaces) }
                return selected.contains(where: values.contains)
            }
        )
    }

    private static func options(_ field: CategoryFieldDefinition) -> [SearchFilter.Option] {
        (field.options ?? []).map { option in
            SearchFilter.Option(label: option.title?.nilIfEmpty ?? option.value.formattedWord, value: option.value)
        }
    }
}
