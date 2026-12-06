/// The pure part of `buildSearchSuggestions` (`web/src/services/search/search-suggestions.service.ts`).
nonisolated enum SearchSuggestions {
    /// In the palette's `SEARCH_GROUP_ORDER`; groups always come back in this order.
    enum Kind: String, CaseIterable, Sendable {
        case suggestedCategories, brands, categories, places

        var headingKey: String { "palette.commands.search.groups.\(rawValue)" }
        var isChips: Bool { self == .suggestedCategories || self == .categories }
    }

    enum Item: Equatable, Sendable {
        case common(CommonCategory)
        case result(AutocompleteResult)
    }

    struct Group: Equatable, Sendable {
        var kind: Kind
        var items: [Item]
    }

    enum SecondLine: Equatable, Sendable {
        case text(String)
        case locations(count: Double)
        case seeAllLocations
    }

    static func empty() -> [Group] {
        [Group(kind: .suggestedCategories, items: CommonCategories.all.map(Item.common))]
    }

    /// Server order kept within each group. `excluding` drops results whose `identity` another group already shows.
    static func typed(_ results: [AutocompleteResult], excluding: Set<String> = []) -> [Group] {
        var byKind: [Kind: [Item]] = [:]
        for result in results {
            guard let kind = kind(of: result), !excluding.contains(identity(of: result)) else { continue }
            byKind[kind, default: []].append(.result(result))
        }
        return Kind.allCases.compactMap { kind in byKind[kind].map { Group(kind: kind, items: $0) } }
    }

    /// The entity a result stands for, shared by every group and by Recents.
    static func identity(of result: AutocompleteResult) -> String {
        switch result.type {
        case .brand: "brand:\(result.brand?.brandKey ?? result.id)"
        case .category: "category:\(result.id)"
        default: "place:\(result.id)"
        }
    }

    /// A line with a short name reads by its long name, as its bullet already shows the short one.
    static func title(_ result: AutocompleteResult) -> String {
        hasBullet(result) ? result.transitLine?.longName?.nilIfEmpty ?? result.title : result.title
    }

    static func secondLine(_ result: AutocompleteResult) -> SecondLine? {
        if result.type == .brand {
            return result.brand?.locationCount.map { .locations(count: $0) } ?? .seeAllLocations
        }
        guard let description = result.description?.nilIfEmpty else { return nil }
        let keepsTags = result.type == .transitStop || hasBullet(result)
        return !keepsTags && description.wholeMatch(of: /\S+=\S+/) != nil ? nil : .text(description)
    }

    static func iconName(_ result: AutocompleteResult) -> String {
        if let icon = result.icon?.nilIfEmpty { return icon }
        return switch result.type {
        case .brand: "Store"
        case .transitRoute: "TrainFront"
        default: "MapPin"
        }
    }

    /// The palette category the icon is coloured by.
    static func iconCategory(_ result: AutocompleteResult) -> String {
        switch result.type {
        case .brand, .transitStop: "default"
        default: result.iconCategory?.nilIfEmpty ?? "default"
        }
    }

    private static func hasBullet(_ result: AutocompleteResult) -> Bool {
        result.type == .transitRoute && result.transitLine?.shortName?.isEmpty == false
    }

    /// Bookmarks wait for Library and current location isn't a suggestion here.
    private static func kind(of result: AutocompleteResult) -> Kind? {
        switch result.type {
        case .brand: result.brand == nil ? nil : .brands
        case .category: .categories
        case .place, .transitRoute, .transitStop: .places
        case .bookmark, .currentLocation: nil
        }
    }
}
