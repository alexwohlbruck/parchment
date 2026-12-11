import Foundation

/// Port of `web/src/lib/search/filter-query.ts`: the `sort` and `f.<id>` route params.
nonisolated enum FilterQuery {
    struct Parsed: Equatable, Sendable {
        var id: String
        var value: FilterValue
    }

    private static let prefix = "f."

    /// `filtersToQuery`: `sort` unless Best match, and `f.<id>` for each filter not at its default.
    static func query(filters: [SearchFilter], values: [String: FilterValue], sort: SearchSort) -> [String: String] {
        var query: [String: String] = [:]
        if sort != .relevance { query["sort"] = sort.rawValue }
        for filter in filters {
            guard let value = values[filter.id], filter.isActive(value) else { continue }
            query[prefix + filter.id] = switch (filter.kind, value) {
            case (.toggle, _): "1"
            case (_, .strings(let list)): list.joined(separator: ",")
            case (_, .string(let text)): text
            case (_, .bool(let flag)): String(flag)
            }
        }
        return query
    }

    /// `parseFilterParam`: the filter one query param sets, or nil when it isn't a filter in `filters`.
    static func parse(key: String, raw: String, filters: [SearchFilter]) -> Parsed? {
        guard key.hasPrefix(prefix) else { return nil }
        // Links saved before hours became one filter carry `f.openNow=1`.
        if key == "f.openNow" { return Parsed(id: SearchFilters.hoursId, value: .string("now")) }
        let id = String(key.dropFirst(prefix.count))
        guard let filter = filters.first(where: { $0.id == id }) else { return nil }
        switch filter.kind {
        case .toggle: return Parsed(id: id, value: .bool(raw == "1" || raw == "yes"))
        case .multiSelect: return Parsed(id: id, value: .strings(raw.split(separator: ",").map(String.init)))
        case .select, .custom: return Parsed(id: id, value: .string(raw))
        }
    }

    /// `restoreFiltersFromQuery`: the sort and filter values a route's query sets.
    static func restore(_ query: [String: String], filters: [SearchFilter]) -> (sort: SearchSort?, values: [String: FilterValue]) {
        var values: [String: FilterValue] = [:]
        for (key, raw) in query {
            if let parsed = parse(key: key, raw: raw, filters: filters) { values[parsed.id] = parsed.value }
        }
        return (query["sort"].flatMap(SearchSort.init(rawValue:)), values)
    }

    /// Just the `sort` and `f.*` params of a query.
    static func params(in query: [String: String]) -> [String: String] {
        query.filter { isFilterParam($0.key) }
    }

    static func isFilterParam(_ key: String) -> Bool {
        key == "sort" || key.hasPrefix(prefix)
    }

    /// Filter values keyed by id, as `f.<id>` params.
    static func prefixed(_ filters: [String: String]) -> [String: String] {
        Dictionary(uniqueKeysWithValues: filters.map { (prefix + $0.key, $0.value) })
    }
}
