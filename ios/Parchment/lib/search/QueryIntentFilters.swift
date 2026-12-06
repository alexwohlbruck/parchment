import Foundation

/// Port of `intentFilters` in `web/src/lib/search/query-intent.ts` and the title of `browseItem` in
/// `web/src/services/search/search-suggestions.service.ts`.
nonisolated enum QueryIntentFilters {
    /// The results filters a browse intent asks for, keyed by filter id like the route's `f.` params.
    static func filters(for intent: QueryIntent) -> [String: String] {
        var filters: [String: String] = [:]
        if let until = intent.openUntil {
            filters[SearchFilters.hoursId] = HoursFilter.until(time: until, day: nil).serialized
        } else if let at = intent.openAt {
            filters[SearchFilters.hoursId] = HoursFilter.at(time: at, day: nil).serialized
        } else if intent.openNow == true {
            filters[SearchFilters.hoursId] = HoursFilter.now.serialized
        }
        for (key, value) in intent.tags ?? [:] {
            filters["tag:" + key] = value
        }
        return filters
    }

    /// The Browse row's title, or nil unless the intent is to browse a category.
    static func browseTitle(for intent: QueryIntent, locale: Locale = .current) -> String? {
        guard intent.intent == .browse, let category = intent.category else { return nil }
        let clock = { (time: String) in TimeFormat.clock(time, omitZeroMinutes: true, locale: locale) }
        var parts = [category.name] + (intent.attributes ?? []).map(\.name)
        if intent.openNow == true {
            parts.append(String(localized: "palette.commands.search.browse.openNow", locale: locale))
        }
        if let until = intent.openUntil {
            parts.append(String(localized: "palette.commands.search.browse.openUntil \(clock(until))", locale: locale))
        }
        if let at = intent.openAt {
            parts.append(String(localized: "palette.commands.search.browse.openAt \(clock(at))", locale: locale))
        }
        return parts.joined(separator: " · ")
    }
}
