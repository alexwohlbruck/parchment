import Foundation

/// Ports of `mentions.ts`, `ask-access.ts`, `ask-quota.ts` and `ask-skills.ts`.
nonisolated enum AskText {
    enum Part: Equatable {
        case text(String)
        case mention(String, index: Int)
    }

    /// The answer split around the first mention of each cited name. Longer names win, so "Joe's Pizza Express"
    /// isn't read as "Joe's Pizza"; names of two characters or less are skipped.
    static func splitMentions(_ text: String, names: [String]) -> [Part] {
        let order = names.enumerated().map { (name: $0.element.trimmingCharacters(in: .whitespaces), index: $0.offset) }
            .filter { $0.name.count > 2 }
            .sorted { $0.name.count > $1.name.count }
        var parts: [Part] = [.text(text)]
        for (name, mention) in order {
            guard let index = parts.firstIndex(where: { if case .text(let t) = $0 { t.contains(name) } else { false } }),
                  case .text(let part) = parts[index], let range = part.range(of: name)
            else { continue }
            var pieces: [Part] = []
            if range.lowerBound > part.startIndex { pieces.append(.text(String(part[..<range.lowerBound]))) }
            pieces.append(.mention(name, index: mention))
            if range.upperBound < part.endIndex { pieces.append(.text(String(part[range.upperBound...]))) }
            parts.replaceSubrange(index...index, with: pieces)
        }
        return parts
    }

    /// Whether Ask shows at all: hidden where no key exists or the user turned it off.
    static func isOffered(_ access: AskAccess?) -> Bool {
        switch access {
        case nil, .notConfigured, .turnedOff: false
        default: true
        }
    }

    /// The day an allowance refills, as the server counts months in UTC.
    static func resetDay(_ resetsAt: String, locale: Locale = .current) -> String {
        guard let date = try? Date(resetsAt, strategy: .iso8601) else { return resetsAt }
        var style = Date.FormatStyle(date: .omitted, time: .omitted, locale: locale, timeZone: TimeZone(identifier: "UTC")!)
        style = style.month(.wide).day()
        return date.formatted(style)
    }

    /// An exchange as the model reads it back in a follow-up; a skill's prompt stays on the server.
    static func turnQuestion(_ question: String, skill: String?) -> String {
        skill == findOnWebSkill ? "Find \"\(question)\" on the web" : question
    }

    /// The tool's icon (`TOOL_ICONS`), as an SF Symbol.
    static func toolSymbol(_ tool: String) -> String {
        switch tool {
        case "find_categories": "tag"
        case "browse_category": "list.bullet.rectangle"
        case "get_place": "info.circle"
        case "locate": "mappin"
        case "places_within_reach": "timer"
        case "search_along_route": "point.topleft.down.to.point.bottomright.curvepath"
        case "plan_trip": "location.north"
        case "travel_times": "clock"
        case "transit_trips", "transit_departures": "tram"
        case "weather": "cloud.sun"
        case "bikeshare_nearby": "bicycle"
        case "saved_places", "collection_places": "bookmark"
        case "my_vehicles": "car"
        case "web_search", "find_place_on_web": "globe"
        default: "magnifyingglass"
        }
    }

    /// The reveal's words: each run of non-spaces with the spaces after it, so the words join back into the text.
    static func revealWords(_ text: String) -> [String] {
        text.matches(of: /\s*\S+\s*/).map { String($0.output) }
    }

    static let findOnWebSkill = "find-on-web"

    /// A web lookup that found exactly one place opens it straight away, as if its card were tapped.
    static func loneWebPlace(_ exchange: AskExchange?) -> Place? {
        guard let exchange, exchange.status == .done, exchange.places.count == 1,
              exchange.steps.contains(where: { $0.tool == "find_place_on_web" && $0.status == .done })
        else { return nil }
        return exchange.places[0].place
    }

    /// This month's questions on the server's key (`AskUsageSection.vue`): with a limit, or past it.
    struct Usage: Equatable {
        var used: Int
        var limit: Int
        var resetsAt: String

        /// The meter turns to the error colour at 90 %.
        var isNearLimit: Bool { limit > 0 && Double(used) / Double(limit) >= 0.9 }
    }

    static func usage(_ access: AskAccess?) -> Usage? {
        switch access {
        case .system(let quota?) where quota.limit > 0: Usage(used: quota.used, limit: quota.limit, resetsAt: quota.resetsAt)
        case .quotaExceeded(let limit, let resetsAt): Usage(used: limit, limit: limit, resetsAt: resetsAt)
        default: nil
        }
    }
}
